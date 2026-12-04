package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.ai.FaceSwap
import com.dskmusic.imagenai.ai.SavedFace
import com.dskmusic.imagenai.models.Status

/** Foto reducida a [side] px de lado largo para mostrarla (pintar 4096 px en cada fotograma bloquea la interfaz). Nunca devuelve [b] ni lo comparte. */
internal fun shrink(b: Bitmap, side: Int): ImageBitmap {
    val k = minOf(1f, side.toFloat() / maxOf(b.width, b.height))
    val s = Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
    return (if (s === b) b.copy(Bitmap.Config.ARGB_8888, false) else s).asImageBitmap()
}

/** Cara detectada con coordenadas normalizadas (0..1) respecto a la foto, para dibujarla sobre cualquier tamaño. */
class ScanFace(val box: FloatArray, val kps: FloatArray)

internal fun scanFaces(faces: List<FaceSwap.Face>, w: Int, h: Int) = faces.map { f ->
    ScanFace(floatArrayOf(f.box[0] / w, f.box[1] / h, f.box[2] / w, f.box[3] / h), FloatArray(10) { i -> f.kps[i] / (if (i % 2 == 0) w else h) })
}

private val Cyan = Color(0xFF00E5FF)
private val Pink = Color(0xFFFF4081)
private val Green = Color(0xFF69F0AE)

/** Id especial de "cara" para el modo simple (la cara sale de una foto, sin guardarla). */
const val SIMPLE = "simple"
private val LINKS = intArrayOf(0, 1, 0, 2, 1, 2, 2, 3, 2, 4, 3, 4)     // malla: ojos-nariz-boca

/**
 * Foto con efecto de escáner: rejilla y barrido mientras [scanning]; al llegar [faces] se dibujan esquinas, malla y los 5 puntos de cada cara,
 * que aparecen uno a uno. La cara [active] (la que se está procesando) va en rosa.
 */
@Composable
fun ScanView(img: ImageBitmap, faces: List<ScanFace>, scanning: Boolean, active: Int, modifier: Modifier = Modifier, assigned: Set<Int> = emptySet(), onTap: ((Int) -> Unit)? = null) {
    val inf = rememberInfiniteTransition(label = "scan")
    val sweep by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "sweep")
    val pulse by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "pulse")
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(faces) { reveal.snapTo(0f); if (faces.isNotEmpty()) reveal.animateTo(1f, tween(1500, easing = LinearEasing)) }
    Box(
        modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black).then(
            if (onTap == null) Modifier else Modifier.pointerInput(faces, img) {
                detectTapGestures { p ->
                    // la foto se dibuja con ContentScale.Fit: se pasa el toque a coordenadas normalizadas de la foto
                    val s = minOf(size.width / img.width.toFloat(), size.height / img.height.toFloat())
                    val w = img.width * s; val h = img.height * s
                    val nx = (p.x - (size.width - w) / 2) / w; val ny = (p.y - (size.height - h) / 2) / h
                    val hit = faces.withIndex().filter { (_, f) -> nx in (f.box[0] - 0.02f)..(f.box[2] + 0.02f) && ny in (f.box[1] - 0.02f)..(f.box[3] + 0.02f) }
                        .minByOrNull { (_, f) -> (f.box[2] - f.box[0]) * (f.box[3] - f.box[1]) }   // si se solapan, la más pequeña
                    if (hit != null) onTap(hit.index)
                }
            },
        ),
    ) {
        Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Canvas(Modifier.fillMaxSize()) {
            val s = minOf(size.width / img.width, size.height / img.height)
            val w = img.width * s; val h = img.height * s
            val ox = (size.width - w) / 2; val oy = (size.height - h) / 2
            val dp = density
            if (scanning) {
                val step = 28 * dp
                var gx = ox; while (gx <= ox + w) { drawLine(Cyan.copy(alpha = 0.10f), Offset(gx, oy), Offset(gx, oy + h), 1f); gx += step }
                var gy = oy; while (gy <= oy + h) { drawLine(Cyan.copy(alpha = 0.10f), Offset(ox, gy), Offset(ox + w, gy), 1f); gy += step }
                val y = oy + h * sweep
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Cyan.copy(alpha = 0.35f), Color.Transparent), startY = y - 40 * dp, endY = y + 40 * dp), Offset(ox, y - 40 * dp), Size(w, 80 * dp))
                drawLine(Cyan, Offset(ox, y), Offset(ox + w, y), 2 * dp)
            }
            val r = reveal.value
            faces.forEachIndexed { fi, f ->
                val col = if (fi == active) Pink else if (fi in assigned) Green else Cyan
                val x0 = ox + f.box[0] * w; val y0 = oy + f.box[1] * h; val x1 = ox + f.box[2] * w; val y1 = oy + f.box[3] * h
                if (fi in assigned) drawRect(Green.copy(alpha = 0.16f), Offset(x0, y0), Size(x1 - x0, y1 - y0))
                val len = minOf(x1 - x0, y1 - y0) * 0.28f * r
                val sw = (if (fi == active) 3.5f else 2.5f) * dp
                fun corner(cx: Float, cy: Float, dx: Float, dy: Float) {
                    drawLine(col, Offset(cx, cy), Offset(cx + dx * len, cy), sw); drawLine(col, Offset(cx, cy), Offset(cx, cy + dy * len), sw)
                }
                corner(x0, y0, 1f, 1f); corner(x1, y0, -1f, 1f); corner(x0, y1, 1f, -1f); corner(x1, y1, -1f, -1f)
                for (k in LINKS.indices step 2) {
                    val a = LINKS[k]; val b = LINKS[k + 1]
                    drawLine(col.copy(alpha = 0.55f * r), Offset(ox + f.kps[2 * a] * w, oy + f.kps[2 * a + 1] * h), Offset(ox + f.kps[2 * b] * w, oy + f.kps[2 * b + 1] * h), 1.5f * dp)
                }
                for (i in 0 until 5) {
                    val appear = (r * 6f - i).coerceIn(0f, 1f)
                    if (appear <= 0f) continue
                    val c = Offset(ox + f.kps[2 * i] * w, oy + f.kps[2 * i + 1] * h)
                    drawCircle(col.copy(alpha = appear), 3.5f * dp, c)
                    drawCircle(col.copy(alpha = (1 - pulse) * appear * 0.8f), (4 + 12 * pulse) * dp, c, style = Stroke(1.5f * dp))
                }
            }
        }
    }
}

/** Visor a pantalla completa: pellizco = zoom, doble toque = ampliar/ajustar; botón para alternar con el original, guardar y compartir. */
@Composable
fun FaceViewer(result: Bitmap, original: Bitmap?, onSave: () -> Unit, onShare: () -> Unit, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var off by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        var showOrig by remember { mutableStateOf(false) }
        fun clamp(o: Offset, s: Float): Offset {
            val mx = size.width * (s - 1f) / 2f; val my = size.height * (s - 1f) / 2f
            return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        // El punto [at] se queda fijo al pasar de escala [scale] a [ns].
        fun zoomTo(ns: Float, at: Offset, pan: Offset) {
            val c = Offset(size.width / 2f, size.height / 2f); val cc = at - c
            val s2 = ns.coerceIn(1f, 8f)
            off = clamp(cc - (cc - off) * (s2 / scale) + pan, s2); scale = s2
        }
        val shown = if (showOrig && original != null) original else result
        val img = remember(shown) { shown.asImageBitmap() }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                img, null,
                Modifier.fillMaxSize().onSizeChanged { size = it }
                    .pointerInput(Unit) { detectTransformGestures { centroid, pan, zoom, _ -> zoomTo(scale * zoom, centroid, pan) } }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { p -> if (scale > 1.01f) { scale = 1f; off = Offset.Zero } else zoomTo(3f, p, Offset.Zero) }) }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y },
                contentScale = ContentScale.Fit,
            )
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).navigationBarsPadding().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilledTonalIconButton(onSave) { Icon(Icons.Default.Save, stringResource(R.string.save)) }
                FilledTonalIconButton(onShare) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                if (original != null) FilledTonalIconButton({ showOrig = !showOrig }) { Icon(Icons.Default.Compare, stringResource(R.string.fc_original)) }
                Text(stringResource(if (showOrig) R.string.fc_original else R.string.fc_result), color = Color.White, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.weight(1f))
                FilledTonalIconButton(onClose) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
            }
        }
    }
}

/** Miniatura circular de una cara guardada (o un icono si no hay). */
@Composable
fun FaceThumb(face: SavedFace?, size: androidx.compose.ui.unit.Dp, selected: Boolean = false, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val bmp = remember(face?.id) { face?.let { BitmapFactory.decodeFile(ImagenAIApp.faces.thumb(it.id).absolutePath)?.asImageBitmap() } }
    Box(
        modifier.size(size).clip(CircleShape).background(cs.surfaceVariant).then(if (selected) Modifier.border(3.dp, cs.primary, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp, face?.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Default.Face, null, Modifier.size(size * 0.55f), tint = cs.onSurfaceVariant)
    }
}

/** Estado de los modelos de caras: listos / descargando con progreso / botón de descarga. */
@Composable
fun FaceModelsBar() {
    val cs = MaterialTheme.colorScheme
    val mm = ImagenAIApp.models
    val def = mm.def("faceswap") ?: return
    val st = mm.state(def.id)
    val download = rememberDownloader()
    when (st.status) {
        Status.READY -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp), tint = cs.primary)
            Text(stringResource(R.string.fc_models_ready), style = MaterialTheme.typography.labelMedium, color = cs.primary)
        }
        Status.DOWNLOADING -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.fc_models_downloading), style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator({ st.progress }, Modifier.fillMaxWidth())
                Text("${(st.progress * 100).toInt()} %  ·  ${(st.progress * def.totalSize / 1_048_576).toInt()} / ${def.totalSize / 1_048_576} MB" + if (st.speed > 0) "  ·  %.1f MB/s".format(st.speed / 1_048_576f) else "", style = MaterialTheme.typography.labelMedium)
            }
        }
        else -> Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.fc_models_need), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.fc_models_body, sizeText(def.totalSize)), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Button({ download(def.id) }) { Text(stringResource(R.string.download)) }
            }
        }
    }
}

/** Elegir una cara guardada (fila de miniaturas con nombre); permite ir a gestionarlas. */
@Composable
fun FacePickerDialog(
    selected: String, onPick: (String) -> Unit, onManage: () -> Unit, onDismiss: () -> Unit,
    simpleThumb: ImageBitmap? = null, onSimple: (() -> Unit)? = null, onNone: (() -> Unit)? = null,
) {
    val items = ImagenAIApp.faces.items
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fm_pick_title)) },
        text = {
            if (items.isEmpty() && onSimple == null && onNone == null) Text(stringResource(R.string.fc_none_saved))
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // "caras" especiales: no cambiar (solo al asignar a una cara de la foto) y modo simple (la cara sale de una foto)
                if (onNone != null) item { SpecialFace(Icons.Default.Block, stringResource(R.string.fc_none_face), null, false, onNone) }
                if (onSimple != null) item { SpecialFace(Icons.Default.PhotoCamera, stringResource(R.string.fc_simple), simpleThumb, selected == SIMPLE, onSimple) }
                items(items, key = { it.id }) { f ->
                    Column(Modifier.clickable { onPick(f.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        FaceThumb(f, 72.dp, f.id == selected)
                        Text(f.name, Modifier.padding(top = 4.dp).size(width = 72.dp, height = 20.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        },
        confirmButton = { Button(onManage) { Text(stringResource(R.string.fc_manage)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun SpecialFace(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, thumb: ImageBitmap?, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(cs.surfaceVariant).then(if (selected) Modifier.border(3.dp, cs.primary, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (thumb != null) Image(thumb, label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(icon, null, Modifier.size(34.dp), tint = cs.onSurfaceVariant)
        }
        Text(label, Modifier.padding(top = 4.dp).size(width = 72.dp, height = 20.dp), style = MaterialTheme.typography.labelMedium, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** De dónde sale una foto: galería o cámara del sistema. */
@Composable
fun PhotoSourceDialog(title: String, onGallery: () -> Unit, onCamera: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onGallery, Modifier.fillMaxWidth()) { Icon(Icons.Default.AddPhotoAlternate, null); Text(stringResource(R.string.fc_src_gallery), Modifier.padding(start = 8.dp)) }
                Button(onCamera, Modifier.fillMaxWidth()) { Icon(Icons.Default.PhotoCamera, null); Text(stringResource(R.string.fc_src_camera), Modifier.padding(start = 8.dp)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Foto con varias caras: se toca la que se quiere usar (modo simple). */
@Composable
fun FaceTapDialog(img: ImageBitmap, faces: List<ScanFace>, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.fc_tap_face), style = MaterialTheme.typography.titleMedium)
            ScanView(img, faces, false, -1, Modifier.fillMaxWidth().height(440.dp), onTap = onPick)
            TextButton(onDismiss, Modifier.align(Alignment.End)) { Text(stringResource(R.string.cancel)) }
        }
    }
}

/** Diálogo del editor: elige una cara guardada y la cantidad de restauración; [onApply] recibe (id de la cara, restauración 0..1). */
@Composable
fun EditorFaceDialog(onDismiss: () -> Unit, onApply: (String, Float) -> Unit) {
    val items = ImagenAIApp.faces.items
    var sel by remember { mutableStateOf(ImagenAIApp.prefs.faceSel.takeIf { id -> items.any { it.id == id } } ?: items.firstOrNull()?.id) }
    var restore by remember { mutableStateOf(1f) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { androidx.compose.material3.Text(stringResource(R.string.ed_face)) },
        text = {
            if (items.isEmpty()) androidx.compose.material3.Text(stringResource(R.string.fc_none_saved))
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.material3.Text(stringResource(R.string.ed_face_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items.toList(), key = { it.id }) { f ->
                        Column(Modifier.clickable { sel = f.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                            FaceThumb(f, 60.dp, sel == f.id)
                            androidx.compose.material3.Text(f.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.width(60.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                androidx.compose.material3.Text(stringResource(R.string.fc_restore, (restore * 100).toInt()), style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.Slider(restore, { restore = it })
            }
        },
        confirmButton = { if (items.isNotEmpty()) androidx.compose.material3.Button({ sel?.let { onApply(it, restore) } }, enabled = sel != null) { androidx.compose.material3.Text(stringResource(R.string.ed_face_apply)) } },
        dismissButton = { androidx.compose.material3.TextButton(onDismiss) { androidx.compose.material3.Text(stringResource(R.string.cancel)) } },
    )
}
