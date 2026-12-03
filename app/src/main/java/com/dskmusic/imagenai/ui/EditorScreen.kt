package com.dskmusic.imagenai.ui

import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.editor.Mode
import com.dskmusic.imagenai.editor.Tool
import kotlinx.coroutines.CoroutineScope

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(vm: EditorViewModel, nav: Nav, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val vt = remember { ViewTransform() }
    val scope = rememberCoroutineScope()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var menu by remember { mutableStateOf(false) }

    var toastShown by remember { mutableStateOf(false) }
    LaunchedEffect(vm.msg?.id) {
        if (vm.msg != null) { toastShown = true; kotlinx.coroutines.delay(2400); toastShown = false }
    }
    var saveDialog by remember { mutableStateOf(false) }
    var reportDlg by remember { mutableStateOf(false) }
    val doSave = rememberSaveAction { vm.save(it) }
    if (saveDialog) SaveDialog(vm.imgW, vm.imgH, { saveDialog = false }) { o -> saveDialog = false; doSave(o) }
    vm.needGroup?.let { g -> NeedModelDialog(g, { vm.needGroup = null; vm.cancelPending() }, { vm.needGroup = null; vm.cancelPending(); nav.push(Screen.Models) }, { vm.needGroup = null; vm.resumePending() }) }

    if (reportDlg) androidx.compose.material3.AlertDialog(
        onDismissRequest = { reportDlg = false },
        title = { Text(stringResource(R.string.report_title)) },
        text = { Text(stringResource(R.string.report_body_edit)) },
        confirmButton = { Button({ reportDlg = false; vm.reportGenerated() }) { Text(stringResource(R.string.report_block), maxLines = 1) } },
        dismissButton = {
            Row {
                TextButton({ reportDlg = false; vm.meta?.let { reportContent(ctx, it) } }) { Text(stringResource(R.string.report_email), maxLines = 1) }
                TextButton({ reportDlg = false }) { Text(stringResource(R.string.cancel)) }
            }
        },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppTitle(26.sp, showBy = false) },
                navigationIcon = { BackButton(onExit) },
                actions = {
                    if (vm.meta?.prompt?.isNotBlank() == true) IconButton({ reportDlg = true }) { Icon(Icons.Default.Flag, stringResource(R.string.report)) }
                    TextButton({ saveDialog = true }) { Text(stringResource(R.string.save).uppercase(), style = MaterialTheme.typography.titleMedium) }
                    IconButton({ vm.share { ctx.startActivity(it) } }) { Icon(Icons.Default.Share, stringResource(R.string.share)) }
                    IconButton({ nav.push(Screen.Help) }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.help)) }
                },
            )
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (vm.work == null) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (vm.loading) { CircularProgressIndicator(); Text(stringResource(R.string.loading), Modifier.padding(top = 12.dp)) }
                    else { Text(stringResource(R.string.err_decode)); TextButton(onExit) { Text(stringResource(R.string.back)) } }
                }
            } else if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    CanvasArea(vm, vt, scope, toastShown, Modifier.weight(1f).fillMaxHeight())
                    Panel(vm, Modifier.width(340.dp).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    // Con el teclado abierto el panel ocupa todo el espacio libre (el lienzo se oculta) para que el cuadro de texto se vea.
                    val kb = androidx.compose.foundation.layout.WindowInsets.isImeVisible
                    if (!kb) CanvasArea(vm, vt, scope, toastShown, Modifier.weight(1f).fillMaxWidth())
                    Panel(vm, if (kb) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth().heightIn(max = 300.dp))
                }
            }
        }
    }
}

@Composable
private fun CanvasArea(vm: EditorViewModel, vt: ViewTransform, scope: CoroutineScope, toastShown: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    Box(modifier.clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant)) {
        EditorCanvas(vm, vt, Modifier.fillMaxSize())
        // Se ocultan mientras se dibuja: ahí aparece la lupa.
        if (!vt.touching) Row(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
            IconButton({ vt.fitScreen(scope) }) { Icon(Icons.Default.FitScreen, stringResource(R.string.fit_screen)) }
            IconButton({ vt.actualPixels(scope) }) { Icon(Icons.Default.ZoomIn, stringResource(R.string.actual_pixels)) }
        }
        val chip = Modifier.size(36.dp).background(androidx.compose.ui.graphics.Color(0x99000000), androidx.compose.foundation.shape.CircleShape)
        // Cajas con clickable (no IconButton, que fuerza 48 dp): mismo tamaño que el botón de comparar.
        Row(Modifier.align(Alignment.BottomStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val busy = vm.busyRes != null
            listOf(Triple(Icons.AutoMirrored.Filled.Undo, R.string.undo, vm.canUndo), Triple(Icons.AutoMirrored.Filled.Redo, R.string.redo, vm.canRedo)).forEachIndexed { i, (ic, d, on) ->
                val en = on && !busy
                Box(chip.clickable(enabled = en) { if (i == 0) vm.undo() else vm.redo() }, contentAlignment = Alignment.Center) {
                    Icon(ic, stringResource(d), Modifier.size(20.dp), tint = androidx.compose.ui.graphics.Color.White.copy(alpha = if (en) 1f else 0.4f))
                }
            }
        }
        FloatingAction(vm, Modifier.align(Alignment.BottomCenter).padding(10.dp))
        // Mantener pulsado = ver la imagen original.
        Box(
            Modifier.align(Alignment.BottomEnd).padding(10.dp).then(chip).pointerInput(Unit) { detectTapGestures(onPress = { vm.comparing = true; tryAwaitRelease(); vm.comparing = false }) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Default.Compare, stringResource(R.string.compare), Modifier.size(20.dp), tint = androidx.compose.ui.graphics.Color.White) }
        vm.busyRes?.let { r ->
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x66000000)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(r), style = MaterialTheme.typography.titleSmall)
                        if (vm.progress > 0f) LinearProgressIndicator({ vm.progress }, Modifier.width(180.dp)) else LinearProgressIndicator(Modifier.width(180.dp))
                        OutlinedButton({ vm.cancelAi() }) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
        }
        run {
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


