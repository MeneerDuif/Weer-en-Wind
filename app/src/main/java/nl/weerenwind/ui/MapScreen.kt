package nl.weerenwind.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import nl.weerenwind.AppViewModel
import nl.weerenwind.UiState
import nl.weerenwind.data.Api
import nl.weerenwind.data.Net
import nl.weerenwind.logic.Units
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

// --- Web-Mercator: we werken met genormaliseerde wereldcoördinaten 0..1 -----------------------

private fun lonToX(lon: Double) = (lon + 180.0) / 360.0
private fun latToY(lat: Double): Double {
    val r = Math.toRadians(lat.coerceIn(-85.0, 85.0))
    return (1.0 - ln(tan(r) + 1.0 / kotlin.math.cos(r)) / PI) / 2.0
}
private fun xToLon(x: Double) = x * 360.0 - 180.0
private fun yToLat(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))

private const val MIN_ZOOM = 4f
private const val MAX_ZOOM = 11f
/** RainViewer levert gratis tegels tot zoom 7; daarboven schalen we die op. */
private const val RADAR_MAX_Z = 7

/** Kaart- en radartegels: geheugen (LRU) + schijfcache, max. 4 tegelijk downloaden. */
private object Tiles {
    private val mem = LruCache<String, ImageBitmap>(220)
    private val gate = Semaphore(4)

    fun cached(url: String): ImageBitmap? = mem.get(url)

    suspend fun load(ctx: Context, url: String, ttlMs: Long, purpose: String): ImageBitmap? = withContext(Dispatchers.IO) {
        mem.get(url)?.let { return@withContext it }
        gate.withPermit {
            val dir = File(ctx.cacheDir, "tiles").apply { mkdirs() }
            val f = File(dir, sha1(url))
            val bytes = if (f.exists() && System.currentTimeMillis() - f.lastModified() < ttlMs) f.readBytes()
            else runCatching { Net.bytes(ctx, url, purpose) }.getOrNull()?.also { runCatching { f.writeBytes(it) } }
                ?: if (f.exists()) f.readBytes() else null // offline: oude tegel is beter dan niets
            bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }?.also { mem.put(url, it) }
        }
    }

    /** Oude tegels van de vorige kaartbron (met "API key"-melding) eenmalig weggooien. */
    fun purgeOnce(ctx: Context) {
        val p = ctx.getSharedPreferences("weer", Context.MODE_PRIVATE)
        if (p.getBoolean("tiles_purged_v2", false)) return
        File(ctx.cacheDir, "tiles").deleteRecursively()
        p.edit().putBoolean("tiles_purged_v2", true).apply()
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}

private data class TileRef(val z: Int, val x: Int, val y: Int, val left: Float, val top: Float, val size: Float)

/** Zichtbare tegels op zoomniveau [z] bij kaartzoom [zoom], middelpunt (cx, cy) en schermgrootte. */
private fun visibleTiles(z: Int, zoom: Float, cx: Double, cy: Double, w: Float, h: Float, basePx: Float): List<TileRef> {
    val n = 1 shl z
    val s = basePx * 2f.pow(zoom - z)
    val worldPx = n * s
    val ox = cx * worldPx - w / 2
    val oy = cy * worldPx - h / 2
    val x0 = floor(ox / s).toInt(); val x1 = floor((ox + w) / s).toInt()
    val y0 = floor(oy / s).toInt().coerceAtLeast(0); val y1 = floor((oy + h) / s).toInt().coerceAtMost(n - 1)
    val out = ArrayList<TileRef>()
    for (ty in y0..y1) for (tx in x0..x1) {
        val wx = ((tx % n) + n) % n
        out += TileRef(z, wx, ty, (tx * s - ox).toFloat(), (ty * s - oy).toFloat(), s)
    }
    return out
}

/**
 * Ondergrond: de standaardtegels van OpenStreetMap (geen sleutel nodig; gebruiksbeleid: herkenbare
 * User-Agent, cachen, bronvermelding, geen massaal downloaden). Voor donkere thema's draaien we de
 * kleuren om met een kleurmatrix, zodat de kaart bij het zwarte thema past.
 */
private fun baseUrl(t: TileRef): String = "https://tile.openstreetmap.org/${t.z}/${t.x}/${t.y}.png"

/** Kleurfilter per thema: licht = origineel, donker = omgekeerd met behoud van tint, terminal = groen. */
private fun mapFilter(c: WeerColors): ColorFilter? {
    if (c.isLight && c.id != "retro") return null
    if (c.id == "retro") return ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )).apply { val sat = ColorMatrix(); sat.setToSaturation(0.9f); timesAssign(sat) })
    // Omkeren + 180° tintdraaiing: water blijft blauwig, land wordt bijna zwart. k dimt het geheel.
    val k = if (c.id == "contrast") 0.95f else 0.72f
    val h = arrayOf(floatArrayOf(-0.574f, 1.43f, 0.144f), floatArrayOf(0.426f, 0.43f, 0.144f), floatArrayOf(0.426f, 1.43f, -0.856f))
    if (c.terminal || c.id == "nachtrood") {
        // grijswaarde omkeren en in de themakleur zetten
        val t = c.text
        val g = floatArrayOf(-0.3f * k, -0.59f * k, -0.11f * k)
        fun row(m: Float) = floatArrayOf(g[0] * m, g[1] * m, g[2] * m, 0f, 255f * k * m)
        return ColorFilter.colorMatrix(ColorMatrix(row(t.red) + row(t.green) + row(t.blue) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }
    fun row(i: Int) = floatArrayOf(-k * h[i][0], -k * h[i][1], -k * h[i][2], 0f, 255f * k)
    return ColorFilter.colorMatrix(ColorMatrix(row(0) + row(1) + row(2) + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
}

@Composable
fun MapScreen(state: UiState, vm: AppViewModel) {
    val c = LocalWeer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val basePx = with(density) { 256.dp.toPx() }
    val reduce = LocalReduceMotion.current

    val start = state.placeA
    var cx by rememberSaveable { mutableStateOf(lonToX(start?.lon ?: 5.3)) }
    var cy by rememberSaveable { mutableStateOf(latToY(start?.lat ?: 52.2)) }
    var zoom by rememberSaveable { mutableFloatStateOf(if (start != null) 8f else 7f) }

    // Radarframes (RainViewer): elke 20 min van de afgelopen 2 uur
    var host by remember { mutableStateOf("") }
    var frames by remember { mutableStateOf<List<Pair<Long, String>>>(emptyList()) }
    var frame by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var radarError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { Api.radarFrames(ctx) } }
            .onSuccess { (h, f) ->
                host = h
                frames = f.reversed().filterIndexed { i, _ -> i % 2 == 0 }.reversed()
                frame = frames.lastIndex
                if (frames.isEmpty()) radarError = "Geen radarbeelden"
            }
            .onFailure { radarError = if (state.offline) "Offline · radar niet beschikbaar" else "Radar niet beschikbaar" }
    }
    LaunchedEffect(playing, frames) {
        while (playing && frames.isNotEmpty()) {
            delay(if (frame == frames.lastIndex) 1400 else 650)
            frame = (frame + 1) % frames.size
        }
    }

    // GPS-positie: alleen op verzoek, alleen terwijl de app open is
    var me by remember { mutableStateOf<Location?>(null) }
    var locMsg by remember { mutableStateOf<String?>(null) }
    fun centerOnMe(l: Location) {
        me = l; cx = lonToX(l.longitude); cy = latToY(l.latitude); zoom = 9f; locMsg = null
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) {
            locMsg = "Locatie zoeken…"
            Locate.current(ctx) { l -> if (l != null) centerOnMe(l) else locMsg = "Geen locatie gevonden. Staat locatie aan?" }
        } else locMsg = "Geen toestemming voor locatie"
    }
    fun locate() {
        val has = listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
            .any { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED }
        if (has) {
            locMsg = "Locatie zoeken…"
            Locate.current(ctx) { l -> if (l != null) centerOnMe(l) else locMsg = "Geen locatie gevonden. Staat locatie aan?" }
        } else perm.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    remember { Tiles.purgeOnce(ctx) }
    val images = remember { mutableStateMapOf<String, ImageBitmap>() }
    val requested = remember { HashSet<String>() }
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontFamily = Type.body(c), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c.text)
    val pulse = if (reduce) 0.5f else rememberInfiniteTransition(label = "me").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "pulse",
    ).value
    val tint = remember(c.id) { mapFilter(c) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) {
            ScreenTitle("Kaart", kicker = "Radar · afgelopen 2 uur")
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(0.dp))) {
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            // OSM-tegels zijn 256 px; een niveau hoger kiezen houdt ze scherp op schermen met veel pixels
            val bz = floor(zoom + 0.6f).toInt().coerceIn(0, 18)
            val rz = minOf(bz, RADAR_MAX_Z)
            val baseTiles = visibleTiles(bz, zoom, cx, cy, w, h, basePx)
            val radarTiles = visibleTiles(rz, zoom, cx, cy, w, h, basePx)
            val path = frames.getOrNull(frame)?.second

            // welke tegels nodig zijn; laden gebeurt in een effect, niet tijdens het tekenen
            val baseUrls = baseTiles.map { baseUrl(it) }
            val radarUrls = buildList {
                if (path != null) radarTiles.forEach { add("$host$path/256/${it.z}/${it.x}/${it.y}/2/1_1.png") }
                // tijdens afspelen de andere beelden vooraf laden (RainViewer: max. 100 verzoeken/min)
                if (playing) frames.forEach { (_, p) -> radarTiles.forEach { add("$host$p/256/${it.z}/${it.x}/${it.y}/2/1_1.png") } }
            }
            LaunchedEffect(baseUrls, radarUrls) {
                fun want(url: String, ttl: Long, purpose: String) {
                    if (images.containsKey(url) || !requested.add(url)) return
                    Tiles.cached(url)?.let { images[url] = it; return }
                    scope.launch { Tiles.load(ctx, url, ttl, purpose)?.let { images[url] = it } ?: requested.remove(url) }
                }
                baseUrls.forEach { want(it, 14L * 24 * 3600 * 1000, "kaarttegel (OpenStreetMap)") }
                radarUrls.forEach { want(it, 3L * 3600 * 1000, "radartegel (RainViewer)") }
            }

            val places = state.slotPlaces
            val desc = "Radarkaart" + (frames.getOrNull(frame)?.let { ", beeld van " + SimpleDateFormat("HH:mm", Units.NL).format(Date(it.first * 1000)) } ?: "") +
                ". Plekken op de kaart: " + places.joinToString { it.name } + ". Knijp om te zoomen, sleep om te verschuiven."

            Canvas(
                Modifier.fillMaxSize()
                    .background(c.bg)
                    .semantics { contentDescription = desc }
                    .pointerInput(w, h) {
                        detectTransformGestures { centroid, pan, gz, _ ->
                            val wOld = basePx * 2f.pow(zoom)
                            val px = cx + (centroid.x - w / 2) / wOld
                            val py = cy + (centroid.y - h / 2) / wOld
                            val nz = (zoom + log2(gz)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                            val wNew = basePx * 2f.pow(nz)
                            cx = px - (centroid.x - w / 2) / wNew - pan.x / wNew
                            cy = (py - (centroid.y - h / 2) / wNew - pan.y / wNew).coerceIn(0.0, 1.0)
                            cx = ((cx % 1.0) + 1.0) % 1.0
                            zoom = nz
                        }
                    }
                    .pointerInput(w, h) {
                        detectTapGestures(onTap = { o ->
                            val wPx = basePx * 2f.pow(zoom)
                            val x = cx + (o.x - w / 2) / wPx
                            val y = cy + (o.y - h / 2) / wPx
                            vm.probe(yToLat(y), xToLon(((x % 1.0) + 1.0) % 1.0))
                        }, onDoubleTap = { o ->
                            val wOld = basePx * 2f.pow(zoom)
                            val nz = (zoom + 1f).coerceAtMost(MAX_ZOOM)
                            val wNew = basePx * 2f.pow(nz)
                            val px = cx + (o.x - w / 2) / wOld
                            val py = cy + (o.y - h / 2) / wOld
                            cx = px - (o.x - w / 2) / wNew; cy = py - (o.y - h / 2) / wNew; zoom = nz
                        })
                    },
            ) {
                fun draw(t: TileRef, url: String, alpha: Float, filter: ColorFilter?) {
                    val img = images[url] ?: return
                    drawImage(
                        img, IntOffset.Zero, IntSize(img.width, img.height),
                        IntOffset(t.left.roundToInt(), t.top.roundToInt()),
                        IntSize((t.size + 1).roundToInt(), (t.size + 1).roundToInt()),
                        alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.Medium,
                    )
                }
                baseTiles.forEach { draw(it, baseUrl(it), 1f, tint) }
                if (path != null) radarTiles.forEach { draw(it, "$host$path/256/${it.z}/${it.x}/${it.y}/2/1_1.png", 0.82f, null) }

                val worldPx = basePx * 2f.pow(zoom)
                fun screen(lat: Double, lon: Double): Offset {
                    var dx = lonToX(lon) - cx
                    if (dx > 0.5) dx -= 1.0; if (dx < -0.5) dx += 1.0
                    return Offset((w / 2 + dx * worldPx).toFloat(), (h / 2 + (latToY(lat) - cy) * worldPx).toFloat())
                }
                places.forEach { p ->
                    val o = screen(p.lat, p.lon)
                    drawCircle(c.bg, 8.dp.toPx(), o)
                    drawCircle(c.text, 5.dp.toPx(), o)
                    val l = measurer.measure(p.name, labelStyle)
                    val lo = Offset(o.x + 10.dp.toPx(), o.y - l.size.height / 2f)
                    drawRect(c.bg.copy(alpha = 0.72f), lo - Offset(4.dp.toPx(), 1.dp.toPx()),
                        androidx.compose.ui.geometry.Size(l.size.width + 8.dp.toPx(), l.size.height + 2.dp.toPx()))
                    drawText(l, topLeft = lo)
                }
                state.probe?.let { pr ->
                    val o = screen(pr.lat, pr.lon)
                    drawCircle(c.bg, 9.dp.toPx(), o)
                    drawCircle(c.warm, 7.dp.toPx(), o, style = Stroke(2.5.dp.toPx()))
                }
                me?.let { l ->
                    val o = screen(l.latitude, l.longitude)
                    drawCircle(c.rain.copy(alpha = 0.35f * (1f - pulse)), (8 + 22 * pulse).dp.toPx(), o)
                    drawCircle(c.bg, 8.dp.toPx(), o)
                    drawCircle(c.rain, 6.dp.toPx(), o)
                    if (l.accuracy > 0) {
                        val r = (l.accuracy / 40_075_000.0 * worldPx / kotlin.math.cos(Math.toRadians(l.latitude))).toFloat()
                        if (r > 10.dp.toPx()) drawCircle(c.rain.copy(alpha = 0.5f), r, o, style = Stroke(1.dp.toPx()))
                    }
                }
            }

            // Bediening rechts: zoom en locatie
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MapButton("+", "Inzoomen") { zoom = (zoom + 1).coerceAtMost(MAX_ZOOM) }
                MapButton("−", "Uitzoomen") { zoom = (zoom - 1).coerceAtLeast(MIN_ZOOM) }
                MapButton("◎", "Naar mijn locatie") { locate() }
            }

            // Onderbalk: tijd, afspelen, status
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(c.bg.copy(alpha = 0.82f)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                (locMsg ?: radarError)?.let { Text(it, fontSize = 14.sp, color = c.muted) }
                state.probe?.let { pr -> ProbeCard(pr, state, vm) }
                me?.let { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Je bent hier", fontSize = 14.sp, color = c.text, modifier = Modifier.weight(1f))
                        TextAction("Bewaar als plek") { vm.addHere(l.latitude, l.longitude) }
                    }
                }
                if (frames.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MapButton(if (playing) "❚❚" else "▶", if (playing) "Pauzeren" else "Afspelen") { playing = !playing }
                        Spacer(12)
                        val t = frames[frame].first * 1000
                        val ago = ((System.currentTimeMillis() - t) / 60000).toInt()
                        Column(Modifier.weight(1f)) {
                            Text(SimpleDateFormat("HH:mm", Units.NL).format(Date(t)), fontSize = 20.sp,
                                fontWeight = FontWeight.Bold, color = c.text, style = Tnum)
                            Text(if (frame == frames.lastIndex) "Laatste beeld · $ago min geleden" else "$ago min geleden",
                                fontSize = 13.sp, color = c.muted)
                        }
                        FrameDots(frames.size, frame) { frame = it; playing = false }
                    }
                }
                Text("Kaart © OpenStreetMap-bijdragers · Radar: RainViewer", fontSize = 11.sp, color = c.faint,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
private fun Spacer(w: Int) = androidx.compose.foundation.layout.Spacer(Modifier.size(w.dp))

@Composable
private fun MapButton(label: String, description: String, onClick: () -> Unit) {
    val c = LocalWeer.current
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(c.bg.copy(alpha = 0.88f)).border(1.dp, c.border, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 18.sp, color = c.text, fontWeight = FontWeight.Bold)
    }
}

/** Stippen voor de radarbeelden; tik om naar dat moment te springen. */
@Composable
private fun FrameDots(n: Int, current: Int, onPick: (Int) -> Unit) {
    val c = LocalWeer.current
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in 0 until n) {
            Box(
                Modifier.size(width = 18.dp, height = 32.dp).clickable(role = Role.Button) { onPick(i) }
                    .semantics { contentDescription = "Radarbeeld ${i + 1} van $n" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(if (i == current) 10.dp else 6.dp).clip(CircleShape)
                    .background(if (i == current) c.text else c.faint))
            }
        }
    }
}

/** Eén locatiebepaling via Android zelf (geen Google Play-diensten). Alleen op verzoek. */
object Locate {
    @SuppressLint("MissingPermission")
    fun current(ctx: Context, onResult: (Location?) -> Unit) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) { onResult(null); return }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        var done = false
        fun finish(l: Location?) { if (!done) { done = true; onResult(l ?: last) } }
        // Een recente bekende positie (< 10 min) is goed genoeg en meteen klaar.
        if (last != null && System.currentTimeMillis() - last.time < 10 * 60 * 1000) { finish(last); return }
        val p = providers.first()
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                lm.getCurrentLocation(p, null, ctx.mainExecutor) { finish(it) }
            } else {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(p, object : LocationListener {
                    override fun onLocationChanged(location: Location) = finish(location)
                    @Deprecated("") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }, Looper.getMainLooper())
            }
        } catch (_: Exception) {
            finish(null); return
        }
        // Na 15 s geven we op en nemen we de laatst bekende positie (als die er is).
        android.os.Handler(Looper.getMainLooper()).postDelayed({ finish(null) }, 15_000)
    }
}

/** Kaartje met het weer op het aangetikte punt. */
@Composable
private fun ProbeCard(pr: nl.weerenwind.Probe, state: UiState, vm: AppViewModel) {
    val c = LocalWeer.current
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(pr.name.ifBlank { "%.2f, %.2f".format(java.util.Locale.US, pr.lat, pr.lon) }, fontSize = 15.sp,
                fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.weight(1f), maxLines = 1)
            TextAction("✕") { vm.clearProbe() }
        }
        val f = pr.forecast
        when {
            pr.loading -> Text("Weer ophalen…", fontSize = 14.sp, color = c.muted)
            f == null -> Text(pr.error ?: "Geen verwachting", fontSize = 14.sp, color = c.warn)
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeatherIcon(f.current.code, f.current.isDay, 28.dp)
                    Spacer(8)
                    Text(Units.temp(f.current.temp), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.text)
                    Spacer(12)
                    Text(nl.weerenwind.logic.Logic.summary(f, state.settings), fontSize = 15.sp, color = c.text,
                        modifier = Modifier.weight(1f), maxLines = 2)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Voelt ${Units.temp(f.current.feels)} · ${Units.wind(f.current.wind, state.settings.windUnit)} ${Units.compass(f.current.dir)}",
                        fontSize = 14.sp, color = c.muted, modifier = Modifier.weight(1f))
                    TextAction("Bewaar als plek") { vm.addHere(pr.lat, pr.lon, "Kaart"); vm.clearProbe() }
                }
            }
        }
    }
}
