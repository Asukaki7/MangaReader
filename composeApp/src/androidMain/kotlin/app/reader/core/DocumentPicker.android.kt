package app.reader.core

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (PickedFile?) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val mimeTypes = types.flatMap { it.mimeTypes }.toTypedArray()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) {
            onResult(null)
            return@rememberLauncherForActivityResult
        }
        onResult(uri.toPickedFile(context.contentResolver))
    }

    return { launcher.launch(mimeTypes) }
}

@Composable
actual fun rememberMultiDocumentPickerLauncher(
    types: List<PickerFileType>,
    onResult: (List<PickedFile>?) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val mimeTypes = types.flatMap { it.mimeTypes }.toTypedArray()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) {
            onResult(null)
            return@rememberLauncherForActivityResult
        }
        val files = uris.mapNotNull { it.toPickedFile(context.contentResolver) }
        onResult(files.ifEmpty { null })
    }

    return { launcher.launch(mimeTypes) }
}

private fun Uri.toPickedFile(resolver: android.content.ContentResolver): PickedFile? {
    val name = resolver.query(this, null, null, null, null)?.use { cursor ->
        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
    } ?: lastPathSegment ?: "unknown"
    val data = resolver.openInputStream(this)?.use { it.readBytes() } ?: return null
    return PickedFile(name = name, data = data)
}
