package com.sempris.videoeditor.ui.editor

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sempris.videoeditor.editor.model.Clip
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.media.rememberFrame
import com.sempris.videoeditor.ui.EditEffect
import com.sempris.videoeditor.ui.theme.ActionColors
import com.sempris.videoeditor.ui.theme.Cream
import kotlin.math.abs
import kotlin.math.ceil

private val HandleWidth = 26.dp
private val TouchSlop = 36.dp

private enum class DragTarget { PLAYHEAD, START, END }

/**
 * The whole edited video as one strip of frames. Drag anywhere to move the playhead; drag the two
 * chunky yellow handles to mark a part for the bin or for fast motion. Sped-up parts are tinted
 * and labelled with their speed.
 */
@Composable
fun Timeline(
    project: EditProject,
    playheadMs: Long,
    cutStartMs: Long,
    cutEndMs: Long,
    effect: EditEffect?,
    /** Tints the frames so a filter on the whole video shows here too. */
    warmTint: Boolean,
    onScrubStart: () -> Unit,
    onSeek: (Long) -> Unit,
    onHandlesChange: (Long, Long) -> Unit,
    onHandleTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val duration = project.durationMs.coerceAtLeast(1)

    // Pointer handling lives in a long-running coroutine: read fresh values through these.
    val currentPlayhead by rememberUpdatedState(playheadMs)
    val currentStart by rememberUpdatedState(cutStartMs)
    val currentEnd by rememberUpdatedState(cutEndMs)
    val currentDuration by rememberUpdatedState(duration)

    // A cut: the removed part falls down towards the bin. A split: the strip opens at the playhead.
    val effectProgress = remember(effect?.id) { Animatable(if (effect == null) 1f else 0f) }
    LaunchedEffect(effect?.id) {
        if (effect is EditEffect.Cut || effect is EditEffect.Split) {
            effectProgress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        } else {
            effectProgress.snapTo(1f)
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(104.dp)
            .padding(horizontal = HandleWidth / 2),
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        fun xOf(ms: Long) = ms.toFloat() / currentDuration * widthPx
        fun msOf(x: Float) = (x / widthPx * currentDuration).toLong().coerceIn(0, currentDuration)

        // Frames, one block per clip, as wide as the clip is long.
        Row(
            Modifier
                .fillMaxSize()
                .padding(vertical = 14.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF2B2B2B)),
        ) {
            project.clips.forEach { clip ->
                key(clip.id) {
                    ClipFrames(
                        clip,
                        Modifier
                            .weight(clip.durationMs.toFloat().coerceAtLeast(1f))
                            .fillMaxHeight()
                            .padding(horizontal = 1.dp),
                    )
                }
            }
        }
        if (warmTint) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(vertical = 14.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(ActionColors.WarmTint.copy(alpha = 0.22f)),
            )
        }

        val slopPx = with(density) { TouchSlop.toPx() }
        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(widthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val x = down.position.x
                        val toStart = abs(x - xOf(currentStart))
                        val toEnd = abs(x - xOf(currentEnd))
                        val target = when {
                            toStart <= slopPx && toStart <= toEnd -> DragTarget.START
                            toEnd <= slopPx -> DragTarget.END
                            else -> DragTarget.PLAYHEAD
                        }
                        if (target == DragTarget.PLAYHEAD) {
                            onScrubStart()
                            onSeek(msOf(x))
                        } else {
                            onHandleTick()
                        }
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChange() != Offset.Zero) {
                                val ms = msOf(change.position.x)
                                when (target) {
                                    DragTarget.PLAYHEAD -> onSeek(ms)
                                    DragTarget.START -> onHandlesChange(ms, currentEnd)
                                    DragTarget.END -> onHandlesChange(currentStart, ms)
                                }
                                change.consume()
                            }
                        }
                    }
                },
        ) {
            val top = 14.dp.toPx()
            val stripHeight = size.height - 2 * top
            val startX = xOf(cutStartMs)
            val endX = xOf(cutEndMs)

            // The marked part.
            drawRect(ActionColors.Mark.copy(alpha = 0.3f), Offset(startX, top), Size(endX - startX, stripHeight))
            drawRect(ActionColors.Mark, Offset(startX, top), Size(endX - startX, 4.dp.toPx()))
            drawRect(ActionColors.Mark, Offset(startX, size.height - top - 4.dp.toPx()), Size(endX - startX, 4.dp.toPx()))
            drawHandle(startX)
            drawHandle(endX)

            // The playhead.
            val px = xOf(playheadMs)
            drawLine(Color.Black.copy(alpha = 0.5f), Offset(px, 4.dp.toPx()), Offset(px, size.height - 4.dp.toPx()), 7.dp.toPx())
            drawLine(Color.White, Offset(px, 4.dp.toPx()), Offset(px, size.height - 4.dp.toPx()), 4.dp.toPx())
            drawCircle(Color.White, 9.dp.toPx(), Offset(px, 8.dp.toPx()))
            drawCircle(Color.Black.copy(alpha = 0.5f), 9.dp.toPx(), Offset(px, 8.dp.toPx()), style = Stroke(2.dp.toPx()))

            val p = effectProgress.value
            when (effect) {
                is EditEffect.Cut -> if (p < 1f) {
                    val x0 = effect.startFraction * size.width
                    val x1 = effect.endFraction * size.width
                    translate(top = p * 220.dp.toPx()) {
                        rotate(degrees = p * 25f, pivot = Offset((x0 + x1) / 2, top + stripHeight / 2)) {
                            drawRoundRect(
                                ActionColors.Cut.copy(alpha = 1f - p),
                                Offset(x0, top),
                                Size((x1 - x0).coerceAtLeast(8.dp.toPx()), stripHeight),
                                CornerRadius(10.dp.toPx()),
                            )
                        }
                    }
                }
                is EditEffect.Split -> {
                    // The gap stays open until the Saving screen takes over.
                    val x = effect.fraction * size.width
                    val gap = p * 28.dp.toPx()
                    drawRect(Cream, Offset(x - gap / 2, 0f), Size(gap, size.height))
                }
                else -> Unit
            }
        }
    }
}

private fun DrawScope.drawHandle(x: Float) {
    val w = HandleWidth.toPx()
    drawRoundRect(ActionColors.Mark, Offset(x - w / 2, 0f), Size(w, size.height), CornerRadius(8.dp.toPx()))
    drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(x - w / 2, 0f), Size(w, size.height), CornerRadius(8.dp.toPx()), style = Stroke(1.5.dp.toPx()))
    // Grip lines, so it looks like something to grab.
    val gripTop = size.height / 2 - 12.dp.toPx()
    for (i in -1..1) {
        val gx = x + i * 5.dp.toPx()
        drawLine(Color.Black.copy(alpha = 0.6f), Offset(gx, gripTop), Offset(gx, gripTop + 24.dp.toPx()), 2.dp.toPx())
    }
}

/** A few frames across one clip's block. */
@Composable
private fun ClipFrames(clip: Clip, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val count = ceil(maxWidth / 52.dp).toInt().coerceIn(1, 12)
        Row(Modifier.fillMaxSize()) {
            repeat(count) { i ->
                val timeMs = clip.startMs + ((i + 0.5f) / count * clip.durationMs).toLong()
                val frame by rememberFrame(clip.source.uri, timeMs, maxSidePx = 160)
                Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF3A3A3A))) {
                    frame?.let {
                        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
            }
        }
        speedLabel(clip.speed)?.let { label ->
            Box(Modifier.fillMaxSize().background(ActionColors.Fast.copy(alpha = 0.35f)))
            SpeedBadge(label, Modifier.align(Alignment.TopStart).padding(3.dp))
        }
    }
}

/** A small "2×" tag on sped-up parts. */
@Composable
fun SpeedBadge(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ActionColors.Fast)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}
