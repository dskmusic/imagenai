package com.dskmusic.imagenai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen
import com.dskmusic.imagenai.editor.EditorViewModel

@Composable
fun HomeScreen(vm: EditorViewModel, nav: Nav) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { vm.open(uri); nav.push(Screen.Editor) }
    }
    Box(Modifier.fillMaxSize().systemBarsPadding()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            AppLogo(112.dp)
            AppTitle(40.sp, Modifier.padding(top = 16.dp))
            Text(stringResource(R.string.tagline), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Button(
                { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                Modifier.padding(top = 32.dp).fillMaxWidth(0.8f), enabled = !vm.loading,
            ) {
                if (vm.loading) CircularProgressIndicator(Modifier.padding(2.dp), strokeWidth = 2.dp)
                else { Icon(Icons.Default.PhotoLibrary, null); Text(stringResource(R.string.open_image), Modifier.padding(start = 8.dp)) }
            }
            OutlinedButton({ nav.push(Screen.Models) }, Modifier.padding(top = 10.dp).fillMaxWidth(0.8f)) {
                Icon(Icons.Default.CloudDownload, null); Text(stringResource(R.string.ai_models), Modifier.padding(start = 8.dp))
            }
            Text(stringResource(R.string.privacy_short), Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Box(Modifier.padding(top = 24.dp)) { AttributionFooter() }
        }
        Row(Modifier.align(Alignment.TopEnd)) {
            IconButton({ nav.push(Screen.Help) }) { Icon(Icons.AutoMirrored.Filled.HelpOutline, stringResource(R.string.help)) }
            IconButton({ nav.push(Screen.Settings) }) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
        }
    }
}
