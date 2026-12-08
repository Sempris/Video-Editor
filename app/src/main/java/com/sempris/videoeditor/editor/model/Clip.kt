package com.sempris.videoeditor.editor.model

import kotlin.math.roundToLong

/**
 * One piece of the edited video: a range of a [SourceVideo] plus how to play it.
 *
 * New features add a field here (like [speed]) that CompositionBuilder maps to a Media3 setting;
 * the rest of the editor does not change.
 */
data class Clip(
    /** Stable id, used to keep track of a clip while it is dragged around in the filmstrip. */
    val id: Long,
    val source: SourceVideo,
    /** Start of the clip inside [source], inclusive. */
    val startMs: Long,
    /** End of the clip inside [source], exclusive. */
    val endMs: Long,
    val keepAudio: Boolean = true,
    /** Playback speed: 1 is normal, 2 plays twice as fast and takes half the time. */
    val speed: Float = NORMAL_SPEED,
) {
    init {
        require(startMs in 0..<endMs) { "Clip range must be non-empty: $startMs..$endMs" }
        require(endMs <= source.durationMs) { "Clip ends after its source: $endMs > ${source.durationMs}" }
        require(speed > 0f) { "Speed must be positive: $speed" }
    }

    /** Length of the source range this clip uses. */
    val sourceDurationMs: Long get() = endMs - startMs

    /** How long the clip lasts in the edited video, after [speed] is applied. */
    val durationMs: Long get() = toTimelineMs(sourceDurationMs)

    /** Whether this clip actually plays sound in the result. */
    val hasAudibleAudio: Boolean get() = keepAudio && source.hasAudio

    val isSpedUp: Boolean get() = speed != NORMAL_SPEED

    /** Edited-video time from the clip's start -> source time from the clip's start. */
    fun toSourceMs(timelineOffsetMs: Long): Long =
        (timelineOffsetMs * speed.toDouble()).roundToLong().coerceIn(0, sourceDurationMs)

    /** Source time from the clip's start -> edited-video time from the clip's start. */
    fun toTimelineMs(sourceOffsetMs: Long): Long = (sourceOffsetMs / speed.toDouble()).roundToLong()

    /** The source position (absolute, in [source]) shown [timelineOffsetMs] into this clip. */
    fun sourcePositionAt(timelineOffsetMs: Long): Long = startMs + toSourceMs(timelineOffsetMs)

    companion object {
        const val NORMAL_SPEED = 1f

        /** The speeds the Fast button steps through. */
        val SPEEDS = listOf(1f, 1.5f, 2f)
    }
}
