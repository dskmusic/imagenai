package com.dskmusic.imagenai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.dskmusic.imagenai.ImagenAIApp
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.editor.EditorViewModel

/** Tarjeta de inicio. [wide] = a todo el ancho (icono a la izquierda); si no, vertical para la rejilla 2×2. */
@Composable
private fun HomeCard(
    icon: ImageVector, title: Int, body: Int, modifier: Modifier = Modifier,
    wide: Boolean = false, busy: Boolean = false, primary: Boolean = false, onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    // primaria: degradado de los contenedores del tema (oscuros en modo oscuro) con su color de texto: contraste legible en claro y oscuro
    val tint = if (primary) cs.primary else cs.onSurfaceVariant
    val textc = if (primary) cs.onPrimaryContainer else cs.onSurface
    val subc = if (primary) cs.onPrimaryContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant
    // Card(onClick) recorta el toque a la forma redondeada (con .clickable por fuera salía un rectángulo detrás de las esquinas).
    Card(
        onClick = onClick, enabled = !busy, shape = RoundedCornerShape(20.dp),
        modifier = if (primary) modifier.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.primaryContainer, cs.tertiaryContainer)), RoundedCornerShape(20.dp)) else modifier,
        colors = CardDefaults.cardColors(containerColor = if (primary) androidx.compose.ui.graphics.Color.Transparent else cs.surfaceVariant, disabledContainerColor = if (primary) androidx.compose.ui.graphics.Color.Transparent else cs.surfaceVariant),
    ) {
        val lead: @Composable () -> Unit = {
            if (busy) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
            else if (wide) Box(Modifier.size(52.dp).background(cs.primary.copy(alpha = 0.18f), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(30.dp), tint = tint) }
            else Icon(icon, null, Modifier.size(40.dp), tint = tint)
        }
        if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            lead()
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = textc, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = subc, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Top) {
            // iconos arriba, títulos de una línea y descripciones de 3 líneas: las 4 tarjetas quedan idénticas
            Spacer(Modifier.height(14.dp))
            lead()
            Text(stringResource(title), Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(stringResource(body), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun HomeScreen(vm: EditorViewModel, nav: Nav) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.open(uri); nav.push(Screen.Editor) }
    }
    // "Borrar y recortar": mismo editor, en modo limpieza (sin prompt ni Ampliar).
    val cleanPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.open(uri, clean = true); nav.push(Screen.Editor) }
    }
    val imageOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    var emptyDlg by remember { mutableStateOf(false) }
    if (emptyDlg) AlertDialog(
        onDismissRequest = { emptyDlg = false },
        title = { Text(stringResource(R.string.archive_empty_title)) },
        text = { Text(stringResource(R.string.archive_empty_body)) },
        confirmButton = { TextButton({ emptyDlg = false }) { Text(stringResource(R.string.ok)) } },
    )
    // SIN scroll: un desplazamiento aquí estorba al tocar los botones. Los iconos de arriba y el pie van encima (Box), así que se
    // reserva su espacio (top 52 dp, bottom 40 dp) y las tarjetas se reparten el alto restante con weight, en cualquier pantalla.
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 64.dp, bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppLogo(56.dp)
            AppTitle(30.sp, Modifier.padding(top = 6.dp))
            Text(stringResource(R.string.tagline), Modifier.padding(top = 2.dp, bottom = 38.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeCard(Icons.Default.AutoAwesome, R.string.home_create, R.string.home_create_hint, Modifier.fillMaxWidth().height(88.dp), wide = true, primary = true) { nav.push(Screen.Create) }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeCard(Icons.Default.Face, R.string.home_faces, R.string.home_faces_hint, Modifier.weight(1f).fillMaxHeight()) { nav.push(Screen.Faces) }
                    HomeCard(Icons.Default.PhotoLibrary, R.string.home_edit, R.string.home_edit_hint, Modifier.weight(1f).fillMaxHeight(), busy = vm.loading) { picker.launch(imageOnly) }
                }
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeCard(Icons.Default.ContentCut, R.string.home_clean, R.string.home_clean_hint, Modifier.weight(1f).fillMaxHeight(), busy = vm.loading) { cleanPicker.launch(imageOnly) }
                    HomeCard(Icons.Default.Collections, R.string.home_archive, R.string.home_archive_hint, Modifier.weight(1f).fillMaxHeight()) {
                        if (ImagenAIApp.history.items.isEmpty()) emptyDlg = true else nav.push(Screen.Archive)
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)) { AttributionFooter() }
        Row(Modifier.align(Alignment.TopEnd)) {
            IconButton({ nav.push(Screen.Models) }) { Icon(Icons.Default.CloudDownload, stringResource(R.string.ai_models)) }
            IconButton({ nav.push(Screen.Help) }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.help)) }
            IconButton({ nav.push(Screen.Settings) }) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
        }
    }
}
