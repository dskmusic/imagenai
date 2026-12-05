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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlinx.coroutines.launch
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.dskmusic.imagenai.editor.CreateViewModel
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.editor.GenEntry
import com.dskmusic.imagenai.editor.GenResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Pantalla "Crear imagen": texto → imagen con SDXS (1 paso, 512×512). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CreateScreen(vm: CreateViewModel, editor: EditorViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    var saveDialog by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf<List<GenEntry>?>(null) }
    val doSave = rememberSaveAction { vm.save(it) }
    var pickFace by remember { mutableStateOf(false) }
    var renameDlg by remember { mutableStateOf(false) }
    // Semilla nueva cada vez que se entra en Crear, salvo que esté fijada
    LaunchedEffect(Unit) { if (!vm.seedLocked && vm.busyRes == null) vm.randomizeSeed() }
    val histState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Al llegar imágenes nuevas, el historial vuelve al principio (donde están las nuevas)
    LaunchedEffect(ImagenAIApp.history.items.firstOrNull()?.id) { histState.animateScrollToItem(0) }
    if (renameDlg) vm.current?.let { c -> RenameDialog(c.entry.name, { renameDlg = false }) { vm.rename(c.entry, it); renameDlg = false } }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var resultY by remember { mutableStateOf(0) }
    /** Genera y baja hasta la zona del resultado. */
    val go = { vm.generate(); scope.launch { scroll.animateScrollTo(resultY) }; Unit }
    if (pickFace) FacePickerDialog(
        selected = ImagenAIApp.prefs.createFace,
        onPick = { ImagenAIApp.prefs.createFace = it; pickFace = false },
        onManage = { pickFace = false; nav.push(Screen.FaceManager) },
        onDismiss = { pickFace = false },
    )

    var toastShown by remember { mutableStateOf(false) }
    LaunchedEffect(vm.msg?.id) { if (vm.msg != null) { toastShown = true; delay(2400); toastShown = false } }

    ConfirmDeleteImages(confirmDel, { confirmDel = null }) { es -> confirmDel = null; vm.delete(es) }
    if (saveDialog) SaveDialog(512, 512, { saveDialog = false }) { o -> saveDialog = false; doSave(o) }
    vm.needGroup?.let { g ->
        NeedModelDialog(g, { vm.needGroup = null; vm.cancelPending() }, { vm.needGroup = null; vm.cancelPending(); nav.push(Screen.Models) }, { vm.needGroup = null; vm.resumePending() })
    }

    vm.errorReport?.let { rep ->
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { vm.errorReport = null },
            title = { Text(stringResource(R.string.err_report_title)) },
            text = {
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                    androidx.compose.foundation.text.selection.SelectionContainer { Text(rep, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)) }
                }
            },
            confirmButton = { Button({ clipboard.setText(androidx.compose.ui.text.AnnotatedString(rep)) }) { Text(stringResource(R.string.copy)) } },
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


    if (viewer) {
        if (vm.results.isEmpty()) viewer = false
        else ImageViewer(
            vm.results.map { it.entry }, vm.selected, busy = vm.busyRes != null,
            onShare = { r -> vm.selected = vm.results.indexOfFirst { it.entry.id == r.entry.id }.coerceAtLeast(0); vm.share { ctx.startActivity(it) } },
            onSave = { r -> vm.selected = vm.results.indexOfFirst { it.entry.id == r.entry.id }.coerceAtLeast(0); saveDialog = true },
            onReuse = null, onRename = { e, n -> vm.rename(e, n) }, onDelete = { e -> confirmDel = listOf(e) }, onUndo = { vm.undoDelete() }, onClose = { viewer = false },
            onFix = { r -> viewer = false; vm.fixFaces(r) },
        )
    }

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
                        Button({ go() }, Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.AutoAwesome, null)
                            Text(stringResource(R.string.generate), Modifier.padding(start = 8.dp), maxLines = 1)
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp).hintedScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Los tres botones van encima del campo (no lo agrandan): arriba borrar, en el centro mejorar y abajo aleatorio.
                Box {
                    OutlinedTextField(
                        vm.prompt, { vm.prompt = it }, Modifier.fillMaxWidth(), minLines = 6, maxLines = 9,
                        label = { Text(stringResource(R.string.prompt)) }, placeholder = { Text(stringResource(R.string.prompt_hint)) },
                        enabled = !busy && !vm.inspiring,
                        trailingIcon = { androidx.compose.foundation.layout.Spacer(Modifier.width(40.dp)) },   // hueco para los botones
                    )
                    Column(Modifier.matchParentSize().padding(top = 10.dp, bottom = 8.dp, end = 8.dp), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {   // matchParentSize: dentro del scroll fillMaxHeight no tiene altura máxima y los botones se juntaban
                            HelpIconBtn(Icons.Default.Close, stringResource(R.string.magic_clear), stringResource(R.string.magic_help_clear_t), stringResource(R.string.magic_help_clear_b), !busy && !vm.inspiring && vm.prompt.isNotEmpty()) { vm.prompt = "" }
                            HelpIconBtn(Icons.Default.AutoAwesome, stringResource(R.string.magic_prompt), stringResource(R.string.magic_help_improve_t), stringResource(R.string.magic_help_improve_b), !busy && !vm.inspiring && vm.prompt.isNotBlank(), spinning = vm.inspiring && !vm.inspiringRandom) { vm.inspire() }
                            HelpIconBtn(Icons.Default.Shuffle, stringResource(R.string.magic_random), stringResource(R.string.magic_help_random_t), stringResource(R.string.magic_help_random_b), !busy && !vm.inspiring, spinning = vm.inspiring && vm.inspiringRandom) { vm.inspire(random = true) }
                    }
                }
                ModelInfo(mm.selected(Catalog.GEN)?.let { mm.isReady(it.id) } ?: false, nav)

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

                // Cambiar la cara de lo generado por una cara guardada (generar → cambiar → restaurar)
                val faceOn = ImagenAIApp.faces.get(ImagenAIApp.prefs.createFace)
                if (mm.isReady("faceswap")) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    FilterChip(faceOn != null, { pickFace = true }, { Text(faceOn?.let { stringResource(R.string.cr_face_with, it.name) } ?: stringResource(R.string.cr_face), maxLines = 1) },
                        enabled = !busy, leadingIcon = { Icon(Icons.Default.Face, null, Modifier.size(18.dp)) })
                    if (faceOn != null) FilterChip(false, { ImagenAIApp.prefs.createFace = "" }, { Text(stringResource(R.string.cr_face_off), maxLines = 1) }, enabled = !busy)
                }

                // Resultado
                Spacer(Modifier.onGloballyPositioned { resultY = it.positionInParent().y.toInt() })
                val cur = vm.current
                GenStage(busy && cur == null, vm.progress) { if (cur != null) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewer = true }) {
                        Image(cur.bmp.asImageBitmap(), stringResource(R.string.generated_image), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    Text("${stringResource(R.string.seed)}: ${cur.entry.seed}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (vm.results.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vm.results.size) { i ->
                            val r = vm.results[i]
                            Image(
                                r.bmp.asImageBitmap(), null,
                                Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                                    .border(if (i == vm.selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(10.dp))
                                    .combinedClickable(onLongClick = { confirmDel = listOf(r.entry) }, onClick = { vm.selected = i }),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ActionBtn(Icons.Default.Refresh, R.string.another_seed, !busy) { vm.regenerate() }
                        ActionBtn(Icons.Default.Edit, R.string.use_as_base, !busy) {
                            vm.baseForEditor()?.let { (b, m) -> editor.openBitmap(b, m); nav.push(Screen.Editor) }
                        }
                        ActionBtn(Icons.Default.DriveFileRenameOutline, R.string.fm_rename, true) { renameDlg = true }
                        ActionBtn(Icons.Default.Save, R.string.save, !busy) { saveDialog = true }
                        ActionBtn(Icons.Default.Share, R.string.share, !busy) { vm.share { ctx.startActivity(it) } }
                                    }
                }
                }

                // Historial
                val hist = ImagenAIApp.history.items
                if (hist.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Section(R.string.history) }
                    }
                    Text(stringResource(R.string.history_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyRow(state = histState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(hist.toList(), key = { it.id }) { e -> HistThumb(e, onLong = { confirmDel = listOf(e) }) { vm.load(e) } }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            UndoBar(Modifier.align(Alignment.BottomCenter)) { vm.undoDelete() }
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

/**
 * Imágenes a pantalla completa: se pasa de una a otra con el gesto de deslizar; pellizco = zoom, doble toque = ampliar/ajustar
 * (con zoom, arrastrar mueve la imagen en vez de cambiar de página). Prompt, semilla, guardar, compartir y cerrar abajo.
 */
@Composable
internal fun ImageViewer(
    entries: List<GenEntry>, start: Int, busy: Boolean,
    onShare: (GenResult) -> Unit, onSave: (GenResult) -> Unit, onReuse: ((GenResult) -> Unit)?, onRename: (GenEntry, String) -> Unit, onDelete: (GenEntry) -> Unit, onUndo: () -> Unit, onClose: () -> Unit, onFix: ((GenResult) -> Unit)? = null,
) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = androidx.compose.foundation.pager.rememberPagerState(start.coerceIn(0, (entries.size - 1).coerceAtLeast(0))) { entries.size }
        var scale by remember { mutableFloatStateOf(1f) }
        var off by remember { mutableStateOf(Offset.Zero) }
        var size by remember { mutableStateOf(IntSize.Zero) }
        var cur by remember { mutableStateOf<GenResult?>(null) }
        var renaming by remember { mutableStateOf(false) }
        var barH by remember { mutableIntStateOf(0) }   // alto de la barra inferior: la imagen se centra en lo que queda encima
        val density = androidx.compose.ui.platform.LocalDensity.current
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        val vctx = LocalContext.current
        fun copy(text: String, msg: Int) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)); android.widget.Toast.makeText(vctx, vctx.getString(msg), android.widget.Toast.LENGTH_SHORT).show() }
        LaunchedEffect(pager.currentPage) { scale = 1f; off = Offset.Zero }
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
            androidx.compose.foundation.pager.HorizontalPager(pager, Modifier.fillMaxSize().statusBarsPadding().padding(bottom = with(density) { barH.toDp() }), userScrollEnabled = scale <= 1.01f, key = { entries[it].id }) { page ->
                val e = entries[page]
                val bmp by produceState<Bitmap?>(null, e.id) { value = withContext(Dispatchers.IO) { ImagenAIApp.history.load(e) } }
                val here = page == pager.currentPage
                LaunchedEffect(bmp, here) { if (here) bmp?.let { cur = GenResult(e, it) } }
                bmp?.let {
                    Image(
                        it.asImageBitmap(), stringResource(R.string.generated_image),
                        Modifier.fillMaxSize().onSizeChanged { s -> if (here) size = s }
                            .pointerInput(here) {
                                // Solo se consume con 2 dedos o con zoom: con 1 dedo y sin zoom el gesto es del pager
                                awaitPointerEventScope {
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        if (here && (ev.changes.size > 1 || scale > 1.01f)) {
                                            val z = ev.calculateZoom(); val pan = ev.calculatePan()
                                            if (z != 1f || pan != Offset.Zero) { zoomTo(scale * z, ev.calculateCentroid(), pan); ev.changes.forEach { c -> c.consume() } }
                                        }
                                    }
                                }
                            }
                            .pointerInput(here) { detectTapGestures(onDoubleTap = { p -> if (here) { if (scale > 1.01f) { scale = 1f; off = Offset.Zero } else zoomTo(3f, p, Offset.Zero) } }) }
                            .graphicsLayer { if (here) { scaleX = scale; scaleY = scale; translationX = off.x; translationY = off.y } },
                        contentScale = ContentScale.Fit,
                    )
                } ?: Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
            }
            UndoBar(Modifier.align(Alignment.BottomCenter).padding(bottom = 150.dp), onUndo)
            val e = entries.getOrNull(pager.currentPage)
            if (e != null) Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().onSizeChanged { barH = it.height }.background(Color(0x99000000)).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (renaming) RenameDialog(e.name, { renaming = false }) { onRename(e, it); renaming = false }
                Text(if (e.name.isEmpty()) e.prompt else "${e.name} - ${e.prompt}", color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.clickable { copy(e.prompt, R.string.copied_prompt) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val sm = MaterialTheme.typography.labelMedium; val sc = Color(0xCCFFFFFF)
                    Text("${pager.currentPage + 1}/${entries.size} · ", color = sc, style = sm)
                    Text("${stringResource(R.string.seed)}: ${e.seed}", color = Color.White, style = sm, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { copy(e.seed.toString(), R.string.copied_seed) })
                    Text("${if (e.ms > 0) " · %.1f s".format(e.ms / 1000f) else ""}${if (e.vae >= 0) " · " + stringResource(if (e.vae == 1) R.string.vae_full_label else R.string.vae_fast_label) else ""}", color = sc, style = sm, maxLines = 1)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val r = cur?.takeIf { it.entry.id == e.id }
                    FilledTonalIconButton({ r?.let(onSave) }, enabled = !busy && r != null) { Icon(Icons.Default.Save, stringResource(R.string.save)) }
                    FilledTonalIconButton({ r?.let(onShare) }, enabled = !busy && r != null) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                    if (onFix != null) FilledTonalIconButton({ r?.let(onFix) }, enabled = !busy && r != null) { Icon(Icons.Default.Face, stringResource(R.string.fix_faces_now)) }
                    FilledTonalIconButton({ renaming = true }) { Icon(Icons.Default.DriveFileRenameOutline, stringResource(R.string.fm_rename)) }
                    if (onReuse != null) FilledTonalIconButton({ r?.let(onReuse) }, enabled = r != null) { Icon(Icons.Default.AutoAwesome, stringResource(R.string.archive_reuse)) }
                    Spacer(Modifier.weight(1f))
                    FilledTonalIconButton({ onDelete(e) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    FilledTonalIconButton(onClose) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
                }
            }
        }
    }
}

/** Diálogo para poner o cambiar el nombre de una imagen (vacío = sin nombre). */
@Composable
internal fun RenameDialog(initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var t by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fm_rename)) },
        text = { OutlinedTextField(t, { t = it.take(60) }, singleLine = true, label = { Text(stringResource(R.string.fm_name)) }) },
        confirmButton = { Button({ onOk(t) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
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
    var pick by remember { mutableStateOf(false) }
    // tocar la etiqueta abre la lista de modelos de generación para elegir uno
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { pick = true }) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Text(def.name, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            if (!ready) TextButton({ nav.push(Screen.Models) }) { Text(stringResource(R.string.model_not_downloaded_go), maxLines = 1) }
        }
    }
    if (pick) AlertDialog(
        { pick = false },
        title = { Text(stringResource(R.string.model_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                mm.variants(Catalog.GEN).forEach { v ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { ImagenAIApp.prefs.setModel(Catalog.GEN, v.id); pick = false }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.RadioButton(v.id == def.id, null)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("${v.name} · ${stringResource(tierLabel(v.tier))}", style = MaterialTheme.typography.titleSmall)
                            Text("${sizeText(v.totalSize)} · ${stringResource(if (mm.isReady(v.id)) R.string.model_ready else R.string.model_pick_missing)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton({ pick = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Botón pequeño con pulsación larga: muestra en el centro una explicación de lo que hace (también si está desactivado). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HelpIconBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, desc: String, title: String, body: String, enabled: Boolean, spinning: Boolean = false, onClick: () -> Unit) {
    var help by remember { mutableStateOf(false) }
    Box(Modifier.size(34.dp).clip(RoundedCornerShape(50)).combinedClickable(onLongClick = { help = true }, onClick = { if (enabled) onClick() }), contentAlignment = Alignment.Center) {
        if (spinning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(icon, desc, Modifier.size(22.dp), tint = androidx.compose.material3.LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.38f))
    }
    if (help) AlertDialog(
        { help = false },
        icon = { Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary) },
        title = { Text(title, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
        text = { Text(body, textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
        confirmButton = { TextButton({ help = false }) { Text(stringResource(R.string.magic_help_ok)) } },
    )
}
