package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.Clip
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.SourceVideo

/** Adds whole videos to the end of the project. The result plays them one after the other. */
class Join(private val sources: List<SourceVideo>) : EditOperation {
    override fun apply(project: EditProject): EditProject {
        val usable = sources.filter { it.durationMs >= EditProject.MIN_CLIP_MS }
        if (usable.isEmpty()) return project
        // New clips follow the current sound setting, so muting once mutes later additions too.
        val keepAudio = project.isEmpty || project.isAudioOn
        var nextId = project.nextClipId
        val added = usable.map { source ->
            Clip(id = nextId++, source = source, startMs = 0, endMs = source.durationMs, keepAudio = keepAudio)
        }
        return project.copy(clips = project.clips + added, nextClipId = nextId)
    }
}

/** Moves the clip at [from] to position [to] (drag to reorder in the filmstrip). */
class MoveClip(private val from: Int, private val to: Int) : EditOperation {
    override fun apply(project: EditProject): EditProject {
        val clips = project.clips
        if (from !in clips.indices || to !in clips.indices || from == to) return project
        val reordered = clips.toMutableList().apply { add(to, removeAt(from)) }
        return project.copy(clips = reordered)
    }
}
