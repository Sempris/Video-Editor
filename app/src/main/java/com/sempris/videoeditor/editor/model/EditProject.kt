package com.sempris.videoeditor.editor.model

/**
 * Everything the user has done so far: the clips in playing order, plus settings for the whole
 * video.
 *
 * It is immutable. Every edit makes a new project, so undo is just going back to an earlier one,
 * and preview and export always read the same single source of truth.
 *
 * The "timeline" is the edited video as it plays: clip after clip, starting at 0.
 */
data class EditProject(
    val clips: List<Clip> = emptyList(),
    /** Next free clip id. Kept in the project so that operations stay pure functions. */
    val nextClipId: Long = 1,
    /** Color look applied to the whole video. */
    val filter: VideoFilter = VideoFilter.NONE,
) {
    val isEmpty: Boolean get() = clips.isEmpty()

    val durationMs: Long get() = clips.sumOf { it.durationMs }

    /** True when at least one clip plays sound. */
    val hasAudibleAudio: Boolean get() = clips.any { it.hasAudibleAudio }

    /** True when any part plays faster than normal. */
    val hasSpeedChange: Boolean get() = clips.any { it.isSpedUp }

    /** True when the sound is on for every clip that has a sound track. */
    val isAudioOn: Boolean get() = clips.none { it.source.hasAudio && !it.keepAudio }

    /** Timeline position where clip [index] starts. */
    fun clipStartMs(index: Int): Long = clips.take(index).sumOf { it.durationMs }

    /**
     * Finds the clip playing at [timelineMs] and the position inside that clip, measured in
     * edited-video time from the clip's own start (not the source's). Positions past the end land at the end of the last clip.
     */
    fun locate(timelineMs: Long): Position? {
        if (clips.isEmpty()) return null
        var remaining = timelineMs.coerceAtLeast(0)
        clips.forEachIndexed { index, clip ->
            if (remaining < clip.durationMs) return Position(index, remaining)
            remaining -= clip.durationMs
        }
        return Position(clips.lastIndex, clips.last().durationMs)
    }

    /** The inverse of [locate]. */
    fun timelinePosition(clipIndex: Int, offsetInClipMs: Long): Long =
        clipStartMs(clipIndex) + offsetInClipMs.coerceIn(0, clips[clipIndex].durationMs)

    data class Position(val clipIndex: Int, val offsetInClipMs: Long)

    companion object {
        /**
         * Clips shorter than this are dropped by edits: they would be invisible in the filmstrip
         * and some encoders fail on a handful of frames.
         */
        const val MIN_CLIP_MS = 100L
    }
}
