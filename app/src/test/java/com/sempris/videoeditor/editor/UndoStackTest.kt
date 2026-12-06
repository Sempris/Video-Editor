package com.sempris.videoeditor.editor

import com.sempris.videoeditor.editor.history.UndoStack
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.ToggleAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class UndoStackTest {
    @Test fun `undo walks back through every edit`() {
        val start = UndoStack().apply(Join(listOf(video("a"))))
        val cut = start.apply(CutRange(1_000, 2_000))
        val muted = cut.apply(ToggleAudio)
        assertEquals(3, muted.depth)
        assertEquals(cut.current, muted.undo().current)
        assertEquals(start.current, muted.undo().undo().current)
        assertEquals(EditProject(), muted.undo().undo().undo().current)
        assertFalse(muted.undo().undo().undo().canUndo)
    }

    @Test fun `undo with nothing to undo is a no-op`() {
        val empty = UndoStack()
        assertSame(empty, empty.undo())
    }

    @Test fun `operations that change nothing are not recorded`() {
        val stack = UndoStack().apply(Join(listOf(video("a"))))
        assertSame(stack, stack.apply(CutRange(5_000, 5_000)))
    }

    @Test fun `history is capped`() {
        var stack = UndoStack(limit = 3).apply(Join(listOf(video("a"))))
        repeat(10) { stack = stack.apply(ToggleAudio) }
        assertEquals(3, stack.depth)
        assertTrue(stack.canUndo)
    }
}
