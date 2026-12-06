package com.sempris.videoeditor.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

/** The system Photo Picker, showing videos only. No storage permission is needed. */
class VideoPicker(private val launcher: ManagedActivityResultLauncher<PickVisualMediaRequest, List<Uri>>) {
    fun open() = launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))

    companion object {
        const val MAX_VIDEOS = 20

        /** Keeps read access to the originals for as long as the project needs them. */
        fun keepAccess(context: Context, uris: List<Uri>) {
            uris.forEach { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // Not every source offers lasting access; the grant from the picker still works.
                }
            }
        }
    }
}

@Composable
fun rememberVideoPicker(onPicked: (List<Uri>) -> Unit): VideoPicker {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(VideoPicker.MAX_VIDEOS),
    ) { uris -> if (uris.isNotEmpty()) onPicked(uris) }
    return VideoPicker(launcher)
}
