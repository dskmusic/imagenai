package com.dskmusic.imagenai.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.ai.Catalog
import com.dskmusic.imagenai.editor.ASPECTS
import com.dskmusic.imagenai.editor.CreateViewModel
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.editor.GenEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Pantalla "Crear imagen": texto → imagen con SDXS (1 paso, 512×512). */
@Composable
fun CreateScreen(vm: CreateViewModel, editor: EditorViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    var saveDialog by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var reportDlg by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf(false) }
    var delEntry by remember { mutableStateOf<GenEntry?>(null) }
    val doSave = rememberSaveAction { vm.save(it) }

    var toastShown by remember { mutableStateOf(false) }
    LaunchedEffect(vm.msg?.id) { if (vm.msg != null) { toastShown = true; delay(2400); toastShown = false } }

    if (saveDialog) SaveDialog(512, 512, { saveDialog = false }) { o -> saveDialog = false; doSave(o) }
    vm.needGroup?.let { g ->
        NeedModelDialog(g, { vm.needGroup = null; vm.cancelPending() }, { vm.needGroup = null; vm.cancelPending(); nav.push(Screen.Models) }, { vm.needGroup = null; vm.resumePending() })
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.history_clear_title)) },
        text = { Text(stringResource(R.string.history_clear_body)) },
        confirmButton = { Button({ ImagenAIApp.history.clear(); confirmClear = false }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton({ confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )

    vm.errorReport?.let { rep ->
        val clip = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { vm.errorReport = null },
            title = { Text(stringResource(R.string.err_report_title)) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(rep, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
                }
            },
            confirmButton = { Button({ clip.setText(androidx.compose.ui.text.AnnotatedString(rep)) }) { Text(stringResource(R.string.copy)) } },
            dismissButton = { TextButton({ vm.errorReport = null }) { Text(stringResource(R.string.close)) } },
        )
    }
    vm.blockedPrompt?.let { bp ->
        var txt by remember(bp) { mutableStateOf(bp) }
        AlertDialog(
            onDismissRequest = { vm.blockedPrompt = null },
            title = { Text(stringResource(R.string.blocked_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.blocked_body), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(txt, { txt = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5)
                }
            },
            confirmButton = { Button({ vm.blockedPrompt = null; vm.prompt = txt; vm.generate() }, enabled = txt.isNotBlank()) { Text(stringResource(R.string.blocked_retry), maxLines = 1) } },
            dismissButton = {
                Row {
                    TextButton({ vm.blockedPrompt = null; nav.push(Screen.Settings) }) { Text(stringResource(R.string.settings), maxLines = 1) }
                    TextButton({ vm.blockedPrompt = null }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }

    delEntry?.let { e ->
        AlertDialog(
            onDismissRequest = { delEntry = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = { Button({ ImagenAIApp.history.remove(e); delEntry = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ delEntry = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    val repCur = vm.current
    if (viewer) {
        if (repCur == null) viewer = false
        else ImageViewer(repCur, busy = vm.busyRes != null, onShare = { vm.share { ctx.startActivity(it) } }, onSave = { saveDialog = true }, onReport = { viewer = false; reportDlg = true }, onReuse = null, onClose = { viewer = false })
    }
    if (reportDlg && repCur != null) ReportDialog(vm, repCur) { reportDlg = false }

    val busy = vm.busyRes != null
    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppTitle(26.sp, showBy = false) },
                navigationIcon = { BackButton { nav.pop() } },
                actions = { IconButton({ nav.push(Screen.Help) }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.help)) } },
            )
        },
        // Acción principal fija abajo, fuera del scroll.
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (busy) {
                        Text(stringResource(vm.busyRes ?: R.string.busy_gen), style = MaterialTheme.typography.labelLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (vm.progress > 0f) LinearProgressIndicator({ vm.progress }, Modifier.weight(1f)) else LinearProgressIndicator(Modifier.weight(1f))
                            OutlinedButton({ vm.cancel() }) { Icon(Icons.Default.Stop, null, Modifier.size(18.dp)); Text(stringResource(R.string.cancel), Modifier.padding(start = 4.dp), maxLines = 1) }
                        }
                    } else {
                        Button({ vm.generate() }, Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.AutoAwesome, null)
                            Text(stringResource(R.string.generate), Modifier.padding(start = 8.dp), maxLines = 1)
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp).hintedScroll(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    vm.prompt, { vm.prompt = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6,
                    label = { Text(stringResource(R.string.prompt)) }, placeholder = { Text(stringResource(R.string.prompt_hint)) },
                    enabled = !busy,
                )
                ModelInfo(mm.selected(Catalog.GEN)?.let { mm.isReady(it.id) } ?: false, nav)
                if (mm.selected(Catalog.GEN)?.kind != "lcm") AspectPicker(vm.aspect, !busy) { vm.setAspectValue(it) }

                // Semilla
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        vm.seed.toString(), { t -> t.filter(Char::isDigit).take(10).toLongOrNull()?.let { vm.seed = it.coerceAtMost(4294967295L); vm.seedLocked = true } },
                        Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.seed)) }, enabled = !busy,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    IconButton({ vm.randomizeSeed() }, enabled = !busy) { Icon(Icons.Default.Casino, stringResource(R.string.seed_random)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    FilterChip(vm.seedLocked, { vm.seedLocked = !vm.seedLocked }, { Text(stringResource(R.string.seed_fixed), maxLines = 1) })
                    (1..4).forEach { n -> FilterChip(vm.count == n, { vm.setCountValue(n) }, { Text(stringResource(R.string.n_images, n), maxLines = 1) }, enabled = !busy) }
                }
                // Modelos de varios pasos (LCM): más pasos = más calidad y más tiempo.
                val steps = mm.selected(Catalog.GEN)?.takeIf { it.kind == "lcm" }?.steps ?: 0
                if (steps > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    val cur = ImagenAIApp.prefs.genSteps.coerceIn(2, steps)
                    (2..steps).forEach { n -> FilterChip(cur == n, { ImagenAIApp.prefs.genSteps = n }, { Text(stringResource(R.string.n_steps, n), maxLines = 1) }, enabled = !busy) }
                }
                Text(stringResource(R.string.seed_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // Resultado
                val cur = vm.current
                if (cur == null && busy) Box(Modifier.fillMaxWidth().aspectRatio(ASPECTS[vm.aspect].let { it.w / it.h.toFloat() }).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                if (cur != null) {
                    Box(Modifier.fillMaxWidth().aspectRatio(cur.bmp.width / cur.bmp.height.toFloat()).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewer = true }) {
                        Image(cur.bmp.asImageBitmap(), stringResource(R.string.generated_image), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        // La imagen anterior se queda visible mientras se genera la nueva, con un spinner encima.
                        if (busy) Box(Modifier.fillMaxSize().background(Color(0x66000000)), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
                        // Etiquetado de contenido generado con IA.
                        Surface(Modifier.align(Alignment.TopStart).padding(8.dp), shape = RoundedCornerShape(12.dp), color = Color(0x99000000)) {
                            Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, null, Modifier.size(14.dp), tint = Color.White)
                                Text(stringResource(R.string.ai_generated), Modifier.padding(start = 4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text("${stringResource(R.string.seed)}: ${cur.entry.seed}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (vm.results.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.results.size) { i ->
                            val r = vm.results[i]
                            Image(
                                r.bmp.asImageBitmap(), null,
                                Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                                    .border(if (i == vm.selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(10.dp))
                                    .clickable { vm.selected = i },
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ActionBtn(Icons.Default.Refresh, R.string.another_seed, !busy) { vm.regenerate() }
                        ActionBtn(Icons.Default.Edit, R.string.use_as_base, !busy) {
                            vm.baseForEditor()?.let { (b, m) -> editor.openBitmap(b, m); nav.push(Screen.Editor) }
                        }
                        ActionBtn(Icons.Default.Save, R.string.save, !busy) { saveDialog = true }
                        ActionBtn(Icons.Default.Share, R.string.share, !busy) { vm.share { ctx.startActivity(it) } }
                                    }
                }

                // Historial
                val hist = ImagenAIApp.history.items
                if (hist.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Section(R.string.history) }
                        TextButton({ confirmClear = true }) { Icon(Icons.Default.Delete, null, Modifier.size(18.dp)); Text(stringResource(R.string.history_clear), Modifier.padding(start = 4.dp), maxLines = 1) }
                    }
                    Text(stringResource(R.string.history_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(hist.toList(), key = { it.id }) { e -> HistThumb(e, onLong = { delEntry = e }) { vm.load(e) } }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            // Aviso centrado: a nivel de pantalla, no intercepta toques.
            AnimatedVisibility(toastShown, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
                val m = vm.msg
                if (m != null) Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f), shadowElevation = 10.dp, modifier = Modifier.padding(horizontal = 32.dp)) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary)
                        Text(if (m.arg != null) ctx.getString(m.res, m.arg) else ctx.getString(m.res), color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(onClick, enabled = enabled) { Icon(icon, stringResource(label)) }
}

/** Imagen a pantalla completa: pellizco = zoom, doble toque = ampliar/ajustar; prompt, semilla, compartir y cerrar abajo. */
@Composable
internal fun ImageViewer(r: com.dskmusic.imagenai.editor.GenResult, busy: Boolean, onShare: () -> Unit, onSave: () -> Unit, onReport: (() -> Unit)?, onReuse: (() -> Unit)?, onClose: () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var off by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        fun clamp(o: Offset, s: Float): Offset {
            val mx = size.width * (s - 1f) / 2f; val my = size.height * (s - 1f) / 2f
            return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
        }
        // El punto [at] (respecto al centro) se queda fijo al pasar de escala [scale] a [ns].
        fun zoomTo(ns: Float, at: Offset, pan: Offset) {
            val c = Offset(size.width / 2f, size.height / 2f); val cc = at - c
            val s2 = ns.coerceIn(1f, 8f)
            off = clamp(cc - (cc - off) * (s2 / scale) + pan, s2); scale = s2
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                r.bmp.asImageBitmap(), stringResource(R.string.generated_image),
                Modifier.fillMaxSize().onSizeChanged { size = it }
                    .pointerInput(Unit) { detectTransformGestures { centroid, pan, zoom, _ -> zoomTo(scale * zoom, centroid, pan) } }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { p -> if (scale > 1.01f) { scale = 1f; off = Offset.Zero } else zoomTo(3f, p, Offset.Zero) }) }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y },
                contentScale = ContentScale.Fit,
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(r.entry.prompt, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${stringResource(R.string.seed)}: ${r.entry.seed} · ${stringResource(R.string.ai_generated)}", color = Color(0xCCFFFFFF), style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalIconButton(onSave, enabled = !busy) { Icon(Icons.Default.Save, stringResource(R.string.save)) }
                    FilledTonalIconButton(onShare, enabled = !busy) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                    if (onReuse != null) FilledTonalIconButton(onReuse) { Icon(Icons.Default.AutoAwesome, stringResource(R.string.archive_reuse)) }
                    if (onReport != null) FilledTonalIconButton(onReport) { Icon(Icons.Default.Flag, stringResource(R.string.report)) }
                    Spacer(Modifier.weight(1f))
                    Button(onClose) { Icon(Icons.Default.Close, null, Modifier.size(18.dp)); Text(stringResource(R.string.close), Modifier.padding(start = 4.dp), maxLines = 1) }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HistThumb(e: GenEntry, onLong: () -> Unit, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(null, e.id) { value = withContext(Dispatchers.IO) { ImagenAIApp.history.load(e, 4) } }
    Box(Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).combinedClickable(onLongClick = onLong, onClick = onClick)) {
        bmp?.let { Image(it.asImageBitmap(), e.prompt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Info del modelo de generación y capacidades reales (1 paso, 512×512, sin guidance); enlace a Modelos si falta. */
@Composable
private fun ModelInfo(ready: Boolean, nav: Nav) {
    val mm = ImagenAIApp.models
    val def = mm.selected(Catalog.GEN) ?: return
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(def.name, Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (!ready) TextButton({ nav.push(Screen.Models) }) { Text(stringResource(R.string.model_not_downloaded_go), maxLines = 1) }
        }
    }
}

/** "Reportar contenido": abre el correo con los datos de la imagen (el usuario decide si lo envía). */
internal fun reportContent(ctx: android.content.Context, m: com.dskmusic.imagenai.editor.GenMeta) {
    val body = ctx.getString(R.string.report_body, m.prompt, m.seed.toString(), m.model)
    try {
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$DSK_MAIL")).putExtra(Intent.EXTRA_SUBJECT, ctx.getString(R.string.report_subject)).putExtra(Intent.EXTRA_TEXT, body),
                ctx.getString(R.string.report),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: Exception) { android.widget.Toast.makeText(ctx, DSK_MAIL, android.widget.Toast.LENGTH_LONG).show() }
}

/** Reporte dentro de la app (política de Google Play): borra la imagen y bloquea ese texto en este dispositivo, o lo envía por correo. */
@Composable
internal fun ReportDialog(vm: CreateViewModel, r: com.dskmusic.imagenai.editor.GenResult, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = { Text(stringResource(R.string.report_body_dlg)) },
        confirmButton = { Button({ onDismiss(); vm.reportAndRemove(r) }) { Text(stringResource(R.string.report_remove)) } },
        dismissButton = {
            Row {
                TextButton({ onDismiss(); reportContent(ctx, vm.metaOf(r)) }) { Text(stringResource(R.string.report_email), maxLines = 1) }
                TextButton(onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Selector de proporción: cada opción dibuja su forma (rectángulo proporcional) y debajo la relación. */
@Composable
private fun AspectPicker(sel: Int, enabled: Boolean, onSel: (Int) -> Unit) {
    val on = MaterialTheme.colorScheme.primary; val off = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ASPECTS.forEachIndexed { i, a ->
            val c = if (i == sel) on else off
            Surface(
                shape = RoundedCornerShape(12.dp), color = if (i == sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled) { onSel(i) },
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
                        val k = size.minDimension / maxOf(a.w, a.h)
                        val rw = a.w * k; val rh = a.h * k
                        drawRoundRect(c, androidx.compose.ui.geometry.Offset((size.width - rw) / 2, (size.height - rh) / 2), androidx.compose.ui.geometry.Size(rw, rh),
                            androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
                    }
                    Text(a.label, style = MaterialTheme.typography.labelMedium, color = c, maxLines = 1)
                }
            }
        }
    }
}
