package com.sempris.videoeditor.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A video this app saved to the gallery. */
data class SavedVideo(val uri: Uri, val name: String, val durationMs: Long)

/**
 * Puts finished videos in the gallery (Movies/Simple Video Editor) and lists them for the Home
 * screen. The app can always read the videos it saved itself, so no storage permission is needed.
 */
object MediaStoreSaver {

    private val folder = Environment.DIRECTORY_MOVIES + File.separator + "Simple Video Editor"

    private val collection: Uri
        get() = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    fun newDisplayName(part: Int? = null): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return if (part == null) "VID_$stamp.mp4" else "VID_${stamp}_$part.mp4"
    }

    /**
     * Copies a finished export into the gallery. The entry stays hidden (pending) until the copy is
     * complete, so a half-written video never shows up. Returns null if the copy failed.
     */
    fun save(context: Context, file: File, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, folder)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    /** The latest videos this app saved, newest first. */
    fun recent(context: Context, limit: Int = 12): List<SavedVideo> {
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        val args = arrayOf("$folder%")
        val result = mutableListOf<SavedVideo>()
        try {
            context.contentResolver.query(
                collection, projection, selection, args, "${MediaStore.Video.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext() && result.size < limit) {
                    val id = cursor.getLong(0)
                    result += SavedVideo(
                        uri = ContentUris.withAppendedId(collection, id),
                        name = cursor.getString(1) ?: "",
                        durationMs = cursor.getLong(2),
                    )
                }
            }
        } catch (_: SecurityException) {
            // The gallery isn't readable right now: show no saved videos.
        }
        return result
    }
}
