package nl.weerenwind.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import nl.weerenwind.logic.Codes
import nl.weerenwind.logic.Units
import kotlin.math.cos
import kotlin.math.sin

/**
 * Eigen weericonen, "duotoon": een lijn in de vormkleur met een zachte vulling, zodat de vorm
 * ook klein en vanuit een ooghoek herkenbaar is. Kleur alleen waar het iets betekent:
 * zon geel, regen blauw, sneeuw ijsblauw, bliksem oranje.
 */
enum class Sky {
    CLEAR, MOSTLY_CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, LIGHT_RAIN, RAIN, HEAVY_RAIN, SHOWERS, FREEZING, SNOW, THUNDER;

    companion object {
        fun of(code: Int): Sky = when (code) {
            0 -> CLEAR
            1 -> MOSTLY_CLEAR
            2 -> PARTLY
            3 -> CLOUDY
            45, 48 -> FOG
            51, 53, 55 -> DRIZZLE
            56, 57, 66, 67 -> FREEZING
            61 -> LIGHT_RAIN
            63 -> RAIN
            65, 82 -> HEAVY_RAIN
            80, 81 -> SHOWERS
            71, 73, 75, 77, 85, 86 -> SNOW
            95, 96, 99 -> THUNDER
            else -> CLOUDY
        }
    }
}

@Composable
fun WeatherIcon(code: Int, isDay: Boolean, size: Dp = 28.dp, modifier: Modifier = Modifier) {
    val c = LocalWeer.current
    val sky = Sky.of(code)
    Canvas(modifier.size(size).semantics { contentDescription = Codes.text(code) }) {
        val sw = m * (if (m < 30.dp.toPx()) 0.075f else 0.055f)
        val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cloudFill = c.text.copy(alpha = 0.10f)
        when (sky) {
            Sky.CLEAR -> if (isDay) sun(0.5f, 0.5f, 1f, c.sun, st) else { moon(0.48f, 0.52f, 1f, c.text, st); stars(c.text, sw) }
            Sky.MOSTLY_CLEAR -> {
                if (isDay) sun(0.44f, 0.42f, 0.9f, c.sun, st) else moon(0.44f, 0.44f, 0.9f, c.text, st)
                wisp(0.62f, 0.8f, c.muted, st)
            }
            Sky.PARTLY -> {
                if (isDay) sun(0.36f, 0.34f, 0.72f, c.sun, st) else moon(0.36f, 0.34f, 0.7f, c.muted, st)
                cloud(0.58f, 0.62f, 0.82f, c.text, cloudFill, c.bg, st)
            }
            Sky.CLOUDY -> {
                cloud(0.64f, 0.36f, 0.6f, c.muted, Color.Transparent, c.bg, st)
                cloud(0.46f, 0.6f, 0.92f, c.text, cloudFill, c.bg, st)
            }
            Sky.FOG -> {
                cloud(0.5f, 0.34f, 0.8f, c.muted, Color.Transparent, c.bg, st)
                listOf(Triple(0.16f, 0.84f, 0.68f), Triple(0.26f, 0.76f, 0.8f), Triple(0.16f, 0.7f, 0.92f)).forEach { (a, b, y) ->
                    drawLine(c.text, p(a, y), p(b, y), sw, StrokeCap.Round)
                }
            }
            Sky.DRIZZLE -> { cloud(0.5f, 0.38f, 0.9f, c.text, cloudFill, c.bg, st); dots(c.rain, sw) }
            Sky.LIGHT_RAIN -> { cloud(0.5f, 0.38f, 0.9f, c.text, cloudFill, c.bg, st); drops(c.rain, listOf(0.38f, 0.62f)) }
            Sky.RAIN -> { cloud(0.5f, 0.38f, 0.9f, c.text, cloudFill, c.bg, st); drops(c.rain, listOf(0.3f, 0.5f, 0.7f)) }
            Sky.HEAVY_RAIN -> {
                cloud(0.5f, 0.36f, 0.9f, c.text, c.rain.copy(alpha = 0.22f), c.bg, st)
                streaks(c.rain, sw * 1.1f, listOf(0.26f, 0.42f, 0.58f, 0.74f))
            }
            Sky.SHOWERS -> {
                if (isDay) sun(0.7f, 0.26f, 0.55f, c.sun, st) else moon(0.7f, 0.26f, 0.55f, c.muted, st)
                cloud(0.44f, 0.44f, 0.84f, c.text, cloudFill, c.bg, st)
                drops(c.rain, listOf(0.34f, 0.56f), top = 0.72f)
            }
            Sky.FREEZING -> {
                cloud(0.5f, 0.38f, 0.9f, c.text, cloudFill, c.bg, st)
                drops(c.rain, listOf(0.34f))
                flake(0.66f, 0.82f, 0.075f, c.cold, sw)
            }
            Sky.SNOW -> {
                cloud(0.5f, 0.38f, 0.9f, c.text, c.cold.copy(alpha = 0.14f), c.bg, st)
                flake(0.3f, 0.8f, 0.07f, c.cold, sw); flake(0.5f, 0.9f, 0.07f, c.cold, sw); flake(0.7f, 0.8f, 0.07f, c.cold, sw)
            }
            Sky.THUNDER -> {
                cloud(0.5f, 0.36f, 0.9f, c.text, c.text.copy(alpha = 0.16f), c.bg, st)
                bolt(c.warm)
                drops(c.rain, listOf(0.28f), top = 0.72f)
            }
        }
    }
}

private fun DrawScope.p(x: Float, y: Float) = Offset(x * size.width, y * size.height)
private val DrawScope.m: Float get() = size.minDimension

private fun DrawScope.sun(x: Float, y: Float, scale: Float, color: Color, st: Stroke) {
    val ctr = p(x, y)
    val r = m * 0.16f * scale
    drawCircle(color.copy(alpha = 0.28f), r, ctr)
    drawCircle(color, r, ctr, style = st)
    for (i in 0 until 8) {
        val a = Math.toRadians(i * 45.0 + 22.5)
        val d = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(color, ctr + d * (r * 1.5f), ctr + d * (r * 2.05f), st.width, StrokeCap.Round)
    }
}

private fun DrawScope.moon(x: Float, y: Float, scale: Float, color: Color, st: Stroke) {
    val ctr = p(x, y)
    val r = m * 0.25f * scale
    val a = Path().apply { addOval(Rect(ctr, r)) }
    val b = Path().apply { addOval(Rect(ctr + Offset(r * 0.6f, -r * 0.42f), r * 0.86f)) }
    val crescent = Path.combine(PathOperation.Difference, a, b)
    drawPath(crescent, color.copy(alpha = 0.18f), style = Fill)
    drawPath(crescent, color, style = st)
}

private fun DrawScope.stars(color: Color, sw: Float) {
    listOf(Triple(0.8f, 0.24f, 0.05f), Triple(0.86f, 0.5f, 0.035f)).forEach { (x, y, r) ->
        val c = p(x, y); val l = m * r
        drawLine(color, c - Offset(l, 0f), c + Offset(l, 0f), sw * 0.8f, StrokeCap.Round)
        drawLine(color, c - Offset(0f, l), c + Offset(0f, l), sw * 0.8f, StrokeCap.Round)
    }
}

private fun cloudPath(ctr: Offset, u: Float): Path = listOf(
    Path().apply { addOval(Rect(ctr + Offset(-1.6f * u, 0.4f * u), 1.25f * u)) },
    Path().apply { addOval(Rect(ctr + Offset(0f, -0.45f * u), 1.85f * u)) },
    Path().apply { addOval(Rect(ctr + Offset(1.75f * u, 0.5f * u), 1.15f * u)) },
    Path().apply { addRect(Rect(ctr.x - 1.6f * u, ctr.y + 0.4f * u, ctr.x + 1.75f * u, ctr.y + 1.65f * u)) },
).reduce { acc, next -> Path.combine(PathOperation.Union, acc, next) }

/** Wolk: eerst achtergrond (dekt af wat erachter zit), dan zachte vulling en lijn. */
private fun DrawScope.cloud(x: Float, y: Float, scale: Float, line: Color, fill: Color, bg: Color, st: Stroke) {
    val path = cloudPath(p(x, y), m * 0.1f * scale)
    drawPath(path, bg, style = Fill)
    drawPath(path, fill, style = Fill)
    drawPath(path, line, style = st)
}

private fun DrawScope.wisp(x: Float, y: Float, color: Color, st: Stroke) {
    drawLine(color, p(x - 0.2f, y), p(x + 0.2f, y), st.width, StrokeCap.Round)
    drawLine(color, p(x - 0.08f, y + 0.09f), p(x + 0.26f, y + 0.09f), st.width, StrokeCap.Round)
}

/** Echte druppelvormen, gevuld: leest sneller dan streepjes. */
private fun DrawScope.drops(color: Color, xs: List<Float>, top: Float = 0.7f) {
    val h = m * 0.17f; val w = m * 0.07f
    xs.forEachIndexed { i, x ->
        val t = p(x, top + if (i % 2 == 1) 0.06f else 0f)
        val path = Path().apply {
            moveTo(t.x, t.y)
            cubicTo(t.x + w * 0.2f, t.y + h * 0.35f, t.x + w, t.y + h * 0.5f, t.x + w, t.y + h * 0.72f)
            cubicTo(t.x + w, t.y + h * 1.05f, t.x - w, t.y + h * 1.05f, t.x - w, t.y + h * 0.72f)
            cubicTo(t.x - w, t.y + h * 0.5f, t.x - w * 0.2f, t.y + h * 0.35f, t.x, t.y)
            close()
        }
        drawPath(path, color, style = Fill)
    }
}

private fun DrawScope.dots(color: Color, sw: Float) {
    listOf(0.32f to 0.78f, 0.5f to 0.86f, 0.68f to 0.78f, 0.41f to 0.94f, 0.59f to 0.94f).forEach { (x, y) ->
        drawCircle(color, sw * 0.85f, p(x, y))
    }
}

private fun DrawScope.streaks(color: Color, sw: Float, xs: List<Float>) {
    xs.forEachIndexed { i, x ->
        val y = 0.7f + if (i % 2 == 1) 0.05f else 0f
        drawLine(color, p(x + 0.05f, y), p(x - 0.04f, y + 0.22f), sw, StrokeCap.Round)
    }
}

private fun DrawScope.flake(x: Float, y: Float, r: Float, color: Color, sw: Float) {
    val ctr = p(x, y); val l = m * r
    for (i in 0 until 3) {
        val a = Math.toRadians(i * 60.0 + 90)
        val d = Offset(cos(a).toFloat(), sin(a).toFloat()) * l
        drawLine(color, ctr - d, ctr + d, sw * 0.85f, StrokeCap.Round)
    }
}

private fun DrawScope.bolt(color: Color) {
    val pts = listOf(0.56f to 0.56f, 0.4f to 0.78f, 0.51f to 0.78f, 0.44f to 0.98f, 0.66f to 0.72f, 0.54f to 0.72f, 0.62f to 0.56f)
    val path = Path().apply {
        pts.forEachIndexed { i, (x, y) -> val o = p(x, y); if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
        close()
    }
    drawPath(path, color, style = Fill)
}

/** Windpijl: wijst waar de wind naartoe waait (wind uit het noorden → pijl naar beneden). */
@Composable
fun WindArrow(dir: Int, color: Color = LocalWeer.current.wind, size: Dp = 12.dp) {
    Canvas(Modifier.size(size).semantics { contentDescription = "wind uit " + Units.compassLong(dir) }) {
        rotate(dir.toFloat()) {
            val sw = m * 0.12f
            val top = Offset(center.x, this.size.height * 0.1f)
            val bottom = Offset(center.x, this.size.height * 0.9f)
            drawLine(color, top, bottom, sw, StrokeCap.Round)
            drawLine(color, bottom, Offset(center.x - this.size.width * 0.28f, this.size.height * 0.62f), sw, StrokeCap.Round)
            drawLine(color, bottom, Offset(center.x + this.size.width * 0.28f, this.size.height * 0.62f), sw, StrokeCap.Round)
        }
    }
}

/** Eenvoudige interface-iconen, zelf getekend (geen emoji of tekens uit een lettertype). */
enum class Ui { REFRESH, PIN, ARROW, CLOSE, PLAY, PAUSE, LOCATE, PLUS, MINUS }

@Composable
fun UiIcon(kind: Ui, size: Dp = 18.dp, color: Color = LocalWeer.current.text, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clearAndSetSemantics {}) {
        val sw = m * 0.11f
        val st = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (kind) {
            Ui.REFRESH -> {
                drawArc(color, -50f, 290f, false, topLeft = p(0.18f, 0.18f), size = this.size * 0.64f, style = st)
                val tip = p(0.8f, 0.2f)
                drawLine(color, tip, tip + Offset(0f, m * 0.24f), sw, StrokeCap.Round)
                drawLine(color, tip, tip - Offset(m * 0.24f, 0f), sw, StrokeCap.Round)
            }
            Ui.PIN -> {
                val r = m * 0.24f
                val ctr = p(0.5f, 0.38f)
                drawCircle(color, r, ctr, style = st)
                drawLine(color, ctr + Offset(-r * 0.78f, r * 0.62f), p(0.5f, 0.92f), sw, StrokeCap.Round)
                drawLine(color, ctr + Offset(r * 0.78f, r * 0.62f), p(0.5f, 0.92f), sw, StrokeCap.Round)
                drawCircle(color, m * 0.08f, ctr)
            }
            Ui.ARROW -> {
                drawLine(color, p(0.15f, 0.5f), p(0.85f, 0.5f), sw, StrokeCap.Round)
                drawLine(color, p(0.85f, 0.5f), p(0.6f, 0.25f), sw, StrokeCap.Round)
                drawLine(color, p(0.85f, 0.5f), p(0.6f, 0.75f), sw, StrokeCap.Round)
            }
            Ui.CLOSE -> {
                drawLine(color, p(0.22f, 0.22f), p(0.78f, 0.78f), sw, StrokeCap.Round)
                drawLine(color, p(0.78f, 0.22f), p(0.22f, 0.78f), sw, StrokeCap.Round)
            }
            Ui.PLAY -> drawPath(Path().apply {
                p(0.3f, 0.18f).let { moveTo(it.x, it.y) }; p(0.84f, 0.5f).let { lineTo(it.x, it.y) }
                p(0.3f, 0.82f).let { lineTo(it.x, it.y) }; close()
            }, color, style = Fill)
            Ui.PAUSE -> {
                drawLine(color, p(0.34f, 0.2f), p(0.34f, 0.8f), sw * 1.6f, StrokeCap.Round)
                drawLine(color, p(0.66f, 0.2f), p(0.66f, 0.8f), sw * 1.6f, StrokeCap.Round)
            }
            Ui.LOCATE -> {
                drawCircle(color, m * 0.28f, center, style = st)
                drawCircle(color, m * 0.1f, center)
                listOf(Offset(0f, -1f), Offset(0f, 1f), Offset(-1f, 0f), Offset(1f, 0f)).forEach { d ->
                    drawLine(color, center + d * (m * 0.3f), center + d * (m * 0.46f), sw, StrokeCap.Round)
                }
            }
            Ui.PLUS -> {
                drawLine(color, p(0.2f, 0.5f), p(0.8f, 0.5f), sw, StrokeCap.Round)
                drawLine(color, p(0.5f, 0.2f), p(0.5f, 0.8f), sw, StrokeCap.Round)
            }
            Ui.MINUS -> drawLine(color, p(0.2f, 0.5f), p(0.8f, 0.5f), sw, StrokeCap.Round)
        }
    }
}

/** Ronde knop met een getekend icoon; minstens 44 dp groot. */
@Composable
fun IconButton(kind: Ui, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalWeer.current
    androidx.compose.foundation.layout.Box(
        Modifier.size(44.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        UiIcon(kind, 20.dp, if (enabled) c.text else c.faint)
    }
}

/** Testblad met alle weericonen (alleen bereikbaar in debug-builds, voor schermafbeeldingen). */
@Composable
fun IconSheet() {
    val c = LocalWeer.current
    val codes = listOf(0, 1, 2, 3, 45, 51, 61, 63, 65, 80, 66, 71, 95)
    androidx.compose.foundation.lazy.LazyColumn(androidx.compose.ui.Modifier.padding(20.dp)) {
        items(codes.size) { i ->
            val code = codes[i]
            androidx.compose.foundation.layout.Row(
                androidx.compose.ui.Modifier.padding(vertical = 6.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                WeatherIcon(code, true, 64.dp)
                androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                WeatherIcon(code, false, 64.dp)
                androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                WeatherIcon(code, true, 28.dp)
                androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
                androidx.compose.material3.Text("$code · ${Codes.text(code)}", color = c.text)
            }
        }
    }
}
