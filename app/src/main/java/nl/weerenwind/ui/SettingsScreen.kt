package nl.weerenwind.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.weerenwind.AppViewModel
import nl.weerenwind.UiState
import nl.weerenwind.data.LogEntry
import nl.weerenwind.logic.Units
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import nl.weerenwind.data.Settings
import nl.weerenwind.logic.Departure
import nl.weerenwind.logic.Rides
import android.app.TimePickerDialog
import java.time.LocalTime
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun SettingsScreen(state: UiState, vm: AppViewModel, openPlaces: () -> Unit) {
    val c = LocalWeer.current
    val s = state.settings
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
        ScreenTitle("Opties", kicker = "Thema · drempels · privacy")

        Section("Plekken") {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = openPlaces).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(state.places.joinToString { it.name }.ifBlank { "Nog geen plekken" }, fontSize = 15.sp, color = c.text,
                    modifier = Modifier.weight(1f), maxLines = 1)
                Text("Beheren", fontSize = 14.sp, color = c.muted, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            }
        }

        Section("Thema") {
            ThemeRow("systeem", "Volgt het systeem (AMOLED / Licht)", Themes.amoled, s.theme == "systeem") {
                vm.updateSettings { it.copy(theme = "systeem") }
            }
            Themes.all.forEach { t ->
                ThemeRow(t.id, t.label + if (t.id == "amoled") " (standaard)" else "", t, s.theme == t.id) {
                    vm.updateSettings { it.copy(theme = t.id) }
                }
            }
        }

        Section("Startpagina") {
            Row(Modifier.fillMaxWidth()) {
                TABS.take(4).forEachIndexed { i, (label, _) ->
                    Chip(label, s.startTab == i) { vm.updateSettings { it.copy(startTab = i) } }
                }
            }
        }

        Section("Wind") {
            Row {
                Chip("Beaufort", s.windUnit == "bft") { vm.updateSettings { it.copy(windUnit = "bft") } }
                Chip("km/u", s.windUnit == "kmh") { vm.updateSettings { it.copy(windUnit = "kmh") } }
                Chip("m/s", s.windUnit == "ms") { vm.updateSettings { it.copy(windUnit = "ms") } }
            }
        }

        Section("Adviezen en drempels") {
            Stepper("Koud vanaf gevoelstemperatuur", "${s.coldFeels} °C", { vm.updateSettings { it.copy(coldFeels = (it.coldFeels - 1).coerceAtLeast(-10)) } }) {
                vm.updateSettings { it.copy(coldFeels = (it.coldFeels + 1).coerceAtMost(20)) }
            }
            Stepper("Regenjas vanaf kans", "${s.rainProb}%", { vm.updateSettings { it.copy(rainProb = (it.rainProb - 10).coerceAtLeast(10)) } }) {
                vm.updateSettings { it.copy(rainProb = (it.rainProb + 10).coerceAtMost(90)) }
            }
            Stepper("Harde wind vanaf", "${s.windBft} Bft", { vm.updateSettings { it.copy(windBft = (it.windBft - 1).coerceAtLeast(3)) } }) {
                vm.updateSettings { it.copy(windBft = (it.windBft + 1).coerceAtMost(10)) }
            }
            Stepper("Zonnebrand vanaf UV-index", "${s.uvMin}", { vm.updateSettings { it.copy(uvMin = (it.uvMin - 1).coerceAtLeast(1)) } }) {
                vm.updateSettings { it.copy(uvMin = (it.uvMin + 1).coerceAtMost(11)) }
            }
            Stepper("Duur van je rit (Hoe nat word ik?)", "${s.rideMinutes} min", { vm.updateSettings { it.copy(rideMinutes = (it.rideMinutes - 5).coerceAtLeast(5)) } }) {
                vm.updateSettings { it.copy(rideMinutes = (it.rideMinutes + 5).coerceAtMost(120)) }
            }
        }

        AlertSection(state, vm)

        Section("Scherm") {
            Toggle("Statusbalk tonen", s.showStatusBar) { v -> vm.updateSettings { it.copy(showStatusBar = v) } }
            Toggle("Navigatieknoppen tonen", s.showNavBar) { v -> vm.updateSettings { it.copy(showNavBar = v) } }
        }

        PrivacyLog(vm)

        Section("Over") {
            Text(
                "artyweather · geen account, geen advertenties, geen analytics, geen Google-diensten. Locatie alleen op verzoek.\n\n" +
                    "Weerdata: Open-Meteo.com (CC BY 4.0), voor Nederland o.a. KNMI HARMONIE. " +
                    "Radar: Buienradar (alleen plek A en B, coördinaten afgerond op ~1 km). " +
                    "Waarschuwingen: KNMI via MeteoAlarm (zonder locatie; de app kiest zelf jouw provincie). " +
                    "Zoeken: PDOK Locatieserver (Kadaster/BZK) en Open-Meteo Geocoding. " +
                    "Kaart: © OpenStreetMap-bijdragers (tile.openstreetmap.org); radarkaart: RainViewer (persoonlijk gebruik). " +
                    "De kaarttegels die je bekijkt verraden ongeveer welk gebied je bekijkt. " +
                    "Je GPS-positie wordt alleen bepaald als je op de kaart op de locatieknop tikt en verlaat het toestel niet, " +
                    "behalve als je 'Bewaar als plek' kiest (dan voor de plaatsnaam naar PDOK en voor de verwachting naar Open-Meteo). " +
                    "De gratis Open-Meteo-API is alleen voor niet-commercieel gebruik.",
                fontSize = 13.sp, color = c.muted,
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(18.dp))
    Label(title)
    Spacer(Modifier.height(8.dp))
    content()
}

@Composable
private fun ThemeRow(id: String, label: String, t: WeerColors, selected: Boolean, onClick: () -> Unit) {
    val c = LocalWeer.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Voorbeeld: achtergrond, tekst en twee accentkleuren
        Box(
            Modifier.size(width = 54.dp, height = 30.dp).clip(RoundedCornerShape(8.dp)).background(t.bg)
                .border(1.dp, if (id == "systeem") c.border else t.border, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Aa", fontSize = 14.sp, color = t.text, fontFamily = Type.display(t))
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(6.dp).clip(CircleShape).background(t.rain))
                Spacer(Modifier.width(2.dp))
                Box(Modifier.size(6.dp).clip(CircleShape).background(t.warm))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 14.sp, color = if (selected) c.text else c.muted, modifier = Modifier.weight(1f))
        if (selected) Text("●", fontSize = 12.sp, color = c.text)
    }
}

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    val c = LocalWeer.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = c.text, modifier = Modifier.weight(1f))
        TextButton(onClick = minus, modifier = Modifier.semantics { contentDescription = "$label verlagen" }) { Text("−", fontSize = 18.sp, color = c.muted) }
        Text(value, fontSize = 14.sp, color = c.text, style = Tnum, modifier = Modifier.width(64.dp))
        TextButton(onClick = plus, modifier = Modifier.semantics { contentDescription = "$label verhogen" }) { Text("+", fontSize = 18.sp, color = c.muted) }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    val c = LocalWeer.current
    Row(
        Modifier.fillMaxWidth().toggleable(value = value, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, color = c.text)
            if (sub != null) Text(sub, fontSize = 13.sp, color = c.muted, lineHeight = 17.sp)
        }
        Switch(
            checked = value, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = c.bg, checkedTrackColor = c.text,
                uncheckedThumbColor = c.muted, uncheckedTrackColor = c.bg, uncheckedBorderColor = c.border,
            ),
        )
    }
}

@Composable
private fun PrivacyLog(vm: AppViewModel) {
    val c = LocalWeer.current
    var open by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    Section("Privacy-logboek") {
        Text("Elk netwerkverzoek van de afgelopen 7 dagen. Er is geen ander verkeer.", fontSize = 13.sp, color = c.muted)
        TextButton(onClick = { open = !open; if (open) entries = vm.log() }) {
            Text(if (open) "Verberg logboek" else "Toon logboek", color = c.text)
        }
        if (open) {
            if (entries.isEmpty()) Text("Nog geen verzoeken.", fontSize = 13.sp, color = c.faint)
            val fmt = SimpleDateFormat("EEE d MMM HH:mm", Units.NL)
            Text("${entries.size} verzoeken", fontSize = 13.sp, color = c.faint)
            // Opeenvolgende verzoeken met hetzelfde doel (zoals kaarttegels) samen op één regel
            val groups = mutableListOf<MutableList<LogEntry>>()
            entries.forEach { e ->
                val g = groups.lastOrNull()
                if (g != null && g[0].host == e.host && g[0].purpose == e.purpose && (e.code in 200..299) == (g[0].code in 200..299)) g += e
                else groups += mutableListOf(e)
            }
            groups.take(150).forEach { g ->
                val e = g[0]
                Column(Modifier.padding(vertical = 5.dp)) {
                    Text("${fmt.format(Date(e.time))} · ${e.host}", fontSize = 13.sp, color = c.text, style = Tnum)
                    Text(
                        (if (g.size > 1) "${g.size}× " else "") + "${e.purpose} · ${if (e.code in 200..299) "ok" else "fout ${e.code}"} · ${g.sumOf { it.bytes } / 1024} kB",
                        fontSize = 13.sp, color = if (e.code in 200..299) c.muted else c.warn,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertSection(state: UiState, vm: AppViewModel) {
    val c = LocalWeer.current
    val ctx = LocalContext.current
    val s = state.settings
    var denied by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<((Settings) -> Settings)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.let { vm.updateSettings(it) } else denied = true
        pending = null
    }
    fun enable(change: (Settings) -> Settings) {
        val need = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (need) { pending = change; launcher.launch(Manifest.permission.POST_NOTIFICATIONS) } else vm.updateSettings(change)
    }
    Section("Ritten") {
        val deps = Rides.parse(s.departures)
        val nameA = state.placeA?.name ?: "A"
        val nameB = state.placeB?.name ?: "B"
        fun save(list: List<Departure>) = vm.updateSettings { it.copy(departures = Rides.format(list)) }
        fun pick(initial: LocalTime, done: (LocalTime) -> Unit) =
            TimePickerDialog(ctx, { _, h, m -> done(LocalTime.of(h, m)) }, initial.hour, initial.minute, true).show()
        if (deps.isEmpty()) Text("Geen vaste vertrektijden. Voeg ze toe om op Vandaag je ritten te zien.", fontSize = 14.sp, color = c.muted)
        deps.forEachIndexed { i, d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                TextAction("%02d:%02d".format(d.time.hour, d.time.minute)) {
                    pick(d.time) { t -> save(deps.toMutableList().also { it[i] = d.copy(time = t) }) }
                }
                Chip(if (d.forward) "$nameA → $nameB" else "$nameB → $nameA", false) {
                    save(deps.toMutableList().also { it[i] = d.copy(forward = !d.forward) })
                }
                Box(Modifier.weight(1f))
                IconButton(Ui.CLOSE, "Vertrektijd verwijderen") { save(deps.filterIndexed { j, _ -> j != i }) }
            }
        }
        if (deps.size < 4) TextAction("+ Vertrektijd") {
            val forward = deps.size % 2 == 0
            pick(if (forward) LocalTime.of(8, 15) else LocalTime.of(17, 30)) { t -> save(deps + Departure(t, forward)) }
        }
        if (deps.isNotEmpty()) {
            Toggle("Alleen op werkdagen", s.weekdaysOnly) { v -> vm.updateSettings { it.copy(weekdaysOnly = v) } }
            Toggle("Melding 20 min voor vertrek", s.departAlerts,
                sub = "Eén regel, ook op je vergrendelscherm: droog of nat, temperatuur, wind op je route en wat je aantrekt.") { on ->
                if (on) enable { it.copy(departAlerts = true) } else vm.updateSettings { it.copy(departAlerts = false) }
            }
        }
    }

    Section("Meldingen") {
        Toggle("Regen op komst", s.rainAlerts,
            sub = "Via de radar, als het bij plek A of B binnen ${s.alertLeadMin} min gaat regenen. Niet tussen 22:00 en 07:00.") { on ->
            if (on) enable { it.copy(rainAlerts = true) } else vm.updateSettings { it.copy(rainAlerts = false) }
        }
        if (s.rainAlerts) {
            Stepper("Waarschuw vooraf", "${s.alertLeadMin} min",
                { vm.updateSettings { it.copy(alertLeadMin = (it.alertLeadMin - 10).coerceAtLeast(10)) } }) {
                vm.updateSettings { it.copy(alertLeadMin = (it.alertLeadMin + 10).coerceAtMost(90)) }
            }
        }
        Toggle("KNMI-waarschuwingen", s.warnAlerts,
            sub = "Code oranje en rood voor de provincie van je plekken (alleen Nederland).") { on ->
            if (on) enable { it.copy(warnAlerts = true) } else vm.updateSettings { it.copy(warnAlerts = false) }
        }
        if (s.rainAlerts || s.warnAlerts) {
            Text("Controleert elke 30 minuten, alleen met internet. Haalt dan alleen radar en waarschuwingen op.",
                fontSize = 11.sp, color = c.faint, modifier = Modifier.padding(top = 4.dp))
        }
        if (denied) {
            Text("Meldingen zijn geweigerd. Zet ze aan via Android-instellingen → Apps → artyweather → Meldingen.",
                fontSize = 12.sp, color = c.warn, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
