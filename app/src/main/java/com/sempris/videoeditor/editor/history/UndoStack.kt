package com.sempris.videoeditor.editor.history

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.ops.EditOperation

/**
 * The current project plus the snapshots before it. Projects are immutable, so undo just goes
 * back to the previous snapshot. Nothing is lost until the user saves.
 */
data class UndoStack(
    val current: EditProject = EditProject(),
    val past: List<EditProject> = emptyList(),
    private val limit: Int = DEFAULT_LIMIT,
) {
    val canUndo: Boolean get() = past.isNotEmpty()

    val depth: Int get() = past.size

    /** Runs [operation]; an operation that changes nothing is not recorded. */
    fun apply(operation: EditOperation): UndoStack {
        val next = operation.apply(current)
        if (next == current) return this
        return copy(current = next, past = (past + current).takeLast(limit))
    }

    fun undo(): UndoStack =
        if (past.isEmpty()) this else copy(current = past.last(), past = past.dropLast(1))

    companion object {
        const val DEFAULT_LIMIT = 50
    }
}
