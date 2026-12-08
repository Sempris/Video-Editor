package com.sempris.videoeditor.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter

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

    /** The effects pipeline is only set up once a filter is first used: plain playback is lighter. */
    private var effectsPipelineReady = false
    private var shownFilter = VideoFilter.NONE

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = applyClipSettings()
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
        applyFilter(newProject.filter)
        val clip = newProject.clips[position.clipIndex]
        player.setMediaItems(
            CompositionBuilder.previewItems(newProject),
            position.clipIndex,
            clip.toSourceMs(position.offsetInClipMs),
        )
        player.prepare()
        applyClipSettings()
    }

    /** Where the preview is, in timeline time. */
    val timelinePositionMs: Long
        get() {
            if (project.isEmpty) return 0
            val index = player.currentMediaItemIndex.coerceIn(0, project.clips.lastIndex)
            // The player counts in source time; sped-up clips take less time in the edited video.
            val clip = project.clips[index]
            return project.timelinePosition(index, clip.toTimelineMs(player.currentPosition))
        }

    fun seekTo(timelineMs: Long) {
        val position = project.locate(timelineMs) ?: return
        val clip = project.clips[position.clipIndex]
        player.seekTo(position.clipIndex, clip.toSourceMs(position.offsetInClipMs))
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

    /** Shows the filter live, with the same effects the export uses. */
    private fun applyFilter(filter: VideoFilter) {
        if (filter == shownFilter) return
        shownFilter = filter
        val effects = CompositionBuilder.filterEffects(filter)
        if (!effectsPipelineReady) {
            if (effects.isEmpty()) return
            // ExoPlayer sets up its effects pipeline when it prepares: go back to idle first.
            // setProject prepares again right after this.
            player.stop()
            effectsPipelineReady = true
        }
        player.setVideoEffects(effects)
    }

    /** Muted clips play silently and sped-up clips play fast, like they will in the saved video. */
    private fun applyClipSettings() {
        val clip = project.clips.getOrNull(player.currentMediaItemIndex) ?: return
        player.volume = if (clip.keepAudio) 1f else 0f
        if (player.playbackParameters.speed != clip.speed) player.setPlaybackSpeed(clip.speed)
    }
}
