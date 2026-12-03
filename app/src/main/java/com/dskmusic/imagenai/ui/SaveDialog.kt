package com.dskmusic.imagenai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.ai.Upscale
import com.dskmusic.imagenai.editor.ImageIO
import com.dskmusic.imagenai.editor.SaveOptions

/** Opciones al guardar: nombre, formato, calidad y ampliación con IA (2x / 4x). */
@Composable
fun SaveDialog(width: Int, height: Int, onDismiss: () -> Unit, onSave: (SaveOptions) -> Unit) {
    val p = ImagenAIApp.prefs
    var name by remember { mutableStateOf(ImageIO.defaultName()) }
    var format by remember { mutableIntStateOf(p.exportFormat) }
    var quality by remember { mutableIntStateOf(p.exportQuality) }
    var scale by remember { mutableIntStateOf(1) }
    val ext = listOf("png", "jpg", "webp")[format.coerceIn(0, 2)]
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.file_name)) },
                    suffix = { Text(".$ext") },
                )
                Text(stringResource(R.string.format), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("PNG", "JPEG", "WebP").forEachIndexed { i, l -> FilterChip(format == i, { format = i }, { Text(l) }) }
                }
                if (format != 0) LabeledSlider(stringResource(R.string.quality), quality.toFloat(), 50f..100f, "$quality %") { quality = it.toInt() }
                else Text(stringResource(R.string.png_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.upscale_ai), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 4).forEach { s ->
                        FilterChip(scale == s, { scale = s }, { Text(if (s == 1) "${width}×${height}" else "${s}× · ${width * s}×${height * s}") }, enabled = Upscale.allowed(width, height, s))
                    }
                }
                if (scale > 1) Text(stringResource(R.string.upscale_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button({
                p.exportFormat = format; p.exportQuality = quality
                onSave(SaveOptions(name, format, quality, scale))
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Devuelve la acción de guardar: en Android 9 o anterior pide antes el permiso de escritura (en 10+ no hace falta, se usa MediaStore).
 */
@Composable
fun rememberSaveAction(save: (SaveOptions) -> Unit): (SaveOptions) -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pending by remember { mutableStateOf<SaveOptions?>(null) }
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { pending?.let(save) }
    return { o ->
        if (android.os.Build.VERSION.SDK_INT < 29 && ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pending = o; perm.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else save(o)
    }
}
