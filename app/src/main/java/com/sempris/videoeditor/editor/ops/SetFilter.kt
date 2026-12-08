package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter

/** Gives the whole video a color look, or takes it away with [VideoFilter.NONE]. */
class SetFilter(private val filter: VideoFilter) : EditOperation {
    override fun apply(project: EditProject): EditProject =
        if (project.filter == filter) project else project.copy(filter = filter)

    companion object {
        /** The Filter button: none -> warm -> (later filters) -> none. */
        fun next(current: VideoFilter): VideoFilter =
            VideoFilter.entries[(current.ordinal + 1) % VideoFilter.entries.size]
    }
}
