package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.editor.CreateViewModel
import com.dskmusic.imagenai.editor.GenEntry
import com.dskmusic.imagenai.editor.GenResult
import com.dskmusic.imagenai.editor.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** Archivo de generaciones: todo el historial en cuadrícula, con orden, selección múltiple, borrado, visor, compartir y reporte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(vm: CreateViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val hist = ImagenAIApp.history
    val scope = rememberCoroutineScope()
    var sort by remember { mutableIntStateOf(0) }
    var sortMenu by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var selMode by remember { mutableStateOf(false) }
    val sel = remember { mutableStateListOf<Long>() }
    var viewing by remember { mutableStateOf<Int?>(null) }
    var target by remember { mutableStateOf<GenResult?>(null) }
    var saveDialog by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf<List<GenEntry>?>(null) }
    var delFromSel by remember { mutableStateOf(false) }
    val doSave = rememberSaveAction { o -> vm.save(o, target) }

    val items by remember {
        derivedStateOf {
            val l = hist.items.filter { query.isBlank() || it.name.contains(query.trim(), true) || it.prompt.contains(query.trim(), true) }
            when (sort) { 0 -> l.sortedByDescending { it.time }; 1 -> l.sortedBy { it.time }; else -> l.sortedBy { it.prompt.lowercase() } }
        }
    }
    fun exitSel() { selMode = false; sel.clear() }
    val prefs = ImagenAIApp.prefs
    fun metaFor(e: GenEntry, b: Bitmap) = if (prefs.saveMeta) vm.metaOf(GenResult(e, b)).toMap() else null
    /** Guardado múltiple simple: cada imagen con el formato y la calidad de Ajustes, sin ampliar. */
    fun saveSel() {
        val es = hist.items.filter { it.id in sel }
        scope.launch {
            val n = withContext(Dispatchers.IO) {
                var ok = 0
                for (e in es) { val b = hist.load(e) ?: continue; if (ImageIO.save(ctx, b, prefs.exportFormat, prefs.exportQuality, null, metaFor(e, b)) != null) ok++; b.recycle() }
                ok
            }
            android.widget.Toast.makeText(ctx, if (n > 0) ctx.getString(R.string.archive_saved_n, n) else ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
            exitSel()
        }
    }
    fun shareSel() {
        val es = hist.items.filter { it.id in sel }
        scope.launch {
            val i = withContext(Dispatchers.IO) { ImageIO.shareMany(ctx, es.size, prefs.exportFormat, prefs.exportQuality) { k -> hist.load(es[k])?.let { b -> b to metaFor(es[k], b) } } }
            if (i != null) { ctx.startActivity(i); exitSel() } else android.widget.Toast.makeText(ctx, ctx.getString(R.string.err_save), android.widget.Toast.LENGTH_LONG).show()
        }
    }
    // avisos y descarga del paquete de caras para "Mejorar caras" (el aviso de la tanda solo lo pintaba Crear)
    LaunchedEffect(vm.msg?.id) { vm.msg?.let { m -> android.widget.Toast.makeText(ctx, if (m.arg != null) ctx.getString(m.res, m.arg) else ctx.getString(m.res), android.widget.Toast.LENGTH_SHORT).show() } }
    vm.needGroup?.let { g ->
        NeedModelDialog(g, { vm.needGroup = null; vm.cancelPending() }, { vm.needGroup = null; vm.cancelPending(); nav.push(Screen.Models) }, { vm.needGroup = null; vm.resumePending() })
    }
    BackHandler(selMode) { exitSel() }
    BackHandler(searching && !selMode) { searching = false; query = "" }

    viewing?.let { idx ->
        if (items.isEmpty()) viewing = null else ImageViewer(
            items, idx, busy = vm.busyRes != null,
            onShare = { r ->
                scope.launch {
                    val md = if (ImagenAIApp.prefs.saveMeta) vm.metaOf(r).toMap() else null
                    val i = withContext(Dispatchers.IO) { ImageIO.shareIntent(ctx, r.bmp, ImagenAIApp.prefs.exportFormat, ImagenAIApp.prefs.exportQuality, md) }
                    if (i != null) ctx.startActivity(i)
                }
            },
            onSave = { r -> target = r; saveDialog = true },
            onReuse = { r -> viewing = null; vm.load(r.entry); nav.push(Screen.Create) },
            onRename = { e, n -> vm.rename(e, n) },
            onDelete = { e -> delFromSel = false; confirmDel = listOf(e) },
            onUndo = { vm.undoDelete() },
            onClose = { viewing = null },
            onFix = { r -> viewing = null; vm.fixFaces(r) },
        )
    }
    ConfirmDeleteImages(confirmDel, { confirmDel = null }) { es -> confirmDel = null; if (delFromSel) exitSel(); vm.delete(es) }
    if (saveDialog) SaveDialog(512, 512, { saveDialog = false }) { o -> saveDialog = false; doSave(o) }


    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching && !selMode) {
                        val fr = remember { androidx.compose.ui.focus.FocusRequester() }
                        androidx.compose.material3.OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(fr), singleLine = true, placeholder = { Text(stringResource(R.string.archive_search)) })
                        LaunchedEffect(Unit) { fr.requestFocus() }
                    } else Text(if (selMode) stringResource(R.string.archive_selected, sel.size) else stringResource(R.string.archive_title), maxLines = 1)
                },
                navigationIcon = { if (selMode) IconButton({ exitSel() }) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) } else BackButton { nav.pop() } },
                actions = {
                    if (selMode) {
                        IconButton({ if (sel.size == items.size) sel.clear() else { sel.clear(); sel.addAll(items.map { it.id }) } }) { Icon(Icons.Default.SelectAll, stringResource(R.string.archive_select_all)) }
                        IconButton({ saveSel() }, enabled = sel.isNotEmpty()) { Icon(Icons.Default.Save, stringResource(R.string.save)) }
                        IconButton({ shareSel() }, enabled = sel.isNotEmpty()) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                        IconButton({ delFromSel = true; confirmDel = hist.items.filter { it.id in sel } }, enabled = sel.isNotEmpty()) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    } else {
                        Box {
                            IconButton({ sortMenu = true }) { Icon(Icons.Default.SwapVert, stringResource(R.string.archive_sort)) }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                listOf(R.string.archive_sort_new, R.string.archive_sort_old, R.string.archive_sort_prompt).forEachIndexed { i, r ->
                                    DropdownMenuItem(
                                        { Text(stringResource(r), color = if (sort == i) MaterialTheme.colorScheme.primary else Color.Unspecified) },
                                        { sort = i; sortMenu = false },
                                    )
                                }
                            }
                        }
                        IconButton({ if (searching) query = ""; searching = !searching }) { Icon(if (searching) Icons.Default.Close else Icons.Default.Search, stringResource(R.string.archive_search)) }
                        IconButton({ selMode = true }, enabled = items.isNotEmpty()) { Icon(Icons.Default.Checklist, stringResource(R.string.archive_select)) }
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.archive_empty_body), Modifier.padding(32.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Text(stringResource(R.string.archive_count, items.size), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items, key = { it.id }) { e ->
                        ArchiveThumb(e, selMode, e.id in sel,
                            onLong = { selMode = true; if (e.id !in sel) sel.add(e.id) },
                            onClick = {
                                if (selMode) { if (e.id in sel) sel.remove(e.id) else sel.add(e.id) }
                                else viewing = items.indexOf(e)
                            })
                    }
                }
            }
        }
        UndoBar(Modifier.align(Alignment.BottomCenter)) { vm.undoDelete() }
        vm.busyRes?.let { r ->
            androidx.compose.material3.Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), tonalElevation = 6.dp) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(r), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (vm.progress > 0f) androidx.compose.material3.LinearProgressIndicator({ vm.progress }, Modifier.weight(1f)) else androidx.compose.material3.LinearProgressIndicator(Modifier.weight(1f))
                        androidx.compose.material3.OutlinedButton({ vm.cancel() }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArchiveThumb(e: GenEntry, selMode: Boolean, selected: Boolean, onLong: () -> Unit, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(null, e.id) { value = withContext(Dispatchers.IO) { ImagenAIApp.history.load(e, 2) } }
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(cs.surfaceVariant)
            .then(if (selected) Modifier.border(3.dp, cs.primary, RoundedCornerShape(12.dp)) else Modifier)
            .combinedClickable(onLongClick = onLong, onClick = onClick),
    ) {
        bmp?.let { Image(it.asImageBitmap(), e.prompt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        if (selMode) Icon(
            Icons.Default.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp),
            tint = if (selected) cs.primary else Color.White.copy(alpha = 0.55f),
        )
    }
}
