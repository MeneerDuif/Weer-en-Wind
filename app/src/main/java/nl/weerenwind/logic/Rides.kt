package nl.weerenwind.logic

import nl.weerenwind.data.Forecast
import nl.weerenwind.data.Place
import nl.weerenwind.data.Settings
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Een vaste vertrektijd; [forward] = van plek A naar B, anders van B naar A. */
data class Departure(val time: LocalTime, val forward: Boolean)

/** Alles wat je voor één rit wilt weten, in één oogopslag. */
data class RidePlan(
    val at: LocalDateTime,
    val from: Place,
    val to: Place?,
    val rainMm: Double,
    val prob: Int,
    val temp: Double,
    val feels: Double,
    val code: Int,
    val isDay: Boolean,
    val windKmh: Double,
    val wind: WindRel?,
    val wear: String,
) {
    val dry: Boolean get() = rainMm < 0.1
}

/** Wind ten opzichte van je rijrichting. */
data class WindRel(val kind: String, val bft: Int) {
    val label: String get() = if (bft <= 1) "Nauwelijks wind" else "$kind $bft Bft"
}

object Rides {
    fun parse(s: String): List<Departure> = s.split(',').mapNotNull { part ->
        val p = part.trim().split('>')
        val t = runCatching { LocalTime.parse(p[0].trim()) }.getOrNull() ?: return@mapNotNull null
        Departure(t, p.getOrNull(1)?.trim() != "BA")
    }.sortedBy { it.time }

    fun format(list: List<Departure>): String =
        list.sortedBy { it.time }.joinToString(",") { "%02d:%02d>%s".format(it.time.hour, it.time.minute, if (it.forward) "AB" else "BA") }

    /** Kompasrichting (0 = noord, 90 = oost) van [a] naar [b]. */
    fun bearing(a: Place, b: Place): Double {
        val f1 = Math.toRadians(a.lat); val f2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lon - a.lon)
        val y = sin(dl) * cos(f2)
        val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    /**
     * Windrichting is waar de wind vandaan komt. Komt hij van (ongeveer) de kant waar je heen rijdt,
     * dan is het tegenwind; van achteren meewind; anders zijwind.
     */
    fun windRel(windFrom: Int, travel: Double, kmh: Double): WindRel {
        val diff = ((windFrom - travel + 540) % 360) - 180 // -180..180, 0 = recht van voren
        val kind = when {
            kotlin.math.abs(diff) <= 50 -> "Tegenwind"
            kotlin.math.abs(diff) >= 130 -> "Meewind"
            else -> "Zijwind"
        }
        return WindRel(kind, Units.bft(kmh))
    }

    /**
     * Kledingadvies voor de fiets: gevoelstemperatuur bepaalt de laag, regen en harde wind
     * voegen iets toe. Bewust kort: één regel.
     */
    fun wear(feels: Double, wet: Boolean, bft: Int, s: Settings): String {
        val base = when {
            feels <= 0 -> "Winterjas, handschoenen en muts"
            feels <= 5 -> "Warme jas en handschoenen"
            feels <= 10 -> "Jas"
            feels <= 15 -> "Trui of dun jack"
            feels <= 20 -> "Lange mouwen"
            else -> "T-shirt"
        }
        val parts = mutableListOf<String>()
        if (wet) parts += if (feels > 15) "Regenjas" else "Regenjas over je ${base.lowercase().substringBefore(" en ").substringBefore(",")}"
        else parts += base
        if (wet && feels <= 5) parts += "handschoenen"
        if (!wet && bft >= s.windBft && feels <= 15) parts += "iets winddichts"
        return parts.joinToString(" + ")
    }

    /** Komende vertrektijden binnen 24 uur, met datum. */
    fun upcoming(deps: List<Departure>, now: LocalDateTime, weekdaysOnly: Boolean, graceMin: Long = 10): List<Pair<Departure, LocalDateTime>> =
        deps.flatMap { d ->
            listOf(now.toLocalDate(), now.toLocalDate().plusDays(1)).map { day -> d to day.atTime(d.time) }
        }.filter { (_, t) ->
            t.isAfter(now.minusMinutes(graceMin)) && t.isBefore(now.plusHours(24)) &&
                (!weekdaysOnly || t.dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
        }.sortedBy { it.second }

    fun plan(f: Forecast, at: LocalDateTime, from: Place, to: Place?, s: Settings): RidePlan? {
        val mid = at.plusMinutes(s.rideMinutes / 2L)
        val h = f.hourAt(mid) ?: return null
        val rain = Rain.ride(f, at, s.rideMinutes)
        val wet = rain >= 0.1 || h.prob >= s.rainProb
        val rel = to?.let { windRel(h.dir, bearing(from, it), h.wind) }
        return RidePlan(at, from, to, rain, h.prob, h.temp, h.feels, h.code, h.isDay, h.wind, rel,
            wear(h.feels, wet, Units.bft(h.wind), s))
    }

    /** Eén regel, bijvoorbeeld voor een melding: "Droog · 6° · tegenwind 4 Bft · Jas". */
    fun oneLine(p: RidePlan): String = listOfNotNull(
        if (p.dry) "Droog" else "${Rain.label(p.rainMm).replaceFirstChar { it.uppercase() }} (${Units.mm(p.rainMm)} mm)",
        Units.temp(p.temp),
        p.wind?.label?.lowercase() ?: "wind ${Units.bft(p.windKmh)} Bft",
        p.wear,
    ).joinToString(" · ")

    @Suppress("unused")
    private fun r(x: Double) = x.roundToInt()
}
