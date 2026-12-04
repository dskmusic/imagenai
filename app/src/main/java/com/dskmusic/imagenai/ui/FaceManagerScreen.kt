package com.dskmusic.imagenai.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.imagenai.BusyService
import com.dskmusic.imagenai.ImagenAIApp
import com.dskmusic.imagenai.Nav
import com.dskmusic.imagenai.R
import com.dskmusic.imagenai.ai.FaceFiles
import com.dskmusic.imagenai.ai.FaceSwap
import com.dskmusic.imagenai.ai.Ort
import com.dskmusic.imagenai.ai.SavedFace
import com.dskmusic.imagenai.editor.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Diálogo para poner o cambiar un nombre (valida: no vacío, no repetido). */
@Composable
private fun NameDialog(title: String, initial: String, exceptId: String?, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val err = ImagenAIApp.faces.nameError(name, exceptId)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.fm_name)) },
                isError = err != 0 && name.isNotEmpty(), supportingText = { if (err != 0 && name.isNotEmpty()) Text(stringResource(err)) },
            )
        },
        confirmButton = { Button({ onOk(name.trim()) }, enabled = err == 0) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * Mis caras: crear una cara a partir de 1 a 8 fotos (las que no tengan cara se ignoran), añadir fotos, renombrar y borrar.
 * Mientras se procesa cada foto se ve el escáner. Solo se guarda la identidad (512 números por foto) y una miniatura centrada.
 */
@Composable
fun FaceManagerScreen(nav: Nav) {
    val ctx = LocalContext.current
    val mm = ImagenAIApp.models
    val store = ImagenAIApp.faces
    val prefs = ImagenAIApp.prefs
    val ready = mm.isReady("faceswap")
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var busy by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(0f) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var scan by remember { mutableStateOf<List<ScanFace>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<String?>(null) }                          // cara a la que se añaden fotos; null = nueva
    var pending by remember { mutableStateOf<Pair<List<FloatArray>, Bitmap>?>(null) } // identidades listas para guardar (falta el nombre)
    var renaming by remember { mutableStateOf<SavedFace?>(null) }
    var deleting by remember { mutableStateOf<SavedFace?>(null) }
    val cancelled = remember { AtomicBoolean(false) }

    fun work(block: (FaceFiles) -> Unit) {
        val files = FaceFiles.of(mm) ?: return
        busy = true; error = null; note = null; cancelled.set(false); progress = 0f
        BusyService.start(ctx, R.string.fc_working)
        scope.launch {
            var ok = false
            withContext(Dispatchers.Default) {
                Ort.pin()
                try { block(files); ok = true } catch (e: Throwable) {
                    if (!cancelled.get()) {
                        android.util.Log.e("ImagenAI", "faces store", e)
                        error = ctx.getString(R.string.fc_error, "${e.javaClass.simpleName}: ${e.message}")
                    }
                } finally { Ort.unpin(); FaceSwap.release(); busy = false; preview = null; scan = emptyList() }
            }
            BusyService.stop(ctx)
            if (ok && prefs.notifyDone && !ImagenAIApp.visible) BusyService.done(ctx, R.string.fc_working)
        }
    }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        if (uris.isNotEmpty()) work { f ->
            val embs = ArrayList<FloatArray>(); var thumb: Bitmap? = null; var skipped = 0
            uris.forEachIndexed { i, uri ->
                if (cancelled.get()) throw java.util.concurrent.CancellationException()
                statusText = ctx.getString(R.string.fm_processing, i + 1, uris.size); progress = i / uris.size.toFloat()
                val bmp = ImageIO.decode(ctx, uri)
                preview = shrink(bmp, 900); scan = emptyList()
                val det = FaceSwap.detect(bmp, f)
                scan = scanFaces(det.take(1), bmp.width, bmp.height)
                if (det.isEmpty()) { skipped++; bmp.recycle(); return@forEachIndexed }
                Thread.sleep(900)                                                // se deja ver el escaneo de cada foto
                if (thumb == null) thumb = FaceSwap.framed(bmp, listOf(det[0].box), 256, 256)
                embs.add(FaceSwap.identities(bmp, f))
                bmp.recycle()
            }
            if (embs.isEmpty()) { error = ctx.getString(R.string.fm_none); return@work }
            if (skipped > 0) note = ctx.getString(R.string.fm_skipped, skipped)
            val tg = target
            if (tg == null) pending = embs to thumb!! else store.addPhotos(tg, embs)
        }
    }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    pending?.let { (embs, thumb) ->
        NameDialog(
            stringResource(R.string.fm_new), ctx.getString(R.string.fm_name_default, store.items.size + 1), null,
            onOk = { n -> prefs.faceSel = store.create(n, embs, thumb).id; thumb.recycle(); pending = null },
            onDismiss = { thumb.recycle(); pending = null },
        )
    }
    renaming?.let { f -> NameDialog(stringResource(R.string.fm_rename), f.name, f.id, onOk = { store.rename(f.id, it); renaming = null }, onDismiss = { renaming = null }) }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.fm_delete_title, f.name)) },
            text = { Text(stringResource(R.string.fm_delete_body)) },
            confirmButton = { Button({ store.delete(f.id); if (prefs.faceSel == f.id) prefs.faceSel = ""; deleting = null }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.fm_title)) }, navigationIcon = { BackButton { nav.pop() } }) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FaceModelsBar()
                if (store.items.isEmpty()) Text(stringResource(R.string.fm_empty), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(store.items, key = { it.id }) { f ->
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant)) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                FaceThumb(f, 64.dp, prefs.faceSel == f.id)
                                Column(Modifier.weight(1f)) {
                                    Text(f.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                                    Text(stringResource(R.string.fm_photos, f.n), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                }
                                IconButton({ target = f.id; pickMany.launch(image) }, enabled = ready && !busy) { Icon(Icons.Default.AddPhotoAlternate, stringResource(R.string.fm_add)) }
                                IconButton({ renaming = f }, enabled = !busy) { Icon(Icons.Default.Edit, stringResource(R.string.fm_rename)) }
                                IconButton({ deleting = f }, enabled = !busy) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                            }
                        }
                    }
                }
                error?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall) }
                note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant) }
                Button({ target = null; pickMany.launch(image) }, enabled = ready && !busy, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    Icon(Icons.Default.AddPhotoAlternate, null); Text(stringResource(R.string.fm_new), Modifier.padding(start = 8.dp))
                }
            }
            // Procesando: la foto con el escáner y el avance
            if (busy) Column(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                preview?.let { ScanView(it, scan, true, -1, Modifier.weight(1f).fillMaxWidth()) } ?: Box(Modifier.weight(1f))
                Text(statusText, color = Color.White, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
                OutlinedButton({ cancelled.set(true); Ort.cancelActive() }) { Text(stringResource(R.string.cancel), color = Color.White) }
            }
        }
    }
}
