package com.dskmusic.imagenai.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.editor.GenEntry
import kotlinx.coroutines.delay

/** Confirmación antes de borrar imágenes: tras aceptar sigue saliendo el aviso de deshacer ([UndoBar]). Con [pending] == null no se muestra. */
@Composable
fun ConfirmDeleteImages(pending: List<GenEntry>?, onDismiss: () -> Unit, onOk: (List<GenEntry>) -> Unit) {
    val es = pending?.takeIf { it.isNotEmpty() } ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (es.size == 1) stringResource(R.string.delete_image_title) else stringResource(R.string.delete_images_title, es.size)) },
        text = { Text(stringResource(R.string.delete_images_body)) },
        confirmButton = { Button({ onOk(es) }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Aviso discreto "Imagen borrada · Deshacer" tras un borrado. A los 5 s se borra de verdad; [onUndo] devuelve la imagen.
 * Se pone en cada pantalla (y en el visor, que es una ventana aparte) y todas leen el mismo borrado pendiente.
 */
@Composable
fun UndoBar(modifier: Modifier, onUndo: () -> Unit) {
    val p = ImagenAIApp.history.pending ?: return
    LaunchedEffect(p.token) { delay(5000); ImagenAIApp.history.commit(p.token) }
    Surface(modifier.navigationBarsPadding().padding(12.dp), shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f), shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (p.entries.size == 1) stringResource(R.string.image_deleted) else stringResource(R.string.images_deleted, p.entries.size),
                color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onUndo) { Text(stringResource(R.string.undo), color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}
