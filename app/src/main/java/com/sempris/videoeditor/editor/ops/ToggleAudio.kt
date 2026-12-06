package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.EditProject

/**
 * The speaker button: turns the sound of the whole video off, or back on when it is already off.
 * Each clip keeps its own flag, so a later "mute one clip" feature needs no new pipeline.
 */
object ToggleAudio : EditOperation {
    override fun apply(project: EditProject): EditProject {
        val turnOn = !project.isAudioOn
        return project.copy(clips = project.clips.map { it.copy(keepAudio = turnOn) })
    }
}
