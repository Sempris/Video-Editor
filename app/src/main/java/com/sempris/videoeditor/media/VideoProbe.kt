package com.sempris.videoeditor.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.sempris.videoeditor.editor.model.SourceVideo

/** Reads the format of a picked video once, so the editor knows its length, size and codecs. */
object VideoProbe {

    /** Returns null when the file has no playable video track. */
    fun probe(context: Context, uri: Uri): SourceVideo? = runCatching {
        var width = 0
        var height = 0
        var videoMime: String? = null
        var audioMime: String? = null
        var sampleRate = 0
        var channels = 0
        var hdr = false
        var trackDurationUs = 0L

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoMime == null) {
                    videoMime = mime
                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                        val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                        hdr = transfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                            transfer == MediaFormat.COLOR_TRANSFER_HLG
                    }
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        trackDurationUs = maxOf(trackDurationUs, format.getLong(MediaFormat.KEY_DURATION))
                    }
                } else if (mime.startsWith("audio/") && audioMime == null) {
                    audioMime = mime
                    sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
            }
        } finally {
            extractor.release()
        }
        if (videoMime == null || width <= 0 || height <= 0) return null

        var durationMs = trackDurationUs / 1000
        var rotation = 0
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let {
                if (it > 0) durationMs = it
            }
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
        }
        if (durationMs <= 0) return null

        SourceVideo(
            uri = uri.toString(),
            durationMs = durationMs,
            width = width,
            height = height,
            rotationDegrees = ((rotation % 360) + 360) % 360,
            videoMimeType = videoMime,
            audioMimeType = audioMime,
            audioSampleRate = sampleRate,
            audioChannelCount = channels,
            sizeBytes = fileSize(context, uri),
            isHdr = hdr,
        )
    }.getOrNull()

    private fun fileSize(context: Context, uri: Uri): Long =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
        } ?: 0L
}
