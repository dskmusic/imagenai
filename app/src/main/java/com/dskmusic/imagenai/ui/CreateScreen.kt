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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Button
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

    val repCur = vm.current
    if (reportDlg && repCur != null) AlertDialog(
        onDismissRequest = { reportDlg = false },
        title = { Text(stringResource(R.string.report_title)) },
        text = { Text(stringResource(R.string.report_body_dlg)) },
        confirmButton = { Button({ reportDlg = false; vm.reportAndRemove(repCur) }) { Text(stringResource(R.string.report_remove)) } },
        dismissButton = {
            Row {
                TextButton({ reportDlg = false; reportContent(ctx, vm.metaOf(repCur)) }) { Text(stringResource(R.string.report_email), maxLines = 1) }
                TextButton({ reportDlg = false }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )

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
                Text(stringResource(R.string.seed_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // Resultado
                val cur = vm.current
                if (cur != null) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Image(cur.bmp.asImageBitmap(), stringResource(R.string.generated_image), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionBtn(Icons.Default.Refresh, R.string.another_seed, !busy) { vm.regenerate() }
                        ActionBtn(Icons.Default.Edit, R.string.use_as_base, !busy) {
                            vm.baseForEditor()?.let { (b, m) -> editor.openBitmap(b, m); nav.push(Screen.Editor) }
                        }
                        ActionBtn(Icons.Default.Save, R.string.save, !busy) { saveDialog = true }
                        ActionBtn(Icons.Default.Share, R.string.share, !busy) { vm.share { ctx.startActivity(it) } }
                        ActionBtn(Icons.Default.Flag, R.string.report, true) { reportDlg = true }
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
                        items(hist.toList(), key = { it.id }) { e -> HistThumb(e) { vm.load(e) } }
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
    OutlinedButton(onClick, enabled = enabled) {
        Icon(icon, null, Modifier.size(18.dp))
        Text(stringResource(label), Modifier.padding(start = 4.dp), maxLines = 1)
    }
}

@Composable
private fun HistThumb(e: GenEntry, onClick: () -> Unit) {
    val bmp by produceState<Bitmap?>(null, e.id) { value = withContext(Dispatchers.IO) { ImagenAIApp.history.load(e, 4) } }
    Box(Modifier.size(84.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick)) {
        bmp?.let { Image(it.asImageBitmap(), e.prompt, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** Info del modelo de generación y capacidades reales (1 paso, 512×512, sin guidance); enlace a Modelos si falta. */
@Composable
private fun ModelInfo(ready: Boolean, nav: Nav) {
    val mm = ImagenAIApp.models
    val def = mm.selected(Catalog.GEN) ?: return
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${def.name} · 512×512 · ${stringResource(R.string.one_step)}", style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.model_caps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
