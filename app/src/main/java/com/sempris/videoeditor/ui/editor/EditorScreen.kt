package com.sempris.videoeditor.ui.editor

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.compose.ContentFrame
import com.sempris.videoeditor.R
import com.sempris.videoeditor.editor.model.VideoFilter
import com.sempris.videoeditor.ui.EditEffect
import com.sempris.videoeditor.ui.EditorViewModel
import com.sempris.videoeditor.ui.components.BigActionButton
import com.sempris.videoeditor.ui.components.PillButton
import com.sempris.videoeditor.ui.components.RoundButton
import com.sempris.videoeditor.ui.components.formatTime
import com.sempris.videoeditor.ui.components.rememberHaptics
import com.sempris.videoeditor.ui.theme.ActionColors
import com.sempris.videoeditor.ui.theme.Ink

/** Preview on top, the timeline and filmstrip below it, four big buttons at the bottom. */
@Composable
fun EditorScreen(vm: EditorViewModel, onAddVideos: () -> Unit) {
    val haptics = rememberHaptics()
    val project = vm.project
    BackHandler { vm.goHome() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(vertical = 8.dp),
    ) {
        // Top corners: Home and Undo on the left, Save on the right.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            RoundButton(R.drawable.ic_home, stringResource(R.string.home), ActionColors.Neutral, onClick = vm::goHome, size = 56.dp)
            Spacer(Modifier.width(12.dp))
            RoundButton(
                R.drawable.ic_undo,
                stringResource(R.string.undo),
                ActionColors.Undo,
                enabled = vm.history.canUndo,
                onClick = { if (vm.undo()) haptics.tick() },
            )
            Spacer(Modifier.weight(1f))
            RoundButton(
                R.drawable.ic_filter,
                filterLabel(project.filter),
                ActionColors.Filter,
                onClick = { haptics.tick(); vm.nextFilter() },
            )
            Spacer(Modifier.width(12.dp))
            if (vm.saveTakesLonger) {
                Text("⏳", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(end = 8.dp))
            }
            RoundButton(
                R.drawable.ic_save,
                stringResource(R.string.save),
                ActionColors.Save,
                onClick = { haptics.tick(); vm.save() },
                size = 80.dp,
            )
        }

        Preview(vm, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Text(
                "${formatTime(vm.playheadMs)} / ${formatTime(project.durationMs)}",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            // Marks the whole video, so Fast can speed up everything at once.
            PillButton(
                R.drawable.ic_select_all,
                stringResource(R.string.all),
                if (vm.isWholeVideoMarked) ActionColors.Neutral else ActionColors.Mark,
                onClick = { haptics.tick(); vm.markWholeVideo() },
                small = true,
                contentColor = if (vm.isWholeVideoMarked) Color.White else Ink,
            )
        }

        Timeline(
            project = project,
            playheadMs = vm.playheadMs,
            cutStartMs = vm.cutStartMs,
            cutEndMs = vm.cutEndMs,
            effect = vm.effect,
            warmTint = project.filter == VideoFilter.WARM,
            onScrubStart = vm::startScrub,
            onSeek = vm::seekTo,
            onHandlesChange = vm::setHandles,
            onHandleTick = haptics::drag,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        AnimatedVisibility(project.clips.size > 1) {
            ClipStrip(
                project = project,
                currentClipIndex = project.locate(vm.playheadMs)?.clipIndex ?: -1,
                onSelect = { index -> haptics.tick(); vm.seekTo(project.clipStartMs(index)) },
                onMove = { from, to -> haptics.tick(); vm.moveClip(from, to) },
                onDragTick = haptics::drag,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val buttonModifier = Modifier.weight(1f)
            BigActionButton(R.drawable.ic_add, stringResource(R.string.add), ActionColors.Add, onClick = {
                haptics.tick()
                vm.startScrub()
                onAddVideos()
            }, modifier = buttonModifier)
            BigActionButton(R.drawable.ic_scissors, stringResource(R.string.split), ActionColors.Split, onClick = {
                if (vm.split()) haptics.tick() else haptics.reject()
            }, modifier = buttonModifier)
            BinButton(vm.effect, onClick = { if (vm.cut()) haptics.tick() else haptics.reject() }, modifier = buttonModifier)
            BigActionButton(
                R.drawable.ic_fast,
                speedLabel(vm.markedSpeed) ?: stringResource(R.string.fast),
                ActionColors.Fast,
                onClick = { if (vm.fast()) haptics.tick() else haptics.reject() },
                modifier = buttonModifier,
            )
            SoundButton(vm.project.isAudioOn, onClick = { haptics.tick(); vm.toggleSound() }, modifier = buttonModifier)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun Preview(vm: EditorViewModel, modifier: Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.togglePlay() },
        contentAlignment = Alignment.Center,
    ) {
        ContentFrame(player = vm.preview.player, modifier = Modifier.fillMaxSize(), keepContentOnReset = true)
        SpeedPop(vm.effect)
        FilterPop(vm.effect)
        AnimatedVisibility(!vm.isPlaying, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Box(
                Modifier.size(96.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_play),
                    contentDescription = stringResource(R.string.play),
                    tint = Color.Black,
                    modifier = Modifier.size(64.dp),
                )
            }
        }
    }
}

/** "1.5x" / "2x" for a sped-up part, or null at normal speed. */
fun speedLabel(speed: Float): String? = when {
    speed == 1f -> null
    speed % 1f == 0f -> "${speed.toInt()}×"
    else -> "$speed×"
}

/** A big "2×" that zooms over the video and fades when Fast is tapped. */
@Composable
private fun SpeedPop(effect: EditEffect?) {
    val speedEffect = effect as? EditEffect.Speed ?: return
    val progress = remember(speedEffect.id) { Animatable(0f) }
    LaunchedEffect(speedEffect.id) { progress.animateTo(1f, tween(900)) }
    val p = progress.value
    if (p >= 1f) return
    Text(
        speedLabel(speedEffect.speed) ?: "1×",
        color = Color.White,
        style = MaterialTheme.typography.headlineLarge,
        fontSize = 96.sp,
        modifier = Modifier.graphicsLayer {
            val scale = 0.6f + p * 0.9f
            scaleX = scale
            scaleY = scale
            alpha = 1f - p
        },
    )
}

/** The Filter button's word: the filter that is on, or "Filter" when none is. */
@Composable
private fun filterLabel(filter: VideoFilter): String = stringResource(
    when (filter) {
        VideoFilter.NONE -> R.string.filter
        VideoFilter.WARM -> R.string.filter_warm
    },
)

/** A warm glow washes over the video and the filter's name pops up when it changes. */
@Composable
private fun FilterPop(effect: EditEffect?) {
    val filterEffect = effect as? EditEffect.Filter ?: return
    val progress = remember(filterEffect.id) { Animatable(0f) }
    LaunchedEffect(filterEffect.id) { progress.animateTo(1f, tween(900)) }
    val p = progress.value
    if (p >= 1f) return
    val glow = if (filterEffect.filter == VideoFilter.WARM) ActionColors.WarmTint else Color.White
    Box(Modifier.fillMaxSize().background(glow.copy(alpha = 0.45f * (1f - p))))
    Text(
        filterLabel(filterEffect.filter).let { if (filterEffect.filter == VideoFilter.NONE) "✕" else it },
        color = Color.White,
        style = MaterialTheme.typography.headlineLarge,
        fontSize = 64.sp,
        modifier = Modifier.graphicsLayer {
            val scale = 0.7f + p * 0.6f
            scaleX = scale
            scaleY = scale
            alpha = 1f - p
        },
    )
}

/** The bin wobbles when a part falls into it. */
@Composable
private fun BinButton(effect: EditEffect?, onClick: () -> Unit, modifier: Modifier) {
    val wobble = remember { Animatable(0f) }
    LaunchedEffect((effect as? EditEffect.Cut)?.id) {
        if (effect is EditEffect.Cut) {
            kotlinx.coroutines.delay(350)
            wobble.snapTo(18f)
            wobble.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 400f))
        }
    }
    BigActionButton(
        R.drawable.ic_bin,
        stringResource(R.string.cut),
        ActionColors.Cut,
        onClick = onClick,
        modifier = modifier.graphicsLayer { rotationZ = wobble.value },
    )
}

/** The speaker: crossed out when the sound is off. */
@Composable
private fun SoundButton(isOn: Boolean, onClick: () -> Unit, modifier: Modifier) {
    BigActionButton(
        icon = R.drawable.ic_volume_on,
        label = stringResource(if (isOn) R.string.sound else R.string.mute),
        color = ActionColors.Sound,
        onClick = onClick,
        modifier = modifier,
        iconContent = {
            AnimatedContent(
                isOn,
                transitionSpec = { (scaleIn(spring(dampingRatio = 0.4f)) + fadeIn()) togetherWith fadeOut() },
                label = "speaker",
            ) { on ->
                Icon(
                    painterResource(if (on) R.drawable.ic_volume_on else R.drawable.ic_volume_off),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
            }
        },
    )
}
