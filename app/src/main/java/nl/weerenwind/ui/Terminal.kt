package nl.weerenwind.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import nl.weerenwind.UiState

/**
 * CRT-laag over het hele scherm, alleen in het terminalthema:
 *  - scanlines (één getegelde gradient, dus goedkoop om te tekenen),
 *  - een zachte verversingsband die in 8 s van boven naar beneden rolt,
 *  - lichte flikkering en een donkere vignet aan de randen.
 * Met "animaties verwijderen" blijven alleen de statische scanlines en vignet over.
 */
@Composable
fun Modifier.crt(): Modifier {
    val c = LocalWeer.current
    if (!c.terminal) return this
    val reduce = LocalReduceMotion.current
    val t = rememberInfiniteTransition(label = "crt")
    val band = if (reduce) -1f else t.animateFloat(
        -0.2f, 1.2f, infiniteRepeatable(tween(8000, easing = LinearEasing)), label = "band",
    ).value
    val flicker = if (reduce) 0f else t.animateFloat(
        0f, 0f,
        infiniteRepeatable(keyframes {
            durationMillis = 4300
            0f at 0; 0.035f at 1900; 0f at 1960; 0.02f at 3100; 0f at 3140; 0.05f at 4120; 0f at 4180
        }),
        label = "flicker",
    ).value
    val glow = c.text
    return this.drawWithContent {
        drawContent()
        // scanlines: elke 3 dp een donkere lijn van 1 dp
        val step = 3.dp.toPx()
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent, 0.62f to Color.Transparent, 0.66f to Color.Black.copy(alpha = 0.42f), 1f to Color.Black.copy(alpha = 0.42f),
                startY = 0f, endY = step, tileMode = TileMode.Repeated,
            )
        )
        // rollende verversingsband
        if (band > -1f) {
            val h = size.height * 0.18f
            val y = band * size.height - h / 2
            drawRect(
                Brush.verticalGradient(
                    listOf(Color.Transparent, glow.copy(alpha = 0.06f), glow.copy(alpha = 0.10f), Color.Transparent),
                    startY = y, endY = y + h,
                ),
                Offset(0f, y), Size(size.width, h),
            )
        }
        // vignet: de randen van een bolle beeldbuis
        drawRect(
            Brush.radialGradient(
                0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f),
                center = center, radius = size.maxDimension * 0.75f,
            )
        )
        if (flicker > 0f) drawRect(Color.Black.copy(alpha = flicker))
    }
}

/** Achtergrond van het terminalthema: zwart met een zwakke groene gloed in het midden (fosfor-bloom). */
@Composable
fun TerminalBackground() {
    val c = LocalWeer.current
    Box(
        Modifier.fillMaxSize().background(c.bg).background(
            Brush.radialGradient(listOf(c.text.copy(alpha = 0.07f), Color.Transparent), radius = 1400f)
        )
    )
}

/**
 * Korte opstartreeks bij het openen (≈1,6 s), regel voor regel getypt. Tik om over te slaan.
 * Eén keer per keer dat de app start; niet bij "animaties verwijderen"; onzichtbaar voor schermlezers.
 */
@Composable
fun BootSequence(state: UiState) {
    val c = LocalWeer.current
    if (!c.terminal || LocalReduceMotion.current) return
    var done by rememberSaveable { mutableStateOf(false) }
    if (done) return
    val b = state.bundle
    val lines = remember {
        listOf(
            "ARTYWEATHER · ATMOSFEERMONITOR",
            "> GEHEUGEN ............ OK",
            "> WEERMODEL ........... " + if (b != null) "OK" else "LEEG",
            "> RADARBAND ........... " + if (b?.radarAt?.let { it > 0 } == true) "OK" else "STAND-BY",
            "> PLEKKEN GELADEN ..... " + state.places.size,
            "> GEREED.",
        )
    }
    var shown by remember { mutableIntStateOf(0) }
    var chars by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        for (i in lines.indices) {
            shown = i
            for (k in 0..lines[i].length step 3) { chars = k; delay(9) }
            chars = lines[i].length
            delay(if (i == 0) 180 else 90)
        }
        delay(260)
        visible = false
        delay(400)
        done = true
    }
    AnimatedVisibility(visible, exit = fadeOut(tween(380))) {
        Box(
            Modifier.fillMaxSize().background(c.bg)
                .clickable(remember { MutableInteractionSource() }, indication = null) { visible = false; done = true }
                .clearAndSetSemantics {},
        ) {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 72.dp)) {
                lines.take(shown + 1).forEachIndexed { i, l ->
                    val text = if (i < shown) l else l.take(chars)
                    Text(text + if (i == shown) "█" else "", fontFamily = Type.mono,
                        fontSize = if (i == 0) 15.sp else 13.sp, lineHeight = 22.sp,
                        color = if (i == 0) c.text else c.muted)
                }
            }
        }
    }
}
