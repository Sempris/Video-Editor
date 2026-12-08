package com.sempris.videoeditor.engine

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.sempris.videoeditor.editor.model.Clip
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The only place that turns an [EditProject] into Media3 objects and runs Transformer.
 *
 * Media3's experimental APIs change between versions; keeping every Transformer call here means a
 * Media3 upgrade, an engine swap or a new effect touches this file only.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
object CompositionBuilder {

    /** One playable item per clip, used by both the preview player and the export. */
    fun mediaItem(clip: Clip): MediaItem {
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(clip.startMs)
            .apply {
                // Clips that run to the end of the file use "end of source", so that rounding in
                // the probed duration never drops the last frames.
                if (clip.endMs < clip.source.durationMs) setEndPositionMs(clip.endMs)
            }
            .build()
        return MediaItem.Builder()
            .setUri(clip.source.uri)
            .setMediaId(clip.id.toString())
            .setClippingConfiguration(clipping)
            .build()
    }

    fun previewItems(project: EditProject): List<MediaItem> = project.clips.map(::mediaItem)

    /** All clips in order, in one sequence, wrapped in a Composition. */
    fun buildComposition(project: EditProject, plan: ExportPlan): Composition {
        val items = project.clips.map { clip ->
            EditedMediaItem.Builder(mediaItem(clip))
                .setRemoveAudio(!plan.includeAudio || !clip.keepAudio)
                .setDurationUs(clip.source.durationMs * 1000)
                .apply {
                    if (clip.isSpedUp) {
                        // Fast motion keeps the pitch, so voices don't sound squeaky.
                        setSpeed(SpeedParameters(ConstantSpeed(clip.speed), /* shouldMaintainPitch= */ true))
                    }
                }
                .build()
        }
        val sequence = if (plan.includeAudio) {
            // Clips without sound get generated silence, so audio and video stay in sync.
            EditedMediaItemSequence.withAudioAndVideoFrom(items)
        } else {
            EditedMediaItemSequence.withVideoFrom(items)
        }
        val builder = Composition.Builder(sequence)
        if (plan.mode == ExportMode.COPY && project.clips.size > 1) {
            builder.setTransmuxVideo(true)
            builder.setTransmuxAudio(plan.copyAudio)
        }
        if (plan.mode == ExportMode.REENCODE) {
            val videoEffects = mutableListOf<Effect>()
            videoEffects += filterEffects(project.filter)
            val width = plan.outputWidth
            val height = plan.outputHeight
            if (width != null && height != null) {
                // Mixed sizes are fitted (letterboxed) into one frame.
                videoEffects += Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT)
            }
            if (videoEffects.isNotEmpty()) {
                builder.setEffects(Effects(/* audioProcessors= */ emptyList(), videoEffects))
            }
            if (plan.toneMapHdr) {
                builder.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            }
        }
        return builder.build()
    }

    private fun buildTransformer(context: Context, plan: ExportPlan, listener: Transformer.Listener): Transformer =
        Transformer.Builder(context)
            .apply {
                // Copy exports leave the codecs unset: Transformer then keeps the input's own
                // codecs and copies the samples.
                plan.videoMimeType?.let { setVideoMimeType(it) }
                plan.audioMimeType?.let { setAudioMimeType(it) }
                if (plan.mode == ExportMode.TRIM_OPTIMIZED) {
                    // Re-encodes only the frames before the first key frame; falls back to a
                    // normal export on its own when it can't.
                    experimentalSetTrimOptimizationEnabled(true)
                }
            }
            .addListener(listener)
            .build()

    sealed interface Outcome {
        data object Success : Outcome
        data class Failure(val message: String, val errorCode: Int) : Outcome
    }

    /**
     * Exports [project] to [outputPath] and suspends until it is done. Cancelling the coroutine
     * cancels the export. Safe to call from any thread: Transformer runs on the main looper.
     */
    suspend fun export(
        context: Context,
        project: EditProject,
        plan: ExportPlan,
        outputPath: String,
        onProgress: (Float) -> Unit,
    ): Outcome = withContext(Dispatchers.Main) {
        coroutineScope {
            var transformer: Transformer? = null
            val progressJob = launch {
                val holder = ProgressHolder()
                while (true) {
                    delay(200)
                    val t = transformer ?: continue
                    if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(holder.progress / 100f)
                    }
                }
            }
            try {
                suspendCancellableCoroutine { continuation ->
                    val listener = object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (continuation.isActive) continuation.resume(Outcome.Success)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException,
                        ) {
                            if (continuation.isActive) {
                                continuation.resume(
                                    Outcome.Failure(
                                        exportException.message ?: exportException.errorCodeName,
                                        exportException.errorCode,
                                    ),
                                )
                            }
                        }
                    }
                    val t = buildTransformer(context, plan, listener)
                    transformer = t
                    continuation.invokeOnCancellation {
                        // Cancellation can arrive on any thread; Transformer wants its own looper.
                        android.os.Handler(android.os.Looper.getMainLooper()).post { t.cancel() }
                    }
                    t.start(buildComposition(project, plan), outputPath)
                }
            } finally {
                progressJob.cancel()
            }
        }
    }

    /** The Media3 effects that make up a filter. The preview and the export both use these. */
    fun filterEffects(filter: VideoFilter): List<Effect> = when (filter) {
        VideoFilter.NONE -> emptyList()
        VideoFilter.WARM -> listOf(
            RgbAdjustment.Builder()
                .setRedScale(1.12f)
                .setGreenScale(1.03f)
                .setBlueScale(0.84f)
                .build(),
        )
    }

    /** The same speed for a whole clip; each sped-up part is its own clip. */
    private class ConstantSpeed(private val speed: Float) : SpeedProvider {
        override fun getSpeed(timeUs: Long): Float = speed

        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
    }

    /** Error codes that mean the source can't be read, so a re-encode retry is pointless. */
    fun isSourceError(errorCode: Int): Boolean =
        errorCode == ExportException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            errorCode == ExportException.ERROR_CODE_IO_NO_PERMISSION
}
