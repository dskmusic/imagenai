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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.TextButton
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
fun FacesScreen(nav: Nav, incoming: android.net.Uri? = null, onConsumed: () -> Unit = {}) {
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
    var dstDlg by remember { mutableStateOf(false) }               // diálogo galería/cámara para la foto destino
    var srcDlg by remember { mutableStateOf(false) }               // idem para la foto de la cara (modo simple)
    var simpleIdent by remember { mutableStateOf<FloatArray?>(null) }
    var simpleThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var srcView by remember { mutableStateOf<ImageBitmap?>(null) }
    var srcScan by remember { mutableStateOf<List<ScanFace>>(emptyList()) }
    var tapPick by remember { mutableStateOf<Pair<ImageBitmap, List<ScanFace>>?>(null) }
    val tapQueue = remember { java.util.concurrent.LinkedBlockingQueue<Int>() }
    val assign = remember { androidx.compose.runtime.mutableStateMapOf<Int, String>() }   // cara de la foto → cara guardada (o SIMPLE) que se le pone
    var assignDlg by remember { mutableStateOf(-1) }
    var camTarget by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var camUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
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

    fun identityOf(id: String): FloatArray? = if (id == SIMPLE) simpleIdent else runCatching { store.identity(id) }.getOrNull()

    /** Foto destino: escaneo con efecto, detección y miniatura encuadrada. Con una sola cara y una cara elegida, se asigna sola. */
    fun loadDst(uri: android.net.Uri) = work { f ->
        val t0 = System.nanoTime()
        statusText = ctx.getString(R.string.fc_scanning); scanning = true
        val bmp = ImageIO.decode(ctx, uri)
        result?.recycle(); result = null; resultView = null; info = null; assign.clear()
        dst?.recycle(); dst = bmp; dstView = shrink(bmp, 1600); dstThumb = null; detected = emptyList(); scan = emptyList()
        val det = FaceSwap.detect(bmp, f)
        val wait = 1700 - (System.nanoTime() - t0) / 1_000_000          // el barrido se ve al menos un momento
        if (wait > 0) Thread.sleep(wait)
        detected = det; scan = scanFaces(det, bmp.width, bmp.height)
        if (det.size == 1 && prefs.faceSel.isNotEmpty() && identityOf(prefs.faceSel) != null) assign[0] = prefs.faceSel
        Thread.sleep(1500)                                              // se deja ver cómo aparecen los puntos
        dstThumb = FaceSwap.framed(bmp, det.map { it.box }, 480, 300).asImageBitmap()
        if (det.isEmpty()) error = ctx.getString(R.string.fc_no_face_dest)
    }

    /** Modo simple: la cara sale de una foto (se toca cuál si hay varias) y no se guarda; solo se usa para este cambio. */
    fun loadSrc(uri: android.net.Uri) = work { f ->
        val t0 = System.nanoTime()
        statusText = ctx.getString(R.string.fc_scanning); scanning = true
        val bmp = ImageIO.decode(ctx, uri)
        srcView = shrink(bmp, 1600); srcScan = emptyList()
        val det = FaceSwap.detect(bmp, f)
        val wait = 1700 - (System.nanoTime() - t0) / 1_000_000
        if (wait > 0) Thread.sleep(wait)
        if (det.isEmpty()) { error = ctx.getString(R.string.fc_no_face_src); srcView = null; bmp.recycle(); return@work }
        srcScan = scanFaces(det, bmp.width, bmp.height); scanning = false
        Thread.sleep(1500)
        var idx = 0
        if (det.size > 1) {
            tapQueue.clear(); tapPick = srcView!! to srcScan
            idx = tapQueue.take(); tapPick = null                        // espera a que el usuario toque una cara (-1 = cancelar)
            if (idx < 0) { srcView = null; bmp.recycle(); return@work }
        }
        statusText = ctx.getString(R.string.fc_reading)
        val crop = FaceSwap.framed(bmp, listOf(det[idx].box), 640, 640)    // recorte centrado en esa cara: es la principal para identities()
        val ident = FaceSwap.identities(crop, f); crop.recycle()
        simpleIdent = ident; simpleThumb = FaceSwap.framed(bmp, listOf(det[idx].box), 256, 256).asImageBitmap()
        prefs.faceSel = SIMPLE
        srcView = null; bmp.recycle()
        result?.recycle(); result = null; resultView = null
        if (detected.size == 1 && dst != null) assign[0] = SIMPLE
    }

    // Foto recibida de otra app (Compartir → Cambiar caras): se carga como destino en cuanto la pantalla está lista.
    androidx.compose.runtime.LaunchedEffect(incoming) { if (incoming != null) { onConsumed(); if (ready) loadDst(incoming) } }
    val pickDst = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) loadDst(uri) }
    val pickSrc = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) loadSrc(uri) }
    val takePic = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = camUri
        if (ok && u != null) { if (camTarget == 0) loadDst(u) else loadSrc(u) }
    }
    /** Cámara del sistema: la foto se guarda en la caché de la app (FileProvider) y se borra al hacer la siguiente. */
    fun camera(target: Int) {
        camTarget = target
        val dir = java.io.File(ctx.cacheDir, "camera").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", java.io.File(dir, "cam.jpg"))
        camUri = u; takePic.launch(u)
    }

    fun run() {
        val d = dst ?: return
        val order = detected.indices.filter { assign[it] != null }
        if (order.isEmpty()) return
        val ids = order.associateWith { assign[it]!! }
        work { f ->
            val cache = HashMap<String, FloatArray>()
            val targets = order.mapNotNull { i -> ids[i]?.let { id -> (cache[id] ?: identityOf(id)?.also { cache[id] = it })?.let { detected[i] to it } } }
            val total = targets.size * (if (restore > 0f) 2 else 1)
            val (res, s) = FaceSwap.swap(d, f, targets, restore, { cancelled.get() }) { stp, a, b ->
                active = if ((stp == FaceSwap.FaceStep.SWAP || stp == FaceSwap.FaceStep.RESTORE) && a - 1 < order.size) order[a - 1] else -1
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

    /** Toque sobre una cara de la foto: sin asignar → se le pone la cara elegida; asignada → se elige otra o se quita. */
    fun tapFace(i: Int) {
        val cur = prefs.faceSel
        if (assign[i] != null) assignDlg = i
        else if (cur.isEmpty() || identityOf(cur) == null) error = ctx.getString(R.string.fc_hint_face)
        else { error = null; assign[i] = cur }
    }

    var saveDialog by remember { mutableStateOf(false) }
    fun toast(n: String?, w: Int, h: Int) = android.os.Handler(android.os.Looper.getMainLooper()).post {
        android.widget.Toast.makeText(ctx, if (n != null) ctx.getString(R.string.saved_ok, "$n · ${w}×${h}") else ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
    }
    /** Guarda el resultado; con ampliación ×2/×4 (Real-ESRGAN) se hace como trabajo largo, con progreso y cancelar. */
    val doSave = rememberSaveAction { o ->
        val r = result
        if (r != null) {
            if (o.scale <= 1) scope.launch { val n = withContext(Dispatchers.IO) { ImageIO.save(ctx, r, o.format, o.quality, o.name, null) }; toast(n, r.width, r.height) }
            else { viewer = false; work { _ ->
                statusText = ctx.getString(R.string.busy_upscale)
                val big = com.dskmusic.imagenai.ai.Upscale.run(ctx, r, o.scale, { prog(it) }, { cancelled.get() })
                try { toast(ImageIO.save(ctx, big, o.format, o.quality, o.name, null), big.width, big.height) } finally { big.recycle() }
            } }
        }
    }
    if (saveDialog) result?.let { r -> SaveDialog(r.width, r.height, { saveDialog = false }) { o -> saveDialog = false; doSave(o) } }
    var leaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val leave = { if (result != null) leaveAction = { nav.pop() } else nav.pop() }
    androidx.activity.compose.BackHandler(result != null) { leaveAction = { nav.pop() } }
    if (leaveAction != null) androidx.compose.material3.AlertDialog(
        onDismissRequest = { leaveAction = null },
        title = { Text(stringResource(R.string.fc_leave_title)) },
        text = { Text(stringResource(R.string.fc_leave_body)) },
        confirmButton = { Button({ val a = leaveAction; leaveAction = null; a?.invoke() }) { Text(stringResource(R.string.fc_leave_ok)) } },
        dismissButton = { androidx.compose.material3.TextButton({ leaveAction = null }) { Text(stringResource(R.string.cancel)) } },
    )
    if (pickFace) FacePickerDialog(
        selected = prefs.faceSel,
        onPick = { prefs.faceSel = it; pickFace = false; result?.recycle(); result = null; resultView = null; if (detected.size == 1 && dst != null) assign[0] = it },
        onManage = { pickFace = false; nav.push(Screen.FaceManager) },
        onDismiss = { pickFace = false },
        simpleThumb = simpleThumb,
        onSimple = {
            pickFace = false
            // sin foto de modo simple, o ya elegido (= cambiarla): se pide la foto; si no, se vuelve a usar la anterior
            if (simpleIdent == null || prefs.faceSel == SIMPLE) srcDlg = true
            else { prefs.faceSel = SIMPLE; result?.recycle(); result = null; resultView = null; if (detected.size == 1 && dst != null) assign[0] = SIMPLE }
        },
    )
    if (assignDlg >= 0) FacePickerDialog(
        selected = assign[assignDlg] ?: "",
        onPick = { assign[assignDlg] = it; assignDlg = -1 },
        onManage = { assignDlg = -1; nav.push(Screen.FaceManager) },
        onDismiss = { assignDlg = -1 },
        simpleThumb = simpleThumb,
        onSimple = if (simpleIdent != null) ({ assign[assignDlg] = SIMPLE; assignDlg = -1 }) else null,
        onNone = { assign.remove(assignDlg); assignDlg = -1 },
    )
    if (dstDlg) PhotoSourceDialog(
        stringResource(R.string.fc_dest),
        onGallery = { dstDlg = false; pickDst.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onCamera = { dstDlg = false; camera(0) }, onDismiss = { dstDlg = false },
    )
    if (srcDlg) PhotoSourceDialog(
        stringResource(R.string.fc_simple_title),
        onGallery = { srcDlg = false; pickSrc.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onCamera = { srcDlg = false; camera(1) }, onDismiss = { srcDlg = false },
    )
    tapPick?.let { (img, fc) -> FaceTapDialog(img, fc, { tapQueue.put(it) }, { tapQueue.put(-1) }) }
    val res = result
    if (viewer && res != null) FaceViewer(
        res, dst,
        onSave = { saveDialog = true },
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
                val simpleOn = prefs.faceSel == SIMPLE && simpleIdent != null
                PickSlot(stringResource(if (simpleOn) R.string.fc_simple else R.string.fc_face), if (simpleOn) simpleThumb else null, face, ready && !busy, Modifier.weight(1f)) { pickFace = true }
                PickSlot(stringResource(R.string.fc_dest), dstThumb, null, ready && !busy, Modifier.weight(1f)) { dstDlg = true }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fc_tap_hint), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, maxLines = 2)
                TextButton({ prefs.faceSel.takeIf { it.isNotEmpty() && identityOf(it) != null }?.let { id -> detected.indices.forEach { assign[it] = id } } }, enabled = !busy && detected.size > 1 && prefs.faceSel.isNotEmpty() && resultView == null) {
                    Text(stringResource(R.string.fc_all_btn))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fc_restore, (restore * 100).toInt()), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Slider(restore, { restore = it }, Modifier.weight(1f), enabled = !busy)
            }

            // Zona principal: escáner mientras se trabaja con la foto; después el resultado (toca para ampliar)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp)).background(cs.surfaceVariant.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                val rv = resultView; val dv = dstView; val sv = srcView
                when {
                    sv != null -> ScanView(sv, srcScan, scanning, -1, Modifier.fillMaxSize())
                    rv != null -> Box(Modifier.fillMaxSize().clickable { viewer = true }) {
                        Image(rv, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        androidx.compose.material3.FilledTonalIconButton({ leaveAction = { result?.recycle(); result = null; resultView = null } }, Modifier.align(Alignment.TopEnd).padding(8.dp)) { Icon(Icons.Default.Close, stringResource(R.string.fc_back_photo)) }
                        Text(
                            stringResource(R.string.fc_tap_zoom), Modifier.align(Alignment.BottomCenter).padding(8.dp).background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium, color = Color.White,
                        )
                    }
                    dv != null -> ScanView(dv, scan, scanning, active, Modifier.fillMaxSize(), assigned = assign.keys.toSet(), onTap = if (busy) null else ({ i -> tapFace(i) }))
                    else -> Text(
                        stringResource(if (prefs.faceSel.isEmpty()) R.string.fc_hint_face else R.string.fc_hint_dest), Modifier.padding(24.dp),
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
            Button({ run() }, enabled = ready && !busy && dst != null && assign.isNotEmpty() && resultView == null, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.fc_run))
            }
        }
    }
}
