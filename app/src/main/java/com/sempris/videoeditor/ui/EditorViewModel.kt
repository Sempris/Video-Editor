package com.sempris.videoeditor.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.sempris.videoeditor.R
import com.sempris.videoeditor.editor.history.UndoStack
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.EditOperation
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.MoveClip
import com.sempris.videoeditor.editor.ops.SetFilter
import com.sempris.videoeditor.editor.ops.SetSpeed
import com.sempris.videoeditor.editor.ops.Split
import com.sempris.videoeditor.editor.ops.ToggleAudio
import com.sempris.videoeditor.engine.ExportController
import com.sempris.videoeditor.engine.ExportJob
import com.sempris.videoeditor.engine.ExportPlanner
import com.sempris.videoeditor.engine.ExportState
import com.sempris.videoeditor.engine.PreviewPlayer
import com.sempris.videoeditor.media.MediaStoreSaver
import com.sempris.videoeditor.media.SavedVideo
import com.sempris.videoeditor.media.VideoPicker
import com.sempris.videoeditor.media.VideoProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, EDITOR }

/** A short animation that shows what an action did. [id] makes each one play once. */
sealed interface EditEffect {
    val id: Long

    /** A part falls into the bin. Fractions of the timeline before the cut. */
    data class Cut(val startFraction: Float, val endFraction: Float, override val id: Long) : EditEffect

    /** The video splits in two at the playhead. */
    data class Split(val fraction: Float, override val id: Long) : EditEffect

    /** The speaker changed. */
    data class Sound(val on: Boolean, override val id: Long) : EditEffect

    /** The marked part now plays at [speed]. */
    data class Speed(val speed: Float, override val id: Long) : EditEffect

    /** The whole video now has [filter]. */
    data class Filter(val filter: VideoFilter, override val id: Long) : EditEffect
}

/**
 * Holds the current [EditProject] and its undo stack, and runs one operation per tap.
 * Every edit goes through [apply], so the preview always shows exactly what Save will write.
 */
class EditorViewModel(app: Application) : AndroidViewModel(app) {

    val preview = PreviewPlayer(app)

    var screen by mutableStateOf(Screen.HOME)
        private set
    var history by mutableStateOf(UndoStack())
        private set
    val project: EditProject get() = history.current

    var playheadMs by mutableLongStateOf(0L)
        private set
    var cutStartMs by mutableLongStateOf(0L)
        private set
    var cutEndMs by mutableLongStateOf(0L)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var effect by mutableStateOf<EditEffect?>(null)
        private set
    var savedVideos by mutableStateOf<List<SavedVideo>>(emptyList())
        private set

    val exportState: StateFlow<ExportState> = ExportController.state

    /** Whether the current project will need a slow re-encode, for the hint next to Save. */
    val saveTakesLonger: Boolean
        get() = !project.isEmpty && ExportPlanner.plan(project).takesLonger

    private var effectCounter = 0L

    init {
        preview.player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        })
        // Follow the preview with the playhead while it plays.
        viewModelScope.launch {
            while (true) {
                if (isPlaying) playheadMs = preview.timelinePositionMs.coerceIn(0, project.durationMs)
                delay(33)
            }
        }
        // Refresh "My videos" whenever an export finishes.
        viewModelScope.launch {
            exportState.collect { if (it is ExportState.Done) refreshSavedVideos() }
        }
        refreshSavedVideos()
    }

    // --- Home ---------------------------------------------------------------------------------

    /** Videos came back from the Photo Picker: start a project on Home, add to it in the Editor. */
    fun onVideosPicked(uris: List<Uri>) {
        val app = getApplication<Application>()
        val startNew = screen == Screen.HOME
        isLoading = true
        viewModelScope.launch {
            VideoPicker.keepAccess(app, uris)
            val sources = withContext(Dispatchers.IO) { uris.mapNotNull { VideoProbe.probe(app, it) } }
            isLoading = false
            if (sources.size < uris.size) Toast.makeText(app, R.string.not_a_video, Toast.LENGTH_SHORT).show()
            if (sources.isEmpty()) return@launch
            if (startNew) {
                openProject(Join(sources).apply(EditProject()))
            } else {
                val before = project.durationMs
                apply(Join(sources))
                // Jump to the start of what was just added.
                seekTo(before)
            }
        }
    }

    /** Starts editing [newProject]; undo can take the user back to an empty project. */
    fun openProject(newProject: EditProject) {
        history = UndoStack(current = newProject, past = listOf(EditProject()))
        playheadMs = 0
        preview.setProject(newProject, 0)
        resetHandles()
        screen = Screen.EDITOR
    }

    fun continueEditing() {
        if (!project.isEmpty) screen = Screen.EDITOR
    }

    fun goHome() {
        preview.pause()
        screen = Screen.HOME
        refreshSavedVideos()
    }

    fun refreshSavedVideos() {
        viewModelScope.launch {
            savedVideos = withContext(Dispatchers.IO) { MediaStoreSaver.recent(getApplication()) }
        }
    }

    // --- Editor -------------------------------------------------------------------------------

    fun togglePlay() {
        if (isPlaying) preview.pause() else preview.play()
    }

    fun seekTo(timelineMs: Long) {
        playheadMs = timelineMs.coerceIn(0, project.durationMs)
        preview.seekTo(playheadMs)
    }

    fun startScrub() = preview.pause()

    fun setHandles(startMs: Long, endMs: Long) {
        val duration = project.durationMs
        val gap = minOf(MIN_CUT_MS, duration)
        cutStartMs = startMs.coerceIn(0, (duration - gap).coerceAtLeast(0))
        cutEndMs = endMs.coerceIn(cutStartMs + gap, duration)
    }

    /** Scissors: saves the part before the playhead and the part after it as two videos. */
    fun split(): Boolean {
        val at = playheadMs
        if (!Split.canSplit(project, at)) return false
        preview.pause()
        effect = EditEffect.Split(at.toFloat() / project.durationMs, ++effectCounter)
        val halves = Split.halves(project, at)
        viewModelScope.launch {
            delay(SPLIT_ANIMATION_MS) // let the "splits in two" animation play first
            ExportController.start(getApplication(), ExportJob(halves))
            effect = null
        }
        return true
    }

    /** Bin: removes the part between the two handles. */
    fun cut(): Boolean {
        val duration = project.durationMs
        if (duration <= 0 || cutEndMs - cutStartMs >= duration) return false
        val removedStart = cutStartMs
        effect = EditEffect.Cut(removedStart.toFloat() / duration, cutEndMs.toFloat() / duration, ++effectCounter)
        val changed = apply(CutRange(cutStartMs, cutEndMs))
        if (changed) {
            seekTo(removedStart)
            resetHandles()
        }
        return changed
    }

    /** Speed of the marked part, shown on the Fast button. */
    val markedSpeed: Float get() = SetSpeed.speedAt(project, cutStartMs)

    /** Whether the handles mark the whole video. */
    val isWholeVideoMarked: Boolean get() = cutStartMs <= 0 && cutEndMs >= project.durationMs

    /** Marks the whole video, so Fast speeds up everything. */
    fun markWholeVideo() {
        setHandles(0, project.durationMs)
    }

    /** Fast: the marked part plays 1.5x, then 2x, then normal again. */
    fun fast(): Boolean {
        val start = cutStartMs
        val end = cutEndMs
        val wholeVideo = isWholeVideoMarked
        val speed = SetSpeed.nextSpeed(markedSpeed)
        val newLength = SetSpeed.lengthAfter(project, start, end, speed)
        // Keep the playhead on the same moment of the video.
        val playheadInPart = playheadMs in start..end
        val playheadAfter = if (playheadInPart) {
            start + SetSpeed.lengthAfter(project, start, playheadMs, speed)
        } else if (playheadMs > end) {
            playheadMs - (end - start) + newLength
        } else {
            playheadMs
        }
        if (!apply(SetSpeed(start, end, speed))) return false
        // The same part stays marked, so the next tap changes it again.
        if (wholeVideo) setHandles(0, project.durationMs) else setHandles(start, start + newLength)
        seekTo(playheadAfter)
        effect = EditEffect.Speed(speed, ++effectCounter)
        return true
    }

    /** Filter: the next color look for the whole video (none -> warm -> none). */
    fun nextFilter() {
        val filter = SetFilter.next(project.filter)
        if (apply(SetFilter(filter))) effect = EditEffect.Filter(filter, ++effectCounter)
    }

    /** Speaker: sound off for the whole video, or back on. */
    fun toggleSound() {
        apply(ToggleAudio)
        effect = EditEffect.Sound(project.isAudioOn, ++effectCounter)
    }

    fun moveClip(from: Int, to: Int) {
        apply(MoveClip(from, to))
    }

    fun undo(): Boolean {
        if (!history.canUndo) return false
        history = history.undo()
        afterProjectChange()
        return true
    }

    fun save() {
        if (project.isEmpty) return
        preview.pause()
        ExportController.start(getApplication(), ExportJob(listOf(project)))
    }

    // --- Saving screen ------------------------------------------------------------------------

    fun cancelExport() = ExportController.cancel(getApplication())

    fun retryExport() {
        val failed = exportState.value as? ExportState.Failed ?: return
        ExportController.start(getApplication(), failed.job)
    }

    fun closeExport(toHome: Boolean) {
        ExportController.dismiss()
        if (toHome) goHome()
    }

    // --- Internals ----------------------------------------------------------------------------

    private fun apply(operation: EditOperation): Boolean {
        val next = history.apply(operation)
        if (next === history) return false
        history = next
        afterProjectChange()
        return true
    }

    private fun afterProjectChange() {
        playheadMs = playheadMs.coerceIn(0, project.durationMs)
        preview.setProject(project, playheadMs)
        val duration = project.durationMs
        if (cutEndMs > duration || cutEndMs <= cutStartMs) resetHandles() else setHandles(cutStartMs, cutEndMs)
        if (project.isEmpty) goHome()
    }

    /** Handles start around the middle third, ready to be dragged. */
    private fun resetHandles() {
        val duration = project.durationMs
        setHandles((duration * 0.35).toLong(), (duration * 0.65).toLong())
    }

    override fun onCleared() {
        preview.release()
    }

    companion object {
        const val MIN_CUT_MS = 200L
        const val SPLIT_ANIMATION_MS = 650L
    }
}
