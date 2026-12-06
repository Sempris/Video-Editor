package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.EditProject

/**
 * Split at the playhead. Saving a split writes two videos: everything before [atMs] and everything
 * after it. Each half is the same project with the other half cut away, so both keep every other
 * edit (joined clips, removed parts, sound off).
 */
class Split(private val atMs: Long, private val half: Half) : EditOperation {
    enum class Half { BEFORE, AFTER }

    override fun apply(project: EditProject): EditProject = when (half) {
        Half.BEFORE -> CutRange(atMs, project.durationMs).apply(project)
        Half.AFTER -> CutRange(0, atMs).apply(project)
    }

    companion object {
        /** Both halves, in playing order. */
        fun halves(project: EditProject, atMs: Long): List<EditProject> =
            listOf(Split(atMs, Half.BEFORE).apply(project), Split(atMs, Half.AFTER).apply(project))

        /** A split needs a real piece on both sides of the playhead. */
        fun canSplit(project: EditProject, atMs: Long): Boolean =
            atMs >= EditProject.MIN_CLIP_MS && project.durationMs - atMs >= EditProject.MIN_CLIP_MS
    }
}
