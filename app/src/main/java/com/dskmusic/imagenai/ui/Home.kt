package com.dskmusic.imagenai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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

@Composable
private fun HomeCard(icon: ImageVector, title: Int, body: Int, busy: Boolean = false, primary: Boolean = false, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (primary) cs.primaryContainer else cs.surfaceVariant),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
            else Icon(icon, null, Modifier.size(32.dp), tint = if (primary) cs.primary else cs.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun HomeScreen(vm: EditorViewModel, nav: Nav) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.open(uri); nav.push(Screen.Editor) }
    }
    var emptyDlg by remember { mutableStateOf(false) }
    if (emptyDlg) AlertDialog(
        onDismissRequest = { emptyDlg = false },
        title = { Text(stringResource(R.string.archive_empty_title)) },
        text = { Text(stringResource(R.string.archive_empty_body)) },
        confirmButton = { TextButton({ emptyDlg = false }) { Text(stringResource(R.string.ok)) } },
    )
    // Los botones flotantes van después (encima) del contenido con scroll.
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            AppLogo(88.dp)
            AppTitle(40.sp, Modifier.padding(top = 16.dp))
            Text(stringResource(R.string.tagline), Modifier.padding(top = 4.dp, bottom = 20.dp), maxLines = 1, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HomeCard(Icons.Default.AutoAwesome, R.string.home_create, R.string.home_create_hint, primary = true) { nav.push(Screen.Create) }
                HomeCard(Icons.Default.Face, R.string.home_faces, R.string.home_faces_hint) { nav.push(Screen.Faces) }
                HomeCard(Icons.Default.PhotoLibrary, R.string.home_edit, R.string.home_edit_hint, busy = vm.loading) {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                HomeCard(Icons.Default.Collections, R.string.home_archive, R.string.home_archive_hint) {
                    if (ImagenAIApp.history.items.isEmpty()) emptyDlg = true else nav.push(Screen.Archive)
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
