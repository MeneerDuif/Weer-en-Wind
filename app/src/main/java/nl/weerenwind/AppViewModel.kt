package nl.weerenwind

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import nl.weerenwind.alerts.AlertWorker
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import nl.weerenwind.data.Api
import nl.weerenwind.data.Bundle
import nl.weerenwind.data.LogEntry
import nl.weerenwind.data.Net
import nl.weerenwind.data.Place
import nl.weerenwind.data.Repo
import nl.weerenwind.data.Settings
import nl.weerenwind.widget.WeatherWidget

/** Weer op een aangetikt punt van de kaart (niet opgeslagen). */
data class Probe(
    val lat: Double,
    val lon: Double,
    val name: String = "",
    val forecast: nl.weerenwind.data.Forecast? = null,
    val loading: Boolean = true,
    val error: String? = null,
)

data class UiState(
    val settings: Settings = Settings(),
    val places: List<Place> = emptyList(),
    val slotA: String? = null,
    val slotB: String? = null,
    val bundle: Bundle? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val offline: Boolean = false,
    val pendingTab: Int? = null,
    val probe: Probe? = null,
    val results: List<Place> = emptyList(),
    val searching: Boolean = false,
    val searchError: String? = null,
) {
    val placeA: Place? get() = places.firstOrNull { it.id == slotA }
    val placeB: Place? get() = places.firstOrNull { it.id == slotB }
    val slotPlaces: List<Place> get() = listOfNotNull(placeA, placeB)
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    private val _state = MutableStateFlow(
        UiState(
            settings = Repo.loadSettings(app),
            places = Repo.loadPlaces(app),
            slotA = Repo.slot(app, "A"),
            slotB = Repo.slot(app, "B"),
            bundle = Repo.loadBundle(app),
        )
    )
    val state: StateFlow<UiState> = _state

    private var retries = 0
    private var retryJob: Job? = null

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val wasOffline = _state.value.offline
            _state.update { it.copy(offline = false) }
            // Verbinding terug: meteen opnieuw proberen als het eerder mislukte of de data oud is.
            if (wasOffline || _state.value.error != null) viewModelScope.launch { refreshIfStale(force = _state.value.error != null) }
        }

        override fun onLost(network: Network) {
            val cm = ctx.getSystemService(ConnectivityManager::class.java)
            if (cm.activeNetwork == null) _state.update { it.copy(offline = true) }
        }
    }

    init {
        val cm = app.getSystemService(ConnectivityManager::class.java)
        _state.update { it.copy(offline = cm.activeNetwork == null) }
        runCatching { cm.registerDefaultNetworkCallback(netCallback) }
        AlertWorker.schedule(app)
        nl.weerenwind.alerts.Departures.scheduleNext(app)
    }

    override fun onCleared() {
        runCatching { ctx.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(netCallback) }
    }

    /** Verversen bij openen als de data ouder is dan 30 minuten (radar: ouder dan 10 minuten). */
    fun refreshIfStale(force: Boolean = false) {
        val b = _state.value.bundle
        val stale = b == null || System.currentTimeMillis() - b.fetchedAt > 30 * 60 * 1000
        val missing = _state.value.places.any { b?.forecasts?.get(it.id)?.days?.isNotEmpty() != true }
        if (force || stale || missing) refresh()
        else if (System.currentTimeMillis() - b!!.radarAt > 10 * 60 * 1000) refreshExtras()
    }

    fun refresh() {
        if (_state.value.loading || _state.value.places.isEmpty()) return
        retryJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val b = Repo.fetch(ctx)
                retries = 0
                _state.update { it.copy(bundle = b, loading = false, places = Repo.loadPlaces(ctx)) }
                WeatherWidget.updateAll(ctx)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = friendly(e)) }
                scheduleRetry()
            }
        }
    }

    /** Alleen radar en waarschuwingen; de verwachting blijft staan. */
    private fun refreshExtras() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { Repo.refreshExtras(ctx) }.onSuccess {
                _state.update { it.copy(bundle = Repo.loadBundle(ctx), places = Repo.loadPlaces(ctx)) }
                WeatherWidget.updateAll(ctx)
            }
        }
    }

    /** Twee stille nieuwe pogingen (na 20 s en 90 s) als er wel netwerk is; zonder netwerk wacht de callback. */
    private fun scheduleRetry() {
        if (retries >= 2 || _state.value.offline) return
        val wait = if (retries == 0) 20_000L else 90_000L
        retries++
        retryJob = viewModelScope.launch {
            delay(wait)
            refresh()
        }
    }

    private fun friendly(e: Exception): String = when (e) {
        is UnknownHostException, is ConnectException -> "Geen internet"
        is SocketTimeoutException -> "De weerdienst reageert niet"
        is SSLException -> "Beveiligde verbinding mislukt"
        is IOException -> e.message?.let { m -> Regex("""HTTP (\d+)""").find(m)?.groupValues?.get(1) }
            ?.let { "De weerdienst gaf een fout ($it)" } ?: "Verversen mislukt"
        else -> "Verversen mislukt"
    }

    fun openTab(tab: Int) = _state.update { it.copy(pendingTab = tab) }
    fun consumeTab() = _state.update { it.copy(pendingTab = null) }

    fun search(q: String) {
        if (q.isBlank()) return
        _state.update { it.copy(searching = true, searchError = null, results = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) {
            val nl = runCatching { Api.searchNL(ctx, q) }
            val world = runCatching { Api.searchWorld(ctx, q) }
            val nlList = nl.getOrDefault(emptyList())
            val worldList = world.getOrDefault(emptyList())
                .filter { nlList.isEmpty() || it.source != "NL" }
            val err = if (nl.isFailure && world.isFailure) "Zoeken mislukt: geen verbinding" else null
            _state.update {
                it.copy(searching = false, results = nlList + worldList,
                    searchError = err ?: if (nlList.isEmpty() && worldList.isEmpty()) "Niets gevonden" else null)
            }
        }
    }

    /** Verwachting voor een punt op de kaart: één verzoek naar Open-Meteo (+ PDOK voor de naam in NL). */
    fun probe(lat: Double, lon: Double) {
        _state.update { it.copy(probe = Probe(lat, lon)) }
        viewModelScope.launch(Dispatchers.IO) {
            val tmp = Place("probe", "", "", lat, lon, "kaart")
            val name = if (tmp.inRadarArea) runCatching { Api.reverse(ctx, lat, lon).first }.getOrDefault("") else ""
            val res = runCatching { nl.weerenwind.data.Parse.forecasts(Api.forecast(ctx, listOf(tmp)), listOf("probe"))["probe"] }
            _state.update { st ->
                if (st.probe?.lat != lat || st.probe?.lon != lon) st
                else st.copy(probe = Probe(lat, lon, name, res.getOrNull(), false, res.exceptionOrNull()?.let { friendly(it as? Exception ?: Exception(it)) }))
            }
        }
    }

    /** Debug: twee vaste plekken en vertrektijden, zodat schermafbeeldingen altijd iets laten zien. */
    fun demoSetup() {
        if (_state.value.places.isEmpty()) {
            addPlace(Place("pdok:demo-utrecht", "Utrecht", "Plaats · Utrecht", 52.0907, 5.1214, "PDOK", "Utrecht"))
            addPlace(Place("pdok:demo-amsterdam", "Amsterdam", "Plaats · Noord-Holland", 52.3728, 4.8936, "PDOK", "Noord-Holland"))
        }
        updateSettings { it.copy(departures = "08:15>AB,17:30>BA", weekdaysOnly = false) }
    }

    fun clearProbe() = _state.update { it.copy(probe = null) }

    /** Huidige GPS-positie bewaren als plek; naam via PDOK (Nederland), anders "Mijn locatie". */
    fun addHere(lat: Double, lon: Double, source: String = "GPS") {
        viewModelScope.launch(Dispatchers.IO) {
            val probe = Place("", "", "", lat, lon, source)
            val (name, province) = if (probe.inRadarArea) runCatching { Api.reverse(ctx, lat, lon) }.getOrDefault("" to "") else "" to ""
            val p = Place(
                id = "gps:%.3f,%.3f".format(java.util.Locale.US, lat, lon),
                name = name.ifBlank { if (source == "GPS") "Mijn locatie" else "Plek op de kaart" },
                detail = "$source · %.3f, %.3f".format(java.util.Locale.US, lat, lon),
                lat = lat, lon = lon, source = source, province = province,
            )
            kotlinx.coroutines.withContext(Dispatchers.Main) { addPlace(p) }
        }
    }

    fun addPlace(p: Place) {
        val s = _state.value
        if (s.places.any { it.id == p.id }) return
        if (s.places.size >= Repo.MAX_PLACES) {
            _state.update { it.copy(searchError = "Maximaal ${Repo.MAX_PLACES} plekken") }
            return
        }
        val places = s.places + p
        Repo.savePlaces(ctx, places)
        var a = s.slotA
        var b = s.slotB
        if (a == null) a = p.id else if (b == null) b = p.id
        Repo.setSlot(ctx, "A", a)
        Repo.setSlot(ctx, "B", b)
        _state.update { it.copy(places = places, slotA = a, slotB = b, results = emptyList()) }
        refresh()
    }

    fun removePlace(id: String) {
        val s = _state.value
        val places = s.places.filterNot { it.id == id }
        Repo.savePlaces(ctx, places)
        var a = if (s.slotA == id) null else s.slotA
        var b = if (s.slotB == id) null else s.slotB
        if (a == null && b != null) { a = b; b = null }
        Repo.setSlot(ctx, "A", a)
        Repo.setSlot(ctx, "B", b)
        _state.update { it.copy(places = places, slotA = a, slotB = b) }
        WeatherWidget.updateAll(ctx)
    }

    /** Zet plek [id] in vak A of B; tik nogmaals om het vak leeg te maken. */
    fun toggleSlot(key: String, id: String) {
        val s = _state.value
        var a = s.slotA
        var b = s.slotB
        if (key == "A") {
            if (a == id) { a = b; b = null } else { if (b == id) b = a; a = id }
        } else {
            if (b == id) b = null else { if (a == id) a = b; b = id }
        }
        if (a == null && b != null) { a = b; b = null }
        Repo.setSlot(ctx, "A", a)
        Repo.setSlot(ctx, "B", b)
        _state.update { it.copy(slotA = a, slotB = b) }
        WeatherWidget.updateAll(ctx)
    }

    fun updateSettings(f: (Settings) -> Settings) {
        val old = _state.value.settings
        val n = f(old)
        Repo.saveSettings(ctx, n)
        _state.update { it.copy(settings = n) }
        if (old.rainAlerts != n.rainAlerts || old.warnAlerts != n.warnAlerts) {
            AlertWorker.schedule(ctx)
            AlertWorker.createChannels(ctx)
        }
        if (old.theme != n.theme) WeatherWidget.updateAll(ctx)
        if (old.departures != n.departures || old.departAlerts != n.departAlerts || old.weekdaysOnly != n.weekdaysOnly) {
            AlertWorker.createChannels(ctx)
            nl.weerenwind.alerts.Departures.scheduleNext(ctx)
        }
    }

    fun log(): List<LogEntry> = Net.entries(ctx)
}
