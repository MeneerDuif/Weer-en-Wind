package nl.weerenwind.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import nl.weerenwind.data.Repo
import nl.weerenwind.logic.Rides
import nl.weerenwind.logic.Units
import nl.weerenwind.widget.WeatherWidget
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * Vertrekmeldingen: een (niet-exact) alarm 20 minuten voor elke vertrektijd. Android mag het
 * binnen een venster van 5 minuten afgaan; daarvoor is geen speciale "exacte wekker"-toestemming nodig.
 */
object Departures {
    const val LEAD_MIN = 20L

    fun scheduleNext(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, DepartureReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val s = Repo.loadSettings(ctx)
        if (!s.departAlerts) return
        val now = LocalDateTime.now(Repo.AMS)
        val next = Rides.upcoming(Rides.parse(s.departures), now, s.weekdaysOnly, graceMin = 0)
            .map { it.second.minusMinutes(LEAD_MIN) }
            .firstOrNull { it.isAfter(now.plusMinutes(1)) }
            ?: Rides.upcoming(Rides.parse(s.departures), now.plusHours(23), s.weekdaysOnly, 0)
                .map { it.second.minusMinutes(LEAD_MIN) }.firstOrNull { it.isAfter(now) }
            ?: return
        val ms = next.atZone(Repo.AMS).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, ms, 5 * 60_000L, pi)
    }
}

class DepartureReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        WorkManager.getInstance(ctx).enqueue(
            OneTimeWorkRequestBuilder<DepartureWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
        )
        Departures.scheduleNext(ctx)
    }
}

/** Na herstart of update van de app de volgende vertrekmelding opnieuw plannen. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Departures.scheduleNext(ctx)
            AlertWorker.schedule(ctx)
        }
    }
}

class DepartureWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val s = Repo.loadSettings(ctx)
        if (!s.departAlerts || !AlertWorker.canNotify(ctx)) return Result.success()
        val now = LocalDateTime.now(Repo.AMS)
        // Welke rit hoort hierbij? De eerstvolgende die binnen ~40 minuten vertrekt.
        val (dep, at) = Rides.upcoming(Rides.parse(s.departures), now, s.weekdaysOnly, graceMin = 5)
            .firstOrNull { ChronoUnit.MINUTES.between(now, it.second) <= 40 } ?: return Result.success()
        // Verse data: radar altijd, de verwachting als die ouder is dan 90 minuten.
        runCatching {
            val b = Repo.loadBundle(ctx)
            if (b == null || b.ageMs() > 90 * 60_000) Repo.fetch(ctx) else Repo.refreshExtras(ctx, radar = true, warnings = false)
        }
        WeatherWidget.updateAll(ctx)
        val places = Repo.slotPlaces(ctx)
        val a = places.getOrNull(0) ?: return Result.success()
        val b = places.getOrNull(1)
        val from = if (dep.forward || b == null) a else b
        val to = if (b == null) null else if (dep.forward) b else a
        val f = Repo.loadBundle(ctx)?.forecasts?.get(from.id) ?: return Result.success()
        val plan = Rides.plan(f, at, from, to, s) ?: return Result.success()
        AlertWorker.notifyPublic(
            ctx, AlertWorker.CH_RIDE, 4242,
            "${Units.hm(at)} · ${from.name}" + (to?.let { " → ${it.name}" } ?: ""),
            Rides.oneLine(plan), AlertWorker.TAB_TODAY,
        )
        return Result.success()
    }
}
