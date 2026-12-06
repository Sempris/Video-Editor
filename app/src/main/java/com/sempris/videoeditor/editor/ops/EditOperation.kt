package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.EditProject

/**
 * One user action as a pure function: project in, new project out.
 *
 * Operations never touch files or Android; they only rearrange the clip list. That keeps every
 * edit testable in plain JVM unit tests and makes undo a list of snapshots.
 */
fun interface EditOperation {
    fun apply(project: EditProject): EditProject
}
