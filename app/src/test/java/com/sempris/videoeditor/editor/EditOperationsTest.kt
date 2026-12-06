package com.sempris.videoeditor.editor

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.MoveClip
import com.sempris.videoeditor.editor.ops.Split
import com.sempris.videoeditor.editor.ops.ToggleAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class JoinTest {
    @Test fun `adds whole videos in order`() {
        val project = projectOf(video("a", 5_000), video("b", 3_000))
        assertEquals(listOf("a:0-5000", "b:0-3000"), project.describe())
        assertEquals(8_000, project.durationMs)
    }

    @Test fun `appends to an existing project with fresh ids`() {
        val project = Join(listOf(video("c"))).apply(projectOf(video("a"), video("b")))
        assertEquals(listOf("a", "b", "c"), project.clips.map { it.source.uri.takeLast(1) })
        assertEquals(project.clips.size, project.clips.map { it.id }.toSet().size)
    }

    @Test fun `new clips follow muted sound`() {
        val muted = ToggleAudio.apply(projectOf(video("a")))
        val joined = Join(listOf(video("b"))).apply(muted)
        assertFalse(joined.clips.any { it.keepAudio })
    }

    @Test fun `ignores empty videos`() {
        val project = projectOf(video("a"))
        assertSame(project, Join(listOf(video("tiny", durationMs = 10))).apply(project))
    }

    @Test fun `move reorders clips`() {
        val project = projectOf(video("a"), video("b"), video("c"))
        assertEquals(listOf("c", "a", "b"), MoveClip(2, 0).apply(project).clips.map { it.source.uri.takeLast(1) })
        assertEquals(listOf("b", "c", "a"), MoveClip(0, 2).apply(project).clips.map { it.source.uri.takeLast(1) })
        assertSame(project, MoveClip(1, 1).apply(project))
        assertSame(project, MoveClip(0, 9).apply(project))
    }
}

class CutRangeTest {
    @Test fun `cut in the middle keeps both sides of the same source`() {
        val project = CutRange(3_000, 5_000).apply(projectOf(video("a", 10_000)))
        assertEquals(listOf("a:0-3000", "a:5000-10000"), project.describe())
        assertEquals(8_000, project.durationMs)
        assertEquals(2, project.clips.map { it.id }.toSet().size)
    }

    @Test fun `handles may be given in any order`() {
        val project = CutRange(5_000, 3_000).apply(projectOf(video("a", 10_000)))
        assertEquals(listOf("a:0-3000", "a:5000-10000"), project.describe())
    }

    @Test fun `cut across two clips trims both`() {
        val project = CutRange(4_000, 7_000).apply(projectOf(video("a", 5_000), video("b", 5_000)))
        assertEquals(listOf("a:0-4000", "b:2000-5000"), project.describe())
    }

    @Test fun `cut covering a whole clip removes it`() {
        val project = CutRange(4_000, 11_000).apply(projectOf(video("a", 5_000), video("b", 5_000), video("c", 5_000)))
        assertEquals(listOf("a:0-4000", "c:1000-5000"), project.describe())
    }

    @Test fun `cut from the start and to the end`() {
        assertEquals(listOf("a:2000-10000"), CutRange(0, 2_000).apply(projectOf(video("a"))).describe())
        assertEquals(listOf("a:0-8000"), CutRange(8_000, 10_000).apply(projectOf(video("a"))).describe())
    }

    @Test fun `cut on an already trimmed clip uses source time`() {
        val trimmed = CutRange(0, 2_000).apply(projectOf(video("a")))
        assertEquals(listOf("a:2000-4000", "a:6000-10000"), CutRange(2_000, 4_000).apply(trimmed).describe())
    }

    @Test fun `tiny leftovers are dropped`() {
        val project = CutRange(50, 9_950).apply(projectOf(video("a")))
        assertTrue(project.isEmpty)
    }

    @Test fun `empty range changes nothing`() {
        val project = projectOf(video("a"))
        assertEquals(project, CutRange(3_000, 3_000).apply(project))
    }

    @Test fun `keeps the audio flag`() {
        val muted = ToggleAudio.apply(projectOf(video("a")))
        assertTrue(CutRange(1_000, 2_000).apply(muted).clips.none { it.keepAudio })
    }
}

class SplitTest {
    @Test fun `halves of one video`() {
        val (before, after) = Split.halves(projectOf(video("a", 10_000)), 4_000)
        assertEquals(listOf("a:0-4000"), before.describe())
        assertEquals(listOf("a:4000-10000"), after.describe())
    }

    @Test fun `halves keep the other edits`() {
        val edited = ToggleAudio.apply(CutRange(1_000, 2_000).apply(projectOf(video("a", 5_000), video("b", 5_000))))
        // Timeline: a:0-1000, a:2000-5000, b:0-5000 -> split at 6000 = inside b at 2000.
        val (before, after) = Split.halves(edited, 6_000)
        assertEquals(listOf("a:0-1000", "a:2000-5000", "b:0-2000"), before.describe())
        assertEquals(listOf("b:2000-5000"), after.describe())
        assertTrue((before.clips + after.clips).none { it.keepAudio })
    }

    @Test fun `cannot split at the very edges`() {
        val project = projectOf(video("a", 10_000))
        assertFalse(Split.canSplit(project, 0))
        assertFalse(Split.canSplit(project, 9_950))
        assertTrue(Split.canSplit(project, 5_000))
    }
}

class ToggleAudioTest {
    @Test fun `turns sound off then on`() {
        val project = projectOf(video("a"), video("b"))
        assertTrue(project.isAudioOn)
        val off = ToggleAudio.apply(project)
        assertFalse(off.isAudioOn)
        assertFalse(off.hasAudibleAudio)
        val on = ToggleAudio.apply(off)
        assertTrue(on.isAudioOn)
        assertEquals(project, on)
    }

    @Test fun `a video without a sound track does not count as muted`() {
        val project = projectOf(video("silent", audioMime = null))
        assertTrue(project.isAudioOn)
        assertFalse(project.hasAudibleAudio)
    }
}

class EditProjectTest {
    @Test fun `locate maps timeline time to clip and offset`() {
        val project = projectOf(video("a", 5_000), video("b", 3_000))
        assertEquals(EditProject.Position(0, 0), project.locate(0))
        assertEquals(EditProject.Position(0, 4_999), project.locate(4_999))
        assertEquals(EditProject.Position(1, 0), project.locate(5_000))
        assertEquals(EditProject.Position(1, 3_000), project.locate(99_000))
        assertEquals(6_000, project.timelinePosition(1, 1_000))
    }
}
