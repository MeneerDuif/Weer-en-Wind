package nl.weerenwind.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import nl.weerenwind.data.Repo
import nl.weerenwind.data.Warning
import nl.weerenwind.logic.Alerts
import nl.weerenwind.logic.Drizzle
import nl.weerenwind.logic.DrizzleSpell
import nl.weerenwind.logic.Rain
import nl.weerenwind.logic.Rides
import androidx.compose.ui.unit.sp
import nl.weerenwind.AppViewModel
import nl.weerenwind.UiState
import nl.weerenwind.data.Forecast
import nl.weerenwind.data.Place
import nl.weerenwind.data.Settings
import nl.weerenwind.logic.Codes
import nl.weerenwind.logic.Logic
import nl.weerenwind.logic.Units
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date

private val KICKER = DateTimeFormatter.ofPattern("EEEE d MMMM", Units.NL)

/**
 * Vandaag, ingericht voor één blik: eerst het antwoord voor plek A (groot icoon, grote temperatuur,
 * één zin), dan de komende uren als strook met iconen, dan plek B op één regel, dan je ritten.
 */
@Composable
fun TodayScreen(state: UiState, vm: AppViewModel, goSettings: () -> Unit, goPlaces: () -> Unit) {
    val c = LocalWeer.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
        // Compacte kop: datum + knoppen. De tab zegt al "Vandaag".
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).reveal(0), verticalAlignment = Alignment.CenterVertically) {
            Text(caps(LocalDate.now().format(KICKER).replaceFirstChar { it.uppercase() }), fontSize = 15.sp,
                fontWeight = FontWeight.Bold, color = c.muted, modifier = Modifier.weight(1f).semantics { heading() })
            IconButton(Ui.PIN, "Plekken beheren", onClick = goPlaces)
            IconButton(Ui.REFRESH, if (state.loading) "Bezig met verversen" else "Verversen", enabled = !state.loading) { vm.refresh() }
        }
        StatusLine(state) { vm.refresh() }
        val warns = state.bundle?.warnings.orEmpty()
            .mapNotNull { w -> state.slotPlaces.filter { w.appliesTo(it) }.takeIf { it.isNotEmpty() }?.let { w to it } }
            .sortedByDescending { it.first.level }
        warns.forEach { (w, ps) -> WarningBanner(w, ps, Modifier.reveal(1)) }

        val a = state.placeA
        if (a == null) {
            WCard(Modifier.fillMaxWidth().reveal(1)) {
                Voice("Nog nergens.", size = 34.sp)
                Gap(8)
                Text("Zoek een plaats, wijk of postcode, of tik op de kaart. Je locatie is niet nodig.", fontSize = 15.sp, color = c.muted)
                Gap(10)
                TextAction("Plek toevoegen", onClick = goPlaces)
            }
            return@Column
        }
        val stale = state.bundle?.isStale() == true
        val fa = state.bundle?.forecasts?.get(a.id)
        Hero(a, fa, state.settings, stale, Modifier.reveal(1))
        fa?.let { HourStrip(it, state.settings, Modifier.reveal(2)) }
        state.placeB?.let { b -> PlaceRow(b, state.bundle?.forecasts?.get(b.id), state.settings, stale, Modifier.reveal(3)) }
        Gap(18)
        RideList(state, goSettings)
        Gap(8)
        Text("Weerdata · Open-Meteo.com (CC BY 4.0) · o.a. KNMI HARMONIE", fontSize = 11.sp, color = c.faint)
    }
}

/** Het hoofdantwoord voor plek A. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(place: Place, f: Forecast?, s: Settings, stale: Boolean, modifier: Modifier) {
    val c = LocalWeer.current
    if (f == null) {
        Column(modifier.padding(vertical = 24.dp)) {
            Label(place.name, size = 16.sp)
            Text("Nog geen data", fontSize = 16.sp, color = c.muted)
        }
        return
    }
    val cur = f.nowEstimate(stale)
    val today = f.days.firstOrNull { it.date == f.localNow().toLocalDate() }
    val advice = Logic.advice(f, s)
    val summary = Logic.summary(f, s)
    val spoken = "${place.name}: ${Units.temp(cur.temp).dropLast(1)} graden, ${Codes.text(cur.code).lowercase()}. $summary. " +
        "Voelt als ${Units.temp(cur.feels).dropLast(1)}. Wind ${Units.wind(cur.wind, s.windUnit)} uit ${Units.compassLong(cur.dir)}. " +
        (today?.let { "Vandaag ${Units.temp(it.tMin).dropLast(1)} tot ${Units.temp(it.tMax).dropLast(1)} graden. " } ?: "") +
        (Drizzle.sentence(f)?.let { "$it. " } ?: "") +
        advice.joinToString(" ") { "${it.title}: ${it.detail}." }
    Column(modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { contentDescription = spoken }) {
        Label(place.name, size = 16.sp, color = c.text)
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeatherIcon(cur.code, cur.isDay, 104.dp)
            HGap(14)
            Column {
                BigNumber(Units.temp(cur.temp), 104.sp)
                Text((if (stale) "Verwacht · " else "") + Codes.text(cur.code), fontSize = 16.sp, color = c.muted)
            }
        }
        Gap(4)
        Voice(summary, size = 30.sp)
        Gap(10)
        // Eén regel met de rest, elk stukje los leesbaar
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            today?.let {
                Fact { Text("${Units.temp(it.tMin)} – ${Units.temp(it.tMax)}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.text, style = Tnum) }
            }
            Fact { Text("Voelt ${Units.temp(cur.feels)}", fontSize = 16.sp, color = c.text) }
            Fact {
                WindArrow(cur.dir, size = 14.dp); HGap(6)
                Text("${Units.wind(cur.wind, s.windUnit)} ${Units.compass(cur.dir)}", fontSize = 16.sp, color = c.text)
            }
        }
        Drizzle.spells(f, f.localNow()).firstOrNull()?.let { sp ->
            Gap(14)
            DrizzleRow(f, sp)
        }
        if (advice.isNotEmpty()) {
            Gap(12)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                advice.forEach { AdvicePill(it) }
            }
        }
    }
}

@Composable
private fun Fact(content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) { content() }
}

/**
 * Motregen/miezer op Vandaag: wanneer, hoe zwaar en wat het voor je betekent. Alleen zichtbaar als
 * er de komende 24 uur motregen verwacht wordt.
 */
@Composable
private fun DrizzleRow(f: Forecast, sp: DrizzleSpell) {
    val c = LocalWeer.current
    val col = if (sp.freezing) c.warn else c.rain
    Row(
        Modifier.fillMaxWidth()
            .drawBehind { drawRect(col, Offset.Zero, Size(2.dp.toPx(), size.height)) }
            .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WeatherIcon(if (sp.freezing) 56 else 51 + (sp.level - 1) * 2, true, 34.dp)
        HGap(12)
        Column {
            Text(Drizzle.sentence(f) ?: sp.label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = col)
            Text(Drizzle.meaning(sp), fontSize = 15.sp, color = c.muted)
        }
    }
}

/** Komende 8 uur als strook: uur, icoon, temperatuur en een regenbalkje. */
@Composable
private fun HourStrip(f: Forecast, s: Settings, modifier: Modifier) {
    val c = LocalWeer.current
    val hrs = f.upcoming(f.localNow(), 8)
    if (hrs.isEmpty()) return
    val maxMm = maxOf(2.0, hrs.maxOf { it.precip })
    WCard(modifier.fillMaxWidth().padding(top = 22.dp)) {
        Row(Modifier.fillMaxWidth()) {
            hrs.forEachIndexed { i, h ->
                val spoken = "${if (i == 0) "Nu" else "%02d uur".format(h.time.minusHours(1).hour)}: ${Units.temp(h.temp).dropLast(1)} graden, " +
                    Codes.text(h.code).lowercase() + if (h.precip >= 0.1) ", ${Units.mm(h.precip)} millimeter" else ""
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (i == 0) "Nu" else "%02d".format(h.time.minusHours(1).hour), fontSize = 14.sp,
                        color = if (i == 0) c.text else c.muted, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal, style = Tnum)
                    Gap(6)
                    WeatherIcon(h.code, h.isDay, 30.dp)
                    Gap(6)
                    Text(Units.temp(h.temp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text, style = Tnum)
                    Gap(6)
                    // regenbalkje: hoogte = mm, leeg streepje = droog
                    val frac = (h.precip / maxMm).toFloat().coerceIn(0f, 1f)
                    Box(Modifier.height(18.dp).width(14.dp), contentAlignment = Alignment.BottomCenter) {
                        if (h.precip < 0.05 && Codes.isDrizzle(h.code)) {
                            // motregen: drie stipjes — te fijn voor de regenmeter, maar je merkt het wel
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                repeat(3) { Box(Modifier.size(3.dp).clip(CircleShape).background(c.rain)) }
                            }
                        } else Box(Modifier.fillMaxWidth().height(if (h.precip >= 0.05) (4 + 14 * frac).dp else 2.dp)
                            .clip(RoundedCornerShape(2.dp)).background(if (h.precip >= 0.05) c.rain else c.border))
                    }
                }
            }
        }
    }
}

/** Plek B op één regel: naam, icoon, temperatuur, zin. */
@Composable
private fun PlaceRow(place: Place, f: Forecast?, s: Settings, stale: Boolean, modifier: Modifier) {
    val c = LocalWeer.current
    val cur = f?.nowEstimate(stale)
    val summary = f?.let { Logic.summary(it, s) } ?: "Nog geen data"
    WCard(modifier.fillMaxWidth().padding(top = 18.dp)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "${place.name}: " + (cur?.let { "${Units.temp(it.temp).dropLast(1)} graden. " } ?: "") + summary
        }, verticalAlignment = Alignment.CenterVertically) {
            if (cur != null) WeatherIcon(cur.code, cur.isDay, 48.dp)
            HGap(12)
            Column(Modifier.weight(1f)) {
                Label(place.name, size = 15.sp, color = c.muted)
                Text(summary, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = c.text, maxLines = 2)
            }
            HGap(8)
            if (cur != null) BigNumber(Units.temp(cur.temp), 44.sp)
        }
    }
}

/**
 * Eerlijke status: wanneer is de data van, is die verouderd, ben je offline, mislukte het verversen?
 * Bij een fout of offline blijft de laatste data gewoon zichtbaar.
 */
@Composable
fun StatusLine(state: UiState, onRetry: () -> Unit) {
    val c = LocalWeer.current
    val b = state.bundle
    val at = b?.let { SimpleDateFormat("HH:mm", Units.NL).format(Date(it.fetchedAt)) }
    val age = b?.let { ageText(it.ageMs()) }
    val stale = b?.isStale() == true
    val (txt, col, retry) = when {
        state.loading -> Triple("Verversen…", c.faint, false)
        state.offline && b != null -> Triple("Offline · data van $at ($age)", if (stale) c.warn else c.muted, false)
        state.offline -> Triple("Offline · nog geen data", c.warn, false)
        state.error != null && b != null -> Triple("${state.error} · data van $at ($age)", c.warn, true)
        state.error != null -> Triple(state.error ?: "", c.warn, true)
        stale -> Triple("Verouderd · data van $at ($age)", c.warn, true)
        b != null -> Triple("Bijgewerkt $at", c.faint, false)
        else -> return
    }
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically) {
        if (col == c.warn) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.warn))
            HGap(8)
        }
        Text(caps(txt), fontSize = 13.sp, letterSpacing = track(1.2.sp), color = col, modifier = Modifier.weight(1f))
        if (retry) TextAction("Opnieuw", onClick = onRetry)
    }
}

fun ageText(ms: Long): String {
    val min = ms / 60000
    return when {
        min < 60 -> "$min min oud"
        min < 48 * 60 -> "${min / 60} uur oud"
        else -> "${min / (24 * 60)} dagen oud"
    }
}

/** KNMI-waarschuwing als banner met gekleurde streep. */
@Composable
fun WarningBanner(w: Warning, places: List<Place>, modifier: Modifier = Modifier) {
    val c = LocalWeer.current
    val col = when (w.level) { 3 -> c.warn; 2 -> c.warm; else -> c.sun }
    val hm = DateTimeFormatter.ofPattern("EEE HH:mm", Units.NL)
    val period = listOfNotNull(
        w.onset?.atZoneSameInstant(Repo.AMS)?.format(hm)?.let { "vanaf $it" },
        w.expires?.atZoneSameInstant(Repo.AMS)?.format(hm)?.let { "tot $it" },
    ).joinToString(" ")
    Row(
        modifier.fillMaxWidth().padding(bottom = 10.dp)
            .semantics(mergeDescendants = true) {}
            .drawBehind { drawRect(col, Offset.Zero, Size(2.dp.toPx(), size.height)) }
            .padding(start = 10.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Column {
            Text(caps("${Alerts.codeName(w.level)} · ${w.event}"), fontSize = 15.sp, letterSpacing = track(1.2.sp),
                color = col, fontWeight = FontWeight.Bold)
            Text("${w.area} (${places.joinToString { it.name }}) $period".trim(), fontSize = 13.sp, color = c.muted)
        }
    }
}

/** Komende ritten (max. 2): tijd en richting, droog of nat, temperatuur, wind op je route, kleding. */
@Composable
private fun RideList(state: UiState, goSettings: () -> Unit) {
    val c = LocalWeer.current
    val s = state.settings
    val a = state.placeA ?: return
    val b = state.placeB
    val deps = Rides.parse(s.departures)
    if (deps.isEmpty()) {
        if (b != null) Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Vaste vertrektijden? Dan zie je hier je ritten.", fontSize = 14.sp, color = c.muted, modifier = Modifier.weight(1f))
            TextAction("Instellen", onClick = goSettings)
        }
        return
    }
    val fa = state.bundle?.forecasts?.get(a.id) ?: return
    val next = Rides.upcoming(deps, fa.localNow(), s.weekdaysOnly).take(2)
    if (next.isEmpty()) return
    WCard(Modifier.fillMaxWidth().padding(bottom = 18.dp).reveal(1)) {
        Label("Je ritten")
        next.forEach { (d, at) ->
            val from = if (d.forward || b == null) a else b
            val to = if (b == null) null else if (d.forward) b else a
            val f = state.bundle?.forecasts?.get(from.id) ?: return@forEach
            val p = Rides.plan(f, at, from, to, s) ?: return@forEach
            val day = if (at.toLocalDate() != fa.localNow().toLocalDate()) "Morgen " else ""
            val spoken = "$day${Units.hm(at)} van ${from.name}" + (to?.let { " naar ${it.name}" } ?: "") + ": " + Rides.oneLine(p)
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).clearAndSetSemantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.col(64.dp)) {
                    Text(Units.hm(at), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = c.text, style = Tnum)
                    if (day.isNotEmpty()) Text("morgen", fontSize = 12.sp, color = c.muted)
                }
                WeatherIcon(p.code, p.isDay, 30.dp)
                HGap(10)
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (p.dry) "Droog" else Rain.label(p.rainMm).replaceFirstChar { it.uppercase() }) + " · ${Units.temp(p.temp)}",
                        fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (p.dry) c.text else c.rain, maxLines = 1,
                    )
                    Text(listOfNotNull(to?.let { "naar ${it.name}" }, p.wind?.label).joinToString(" · "),
                        fontSize = 14.sp, color = c.muted, maxLines = 1)
                    Text(p.wear, fontSize = 14.sp, color = c.text, maxLines = 1)
                }
            }
        }
    }
}
