package com.sempris.videoeditor.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.sempris.videoeditor.editor.model.EditProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One Save tap: one video, or two for a split. */
data class ExportJob(val projects: List<EditProject>) {
    init {
        require(projects.isNotEmpty() && projects.none { it.isEmpty })
    }
}

sealed interface ExportState {
    data object Idle : ExportState

    data class Running(
        val job: ExportJob,
        /** 0..1 over the whole job. */
        val progress: Float,
        /** Show the "this one takes longer" hint. */
        val takesLonger: Boolean,
    ) : ExportState

    data class Done(val job: ExportJob, val videos: List<Uri>) : ExportState

    data class Failed(val job: ExportJob, val reason: Reason) : ExportState {
        enum class Reason { NOT_ENOUGH_SPACE, SOURCE_GONE, OTHER }
    }
}

/**
 * Shared between the UI and [ExportService]: the UI starts and watches jobs here, the service does
 * the work. The job (the edit list) stays in the state, so a failed export can be retried.
 */
object ExportController {
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    fun start(context: Context, job: ExportJob) {
        if (_state.value is ExportState.Running) return
        _state.value = ExportState.Running(job, progress = 0f, takesLonger = false)
        context.startForegroundService(Intent(context, ExportService::class.java))
    }

    fun cancel(context: Context) {
        if (_state.value !is ExportState.Running) return
        context.startService(Intent(context, ExportService::class.java).setAction(ExportService.ACTION_CANCEL))
    }

    /** Back to the editor after the Done or error screen. */
    fun dismiss() {
        if (_state.value !is ExportState.Running) _state.value = ExportState.Idle
    }

    internal fun update(state: ExportState) {
        _state.value = state
    }
}
