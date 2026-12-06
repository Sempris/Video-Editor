package com.sempris.videoeditor.editor.model

/**
 * One original video chosen with the Photo Picker. It is never changed: clips only point into it.
 *
 * The format fields come from probing the file once when it is added. The export planner uses
 * them to decide whether clips can be copied as they are or must be re-encoded.
 */
data class SourceVideo(
    /** Content URI of the original, as a string so this package stays free of Android types. */
    val uri: String,
    val durationMs: Long,
    /** Stored width and height of the frames, before [rotationDegrees] is applied. */
    val width: Int,
    val height: Int,
    val rotationDegrees: Int = 0,
    val videoMimeType: String? = null,
    /** Null when the file has no audio track. */
    val audioMimeType: String? = null,
    val audioSampleRate: Int = 0,
    val audioChannelCount: Int = 0,
    val sizeBytes: Long = 0,
    val isHdr: Boolean = false,
) {
    val hasAudio: Boolean get() = audioMimeType != null

    /** Width as the viewer sees it, after rotation. */
    val displayWidth: Int get() = if (rotationDegrees % 180 == 0) width else height

    /** Height as the viewer sees it, after rotation. */
    val displayHeight: Int get() = if (rotationDegrees % 180 == 0) height else width

    /** Average bytes per millisecond, used to estimate how much space an export needs. */
    val bytesPerMs: Double get() = if (durationMs > 0) sizeBytes.toDouble() / durationMs else 0.0
}
