package com.sempris.videoeditor

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.SourceVideo
import com.sempris.videoeditor.editor.ops.CutRange
import com.sempris.videoeditor.editor.model.VideoFilter
import com.sempris.videoeditor.editor.ops.Join
import com.sempris.videoeditor.editor.ops.SetFilter
import com.sempris.videoeditor.editor.ops.SetSpeed
import com.sempris.videoeditor.editor.ops.Split
import com.sempris.videoeditor.editor.ops.ToggleAudio
import com.sempris.videoeditor.engine.CompositionBuilder
import com.sempris.videoeditor.engine.ExportMode
import com.sempris.videoeditor.engine.ExportPlanner
import com.sempris.videoeditor.media.VideoProbe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Exports short sample clips on the phone and checks the result's duration and sound track.
 * Run with: ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class ExportInstrumentedTest {

    private lateinit var context: Context
    private lateinit var a: SourceVideo // 3 s, 320x240, H.264 + AAC stereo 44.1 kHz
    private lateinit var b: SourceVideo // 2 s, same format as a
    private lateinit var portrait: SourceVideo // 2 s, 240x320, AAC mono 48 kHz

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        a = source("landscape_a.mp4")
        b = source("landscape_b.mp4")
        portrait = source("portrait.mp4")
    }

    @Test fun saveACopy() {
        val project = projectOf(a)
        assertEquals(ExportMode.COPY, ExportPlanner.plan(project).mode)
        val out = export(project)
        assertDuration(3_000, out)
        assertTrue(hasAudio(out))
    }

    @Test fun removeAudio() {
        val out = export(ToggleAudio.apply(projectOf(a)))
        assertDuration(3_000, out)
        assertFalse(hasAudio(out))
    }

    @Test fun splitWritesTwoHalves() {
        val (first, second) = Split.halves(projectOf(a), 1_000)
        assertDuration(1_000, export(first))
        assertDuration(2_000, export(second))
    }

    @Test fun cutAFragment() {
        val project = CutRange(1_000, 2_000).apply(projectOf(a))
        assertEquals(ExportMode.REENCODE, ExportPlanner.plan(project).mode)
        val out = export(project)
        assertDuration(2_000, out)
        assertTrue(hasAudio(out))
    }

    @Test fun joinMatchingVideosIsACopy() {
        val project = projectOf(a, b)
        assertEquals(ExportMode.COPY, ExportPlanner.plan(project).mode)
        val out = export(project)
        assertDuration(5_000, out)
        assertTrue(hasAudio(out))
    }

    @Test fun joinMixedFormatsReencodes() {
        val project = projectOf(portrait, a)
        assertEquals(ExportMode.REENCODE, ExportPlanner.plan(project).mode)
        val out = export(project)
        assertDuration(5_000, out)
        assertTrue(hasAudio(out))
    }

    @Test fun joinWithOneClipMuted() {
        // Muting the first clip only: the result keeps a sound track, with silence at the start.
        val joined = projectOf(a, b)
        val project = joined.copy(clips = listOf(joined.clips[0].copy(keepAudio = false), joined.clips[1]))
        val out = export(project)
        assertDuration(5_000, out)
        assertTrue(hasAudio(out))
    }

    @Test fun fastMotionWholeVideo() {
        // 3 s at 2x -> 1.5 s.
        val out = export(SetSpeed(0, 3_000, 2f).apply(projectOf(a)))
        assertDuration(1_500, out)
        assertTrue(hasAudio(out))
    }

    @Test fun fastMotionPart() {
        // 1..2 s at 1.5x: 1 s + 0.667 s + 1 s.
        val out = export(SetSpeed(1_000, 2_000, 1.5f).apply(projectOf(a)))
        assertDuration(2_667, out)
        assertTrue(hasAudio(out))
    }

    @Test fun fastMotionWithoutSound() {
        val out = export(ToggleAudio.apply(SetSpeed(0, 3_000, 1.5f).apply(projectOf(a))))
        assertDuration(2_000, out)
        assertFalse(hasAudio(out))
    }

    @Test fun warmFilterMakesColorsWarmer() {
        val plain = export(projectOf(a))
        val warm = export(SetFilter(VideoFilter.WARM).apply(projectOf(a)))
        assertDuration(3_000, warm)
        assertTrue(hasAudio(warm))
        // Warmer means more red compared to blue in the same frame.
        val (plainRed, plainBlue) = averageRedBlue(plain, 1_500)
        val (warmRed, warmBlue) = averageRedBlue(warm, 1_500)
        assertTrue("red/blue should go up: $plainRed/$plainBlue -> $warmRed/$warmBlue",
            warmRed / warmBlue > plainRed / plainBlue * 1.1)
    }

    // --- helpers ---

    /** Average red and blue (0-255) of the frame at [timeMs]. */
    private fun averageRedBlue(file: File, timeMs: Long): Pair<Double, Double> {
        val frame = MediaMetadataRetriever().use {
            it.setDataSource(file.path)
            it.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)!!
        }
        var red = 0.0
        var blue = 0.0
        val pixels = IntArray(frame.width * frame.height)
        frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        pixels.forEach {
            red += (it shr 16) and 0xFF
            blue += it and 0xFF
        }
        return red / pixels.size to blue / pixels.size
    }

    private fun source(asset: String): SourceVideo {
        val file = File(context.cacheDir, asset)
        InstrumentationRegistry.getInstrumentation().context.assets.open(asset).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        val probed = VideoProbe.probe(context, Uri.fromFile(file))
        assertNotNull("probe $asset", probed)
        return probed!!
    }

    private fun projectOf(vararg sources: SourceVideo) = Join(sources.toList()).apply(EditProject())

    private fun export(project: EditProject): File {
        val out = File.createTempFile("export", ".mp4", context.cacheDir)
        val outcome = runBlocking {
            CompositionBuilder.export(context, project, ExportPlanner.plan(project), out.path) {}
        }
        assertEquals(CompositionBuilder.Outcome.Success, outcome)
        return out
    }

    private fun assertDuration(expectedMs: Long, file: File) {
        val actual = MediaMetadataRetriever().use {
            it.setDataSource(file.path)
            it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        }
        assertEquals("duration of ${file.name}", expectedMs.toDouble(), actual.toDouble(), 150.0)
    }

    private fun hasAudio(file: File): Boolean {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return (0 until extractor.trackCount).any {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
        } finally {
            extractor.release()
        }
    }
}
