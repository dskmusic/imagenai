package com.dskmusic.imagenai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.InvertColors
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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

@Composable
private fun Header(vm: EditorViewModel, busy: Boolean) {
    val cs = MaterialTheme.colorScheme
    val bgOn = vm.mode == Mode.BG
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainerHigh).padding(3.dp)) {
            listOf(false to R.string.tab_manual, true to R.string.tab_auto).forEach { (auto, label) ->
                val on = !bgOn && vm.tool.taps == auto
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(if (on) cs.primary else Color.Transparent)
                        .clickable(enabled = !busy) { vm.showTab(auto) }.padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = if (on) cs.onPrimary else cs.onSurfaceVariant) }
            }
        }
        FilterChip(bgOn, { if (!busy) vm.switchMode(if (bgOn) Mode.REMOVE else Mode.BG) }, { Text(stringResource(R.string.chip_remove_bg), maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Layers, null, Modifier.size(18.dp)) })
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
private fun SmallBtn(icon: ImageVector?, label: Int, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp))
        Text(stringResource(label), Modifier.padding(start = if (icon != null) 4.dp else 0.dp), maxLines = 1)
    }
}

@Composable
internal fun Panel(vm: EditorViewModel, pickBg: () -> Unit, modifier: Modifier) {
    val busy = vm.busyRes != null
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column {
            Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)) { Header(vm, busy) }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (vm.mode == Mode.REMOVE) RemoveContent(vm, busy) else BgContent(vm, busy, pickBg)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun BrushControls(vm: EditorViewModel) {
    CompactSlider(stringResource(R.string.brush_size), vm.brush, 6f..120f, "${vm.brush.toInt()}", { vm.brushPreview = it }) { vm.brush = it }
    CompactSlider(stringResource(R.string.hardness), vm.hardness, 0f..1f, "${(vm.hardness * 100).toInt()} %", { vm.brushPreview = it }) { vm.hardness = it }
}

@Composable
private fun RemoveContent(vm: EditorViewModel, busy: Boolean) {
    if (vm.tool.taps) AutoContent(vm, busy) else ManualContent(vm, busy)
}

@Composable
private fun ToolRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, content = content)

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
    if (vm.tool == Tool.BRUSH || vm.tool == Tool.ERASER || vm.tool == Tool.REVERT) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f)) { CompactSlider(stringResource(R.string.brush_size), vm.brush, 6f..120f, "${vm.brush.toInt()}", { vm.brushPreview = it }) { vm.brush = it } }
        Box(Modifier.weight(1f)) { CompactSlider(stringResource(R.string.hardness), vm.hardness, 0f..1f, "${(vm.hardness * 100).toInt()} %", { vm.brushPreview = it }) { vm.hardness = it } }
    } else Hint(if (vm.tool == Tool.HAND) R.string.hand_hint else R.string.shape_hint)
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
    ToolRow {
        ToolTile(vm, vm.tool == Tool.TAP, R.string.tool_tap, Icons.Default.TouchApp) { vm.selectTool(Tool.TAP) }
        ToolTile(vm, vm.tool == Tool.OBJECTS, R.string.tool_objects, Icons.Default.Category) { vm.selectTool(Tool.OBJECTS) }
        ToolTile(vm, vm.tool == Tool.TEXT, R.string.tool_text, Icons.Default.TextFields) { vm.selectTool(Tool.TEXT) }
    }
    if (vm.tool == Tool.TAP) {
        Hint(R.string.tap_hint)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(vm.samPositive, { vm.samPositive = true }, { Text(stringResource(R.string.sam_positive), maxLines = 1) })
            FilterChip(!vm.samPositive, { vm.samPositive = false }, { Text(stringResource(R.string.sam_negative), maxLines = 1) })
            Spacer(Modifier.weight(1f))
            val on = vm.samPoints.isNotEmpty() && !busy
            IconButton({ vm.samReset() }, enabled = on) { Icon(Icons.Default.Refresh, stringResource(R.string.sam_reset)) }
            FilledIconButton({ vm.samDone() }, enabled = on) { Icon(Icons.Default.Check, stringResource(R.string.sam_done)) }
        }
    } else {
        val isText = vm.tool == Tool.TEXT
        Hint(if (isText) R.string.text_hint else R.string.objects_hint)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton({ if (isText) vm.detectText() else vm.detectObjects() }, Modifier.weight(1f), enabled = !busy) {
                Text(stringResource(if (isText) R.string.detect_text else R.string.detect_objects), maxLines = 1)
            }
            if (vm.boxes.isNotEmpty() && vm.boxesKind == vm.tool) {
                TextButton({ vm.setAllBoxes(true) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.select_all), maxLines = 1) }
                TextButton({ vm.setAllBoxes(false) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.select_none), maxLines = 1) }
                IconButton({ vm.boxesToMask(false) }, enabled = !busy) { Icon(Icons.Default.Add, stringResource(R.string.add_to_selection)) }
            }
        }
    }
}

/** Acción principal, flotando sobre la imagen (la usa CanvasArea). */
@Composable
internal fun FloatingAction(vm: EditorViewModel, modifier: Modifier) {
    val busy = vm.busyRes != null
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (vm.mode == Mode.REMOVE) {
            Button({ vm.removeSelection() }, enabled = !busy) { Icon(Icons.Default.AutoFixHigh, null); Text(stringResource(R.string.remove_btn), Modifier.padding(start = 8.dp)) }
        } else if (vm.matteRev >= 0 && vm.matte == null) {
            Button({ vm.removeBackground() }, enabled = !busy) { Icon(Icons.Default.AutoFixHigh, null); Text(stringResource(R.string.detect_short), Modifier.padding(start = 8.dp)) }
        } else {
            OutlinedButton({ vm.discardMatte() }, enabled = !busy) { Text(stringResource(R.string.bg_discard)) }
            Button({ vm.applyBackground() }, enabled = !busy) { Icon(Icons.Default.Check, null); Text(stringResource(R.string.bg_apply), Modifier.padding(start = 8.dp)) }
        }
    }
}

@Composable
private fun BgContent(vm: EditorViewModel, busy: Boolean, pickBg: () -> Unit) {
    val matteRev = vm.matteRev   // el panel reacciona al aparecer/desaparecer el recorte
    if (matteRev >= 0 && vm.matte == null) {
        OptionsCard {
            Hint(R.string.bg_hint)
            OutlinedButton({ vm.matteFromSelection() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.bg_from_selection)) }
        }
        return
    }
    ToolRow {
        ToolTile(vm, vm.tool == Tool.HAND, R.string.tool_hand, Icons.Default.PanTool) { vm.selectTool(Tool.HAND) }
        ToolTile(vm, vm.tool == Tool.RESTORE, R.string.tool_restore, Icons.Default.Brush) { vm.selectTool(Tool.RESTORE) }
        ToolTile(vm, vm.tool == Tool.ERASE_BG, R.string.tool_erase_bg, Icons.Default.Clear) { vm.selectTool(Tool.ERASE_BG) }
    }
    if (vm.tool == Tool.RESTORE || vm.tool == Tool.ERASE_BG) OptionsCard { BrushControls(vm) }
    OptionsCard {
        CompactSlider(stringResource(R.string.bg_edge_shift), vm.edgeShift.toFloat(), -12f..12f, "${vm.edgeShift} px") { vm.edgeShift = it.toInt() }
        CompactSlider(stringResource(R.string.bg_edge_feather), vm.edgeFeather.toFloat(), 0f..12f, "${vm.edgeFeather} px") { vm.edgeFeather = it.toInt() }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallBtn(null, R.string.bg_apply_edge, !busy) { vm.applyEdge() }
            SmallBtn(null, R.string.invert, !busy) { vm.invertMatte() }
        }
    }
    OptionsCard {
        val kinds = listOf(R.string.bg_transparent, R.string.bg_color, R.string.bg_gradient, R.string.bg_blur, R.string.bg_image)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            kinds.forEachIndexed { i, r -> FilterChip(vm.bg.kind == i, { if (i == 4 && vm.bg.image == null) pickBg() else vm.bg = vm.bg.copy(kind = i) }, { Text(stringResource(r)) }) }
        }
        when (vm.bg.kind) {
            1 -> ColorField(stringResource(R.string.color_1), vm.bg.color1) { vm.bg = vm.bg.copy(color1 = it) }
            2 -> { ColorField(stringResource(R.string.color_1), vm.bg.color1) { vm.bg = vm.bg.copy(color1 = it) }; ColorField(stringResource(R.string.color_2), vm.bg.color2) { vm.bg = vm.bg.copy(color2 = it) } }
            3 -> CompactSlider(stringResource(R.string.blur_amount), vm.bg.blur.toFloat(), 4f..48f, "${vm.bg.blur}") { vm.bg = vm.bg.copy(blur = it.toInt()) }
            4 -> OutlinedButton(pickBg, Modifier.fillMaxWidth()) { Text(stringResource(R.string.bg_pick_image)) }
        }
    }
}
