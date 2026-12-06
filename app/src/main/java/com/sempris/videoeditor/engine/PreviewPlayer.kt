package com.sempris.videoeditor.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sempris.videoeditor.editor.model.EditProject

/**
 * Plays the edited clips live in the Editor, using the same clip ranges as the export
 * (both come from [CompositionBuilder]). Positions are in timeline time: the edited video as a
 * whole, starting at 0.
 */
@OptIn(UnstableApi::class)
class PreviewPlayer(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        repeatMode = Player.REPEAT_MODE_OFF
    }

    private var project: EditProject = EditProject()

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = applyClipVolume()
        })
    }

    /** Loads [newProject] and continues at [timelineMs]. */
    fun setProject(newProject: EditProject, timelineMs: Long) {
        project = newProject
        if (newProject.isEmpty) {
            player.clearMediaItems()
            return
        }
        val position = newProject.locate(timelineMs.coerceIn(0, newProject.durationMs))!!
        player.setMediaItems(CompositionBuilder.previewItems(newProject), position.clipIndex, position.offsetInClipMs)
        player.prepare()
        applyClipVolume()
    }

    /** Where the preview is, in timeline time. */
    val timelinePositionMs: Long
        get() {
            if (project.isEmpty) return 0
            val index = player.currentMediaItemIndex.coerceIn(0, project.clips.lastIndex)
            return project.timelinePosition(index, player.currentPosition)
        }

    fun seekTo(timelineMs: Long) {
        val position = project.locate(timelineMs) ?: return
        player.seekTo(position.clipIndex, position.offsetInClipMs)
    }

    fun play() {
        // At the very end, start over.
        if (player.playbackState == Player.STATE_ENDED ||
            timelinePositionMs >= project.durationMs - 50
        ) {
            seekTo(0)
        }
        player.play()
    }

    fun pause() = player.pause()

    fun release() = player.release()

    /** Muted clips play silently, like they will sound in the saved video. */
    private fun applyClipVolume() {
        val clip = project.clips.getOrNull(player.currentMediaItemIndex) ?: return
        player.volume = if (clip.keepAudio) 1f else 0f
    }
}
