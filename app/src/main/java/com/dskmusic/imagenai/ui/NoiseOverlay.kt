package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Ruido gaussiano de [side]×[side] píxeles en gris con un poco del color [tint]. */
private fun noise(side: Int, tint: Color): ImageBitmap {
    val rnd = java.util.Random()
    val tr = tint.red * 255f; val tg = tint.green * 255f; val tb = tint.blue * 255f
    val px = IntArray(side * side) {
        val v = (128f + 55f * rnd.nextGaussian().toFloat()).coerceIn(0f, 255f)
        Color((v * 0.85f + tr * 0.15f) / 255f, (v * 0.85f + tg * 0.15f) / 255f, (v * 0.85f + tb * 0.15f) / 255f).toArgb()
    }
    return Bitmap.createBitmap(px, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Fondo genérico en bucle: ruido gaussiano animado (grano de TV) con una línea de barrido tenue. No depende del progreso. */
@Composable
private fun NoiseLoop(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(90); frame++ } }
    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "y")
    val img = remember(frame) { noise(64, accent) }
    Canvas(modifier) {
        drawImage(img, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None, alpha = 0.55f)
        val y = sweep * size.height; val h = 14.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.55f), Color.Transparent), y - h, y + h), Offset(0f, y - h), Size(size.width, 2 * h))
    }
}

/**
 * Zona del resultado mientras se genera ([waiting]): recuadro 1:1 con el ruido en bucle y el porcentaje. Cuando llega la imagen el recuadro
 * se "apaga" como una tele antigua (se aplasta en una línea que se encoge y desaparece) y entonces se muestra [content].
 */
@Composable
fun GenStage(waiting: Boolean, progress: Float, content: @Composable () -> Unit) {
    val off = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(waiting) }
    LaunchedEffect(waiting) {
        if (waiting) { off.snapTo(0f); shown = true }
        else if (shown) { off.animateTo(1f, tween(650, easing = LinearEasing)); shown = false }
    }
    if (!shown) { content(); return }
    val t = off.value
    val squash = (t / 0.6f).coerceIn(0f, 1f)            // fase 1: se aplasta en una línea
    val fade = ((t - 0.6f) / 0.4f).coerceIn(0f, 1f)     // fase 2: la línea se encoge y se apaga
    Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxSize().graphicsLayer { scaleY = 1f - 0.99f * squash; scaleX = 1f - fade; alpha = 1f - 0.5f * fade }
                .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            NoiseLoop(Modifier.fillMaxSize())
            if (t == 0f) {
                var secs by remember { mutableIntStateOf(0) }
                LaunchedEffect(Unit) { val t0 = System.nanoTime(); while (true) { secs = ((System.nanoTime() - t0) / 1_000_000_000L).toInt(); delay(250) } }
                val chip = Modifier.background(Color(0x99000000), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp)
                Text("${(progress.coerceIn(0f, 1f) * 100).toInt()} %", Modifier.align(Alignment.BottomStart).padding(10.dp).then(chip), color = Color.White, style = MaterialTheme.typography.labelMedium)
                Text("$secs s", Modifier.align(Alignment.BottomEnd).padding(10.dp).then(chip), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.7f * squash)))   // la imagen se "enciende" al apagarse
        }
    }
}
