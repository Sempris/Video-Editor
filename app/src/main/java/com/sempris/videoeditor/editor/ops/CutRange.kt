package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.Clip
import com.sempris.videoeditor.editor.model.EditProject

/**
 * Removes the part of the timeline between [startMs] and [endMs] (the two handles), even when it
 * spans several clips. A clip cut in the middle becomes two clips of the same source: 0 -> handle 1,
 * then handle 2 -> end. Leftover slivers shorter than [EditProject.MIN_CLIP_MS] are dropped.
 * Times are in the edited video, so sped-up clips are cut where the user sees the handles.
 */
class CutRange(startMs: Long, endMs: Long) : EditOperation {
    private val cutStart = minOf(startMs, endMs).coerceAtLeast(0)
    private val cutEnd = maxOf(startMs, endMs)

    override fun apply(project: EditProject): EditProject {
        if (cutEnd <= cutStart) return project
        var nextId = project.nextClipId
        val result = mutableListOf<Clip>()
        var clipTimelineStart = 0L
        for (clip in project.clips) {
            val clipTimelineEnd = clipTimelineStart + clip.durationMs
            val overlapStart = maxOf(cutStart, clipTimelineStart)
            val overlapEnd = minOf(cutEnd, clipTimelineEnd)
            if (overlapEnd <= overlapStart) {
                result += clip
            } else {
                // Part kept before the cut, in source time.
                val beforeEnd = clip.sourcePositionAt(overlapStart - clipTimelineStart)
                if (beforeEnd > clip.startMs && clip.toTimelineMs(beforeEnd - clip.startMs) >= EditProject.MIN_CLIP_MS) {
                    result += clip.copy(endMs = beforeEnd)
                }
                // Part kept after the cut, in source time. It needs its own id.
                val afterStart = clip.sourcePositionAt(overlapEnd - clipTimelineStart)
                if (afterStart < clip.endMs && clip.toTimelineMs(clip.endMs - afterStart) >= EditProject.MIN_CLIP_MS) {
                    val keepsOriginalId = result.lastOrNull()?.id != clip.id
                    result += clip.copy(id = if (keepsOriginalId) clip.id else nextId++, startMs = afterStart)
                }
            }
            clipTimelineStart = clipTimelineEnd
        }
        return project.copy(clips = result, nextClipId = nextId)
    }
}
