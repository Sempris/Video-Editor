package com.sempris.videoeditor.ui.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.media.rememberFrame
import com.sempris.videoeditor.ui.theme.ActionColors
import kotlin.math.roundToInt

private val TileWidth = 84.dp
private val TileHeight = 72.dp
private val TileGap = 8.dp

/**
 * The clips as big numbered tiles. Tap a tile to jump to it; press and hold, then drag, to move
 * it to another place. Shown when there are two or more clips.
 */
@Composable
fun ClipStrip(
    project: EditProject,
    currentClipIndex: Int,
    onSelect: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onDragTick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stepPx = with(LocalDensity.current) { (TileWidth + TileGap).toPx() }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val clipCount = project.clips.size
    val currentClipCount by rememberUpdatedState(clipCount)
    val targetIndex = if (draggingIndex < 0) -1 else
        (draggingIndex + (dragOffset / stepPx).roundToInt()).coerceIn(0, clipCount - 1)

    Row(
        horizontalArrangement = Arrangement.spacedBy(TileGap),
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        project.clips.forEachIndexed { index, clip ->
            key(clip.id) {
                val currentIndex by rememberUpdatedState(index)
                val isDragged = index == draggingIndex
                // Tiles between the dragged one and its target slide over to make room.
                val shift = when {
                    draggingIndex < 0 || isDragged -> 0f
                    index in (draggingIndex + 1)..targetIndex -> -stepPx
                    index in targetIndex..<draggingIndex -> stepPx
                    else -> 0f
                }
                val animatedShift by animateFloatAsState(shift, label = "shift")
                val frame by rememberFrame(clip.source.uri, clip.startMs + clip.durationMs / 2, maxSidePx = 200)
                Box(
                    Modifier
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationX = if (isDragged) dragOffset else animatedShift
                            val s = if (isDragged) 1.12f else 1f
                            scaleX = s
                            scaleY = s
                        }
                        .size(TileWidth, TileHeight)
                        .shadow(if (isDragged) 10.dp else 2.dp, RoundedCornerShape(16.dp))
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF3A3A3A))
                        .border(
                            BorderStroke(if (index == currentClipIndex) 4.dp else 0.dp, ActionColors.Split),
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { onSelect(currentIndex) }
                        .pointerInput(clip.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = currentIndex
                                    dragOffset = 0f
                                    onDragTick()
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.x
                                },
                                onDragEnd = {
                                    val from = draggingIndex
                                    val to = (from + (dragOffset / stepPx).roundToInt()).coerceIn(0, currentClipCount - 1)
                                    draggingIndex = -1
                                    dragOffset = 0f
                                    if (from >= 0 && to != from) onMove(from, to)
                                },
                                onDragCancel = {
                                    draggingIndex = -1
                                    dragOffset = 0f
                                },
                            )
                        },
                ) {
                    frame?.let {
                        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Box(
                        Modifier
                            .padding(5.dp)
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .align(Alignment.TopStart),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${index + 1}", color = Color.Black, fontSize = 15.sp)
                    }
                    speedLabel(clip.speed)?.let { SpeedBadge(it, Modifier.align(Alignment.BottomEnd).padding(5.dp)) }
                }
            }
        }
    }
}
