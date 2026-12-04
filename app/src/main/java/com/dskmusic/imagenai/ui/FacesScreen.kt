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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.BusyService
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.ai.FaceFiles
import com.dskmusic.imagenai.ai.FaceSwap
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.ai.SavedFace
import com.dskmusic.imagenai.editor.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Recuadro para elegir: con miniatura la muestra (con un rótulo abajo); si no, un icono con borde discontinuo. */
@Composable
private fun PickSlot(label: String, thumb: ImageBitmap?, face: SavedFace?, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dash = cs.outline
    val filled = thumb != null || face != null
    Box(
        modifier.height(96.dp).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.5f))
            .then(if (!filled) Modifier.drawBehind {
                drawRoundRect(dash, cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(24f, 16f))))
            } else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            face != null -> FaceThumb(face, 72.dp)
            else -> Icon(Icons.Default.AddPhotoAlternate, null, Modifier.size(34.dp), tint = if (enabled) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.5f))
        }
        Text(
            face?.name ?: label, Modifier.align(Alignment.BottomStart).background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1,
        )
    }
}

/**
 * Cambiar caras: elige una cara guardada y una foto destino. Al elegir la foto se "escanea" (efecto de rejilla y puntos); la miniatura se
 * encuadra en las caras detectadas. El resultado se toca para ampliarlo (zoom, comparar con el original, guardar, compartir).
 */
@Composable
fun FacesScreen(nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    val store = ImagenAIApp.faces
    val prefs = ImagenAIApp.prefs
    val ready = mm.isReady("faceswap")
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var busy by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var active by remember { mutableIntStateOf(-1) }
    var dst by remember { mutableStateOf<Bitmap?>(null) }
    var dstView by remember { mutableStateOf<ImageBitmap?>(null) }
    var dstThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var detected by remember { mutableStateOf<List<FaceSwap.Face>>(emptyList()) }
    var scan by remember { mutableStateOf<List<ScanFace>>(emptyList()) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var resultView by remember { mutableStateOf<ImageBitmap?>(null) }
    var viewer by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    var restore by remember { mutableFloatStateOf(1f) }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pickFace by remember { mutableStateOf(false) }
    val cancelled = remember { AtomicBoolean(false) }
    val face = store.get(prefs.faceSel)

    fun prog(p: Float) { progress = p; BusyService.update(ctx, R.string.fc_working, p) }

    /** Trabajo en segundo plano con los modelos fijados y servicio en primer plano (no lo mata el sistema ni se para con la pantalla apagada). */
    fun work(block: (FaceFiles) -> Unit) {
        val files = FaceFiles.of(mm) ?: return
        busy = true; error = null; cancelled.set(false); progress = 0f
        BusyService.start(ctx, R.string.fc_working)
        scope.launch {
            var ok = false
            withContext(Dispatchers.Default) {
                Ort.pin()
                try { block(files); ok = true } catch (e: Throwable) {
                    if (!cancelled.get()) {
                        android.util.Log.e("ImagenAI", "faces", e)
                        error = ctx.getString(R.string.fc_error, "${e.javaClass.simpleName}: ${e.message}")
                    }
                } finally { Ort.unpin(); FaceSwap.release(); busy = false; scanning = false; active = -1 }
            }
            BusyService.stop(ctx)
            if (ok && prefs.notifyDone && !ImagenAIApp.visible) BusyService.done(ctx, R.string.fc_working)
        }
    }

    val pickDst = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) work { f ->
            val t0 = System.nanoTime()
            statusText = ctx.getString(R.string.fc_scanning); scanning = true
            val bmp = ImageIO.decode(ctx, uri)
            result?.recycle(); result = null; resultView = null; info = null
            dst?.recycle(); dst = bmp; dstView = shrink(bmp, 1600); dstThumb = null; detected = emptyList(); scan = emptyList()
            val det = FaceSwap.detect(bmp, f)
            val wait = 1700 - (System.nanoTime() - t0) / 1_000_000          // el barrido se ve al menos un momento
            if (wait > 0) Thread.sleep(wait)
            detected = det; scan = scanFaces(det, bmp.width, bmp.height)
            Thread.sleep(1500)                                              // se deja ver cómo aparecen los puntos
            dstThumb = FaceSwap.framed(bmp, det.map { it.box }, 480, 300).asImageBitmap()
            if (det.isEmpty()) error = ctx.getString(R.string.fc_no_face_dest)
        }
    }

    fun run() {
        val id = face?.id ?: return
        val d = dst ?: return
        if (detected.isEmpty()) return
        work { f ->
            val targets = if (all) detected else detected.take(1)
            val total = targets.size * (if (restore > 0f) 2 else 1)
            val (res, s) = FaceSwap.swap(d, store.identity(id), f, targets, restore, { cancelled.get() }) { stp, a, b ->
                active = if (stp == FaceSwap.FaceStep.SWAP || stp == FaceSwap.FaceStep.RESTORE) a - 1 else -1
                statusText = when (stp) {
                    FaceSwap.FaceStep.LOAD_SWAP -> ctx.getString(R.string.fc_load_swap)
                    FaceSwap.FaceStep.SWAP -> ctx.getString(R.string.fc_swapping, a, b)
                    FaceSwap.FaceStep.LOAD_RESTORE -> ctx.getString(R.string.fc_load_restore)
                    FaceSwap.FaceStep.RESTORE -> ctx.getString(R.string.fc_restoring, a, b)
                }
                prog((when (stp) {
                    FaceSwap.FaceStep.LOAD_SWAP -> 0
                    FaceSwap.FaceStep.SWAP -> a - 1
                    FaceSwap.FaceStep.LOAD_RESTORE -> b
                    FaceSwap.FaceStep.RESTORE -> b + a - 1
                }) / total.toFloat())
            }
            result?.recycle(); result = res; resultView = shrink(res, 2048)
            info = ctx.getString(R.string.fc_stats, detected.size, s.faces, s.swapMs, s.restoreMs, s.ramMb)
        }
    }

    var leaveDlg by remember { mutableStateOf(false) }
    val leave = { if (result != null) leaveDlg = true else nav.pop() }
    androidx.activity.compose.BackHandler(result != null) { leaveDlg = true }
    if (leaveDlg) androidx.compose.material3.AlertDialog(
        onDismissRequest = { leaveDlg = false },
        title = { Text(stringResource(R.string.fc_leave_title)) },
        text = { Text(stringResource(R.string.fc_leave_body)) },
        confirmButton = { Button({ leaveDlg = false; nav.pop() }) { Text(stringResource(R.string.fc_leave_ok)) } },
        dismissButton = { androidx.compose.material3.TextButton({ leaveDlg = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (pickFace) FacePickerDialog(
        selected = prefs.faceSel,
        onPick = { prefs.faceSel = it; pickFace = false; result?.recycle(); result = null; resultView = null },
        onManage = { pickFace = false; nav.push(Screen.FaceManager) },
        onDismiss = { pickFace = false },
    )
    val res = result
    if (viewer && res != null) FaceViewer(
        res, dst,
        onSave = {
            scope.launch {
                val n = withContext(Dispatchers.IO) { ImageIO.save(ctx, res, prefs.exportFormat, prefs.exportQuality) }
                android.widget.Toast.makeText(ctx, if (n != null) ctx.getString(R.string.saved_ok, "$n · ${res.width}×${res.height}") else ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
            }
        },
        onShare = { scope.launch { withContext(Dispatchers.IO) { ImageIO.shareIntent(ctx, res, prefs.exportFormat, prefs.exportQuality, null) }?.let { ctx.startActivity(it) } } },
        onClose = { viewer = false },
    )

    Scaffold(topBar = {
        TopAppBar(
            title = { AppTitle(26.sp, showBy = false) }, navigationIcon = { BackButton { leave() } },
            actions = { IconButton({ nav.push(Screen.FaceManager) }) { Icon(Icons.Default.Face, stringResource(R.string.fc_manage)) } },
        )
    }) { pad ->
        Column(Modifier.padding(pad).padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FaceModelsBar()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PickSlot(stringResource(R.string.fc_face), null, face, ready && !busy, Modifier.weight(1f)) { pickFace = true }
                PickSlot(stringResource(R.string.fc_dest), dstThumb, null, ready && !busy, Modifier.weight(1f)) { pickDst.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fc_all), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(all, { all = it }, enabled = !busy)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fc_restore, (restore * 100).toInt()), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Slider(restore, { restore = it }, Modifier.weight(1f), enabled = !busy)
            }

            // Zona principal: escáner mientras se trabaja con la foto; después el resultado (toca para ampliar)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                val rv = resultView; val dv = dstView
                when {
                    rv != null -> Box(Modifier.fillMaxSize().clickable { viewer = true }) {
                        Image(rv, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        Text(
                            stringResource(R.string.fc_tap_zoom), Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium, color = Color.White,
                        )
                    }
                    dv != null -> ScanView(dv, scan, scanning, active, Modifier.fillMaxSize())
                    else -> Text(
                        stringResource(if (face == null) R.string.fc_hint_face else R.string.fc_hint_dest), Modifier.padding(24.dp),
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                }
                if (busy) Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(statusText, color = Color.White, style = MaterialTheme.typography.titleSmall)
                    if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                    OutlinedButton({ cancelled.set(true); Ort.cancelActive() }) { Text(stringResource(R.string.cancel), color = Color.White) }
                }
            }

            error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
            info?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant) }
            Button({ run() }, enabled = ready && !busy && face != null && dst != null && detected.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.fc_run))
            }
        }
    }
}
