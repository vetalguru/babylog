package org.vetalguru.babylog.photos

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.settings.Settings

/** The photos of one record in its edit dialog: add from the camera or the gallery, open one. */
@Composable
fun EventPhotos(eventId: String, store: LocalStore, recorder: Recorder, files: PhotoFiles, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<Photo>>(emptyList()) }
    var open by remember { mutableStateOf<Photo?>(null) }
    var failed by remember { mutableStateOf(false) }
    suspend fun reload() {
        photos = store.photos(eventId)
    }
    LaunchedEffect(eventId) { reload() }

    fun importPhoto(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            val jpeg = try {
                withContext(Dispatchers.IO) { PhotoImport.jpeg(context.contentResolver, uri) }
            } catch (_: IOException) {
                null
            }
            failed = jpeg == null
            if (jpeg != null) {
                recorder.addPhoto(eventId, jpeg)
                reload()
                onChanged()
            }
        }
    }
    val shot = remember { PhotoShare.cameraFile(context) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) importPhoto(PhotoShare.uriFor(context, shot))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { importPhoto(it) }

    PhotoStrip(
        photos = photos,
        thumbnail = { p -> files.file(p.sha256) },
        onCamera = {
            try {
                camera.launch(PhotoShare.uriFor(context, shot))
            } catch (_: ActivityNotFoundException) {
                failed = true
            }
        },
        onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onOpen = { open = it },
    )
    if (failed) Text(stringResource(R.string.photo_failed), color = MaterialTheme.colorScheme.error)

    open?.let { p ->
        val file = files.file(p.sha256).takeIf { it.isFile }
        PhotoDialog(
            photo = p,
            file = file,
            onDismiss = { open = null },
            onSave = { problem, note ->
                open = null
                scope.launch {
                    recorder.markPhoto(p, problem, note)
                    reload()
                    onChanged()
                }
            },
            onShare = { problem, note -> file?.let { PhotoShare.toTelegram(context, it, PhotoShare.caption(context, problem, note)) } },
            onDelete = {
                open = null
                scope.launch {
                    recorder.deletePhoto(p)
                    reload()
                    onChanged()
                }
            },
        )
    }
}

/** A row of thumbnails, a problem photo framed in red, and the two add buttons. */
@Composable
fun PhotoStrip(photos: List<Photo>, thumbnail: (Photo) -> File, onCamera: () -> Unit, onGallery: () -> Unit, onOpen: (Photo) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (photos.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (p in photos) Thumbnail(p, thumbnail(p), onOpen)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCamera, modifier = Modifier.testTag("photo_camera")) { Text(stringResource(R.string.photo_camera)) }
            OutlinedButton(onClick = onGallery, modifier = Modifier.testTag("photo_gallery")) {
                Text(stringResource(R.string.photo_gallery))
            }
        }
    }
}

@Composable
private fun Thumbnail(p: Photo, file: File, onOpen: (Photo) -> Unit) {
    val bitmap by produceState<Bitmap?>(null, file) { value = withContext(Dispatchers.IO) { PhotoImport.thumbnail(file, THUMB_PX) } }
    val frame = if (p.problem) {
        BorderStroke(
            3.dp,
            MaterialTheme.colorScheme.error,
        )
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    }
    Box(
        Modifier.size(72.dp).border(frame).clickable { onOpen(p) }.testTag("photo_${p.id}"),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp))
        } else {
            // The file has not come from the server yet.
            Text("…", style = MaterialTheme.typography.titleLarge)
        }
        if (p.problem) Text("!", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleLarge)
    }
}

/** One photo: mark it as a problem with a note, send it on in Telegram, or delete it (two taps). */
@Composable
fun PhotoDialog(
    photo: Photo,
    file: File?,
    onDismiss: () -> Unit,
    onSave: (problem: Boolean, note: String) -> Unit,
    onShare: (problem: Boolean, note: String) -> Unit,
    onDelete: () -> Unit,
) {
    var problem by remember { mutableStateOf(photo.problem) }
    var note by remember { mutableStateOf(photo.note ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, file) {
        value = file?.let { withContext(Dispatchers.IO) { PhotoImport.thumbnail(it, LARGE_PX) } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.photo_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val b = bitmap
                if (b != null) {
                    Image(
                        b.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    )
                } else if (file == null) {
                    // Without a server no sync brings it; only a copy with photos does.
                    val local = Settings(LocalContext.current).localOnly
                    Text(stringResource(if (local) R.string.photo_not_here_local else R.string.photo_not_here))
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { problem = !problem }) {
                    Checkbox(problem, { problem = it }, modifier = Modifier.testTag("photo_problem"))
                    Text(stringResource(R.string.photo_problem))
                }
                OutlinedTextField(
                    note,
                    { note = it.take(NOTE_MAX) },
                    label = { Text(stringResource(R.string.photo_note)) },
                    modifier = Modifier.testTag("photo_note"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        onShare(problem, note)
                    }, enabled = file != null, modifier = Modifier.testTag("photo_share")) {
                        Text(stringResource(R.string.photo_share))
                    }
                    TextButton(
                        onClick = { if (confirmDelete) onDelete() else confirmDelete = true },
                        modifier = Modifier.testTag("photo_delete"),
                    ) {
                        Text(
                            stringResource(if (confirmDelete) R.string.edit_delete_confirm else R.string.edit_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(problem, note)
            }, modifier = Modifier.testTag("photo_save")) { Text(stringResource(R.string.now_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

private const val THUMB_PX = 192
private const val LARGE_PX = 1024
private const val NOTE_MAX = 500

/** Sharing a photo, and the camera's file: through the app's FileProvider. */
object PhotoShare {
    const val TELEGRAM = "org.telegram.messenger"

    fun authority(context: Context) = "${context.packageName}.files"

    /** Where the camera app writes a new picture (the app's cache). */
    fun cameraFile(context: Context): File = File(File(context.cacheDir, "camera").apply { mkdirs() }, "shot.jpg")

    fun uriFor(context: Context, file: File): Uri = FileProvider.getUriForFile(context, authority(context), file)

    /** The text sent with a photo: the problem mark and the note. */
    fun caption(context: Context, problem: Boolean, note: String): String =
        listOfNotNull(context.getString(R.string.photo_problem).takeIf { problem }, note.trim().ifEmpty { null }).joinToString("\n")

    /** The share intent for one JPEG, readable by the app it goes to. */
    fun intent(uri: Uri, caption: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        if (caption.isNotEmpty()) putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Opens Telegram's chat list with the photo; without Telegram, the system's share sheet. */
    fun toTelegram(context: Context, file: File, caption: String) {
        val send = intent(uriFor(context, file), caption)
        try {
            context.startActivity(Intent(send).setPackage(TELEGRAM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
