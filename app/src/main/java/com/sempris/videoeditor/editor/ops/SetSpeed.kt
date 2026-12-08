package com.sempris.videoeditor.editor.ops

import com.sempris.videoeditor.editor.model.Clip
import com.sempris.videoeditor.editor.model.EditProject
import kotlin.math.roundToLong

/**
 * Fast motion: plays the part of the timeline between [startMs] and [endMs] at [speed]. Pass the
 * whole timeline to speed up the whole video.
 *
 * Clips are split at the two handles so that only the marked part changes. Neighbouring pieces of
 * the same source that end up alike are joined again, so setting a part back to normal speed
 * gives back the clips it started from (and a fast export stays possible).
 */
class SetSpeed(startMs: Long, endMs: Long, private val speed: Float) : EditOperation {
    private val rangeStart = minOf(startMs, endMs).coerceAtLeast(0)
    private val rangeEnd = maxOf(startMs, endMs)

    init {
        require(speed > 0f)
    }

    override fun apply(project: EditProject): EditProject {
        if (rangeEnd <= rangeStart || project.isEmpty) return project
        val split = project.withBoundaryAt(rangeStart).withBoundaryAt(rangeEnd)
        var clipStart = 0L
        val changed = split.clips.map { clip ->
            val middle = clipStart + clip.durationMs / 2
            clipStart += clip.durationMs
            if (middle in rangeStart..rangeEnd) clip.copy(speed = speed) else clip
        }
        val result = split.copy(clips = mergeNeighbours(changed))
        // Only splitting, with nothing sped up or slowed down, is not an edit.
        return if (result.clips.map { it.copy(id = 0) } == project.clips.map { it.copy(id = 0) }) project else result
    }

    companion object {
        /** The speed of the marked part, as the Fast button shows it: the speed where it starts. */
        fun speedAt(project: EditProject, timelineMs: Long): Float {
            val position = project.locate(timelineMs) ?: return Clip.NORMAL_SPEED
            return project.clips[position.clipIndex].speed
        }

        /** 1x -> 1.5x -> 2x -> back to 1x. */
        fun nextSpeed(current: Float): Float {
            val index = Clip.SPEEDS.indexOf(current)
            return if (index < 0) Clip.NORMAL_SPEED else Clip.SPEEDS[(index + 1) % Clip.SPEEDS.size]
        }

        /**
         * How long the part [startMs]..[endMs] will last once it plays at [speed], so the handles
         * can keep marking the same part after the change.
         */
        fun lengthAfter(project: EditProject, startMs: Long, endMs: Long, speed: Float): Long {
            var clipStart = 0L
            var sourceMs = 0.0
            for (clip in project.clips) {
                val clipEnd = clipStart + clip.durationMs
                val a = maxOf(startMs, clipStart)
                val b = minOf(endMs, clipEnd)
                if (b > a) sourceMs += (b - a) * clip.speed.toDouble()
                clipStart = clipEnd
            }
            return (sourceMs / speed).roundToLong()
        }
    }
}

/**
 * Splits the clip playing at [timelineMs] into two clips that meet there. Does nothing on a clip
 * boundary, or when one side would be shorter than [EditProject.MIN_CLIP_MS].
 */
internal fun EditProject.withBoundaryAt(timelineMs: Long): EditProject {
    val position = locate(timelineMs) ?: return this
    val clip = clips[position.clipIndex]
    val offset = position.offsetInClipMs
    if (offset <= 0 || offset >= clip.durationMs) return this
    val cutAt = clip.sourcePositionAt(offset)
    if (cutAt <= clip.startMs || cutAt >= clip.endMs) return this
    val first = clip.copy(endMs = cutAt)
    val second = clip.copy(id = nextClipId, startMs = cutAt)
    if (first.durationMs < EditProject.MIN_CLIP_MS || second.durationMs < EditProject.MIN_CLIP_MS) return this
    val newClips = clips.toMutableList().apply {
        set(position.clipIndex, first)
        add(position.clipIndex + 1, second)
    }
    return copy(clips = newClips, nextClipId = nextClipId + 1)
}

/** Joins clips that continue each other: same source, back to back, same speed and sound. */
internal fun mergeNeighbours(clips: List<Clip>): List<Clip> {
    val result = mutableListOf<Clip>()
    for (clip in clips) {
        val last = result.lastOrNull()
        if (last != null &&
            last.source == clip.source &&
            last.endMs == clip.startMs &&
            last.speed == clip.speed &&
            last.keepAudio == clip.keepAudio
        ) {
            result[result.lastIndex] = last.copy(endMs = clip.endMs)
        } else {
            result += clip
        }
    }
    return result
}
