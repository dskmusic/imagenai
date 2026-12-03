package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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

/** Foto reducida a [side] px de lado largo para mostrarla (pintar 4096 px en cada fotograma bloquea la interfaz). */
private fun shrink(b: Bitmap, side: Int): ImageBitmap {
    val k = minOf(1f, side.toFloat() / maxOf(b.width, b.height))
    val s = Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    return (if (s === b) b.copy(Bitmap.Config.ARGB_8888, false) else s).asImageBitmap()   // si no cambia de tamaño devuelve el mismo bitmap, que luego se recicla
}

@Composable
private fun PhotoSlot(title: String, thumb: ImageBitmap?, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dash = cs.outline
    Box(
        modifier.height(120.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.5f))
            .then(if (thumb == null) Modifier.drawBehind {
                drawRoundRect(dash, cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 16f))))
            } else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(34.dp), tint = if (enabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.5f))
            Text(title, style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        }
        if (thumb != null) Text(
            title, Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = Color.White,
        )
    }
}

/**
 * Cambiar caras. HITO 2 (prueba): foto 1 = la cara a usar (se calcula su identidad), foto 2 = destino; "Cambiar cara" pone la
 * identidad en el destino (sin restaurar todavía). Tocar el resultado alterna con el original. Textos fijos: se sustituyen en el hito 4.
 */
@Composable
fun FacesScreen(nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    val def = mm.def("faceswap")
    val st = def?.let { mm.state(it.id) }
    val download = rememberDownloader()
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<String?>(null) }
    var ident by remember { mutableStateOf<FloatArray?>(null) }
    var srcThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var dst by remember { mutableStateOf<Bitmap?>(null) }
    var dstThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var dstBig by remember { mutableStateOf<ImageBitmap?>(null) }      // el destino a 1080 px, para alternar con el resultado
    var resultImg by remember { mutableStateOf<ImageBitmap?>(null) }
    var showOriginal by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(1f) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val ready = st?.status == Status.READY
    val cs = MaterialTheme.colorScheme

    /** Ejecuta [block] en segundo plano con los modelos fijados y los libera al acabar. */
    fun work(first: String, block: (FaceFiles) -> Unit) {
        val files = FaceFiles.of(mm) ?: return
        phase = first; error = null
        scope.launch {
            withContext(Dispatchers.Default) {
                Ort.pin()
                try { block(files) } catch (e: Throwable) {
                    android.util.Log.e("ImagenAI", "faces", e)
                    error = if (e is IllegalStateException && e.message == "no face") "No se ve ninguna cara en esa foto." else "${e.javaClass.simpleName}: ${e.message}"
                } finally { Ort.unpin(); FaceSwap.release(); phase = null }
            }
        }
    }

    val pickSrc = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) work("Calculando la identidad…") { f ->
            val bmp = ImageIO.decode(ctx, uri)
            val thumb = FaceSwap.faceCrop(bmp, f, 320)
            val t0 = System.nanoTime()
            val e = FaceSwap.identities(bmp, f) { phase = "Calculando la identidad ($it/4)…" }
            ident = e; srcThumb = thumb.asImageBitmap(); resultImg = null
            info = "Identidad: ${(System.nanoTime() - t0) / 1_000_000} ms"
            bmp.recycle()
        }
    }
    val pickDst = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) work("Cargando la foto…") { f ->
            dst?.recycle()
            val bmp = ImageIO.decode(ctx, uri)
            dst = bmp; dstThumb = FaceSwap.faceCrop(bmp, f, 320).asImageBitmap(); dstBig = shrink(bmp, 1080); resultImg = null; info = null
        }
    }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    Scaffold(topBar = { TopAppBar(title = { AppTitle(26.sp, showBy = false) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(Modifier.padding(pad).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Cabecera compacta
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer))).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(cs.surface.copy(alpha = 0.35f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Face, null, Modifier.size(28.dp), tint = cs.onPrimaryContainer)
                    }
                    Column {
                        Text("Cambiar caras", style = MaterialTheme.typography.titleLarge, color = cs.onPrimaryContainer)
                        Text("Prueba · hito 3: cambio + restauración", style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer.copy(alpha = 0.8f))
                    }
                }
            }

            if (def == null || st == null) { Text("Falta el paquete de modelos en el catálogo.", color = cs.error); return@Column }

            when (st.status) {
                Status.READY -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp), tint = cs.primary)
                    Text("Modelos de caras listos", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                }
                Status.DOWNLOADING -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Descargando modelos", style = MaterialTheme.typography.titleSmall)
                        LinearProgressIndicator({ st.progress }, Modifier.fillMaxWidth())
                        Text("${(st.progress * 100).toInt()} %  ·  ${(st.progress * def.totalSize / 1_048_576).toInt()} / ${def.totalSize / 1_048_576} MB" + if (st.speed > 0) "  ·  %.1f MB/s".format(st.speed / 1_048_576f) else "", style = MaterialTheme.typography.labelMedium)
                    }
                }
                else -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Hacen falta los modelos de caras", style = MaterialTheme.typography.titleSmall)
                        Text("Se descargan una sola vez (${sizeText(def.totalSize)}). Mejor con Wi-Fi.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Button({ download(def.id) }) { Text("Descargar") }
                    }
                }
            }

            // Las dos fotos
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PhotoSlot("1 · Cara a usar", srcThumb, ready && phase == null, Modifier.weight(1f)) { pickSrc.launch(image) }
                PhotoSlot("2 · Foto destino", dstThumb, ready && phase == null, Modifier.weight(1f)) { pickDst.launch(image) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cambiar todas las caras", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(all, { all = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Restauración ${(restore * 100).toInt()} %", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Slider(restore, { restore = it }, Modifier.weight(1f), enabled = phase == null)
            }

            // Resultado: tocar para alternar con el original
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.5f))
                    .clickable(enabled = resultImg != null) { showOriginal = !showOriginal },
                contentAlignment = Alignment.Center,
            ) {
                val shown = if (showOriginal) dstBig else resultImg
                if (shown != null) {
                    Image(shown, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    Text(
                        if (showOriginal) "Original (toca para ver el resultado)" else "Resultado (toca para ver el original)",
                        Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = Color.White,
                    )
                } else Text(
                    if (ident == null) "Elige primero la cara a usar (1)" else if (dst == null) "Elige la foto destino (2)" else "Pulsa «Cambiar cara»",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(24.dp),
                )
                phase?.let {
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = Color.White)
                            Text(it, color = Color.White, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
            info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
            Button(
                {
                    val e = ident; val d = dst
                    if (e != null && d != null) work("Preparando…") { f ->
                        val (res, s) = FaceSwap.swap(d, e, f, all, restore) { phase = it }
                        if (s.faces == 0) { error = "No se ve ninguna cara en la foto destino."; return@work }
                        resultImg = shrink(res, 1080); showOriginal = false
                        if (res !== d) res.recycle()
                        info = "Detectadas ${s.detected} · cambiadas ${s.faces} · intercambio ${s.swapMs} ms" + (if (s.restoreMs > 0) " · restauración ${s.restoreMs} ms" else "") + " · RAM nativa pico ${s.ramMb} MB"
                    }
                },
                enabled = ready && phase == null && ident != null && dst != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Cambiar cara") }
        }
    }
}
