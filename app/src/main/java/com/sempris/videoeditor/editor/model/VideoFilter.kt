package com.sempris.videoeditor.editor.model

/**
 * A color look for the whole video. To add a filter, add an entry here and map it to Media3
 * effects in CompositionBuilder.filterEffects; the Filter button cycles through all entries.
 */
enum class VideoFilter {
    NONE,

    /** Golden, sunny colors: a bit more red, a bit less blue. */
    WARM,
}
