package com.sempris.videoeditor.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import androidx.core.net.toUri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small frames for the filmstrip, the timeline and the Home screen, cached in memory. */
object ThumbnailLoader {

    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    // Decoding frames is heavy: two at a time keeps scrolling smooth.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(2)

    /** A frame of [uri] near [timeMs], at most [maxSidePx] wide or high. */
    suspend fun frame(context: Context, uri: String, timeMs: Long, maxSidePx: Int): Bitmap? {
        // Round the time so that nearby requests share a cache entry.
        val bucketMs = timeMs / 250 * 250
        val key = "$uri@$bucketMs@$maxSidePx"
        cache.get(key)?.let { return it }
        return withContext(decodeDispatcher) {
            runCatching {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(context, uri.toUri())
                    retriever.getScaledFrameAtTime(
                        bucketMs * 1000,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        maxSidePx,
                        maxSidePx,
                    )
                }
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }

    /** The gallery's own thumbnail of a saved video. */
    suspend fun savedThumbnail(context: Context, uri: Uri, sizePx: Int): Bitmap? {
        val key = "saved:$uri@$sizePx"
        cache.get(key)?.let { return it }
        return withContext(decodeDispatcher) {
            runCatching { context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null) }
                .getOrNull()?.also { cache.put(key, it) }
        }
    }
}

@Composable
fun rememberFrame(uri: String, timeMs: Long, maxSidePx: Int = 256): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, uri, timeMs / 250, maxSidePx) {
        value = ThumbnailLoader.frame(context, uri, timeMs, maxSidePx)?.asImageBitmap()
    }
}

@Composable
fun rememberSavedThumbnail(uri: Uri, sizePx: Int = 320): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(null, uri, sizePx) {
        value = ThumbnailLoader.savedThumbnail(context, uri, sizePx)?.asImageBitmap()
    }
}
