package com.sempris.videoeditor.editor

import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.editor.model.SourceVideo
import com.sempris.videoeditor.editor.ops.Join

fun video(
    name: String,
    durationMs: Long = 10_000,
    width: Int = 1920,
    height: Int = 1080,
    rotation: Int = 0,
    videoMime: String = "video/avc",
    audioMime: String? = "audio/mp4a-latm",
    sampleRate: Int = 48_000,
    channels: Int = 2,
    sizeBytes: Long = durationMs * 1_000,
    hdr: Boolean = false,
) = SourceVideo(
    uri = "content://test/$name",
    durationMs = durationMs,
    width = width,
    height = height,
    rotationDegrees = rotation,
    videoMimeType = videoMime,
    audioMimeType = audioMime,
    audioSampleRate = if (audioMime != null) sampleRate else 0,
    audioChannelCount = if (audioMime != null) channels else 0,
    sizeBytes = sizeBytes,
    isHdr = hdr,
)

fun projectOf(vararg sources: SourceVideo): EditProject = Join(sources.toList()).apply(EditProject())

/** Clip ranges as "name:start-end" strings, which makes assertions easy to read. */
fun EditProject.describe(): List<String> =
    clips.map { "${it.source.uri.substringAfterLast('/')}:${it.startMs}-${it.endMs}" }
