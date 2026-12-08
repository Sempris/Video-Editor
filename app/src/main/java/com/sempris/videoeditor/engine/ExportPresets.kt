package com.sempris.videoeditor.engine

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.VideoFilter

/**
 * Output settings. Only [SAME_AS_INPUT] is used today; [SMALL_FOR_SHARING] is ready for a
 * quality option later.
 */
enum class ExportPreset(
    /** Longest side of the output in pixels when re-encoding, or null to keep the input size. */
    val maxLongSide: Int?,
) {
    SAME_AS_INPUT(maxLongSide = null),
    SMALL_FOR_SHARING(maxLongSide = 1280),
}

/** How Transformer should treat the samples. */
enum class ExportMode {
    /** Samples are copied (transmuxed) as they are: takes seconds. */
    COPY,

    /** One clip that starts mid-file: only the frames near the cut are re-encoded. */
    TRIM_OPTIMIZED,

    /** Everything is decoded and encoded again: frame-accurate but slower. */
    REENCODE,
}

/** Codec names, kept as plain strings so planning needs no Android or Media3 types. */
object Mime {
    const val H264 = "video/avc"
    const val HEVC = "video/hevc"
    const val AAC = "audio/mp4a-latm"
}

/** What one export will do. Built by [ExportPlanner], turned into Media3 objects by CompositionBuilder. */
data class ExportPlan(
    val mode: ExportMode,
    /** Whether the result has a sound track at all. */
    val includeAudio: Boolean,
    /** Multi-clip exports only: copy the audio samples instead of re-encoding them. */
    val copyAudio: Boolean,
    /** Re-encode only: target video codec. Null means keep the input's codec. */
    val videoMimeType: String?,
    /** Re-encode only: target audio codec. */
    val audioMimeType: String?,
    /** Re-encode only: frame size to scale every clip to (letterboxed), or null to keep sizes. */
    val outputWidth: Int?,
    val outputHeight: Int?,
    /** Re-encode only: HDR input is tone-mapped to SDR because the target codec can't keep it. */
    val toneMapHdr: Boolean,
    /** Rough size of the result, to check free space before starting. */
    val estimatedBytes: Long,
) {
    /** Show the "this one takes longer" hint. */
    val takesLonger: Boolean get() = mode == ExportMode.REENCODE
}

/**
 * Decides, from the clip list alone, whether an export can be a fast copy.
 *
 * Speed rules from the plan:
 * - Keep the input's own codecs so Transformer copies samples instead of re-encoding.
 * - A single clip that starts mid-file uses trim optimization (re-encodes only the first frames).
 * - Joining clips whose formats differ needs a re-encode to H.264 + AAC.
 * - Fast motion changes every frame's timing, and a filter changes every pixel, so both always
 *   need a re-encode.
 * - A clip that starts mid-file in a multi-clip export is re-encoded, because a copy would have to
 *   start at the key frame before the handle and so keep part of the removed piece. MP4 edit lists
 *   are not used for the same reason: the removed part would stay recoverable in the file.
 */
object ExportPlanner {

    fun plan(
        project: EditProject,
        preset: ExportPreset = ExportPreset.SAME_AS_INPUT,
        forceReencode: Boolean = false,
    ): ExportPlan {
        require(!project.isEmpty) { "Nothing to export" }
        val clips = project.clips
        val sources = clips.map { it.source }
        val includeAudio = project.hasAudibleAudio
        val estimated = estimateBytes(project)

        val needsResize = preset.maxLongSide != null &&
            sources.any { maxOf(it.width, it.height) > preset.maxLongSide }

        val sameVideoFormat = sources.all {
            it.videoMimeType != null &&
                it.videoMimeType == sources[0].videoMimeType &&
                it.width == sources[0].width &&
                it.height == sources[0].height &&
                it.rotationDegrees == sources[0].rotationDegrees &&
                it.isHdr == sources[0].isHdr
        }
        val audioClips = clips.filter { it.hasAudibleAudio }
        val sameAudioFormat = audioClips.all {
            it.source.audioMimeType == audioClips[0].source.audioMimeType &&
                it.source.audioSampleRate == audioClips[0].source.audioSampleRate &&
                it.source.audioChannelCount == audioClips[0].source.audioChannelCount
        }
        // Audio can only be copied when every clip contributes sound: gaps need generated silence.
        val copyAudio = includeAudio && audioClips.size == clips.size && sameAudioFormat

        val mode = when {
            forceReencode || needsResize || project.hasSpeedChange || project.filter != VideoFilter.NONE ->
                ExportMode.REENCODE
            clips.size == 1 -> if (clips[0].startMs > 0) ExportMode.TRIM_OPTIMIZED else ExportMode.COPY
            sameVideoFormat && clips.all { it.startMs == 0L } -> ExportMode.COPY
            else -> ExportMode.REENCODE
        }

        if (mode != ExportMode.REENCODE) {
            return ExportPlan(
                mode = mode,
                includeAudio = includeAudio,
                copyAudio = copyAudio,
                videoMimeType = null,
                audioMimeType = null,
                outputWidth = null,
                outputHeight = null,
                toneMapHdr = false,
                estimatedBytes = estimated,
            )
        }

        // Re-encode: keep HEVC when every input is HEVC (that also keeps HDR), else H.264.
        val allHevc = sources.all { it.videoMimeType == Mime.HEVC }
        val videoMime = if (allHevc) Mime.HEVC else Mime.H264
        val (width, height) = outputSize(project, preset, needsResize || !sameVideoFormat)
        return ExportPlan(
            mode = ExportMode.REENCODE,
            includeAudio = includeAudio,
            copyAudio = false,
            videoMimeType = videoMime,
            audioMimeType = Mime.AAC,
            outputWidth = width,
            outputHeight = height,
            toneMapHdr = sources.any { it.isHdr } && videoMime != Mime.HEVC,
            estimatedBytes = estimated,
        )
    }

    /**
     * Mixed sizes are fitted into the first clip's frame (portrait stays portrait), so the joined
     * video doesn't jump around. Returns nulls when every clip already has the same size.
     */
    private fun outputSize(project: EditProject, preset: ExportPreset, resize: Boolean): Pair<Int?, Int?> {
        if (!resize) return null to null
        val first = project.clips[0].source
        var w = first.displayWidth
        var h = first.displayHeight
        val maxSide = preset.maxLongSide
        if (maxSide != null && maxOf(w, h) > maxSide) {
            val scale = maxSide.toDouble() / maxOf(w, h)
            w = (w * scale).toInt()
            h = (h * scale).toInt()
        }
        // Encoders want even dimensions.
        return (w and 1.inv()) to (h and 1.inv())
    }

    /**
     * Size of the kept parts at the sources' average bitrate, plus 10 % for re-encoding overhead.
     * Uses the source length even for sped-up parts: the encoder spends about as many bytes on
     * those frames, and over-estimating only makes the free-space check safer.
     */
    fun estimateBytes(project: EditProject): Long =
        (project.clips.sumOf { it.source.bytesPerMs * it.sourceDurationMs } * 1.1).toLong()
}
