package com.sempris.videoeditor.engine

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.ops.SetFilter
import com.sempris.videoeditor.editor.ops.SetSpeed
import com.sempris.videoeditor.editor.ops.ToggleAudio
import com.sempris.videoeditor.editor.projectOf
import com.sempris.videoeditor.editor.video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportPlannerTest {
    @Test fun `save a copy is a copy`() {
        val plan = ExportPlanner.plan(projectOf(video("a")))
        assertEquals(ExportMode.COPY, plan.mode)
        assertTrue(plan.includeAudio)
        assertFalse(plan.takesLonger)
        assertNull(plan.videoMimeType)
    }

    @Test fun `removing sound is still a copy without audio`() {
        val plan = ExportPlanner.plan(ToggleAudio.apply(projectOf(video("a"))))
        assertEquals(ExportMode.COPY, plan.mode)
        assertFalse(plan.includeAudio)
    }

    @Test fun `single clip starting mid-file uses trim optimization`() {
        val plan = ExportPlanner.plan(CutRange(0, 3_000).apply(projectOf(video("a"))))
        assertEquals(ExportMode.TRIM_OPTIMIZED, plan.mode)
    }

    @Test fun `single clip trimmed only at the end is a copy`() {
        val plan = ExportPlanner.plan(CutRange(7_000, 10_000).apply(projectOf(video("a"))))
        assertEquals(ExportMode.COPY, plan.mode)
    }

    @Test fun `joining matching videos is a copy with copied audio`() {
        val plan = ExportPlanner.plan(projectOf(video("a"), video("b")))
        assertEquals(ExportMode.COPY, plan.mode)
        assertTrue(plan.copyAudio)
    }

    @Test fun `joining different sizes re-encodes to H264 in the first clip's frame`() {
        val plan = ExportPlanner.plan(projectOf(video("portrait", width = 1920, height = 1080, rotation = 90), video("b")))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertTrue(plan.takesLonger)
        assertEquals(Mime.H264, plan.videoMimeType)
        assertEquals(Mime.AAC, plan.audioMimeType)
        assertEquals(1080, plan.outputWidth)
        assertEquals(1920, plan.outputHeight)
    }

    @Test fun `joining different codecs re-encodes`() {
        val plan = ExportPlanner.plan(projectOf(video("a"), video("b", videoMime = Mime.HEVC)))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertEquals(Mime.H264, plan.videoMimeType)
    }

    @Test fun `all HEVC re-encodes keep HEVC and HDR`() {
        // Two clips of the same source, the second starting mid-file.
        val plan = ExportPlanner.plan(CutRange(1_000, 2_000).apply(projectOf(video("a", videoMime = Mime.HEVC, hdr = true))))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertEquals(Mime.HEVC, plan.videoMimeType)
        assertFalse(plan.toneMapHdr)
        assertNull(plan.outputWidth)
    }

    @Test fun `HDR re-encoded to H264 is tone-mapped`() {
        val plan = ExportPlanner.plan(projectOf(video("a", videoMime = Mime.HEVC, hdr = true), video("b")))
        assertTrue(plan.toneMapHdr)
    }

    @Test fun `cutting a fragment out re-encodes so the removed part is really gone`() {
        val plan = ExportPlanner.plan(CutRange(3_000, 5_000).apply(projectOf(video("a"))))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertNull(plan.outputWidth)
    }

    @Test fun `audio is not copied when some clips are silent`() {
        val plan = ExportPlanner.plan(projectOf(video("a"), video("silent", audioMime = null)))
        assertEquals(ExportMode.COPY, plan.mode)
        assertTrue(plan.includeAudio)
        assertFalse(plan.copyAudio)
    }

    @Test fun `audio is not copied when sample rates differ`() {
        val plan = ExportPlanner.plan(projectOf(video("a"), video("b", sampleRate = 44_100)))
        assertFalse(plan.copyAudio)
    }

    @Test fun `fast motion re-encodes and keeps the frame size`() {
        val plan = ExportPlanner.plan(SetSpeed(0, 10_000, 2f).apply(projectOf(video("a"))))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertTrue(plan.takesLonger)
        assertTrue(plan.includeAudio)
        assertNull(plan.outputWidth)
    }

    @Test fun `fast motion on a part of a joined video re-encodes`() {
        val plan = ExportPlanner.plan(SetSpeed(2_000, 4_000, 1.5f).apply(projectOf(video("a"), video("b"))))
        assertEquals(ExportMode.REENCODE, plan.mode)
    }

    @Test fun `warm filter re-encodes and keeps the frame size`() {
        val plan = ExportPlanner.plan(SetFilter(VideoFilter.WARM).apply(projectOf(video("a"))))
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertTrue(plan.takesLonger)
        assertNull(plan.outputWidth)
    }

    @Test fun `forced re-encode is used as the retry after a failed copy`() {
        val plan = ExportPlanner.plan(projectOf(video("a")), forceReencode = true)
        assertEquals(ExportMode.REENCODE, plan.mode)
    }

    @Test fun `small for sharing scales 4K down`() {
        val plan = ExportPlanner.plan(projectOf(video("a", width = 3840, height = 2160)), ExportPreset.SMALL_FOR_SHARING)
        assertEquals(ExportMode.REENCODE, plan.mode)
        assertEquals(1280, plan.outputWidth)
        assertEquals(720, plan.outputHeight)
    }

    @Test fun `estimate scales with the kept duration`() {
        val full = projectOf(video("a", durationMs = 10_000, sizeBytes = 10_000_000))
        val half = CutRange(5_000, 10_000).apply(full)
        assertEquals(11_000_000, ExportPlanner.estimateBytes(full))
        assertEquals(5_500_000, ExportPlanner.estimateBytes(half))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `empty project cannot be exported`() {
        ExportPlanner.plan(EditProject())
    }
}
