package com.dskmusic.imagenai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.editor.Mode
import com.dskmusic.imagenai.editor.Tool

/** Solo icono; al mantenerlo pulsado se muestra su nombre en el centro de la imagen. */
@Composable
private fun ToolTile(vm: EditorViewModel, selected: Boolean, label: Int, icon: ImageVector, accent: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(if (accent) (if (selected) cs.tertiaryContainer else cs.tertiaryContainer.copy(alpha = 0.4f)) else if (selected) cs.primaryContainer else cs.surfaceContainerHigh)
            .pointerInput(Unit) { detectTapGestures(onTap = { onClick() }, onLongPress = { vm.hint(label) }) }
            .padding(horizontal = 11.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, stringResource(label), Modifier.size(24.dp), tint = if (accent) cs.tertiary else if (selected) cs.primary else cs.onSurfaceVariant) }
}

/** Slider compacto: etiqueta pequeña y pista más baja. */
@Composable
private fun CompactSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onActive: ((Boolean) -> Unit)? = null, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive), onValueChange = { onActive?.invoke(true); onChange(it) }, valueRange = range,
            onValueChangeFinished = { onActive?.invoke(false) },
            modifier = Modifier.layout { m, c ->
                val pl = m.measure(c); val cut = 16.dp.roundToPx()
                layout(pl.width, pl.height - cut) { pl.place(0, -cut / 2) }
            },
        )
    }
}

/** Interruptor de modo con dos mitades e iconos: Rellenar / Ampliar. */
@Composable
private fun ModeSwitch(vm: EditorViewModel, busy: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh).padding(3.dp)) {
        listOf(Triple(Mode.FILL, R.string.mode_fill, Icons.Default.AutoFixHigh), Triple(Mode.EXTEND, R.string.mode_extend, Icons.Default.AspectRatio)).forEach { (m, label, icon) ->
            val on = vm.mode == m
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) cs.primary else Color.Transparent)
                    .clickable(enabled = !busy) { vm.switchMode(m) }.padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint = if (on) cs.onPrimary else cs.onSurfaceVariant)
                Text(stringResource(label), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimary else cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TabSwitch(vm: EditorViewModel, busy: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh).padding(3.dp)) {
        listOf(false to R.string.tab_manual, true to R.string.tab_auto).forEach { (auto, label) ->
            val on = vm.tool.taps == auto
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) cs.secondaryContainer else Color.Transparent)
                    .clickable(enabled = !busy) { vm.showTab(auto) }.padding(vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant) }
        }
    }
}

@Composable
private fun OptionsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Hint(r: Int) = Text(stringResource(r), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Panel(vm: EditorViewModel, modifier: Modifier) {
    val busy = vm.busyRes != null
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column {
            Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)) { ModeSwitch(vm, busy) }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (vm.mode == Mode.FILL) FillContent(vm, busy) else ExtendContent(vm, busy)
                PromptCard(vm, busy)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** Prompt (opcional) y semilla: vacío = relleno coherente (MI-GAN/LaMa); con texto = generativo (SDXS). */
@Composable
private fun PromptCard(vm: EditorViewModel, busy: Boolean) {
    OptionsCard {
        OutlinedTextField(
            vm.prompt, { vm.prompt = it }, Modifier.fillMaxWidth(), minLines = 1, maxLines = 3, enabled = !busy,
            label = { Text(stringResource(R.string.fill_prompt)) },
        )
        Hint(if (vm.prompt.isBlank()) R.string.fill_prompt_empty_hint else R.string.fill_prompt_gen_hint)
        if (vm.prompt.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${stringResource(R.string.seed)}: ${vm.seed}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f), maxLines = 1)
            FilterChip(vm.seedLocked, { vm.seedLocked = !vm.seedLocked }, { Text(stringResource(R.string.seed_fixed), maxLines = 1) })
            IconButton({ vm.seed = (System.nanoTime() xor System.currentTimeMillis()).and(0xFFFFFFFFL); ImagenAIApp.prefs.lastSeed = vm.seed }, enabled = !busy, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Casino, stringResource(R.string.seed_random), Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun BrushControls(vm: EditorViewModel) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f)) { CompactSlider(stringResource(R.string.brush_size), vm.brush, 6f..120f, "${vm.brush.toInt()}", { vm.brushPreview = it }) { vm.brush = it } }
        Box(Modifier.weight(1f)) { CompactSlider(stringResource(R.string.hardness), vm.hardness, 0f..1f, "${(vm.hardness * 100).toInt()} %", { vm.brushPreview = it }) { vm.hardness = it } }
    }
}

@Composable
private fun ToolRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, content = content)

@Composable
private fun FillContent(vm: EditorViewModel, busy: Boolean) {
    TabSwitch(vm, busy)
    if (vm.tool.taps) AutoContent(vm, busy) else ManualContent(vm, busy)
}

@Composable
private fun ManualContent(vm: EditorViewModel, busy: Boolean) {
    ToolRow {
        ToolTile(vm, vm.tool == Tool.BRUSH, R.string.tool_brush, Icons.Default.Brush) { vm.selectTool(Tool.BRUSH) }
        ToolTile(vm, vm.tool == Tool.LASSO, R.string.tool_lasso, Icons.Default.Gesture) { vm.selectTool(Tool.LASSO) }
        ToolTile(vm, vm.tool == Tool.RECT, R.string.tool_rect, Icons.Default.CropSquare) { vm.selectTool(Tool.RECT) }
        ToolTile(vm, vm.tool == Tool.ERASER, R.string.tool_eraser, Icons.Default.Clear) { vm.selectTool(Tool.ERASER) }
        ToolTile(vm, vm.tool == Tool.REVERT, R.string.tool_revert, Icons.Default.Restore, accent = true) { vm.selectTool(Tool.REVERT) }
        ToolTile(vm, vm.tool == Tool.HAND, R.string.tool_hand, Icons.Default.PanTool) { vm.selectTool(Tool.HAND) }
    }
    if (vm.tool == Tool.BRUSH || vm.tool == Tool.ERASER || vm.tool == Tool.REVERT) BrushControls(vm)
    else Hint(if (vm.tool == Tool.HAND) R.string.hand_hint else R.string.shape_hint)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { CompactSlider(stringResource(R.string.expand_edge), vm.expandPx.toFloat(), 0f..30f, "${vm.expandPx} px") { vm.expandPx = it.toInt() } }
        MaskBtn(Icons.Default.InvertColors, R.string.invert, !busy) { vm.invertMask() }
        MaskBtn(Icons.Default.Add, R.string.grow, !busy) { vm.growMask(4) }
        MaskBtn(Icons.Default.Remove, R.string.shrink, !busy) { vm.growMask(-4) }
        MaskBtn(Icons.Default.Delete, R.string.clear_selection, !busy) { vm.clearMask() }
    }
}

@Composable
private fun MaskBtn(icon: ImageVector, label: Int, enabled: Boolean, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(38.dp), enabled = enabled) { Icon(icon, stringResource(label), Modifier.size(20.dp)) }

@Composable
private fun AutoContent(vm: EditorViewModel, busy: Boolean) {
    ToolRow { ToolTile(vm, vm.tool == Tool.TAP, R.string.tool_tap, Icons.Default.TouchApp) { vm.selectTool(Tool.TAP) } }
    Hint(R.string.tap_hint)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(vm.samPositive, { vm.samPositive = true }, { Text(stringResource(R.string.sam_positive), maxLines = 1) })
        FilterChip(!vm.samPositive, { vm.samPositive = false }, { Text(stringResource(R.string.sam_negative), maxLines = 1) })
        Spacer(Modifier.weight(1f))
        val on = vm.samPoints.isNotEmpty() && !busy
        IconButton({ vm.samReset() }, enabled = on) { Icon(Icons.Default.Refresh, stringResource(R.string.sam_reset)) }
        FilledIconButton({ vm.samDone() }, enabled = on) { Icon(Icons.Default.Check, stringResource(R.string.sam_done)) }
    }
}

/** Relaciones de aspecto (ancho/alto) para ampliar el lienzo. */
private val ratios = listOf("1:1" to 1f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "16:9" to 16f / 9f, "9:16" to 9f / 16f, "3:2" to 1.5f, "2:3" to 2f / 3f)

@Composable
private fun ExtendContent(vm: EditorViewModel, busy: Boolean) {
    OptionsCard {
        Hint(R.string.extend_hint)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            ratios.forEach { (label, r) -> FilterChip(false, { vm.extendToRatio(r) }, { Text(label, maxLines = 1) }, enabled = !busy) }
        }
        val sides = listOf(R.string.side_left, R.string.side_top, R.string.side_right, R.string.side_bottom)
        for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for (col in 0..1) {
                val side = row * 2 + col
                Box(Modifier.weight(1f)) {
                    CompactSlider(stringResource(sides[side]), vm.sidePct(side).toFloat(), 0f..100f, "${vm.sidePct(side)} %") { vm.setSide(side, it.toInt()) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (vm.ext.none) stringResource(R.string.extend_none) else stringResource(R.string.extend_result, vm.viewW, vm.viewH),
                Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
            )
            OutlinedButton({ vm.ext = com.dskmusic.imagenai.ai.Extend(0, 0, 0, 0) }, enabled = !busy && !vm.ext.none) { Text(stringResource(R.string.extend_reset), maxLines = 1) }
        }
    }
}

/** Acción principal, flotando sobre la imagen (la usa CanvasArea). */
@Composable
internal fun FloatingAction(vm: EditorViewModel, modifier: Modifier) {
    val busy = vm.busyRes != null
    val generative = vm.prompt.isNotBlank()
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.mode == Mode.FILL) {
            Button({ vm.fill() }, enabled = !busy) {
                Icon(if (generative) Icons.Default.AutoAwesome else Icons.Default.AutoFixHigh, null)
                Text(stringResource(if (generative) R.string.fill_gen_btn else R.string.fill_btn), Modifier.padding(start = 8.dp), maxLines = 1)
            }
        } else {
            Button({ vm.extend() }, enabled = !busy && !vm.ext.none) {
                Icon(if (generative) Icons.Default.AutoAwesome else Icons.Default.AspectRatio, null)
                Text(stringResource(R.string.extend_btn), Modifier.padding(start = 8.dp), maxLines = 1)
            }
        }
    }
}
