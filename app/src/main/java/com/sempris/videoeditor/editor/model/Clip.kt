package com.sempris.videoeditor.editor.model

/**
 * One piece of the edited video: a range of a [SourceVideo] plus how to play it.
 *
 * New features add a field here (for example speed or rotation) that CompositionBuilder maps to a
 * Media3 setting; the rest of the editor does not change.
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
) {
    init {
        require(startMs in 0..<endMs) { "Clip range must be non-empty: $startMs..$endMs" }
        require(endMs <= source.durationMs) { "Clip ends after its source: $endMs > ${source.durationMs}" }
    }

    val durationMs: Long get() = endMs - startMs

    /** Whether this clip actually plays sound in the result. */
    val hasAudibleAudio: Boolean get() = keepAudio && source.hasAudio
}
