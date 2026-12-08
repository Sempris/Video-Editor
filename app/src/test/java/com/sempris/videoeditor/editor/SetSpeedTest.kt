package com.sempris.videoeditor.editor

import com.sempris.videoeditor.editor.history.UndoStack
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.SetSpeed
import com.sempris.videoeditor.editor.ops.Split
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Clip ranges with their speed, e.g. "a:0-4000@2.0". */
private fun EditProject.describeSpeed(): List<String> =
    clips.map { "${it.source.uri.takeLast(1)}:${it.startMs}-${it.endMs}@${it.speed}" }

class SetSpeedTest {
    @Test fun `whole video at 2x takes half the time`() {
        val project = SetSpeed(0, 10_000, 2f).apply(projectOf(video("a", 10_000)))
        assertEquals(listOf("a:0-10000@2.0"), project.describeSpeed())
        assertEquals(5_000, project.durationMs)
        assertTrue(project.hasSpeedChange)
    }

    @Test fun `a part in the middle is split out`() {
        val project = SetSpeed(2_000, 5_000, 1.5f).apply(projectOf(video("a", 10_000)))
        assertEquals(listOf("a:0-2000@1.0", "a:2000-5000@1.5", "a:5000-10000@1.0"), project.describeSpeed())
        assertEquals(2_000 + 2_000 + 5_000, project.durationMs)
        assertEquals(3, project.clips.map { it.id }.toSet().size)
    }

    @Test fun `a part across two videos speeds up both pieces`() {
        val project = SetSpeed(3_000, 7_000, 2f).apply(projectOf(video("a", 5_000), video("b", 5_000)))
        assertEquals(
            listOf("a:0-3000@1.0", "a:3000-5000@2.0", "b:0-2000@2.0", "b:2000-5000@1.0"),
            project.describeSpeed(),
        )
        assertEquals(3_000 + 1_000 + 1_000 + 3_000, project.durationMs)
    }

    @Test fun `back to normal speed restores the original clips`() {
        val original = projectOf(video("a", 10_000))
        val fast = SetSpeed(2_000, 5_000, 2f).apply(original)
        // The fast part now lasts 1.5 s on the timeline: 2000..3500.
        val normal = SetSpeed(2_000, 3_500, 1f).apply(fast)
        assertEquals(listOf("a:0-10000@1.0"), normal.describeSpeed())
    }

    @Test fun `changing the speed of a fast part works on the timeline the user sees`() {
        val fast = SetSpeed(2_000, 6_000, 2f).apply(projectOf(video("a", 10_000)))
        // Fast part: 2000..4000 on the timeline (4 s of source at 2x).
        val faster = SetSpeed(2_000, 4_000, 1.5f).apply(fast)
        assertEquals(listOf("a:0-2000@1.0", "a:2000-6000@1.5", "a:6000-10000@1.0"), faster.describeSpeed())
    }

    @Test fun `setting the speed it already has is not an edit`() {
        val project = projectOf(video("a"))
        assertSame(project, SetSpeed(2_000, 5_000, 1f).apply(project))
        val stack = UndoStack().apply(Join(listOf(video("a"))))
        assertSame(stack, stack.apply(SetSpeed(1_000, 2_000, 1f)))
    }

    @Test fun `next speed cycles 1 to 1_5 to 2 and back`() {
        assertEquals(1.5f, SetSpeed.nextSpeed(1f))
        assertEquals(2f, SetSpeed.nextSpeed(1.5f))
        assertEquals(1f, SetSpeed.nextSpeed(2f))
    }

    @Test fun `speedAt reads the speed where the marked part starts`() {
        val project = SetSpeed(2_000, 5_000, 1.5f).apply(projectOf(video("a", 10_000)))
        assertEquals(1f, SetSpeed.speedAt(project, 1_000))
        assertEquals(1.5f, SetSpeed.speedAt(project, 2_000))
    }

    @Test fun `lengthAfter predicts the new length of the part`() {
        val project = projectOf(video("a", 10_000))
        assertEquals(1_500, SetSpeed.lengthAfter(project, 2_000, 5_000, 2f))
        val fast = SetSpeed(2_000, 5_000, 2f).apply(project)
        assertEquals(3_000, SetSpeed.lengthAfter(fast, 2_000, 3_500, 1f))
    }

    @Test fun `undo brings the normal speed back`() {
        val stack = UndoStack().apply(Join(listOf(video("a")))).apply(SetSpeed(0, 10_000, 2f))
        assertEquals(10_000, stack.undo().current.durationMs)
    }
}

class SpeedWithOtherEditsTest {
    private val fast = SetSpeed(0, 10_000, 2f).apply(projectOf(video("a", 10_000))) // 5 s timeline

    @Test fun `cut on a fast clip uses the timeline the user sees`() {
        // 1..2 s of the edited video is 2..4 s of the source.
        val project = CutRange(1_000, 2_000).apply(fast)
        assertEquals(listOf("a:0-2000", "a:4000-10000"), project.describe())
        assertEquals(4_000, project.durationMs)
        assertTrue(project.clips.all { it.speed == 2f })
    }

    @Test fun `split of a fast video keeps the speed in both halves`() {
        val (before, after) = Split.halves(fast, 2_000)
        assertEquals(listOf("a:0-4000"), before.describe())
        assertEquals(listOf("a:4000-10000"), after.describe())
        assertEquals(2_000, before.durationMs)
        assertEquals(3_000, after.durationMs)
        assertFalse(before.clips.any { it.speed != 2f } || after.clips.any { it.speed != 2f })
    }

    @Test fun `locate maps through the speed`() {
        val project = SetSpeed(2_000, 4_000, 2f).apply(projectOf(video("a", 10_000)))
        // Timeline: 0-2000 normal, 2000-3000 fast (source 2000-4000), 3000-9000 normal.
        assertEquals(EditProject.Position(1, 500), project.locate(2_500))
        assertEquals(3_000, project.clips[1].sourcePositionAt(500))
        assertEquals(EditProject.Position(2, 0), project.locate(3_000))
    }
}
