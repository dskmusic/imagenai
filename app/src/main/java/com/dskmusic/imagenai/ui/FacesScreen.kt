package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.ai.FaceFiles
import com.dskmusic.imagenai.ai.FaceSwap
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.editor.ImageIO
import com.dskmusic.imagenai.models.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class FaceTest(val faces: Int, val detMs: Long, val idMs: Long, val ramMb: Long, val detail: String)

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

/**
 * Cambiar caras. HITO 1 (prueba): elige una foto, detecta las caras (caja verde y 5 puntos rojos) y calcula la identidad,
 * mostrando tiempos y RAM. Textos fijos a propósito: en el hito 4 se sustituye por la pantalla definitiva con recursos es/en.
 */
@Composable
fun FacesScreen(nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    val def = mm.def("faceswap")
    val st = def?.let { mm.state(it.id) }
    val download = rememberDownloader()
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<String?>(null) }       // null = libre; si no, lo que está haciendo
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var result by remember { mutableStateOf<FaceTest?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = st?.status == Status.READY
    val cs = MaterialTheme.colorScheme

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val files = FaceFiles.of(mm)
        if (uri == null || files == null) return@rememberLauncherForActivityResult
        phase = "Cargando foto…"; result = null; error = null
        scope.launch {
            withContext(Dispatchers.Default) {
                Ort.pin()
                try {
                    val bmp = ImageIO.decode(ctx, uri)
                    phase = "Buscando caras…"
                    val t0 = System.nanoTime()
                    val faces = FaceSwap.detect(bmp, files)
                    val tDet = (System.nanoTime() - t0) / 1_000_000
                    // Vista previa reducida a 1080 px (pintar 4096 px en cada fotograma bloquea la interfaz).
                    val k = minOf(1f, 1080f / maxOf(bmp.width, bmp.height))
                    val shown = Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
                        .let { if (it.isMutable) it else it.copy(Bitmap.Config.ARGB_8888, true) }
                    val c = Canvas(shown)
                    val stroke = maxOf(shown.width, shown.height) / 250f
                    val line = Paint().apply { color = Color.GREEN; style = Paint.Style.STROKE; strokeWidth = stroke }
                    val dot = Paint().apply { color = Color.RED }
                    faces.forEach { f ->
                        c.drawRect(f.box[0] * k, f.box[1] * k, f.box[2] * k, f.box[3] * k, line)
                        for (i in 0 until 5) c.drawCircle(f.kps[2 * i] * k, f.kps[2 * i + 1] * k, stroke * 1.5f, dot)
                    }
                    preview = shown.asImageBitmap()
                    var tId = 0L; var e0 = ""
                    if (faces.isNotEmpty()) {
                        val t1 = System.nanoTime()
                        val e = FaceSwap.identities(bmp, files) { phase = "Calculando identidad ($it/4)…" }
                        tId = (System.nanoTime() - t1) / 1_000_000
                        e0 = "e[0..2] = %.4f, %.4f, %.4f".format(e[0], e[1], e[2])
                    }
                    val detail = buildString {
                        append("Imagen ${bmp.width}×${bmp.height}")
                        faces.forEachIndexed { i, f -> append("\nCara ${i + 1}: puntuación %.2f · %d×%d px".format(f.score, (f.box[2] - f.box[0]).toInt(), (f.box[3] - f.box[1]).toInt())) }
                        if (e0.isNotEmpty()) append("\n$e0")
                    }
                    val rt = Runtime.getRuntime()
                    result = FaceTest(faces.size, tDet, tId, (android.os.Debug.getNativeHeapAllocatedSize() + rt.totalMemory() - rt.freeMemory()) shr 20, detail)
                } catch (e: Throwable) {
                    android.util.Log.e("ImagenAI", "faces test", e)
                    error = "${e.javaClass.simpleName}: ${e.message}"
                } finally { Ort.unpin(); FaceSwap.release(); phase = null }
            }
        }
    }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    Scaffold(topBar = { TopAppBar(title = { AppTitle(26.sp, showBy = false) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(
            Modifier.padding(pad).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),   // sin scroll: la zona de foto se estira (weight) y todo cabe en pantalla
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Cabecera
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer))).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(56.dp).clip(CircleShape).background(cs.surface.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Face, null, Modifier.size(34.dp), tint = cs.onPrimaryContainer)
                    }
                    Column {
                        Text("Cambiar caras", style = MaterialTheme.typography.headlineSmall, color = cs.onPrimaryContainer)
                        Text("Prueba · detección e identidad", style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
            }

            if (def == null || st == null) { Text("Falta el paquete de modelos en el catálogo.", color = cs.error); return@Column }

            // Estado de los modelos
            when (st.status) {
                Status.READY -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp), tint = cs.primary)
                    Text("Modelos de caras listos", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                }
                Status.DOWNLOADING -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Descargando modelos", style = MaterialTheme.typography.titleSmall)
                        LinearProgressIndicator({ st.progress }, Modifier.fillMaxWidth())
                        Text("${(st.progress * 100).toInt()} %  ·  ${(st.progress * def.totalSize / 1_048_576).toInt()} / ${def.totalSize / 1_048_576} MB" + if (st.speed > 0) "  ·  %.1f MB/s".format(st.speed / 1_048_576f) else "", style = MaterialTheme.typography.labelMedium)
                    }
                }
                else -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hacen falta los modelos de caras", style = MaterialTheme.typography.titleSmall)
                        Text("Se descargan una sola vez (${sizeText(def.totalSize)}). Mejor con Wi-Fi.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Button({ download(def.id) }) { Text("Descargar") }
                    }
                }
            }

            // Zona de foto: toca para elegir; con foto muestra las caras detectadas
            val img = preview
            val dash = cs.outline
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(24.dp))
                    .background(cs.surfaceVariant.copy(alpha = 0.5f))
                    .then(if (img == null) Modifier.drawBehind {
                        drawRoundRect(dash, cornerRadius = CornerRadius(24.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 16f))))
                    } else Modifier)
                    .clickable(enabled = ready && phase == null) { pick() },
                contentAlignment = Alignment.Center,
            ) {
                if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(56.dp), tint = if (ready) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.5f))
                    Text(if (ready) "Toca para elegir una foto" else "Descarga primero los modelos", style = MaterialTheme.typography.titleSmall, color = cs.onSurfaceVariant)
                    if (ready) Text("Se buscarán las caras y se calculará su identidad", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                phase?.let {
                    Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = androidx.compose.ui.graphics.Color.White)
                            Text(it, color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            if (img != null && ready) Button({ pick() }, enabled = phase == null, modifier = Modifier.fillMaxWidth()) { Text("Elegir otra foto") }

            // Resultados
            result?.let { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile(r.faces.toString(), if (r.faces == 1) "cara" else "caras", Modifier.weight(1f))
                    StatTile("${r.detMs} ms", "detección", Modifier.weight(1f))
                    StatTile(if (r.idMs > 0) "${r.idMs} ms" else "–", "identidad ×4", Modifier.weight(1f))
                    StatTile("${r.ramMb} MB", "RAM", Modifier.weight(1f))
                }
                Text(r.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 3)
                if (r.faces == 0) Text("No se ve ninguna cara en esta foto.", color = cs.error, style = MaterialTheme.typography.bodyMedium)
            }
            error?.let { Text("Error: $it", color = cs.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
