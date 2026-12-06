package com.sempris.videoeditor.ui.export

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sempris.videoeditor.R
import com.sempris.videoeditor.engine.ExportState
import com.sempris.videoeditor.media.VideoIntents
import com.sempris.videoeditor.ui.components.PillButton
import com.sempris.videoeditor.ui.components.RoundButton
import com.sempris.videoeditor.ui.components.rememberHaptics
import com.sempris.videoeditor.ui.theme.ActionColors

/** A big progress circle, then "Done!" with Watch and Share. */
@Composable
fun SavingScreen(
    state: ExportState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onClose: (toHome: Boolean) -> Unit,
) {
    BackHandler {
        // Back while saving keeps saving (it runs in the background); afterwards it returns to the editor.
        if (state !is ExportState.Running) onClose(false)
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        AnimatedContent(
            targetState = state,
            contentKey = { it::class },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "saving",
            modifier = Modifier.fillMaxSize(),
        ) { s ->
            when (s) {
                is ExportState.Running -> Running(s, onCancel)
                is ExportState.Done -> Done(s, onClose)
                is ExportState.Failed -> Failed(s, onRetry, onClose)
                ExportState.Idle -> Box(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun Running(state: ExportState.Running, onCancel: () -> Unit) {
    val progress by animateFloatAsState(state.progress, label = "progress")
    Box(Modifier.fillMaxSize()) {
        RoundButton(
            R.drawable.ic_close,
            stringResource(R.string.stop),
            ActionColors.Neutral,
            onClick = onCancel,
            size = 56.dp,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.size(240.dp),
                    color = ActionColors.Save,
                    strokeWidth = 22.dp,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round,
                )
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.headlineLarge)
            }
            Spacer(Modifier.height(32.dp))
            Text(
                stringResource(if (state.job.projects.size > 1) R.string.saving_two else R.string.saving),
                style = MaterialTheme.typography.headlineMedium,
            )
            if (state.takesLonger) {
                Text(
                    "⏳ " + stringResource(R.string.takes_longer),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun Done(state: ExportState.Done, onClose: (Boolean) -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        haptics.tick()
        pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 300f))
    }
    Box(Modifier.fillMaxSize()) {
        RoundButton(
            R.drawable.ic_home,
            stringResource(R.string.home),
            ActionColors.Neutral,
            onClick = { onClose(true) },
            size = 56.dp,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                Modifier
                    .size(200.dp)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .clip(CircleShape)
                    .background(ActionColors.Save),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(140.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(if (state.videos.size > 1) R.string.done_two else R.string.done),
                style = MaterialTheme.typography.headlineLarge,
            )
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton(
                    R.drawable.ic_play,
                    stringResource(R.string.watch),
                    ActionColors.Watch,
                    onClick = { haptics.tick(); state.videos.firstOrNull()?.let { VideoIntents.watch(context, it) } },
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    R.drawable.ic_share,
                    stringResource(R.string.share),
                    ActionColors.Share,
                    onClick = { haptics.tick(); VideoIntents.share(context, state.videos) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun Failed(state: ExportState.Failed, onRetry: () -> Unit, onClose: (Boolean) -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = ActionColors.Cut, modifier = Modifier.size(160.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(
                when (state.reason) {
                    ExportState.Failed.Reason.NOT_ENOUGH_SPACE -> R.string.error_space
                    ExportState.Failed.Reason.SOURCE_GONE -> R.string.error_source
                    ExportState.Failed.Reason.OTHER -> R.string.error_other
                },
            ),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
            PillButton(R.drawable.ic_undo, stringResource(R.string.back), ActionColors.Neutral, onClick = { onClose(false) }, modifier = Modifier.weight(1f))
            PillButton(R.drawable.ic_refresh, stringResource(R.string.again), ActionColors.Save, onClick = onRetry, modifier = Modifier.weight(1f))
        }
    }
}
