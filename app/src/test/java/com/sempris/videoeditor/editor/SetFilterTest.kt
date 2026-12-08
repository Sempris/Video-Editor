package com.sempris.videoeditor.editor

import com.sempris.videoeditor.editor.history.UndoStack
import com.sempris.videoeditor.editor.model.VideoFilter
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.MoveClip
import com.sempris.videoeditor.editor.ops.SetFilter
import com.sempris.videoeditor.editor.ops.SetSpeed
import com.sempris.videoeditor.editor.ops.Split
import com.sempris.videoeditor.editor.ops.ToggleAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SetFilterTest {
    private val warm = SetFilter(VideoFilter.WARM).apply(projectOf(video("a"), video("b")))

    @Test fun `warm applies to the whole video and leaves the clips alone`() {
        assertEquals(VideoFilter.WARM, warm.filter)
        assertEquals(projectOf(video("a"), video("b")).clips, warm.clips)
    }

    @Test fun `filter button cycles none - warm - none`() {
        assertEquals(VideoFilter.WARM, SetFilter.next(VideoFilter.NONE))
        assertEquals(VideoFilter.NONE, SetFilter.next(VideoFilter.WARM))
    }

    @Test fun `setting the same filter is not an edit`() {
        assertSame(warm, SetFilter(VideoFilter.WARM).apply(warm))
    }

    @Test fun `undo takes the filter off`() {
        val stack = UndoStack().apply(Join(listOf(video("a")))).apply(SetFilter(VideoFilter.WARM))
        assertEquals(VideoFilter.WARM, stack.current.filter)
        assertEquals(VideoFilter.NONE, stack.undo().current.filter)
    }

    @Test fun `every other edit keeps the filter`() {
        val edits = listOf(
            Join(listOf(video("c"))),
            MoveClip(0, 1),
            CutRange(1_000, 2_000),
            SetSpeed(1_000, 3_000, 2f),
            ToggleAudio,
        )
        edits.forEach { assertEquals(it.javaClass.simpleName, VideoFilter.WARM, it.apply(warm).filter) }
        assertTrue(Split.halves(warm, 5_000).all { it.filter == VideoFilter.WARM })
    }
}
