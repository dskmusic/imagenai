package com.dskmusic.imagenai

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dskmusic.imagenai.editor.CreateViewModel
import com.dskmusic.imagenai.editor.EditorViewModel
import com.dskmusic.imagenai.ui.CreateScreen
import com.dskmusic.imagenai.ui.EditorScreen
import com.dskmusic.imagenai.ui.ImagenAITheme
import com.dskmusic.imagenai.ui.HelpScreen
import com.dskmusic.imagenai.ui.HomeScreen
import com.dskmusic.imagenai.ui.ModelsScreen
import com.dskmusic.imagenai.ui.SettingsScreen
import com.dskmusic.imagenai.ui.TutorialScreen

sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data object Tutorial : Screen
    data object Help : Screen
    data object Models : Screen
    data object Create : Screen
    data object Faces : Screen
    data object FaceManager : Screen
    data object Archive : Screen
    data object Editor : Screen
}

class Nav(initial: Screen) {
    val stack = mutableStateListOf(initial)
    val current get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateOf<Uri?>(null)
    private val vm: EditorViewModel by viewModels()
    private val snapshot by lazy { java.io.File(cacheDir, "session.png") }
    private val maskFile by lazy { java.io.File(cacheDir, "session.mask") }

    /** Aplica el idioma elegido en Ajustes (automático = el del sistema). */
    override fun attachBaseContext(base: android.content.Context) {
        val lang = base.getSharedPreferences("imagenai", MODE_PRIVATE).getInt("lang", 0)
        if (lang == 0) {
            java.util.Locale.setDefault(android.content.res.Resources.getSystem().configuration.locales[0])
            super.attachBaseContext(base)
            return
        }
        val loc = java.util.Locale(if (lang == 1) "es" else "en")
        java.util.Locale.setDefault(loc)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) incoming.value = imageFrom(intent)
        // El sistema mató el proceso en segundo plano: se reabre la última imagen de trabajo.
        else if (vm.work == null && snapshot.exists()) {
            pendingMask = runCatching { if (maskFile.isFile) java.util.zip.InflaterInputStream(maskFile.inputStream()).use { it.readBytes() } else null }.getOrNull()
            incoming.value = Uri.fromFile(snapshot)
        }
        setContent { ImagenAITheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize().imePadding()) { Root(incoming) } } } }
    }

    // Tras morir el proceso se recuperan la imagen de trabajo y la selección; se pierden el historial de deshacer, el original (comparar) y una tanda en curso.
    override fun onStart() { super.onStart(); ImagenAIApp.visible = true }

    override fun onStop() {
        super.onStop()
        ImagenAIApp.visible = false
        val w = vm.work
        if (w == null) snapshot.delete()
        else {
            val m = vm.mask?.let { com.dskmusic.imagenai.ai.MaskOps.toBytes(it) }?.takeIf { b -> b.any { it.toInt() != 0 } }
            Thread {
                runCatching { snapshot.outputStream().use { w.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
                runCatching { if (m == null) maskFile.delete() else java.util.zip.DeflaterOutputStream(maskFile.outputStream()).use { it.write(m) } }
            }.start()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        imageFrom(intent)?.let { incoming.value = it }
    }

    /** Imagen recibida por "Compartir → ImagenAI" (SEND) o "Abrir con" (VIEW). */
    @Suppress("DEPRECATION")
    private fun imageFrom(intent: Intent?): Uri? {
        val i = intent ?: return null
        return when (i.action) {
            Intent.ACTION_SEND ->
                if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> i.data
            else -> null
        }
    }
}

/** Selección recuperada tras morir el proceso; la consume el primer vm.open. */
private var pendingMask: ByteArray? = null

@Composable
private fun Root(incoming: androidx.compose.runtime.MutableState<Uri?>) {
    val vm: EditorViewModel = viewModel()
    val createVm: CreateViewModel = viewModel()
    val nav = remember { Nav(if (ImagenAIApp.prefs.tutorialDone) Screen.Home else Screen.Tutorial) }
    var leaveDlg by remember { mutableStateOf(false) }
    val leave = { vm.close(); nav.home() }
    val requestLeave = { if (vm.history.dirty) leaveDlg = true else leave() }

    // Imagen que llega de otra app: se abre en el editor.
    incoming.value?.let { uri ->
        androidx.compose.runtime.LaunchedEffect(uri) {
            incoming.value = null
            if (nav.current == Screen.Editor) vm.close()
            vm.open(uri, pendingMask.also { pendingMask = null })
            if (nav.current != Screen.Editor) { nav.home(); nav.push(Screen.Editor) }
        }
    }

    if (leaveDlg) {
        AlertDialog(
            onDismissRequest = { leaveDlg = false },
            title = { Text(stringResource(R.string.leave_title)) },
            text = { Text(stringResource(R.string.leave_body)) },
            confirmButton = { Button({ leaveDlg = false; vm.save(); leave() }) { Text(stringResource(R.string.save)) } },
            dismissButton = {
                Row {
                    TextButton({ leaveDlg = false; leave() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) { Text(stringResource(R.string.dont_save)) }
                    TextButton({ leaveDlg = false }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
    var exitDlg by remember { mutableStateOf(false) }
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity

    // Permiso de notificaciones (Android 13+): se explica y se pide en cada arranque mientras falte.
    val perm = android.Manifest.permission.POST_NOTIFICATIONS
    fun missing() = android.os.Build.VERSION.SDK_INT >= 33 && activity != null &&
        androidx.core.content.ContextCompat.checkSelfPermission(activity, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
    var notifDlg by remember { mutableStateOf(missing()) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    if (notifDlg) {
        AlertDialog(
            onDismissRequest = { notifDlg = false },
            title = { Text(stringResource(R.string.notif_title)) },
            text = { Text(stringResource(R.string.notif_body)) },
            confirmButton = {
                Button({
                    notifDlg = false
                    val asked = ImagenAIApp.prefs.notifAsked
                    // Tras denegarlo, el sistema ya no muestra el diálogo: se lleva a los ajustes de la app.
                    if (asked && activity != null && !activity.shouldShowRequestPermissionRationale(perm)) {
                        activity.startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, activity.packageName))
                    } else { ImagenAIApp.prefs.notifAsked = true; launcher.launch(perm) }
                }) { Text(stringResource(R.string.notif_allow)) }
            },
            dismissButton = { TextButton({ notifDlg = false }) { Text(stringResource(R.string.notif_later)) } },
        )
    }
    if (exitDlg) {
        AlertDialog(
            onDismissRequest = { exitDlg = false },
            title = { Text(stringResource(R.string.exit_title)) },
            text = { Text(stringResource(R.string.exit_body)) },
            confirmButton = { Button({ exitDlg = false; activity?.finish() }) { Text(stringResource(R.string.exit_btn)) } },
            dismissButton = { TextButton({ exitDlg = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // Atrás deshace la navegación paso a paso; en la pantalla de inicio pide confirmación antes de salir.
    BackHandler(true) {
        when {
            nav.current == Screen.Editor -> requestLeave()
            nav.current == Screen.Tutorial -> { ImagenAIApp.prefs.tutorialDone = true; if (nav.stack.size > 1) nav.pop() else nav.replace(Screen.Home) }
            nav.stack.size > 1 -> nav.pop()
            else -> exitDlg = true
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (nav.current) {
            Screen.Home -> HomeScreen(vm, nav)
            Screen.Settings -> SettingsScreen(nav)
            Screen.Help -> HelpScreen(nav)
            Screen.Models -> ModelsScreen(nav)
            Screen.Create -> CreateScreen(createVm, vm, nav)
            Screen.Faces -> com.dskmusic.imagenai.ui.FacesScreen(nav)
            Screen.FaceManager -> com.dskmusic.imagenai.ui.FaceManagerScreen(nav)
            Screen.Archive -> com.dskmusic.imagenai.ui.ArchiveScreen(createVm, nav)
            Screen.Tutorial -> TutorialScreen(onDone = {
                ImagenAIApp.prefs.tutorialDone = true
                if (nav.stack.size > 1) nav.pop() else nav.replace(Screen.Home)
            })
            Screen.Editor -> EditorScreen(vm, nav, onExit = requestLeave)
        }
    }
}
