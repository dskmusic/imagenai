package com.dskmusic.imagenai.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.BuildConfig
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.Screen

private val accents = listOf(0xFF00B0FF, 0xFF7C4DFF, 0xFF00E676, 0xFFFFC400, 0xFFFF5252, 0xFFFF4081, 0xFFFF6E40).map { it.toInt() }

@Composable
fun Modifier.horizontalScrollCompat() = this.then(Modifier.horizontalScroll(rememberScrollState()))

@Composable
fun SettingsScreen(nav: Nav) {
    val p = ImagenAIApp.prefs
    val ctx = LocalContext.current
    var accentDialog by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { AppTitle(26.sp, showBy = false) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).hintedScroll(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Section(R.string.language)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(stringResource(R.string.lang_auto), "Español", "English").forEachIndexed { i, label ->
                    FilterChip(p.lang == i, { if (p.lang != i) { p.lang = i; (ctx as? android.app.Activity)?.recreate() } }, { Text(label) })
                }
            }
            Section(R.string.theme)
            val themes = listOf(R.string.theme_auto, R.string.theme_light, R.string.theme_dark, R.string.theme_oled)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                themes.forEachIndexed { i, r -> FilterChip(p.theme == i, { p.theme = i }, { Text(stringResource(r)) }) }
            }
            Section(R.string.accent)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                accents.forEach { c -> ColorSwatch(c) { p.accent = c } }
                OutlinedButton({ accentDialog = true }) { Text(stringResource(R.string.custom)) }
            }
            HorizontalDivider()
            Section(R.string.ai_models)
            OutlinedButton({ nav.push(Screen.Models) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.manage_models)) }
            SwitchRow(R.string.wifi_only, R.string.wifi_only_hint, p.wifiOnly) { p.wifiOnly = it }
            SwitchRow(R.string.hires_inpaint, R.string.hires_inpaint_hint, p.hiResInpaint) { p.hiResInpaint = it }
            SwitchRow(R.string.accel, R.string.accel_hint, p.accel) { p.accel = it }
            SwitchRow(R.string.xnn_split, R.string.xnn_split_hint, p.xnnSplit) { p.xnnSplit = it; com.dskmusic.imagenai.ai.Ort.releaseAll() }
            SwitchRow(R.string.save_meta, R.string.save_meta_hint, p.saveMeta) { p.saveMeta = it }
            SwitchRow(R.string.enhance_prompt, R.string.enhance_prompt_hint, p.enhancePrompt) { p.enhancePrompt = it }
            SwitchRow(R.string.fix_faces, R.string.fix_faces_hint, p.fixFaces) { p.fixFaces = it }
            SwitchRow(R.string.full_decoder, R.string.full_decoder_hint, p.fullDecoder) { p.fullDecoder = it }
            SwitchRow(R.string.content_filter, R.string.content_filter_hint, p.contentFilter) { p.contentFilter = it; com.dskmusic.imagenai.ai.PromptFilter.enabled = it }
            HorizontalDivider()
            Section(R.string.editor)
            SwitchRow(R.string.hint_scroll, R.string.hint_scroll_hint, p.hintScroll) { p.hintScroll = it }
            SwitchRow(R.string.brush_follows_zoom, R.string.brush_follows_zoom_hint, p.brushFollowsZoom) { p.brushFollowsZoom = it }
            SwitchRow(R.string.notify_done, R.string.notify_done_hint, p.notifyDone) { p.notifyDone = it }
            Text(stringResource(R.string.intent_pref), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to R.string.intent_ask, "faces" to R.string.home_faces, "edit" to R.string.home_edit, "clean" to R.string.home_clean).forEach { (k, r) ->
                    FilterChip(p.intentChoice == k, { p.intentChoice = k }, { Text(stringResource(r), maxLines = 1) })
                }
            }
            HorizontalDivider()
            Section(R.string.export)
            Row(Modifier.horizontalScrollCompat(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("PNG", "JPEG", "WebP").forEachIndexed { i, label -> FilterChip(p.exportFormat == i, { p.exportFormat = i }, { Text(label) }) }
            }
            if (p.exportFormat != 0) LabeledSlider(stringResource(R.string.quality), p.exportQuality.toFloat(), 50f..100f, "${p.exportQuality} %") { p.exportQuality = it.toInt() }
            Text(stringResource(R.string.export_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider()
            // Copia de seguridad: ajustes + caras guardadas en un JSON
            Section(R.string.backup)
            var restartDlg by remember { mutableStateOf(false) }
            fun toast(r: Int, vararg a: Any) = android.widget.Toast.makeText(ctx, ctx.getString(r, *a), android.widget.Toast.LENGTH_LONG).show()
            val exp = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) runCatching {
                    val t = com.dskmusic.imagenai.settings.ConfigBackup.export(ctx, ImagenAIApp.faces)
                    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(t.toByteArray()) }
                }.onSuccess { toast(R.string.backup_exported) }.onFailure { toast(R.string.backup_error, it.message ?: "") }
            }
            val imp = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) runCatching {
                    val t = ctx.contentResolver.openInputStream(uri)!!.use { String(it.readBytes()) }
                    com.dskmusic.imagenai.settings.ConfigBackup.import(ctx, ImagenAIApp.faces, t)
                }.onSuccess { restartDlg = true }.onFailure { toast(R.string.backup_error, it.message ?: "") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ exp.launch("imagenai-config.json") }, Modifier.weight(1f)) { Text(stringResource(R.string.backup_export), maxLines = 1) }
                OutlinedButton({ imp.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.weight(1f)) { Text(stringResource(R.string.backup_import), maxLines = 1) }
            }
            Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (restartDlg) AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.backup_done_title)) },
                text = { Text(stringResource(R.string.backup_done_body)) },
                // Los ajustes se leen al arrancar: se reinicia la app para aplicarlos.
                confirmButton = {
                    Button({
                        ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }
                        Runtime.getRuntime().exit(0)
                    }) { Text(stringResource(R.string.backup_restart)) }
                },
            )
            HorizontalDivider()
            OutlinedButton({ nav.push(Screen.Tutorial) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.replay_tutorial)) }
            OutlinedButton({ nav.push(Screen.Help) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.help)) }
            HorizontalDivider()
            Section(R.string.about)
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val link = MaterialTheme.colorScheme.primary
                AppLogo(88.dp)
                AppTitle(34.sp, animate = false)
                Text("v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.privacy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Text(stringResource(R.string.licenses_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Text(stringResource(R.string.ai_use_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({
                        try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$DSK_MAIL")), DSK_MAIL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { android.widget.Toast.makeText(ctx, DSK_MAIL, android.widget.Toast.LENGTH_LONG).show() }
                    }) { Icon(Icons.Default.Email, DSK_MAIL, tint = link) }
                    IconButton({ try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DSK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }) { Icon(Icons.Default.Language, "DSK", tint = link) }
                }
                AttributionFooter()
            }
            Box(Modifier.height(24.dp))
        }
    }
    if (accentDialog) ColorPickerDialog(p.accent, { accentDialog = false }) { p.accent = it; accentDialog = false }
}
