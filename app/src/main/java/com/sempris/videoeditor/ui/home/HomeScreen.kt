package com.sempris.videoeditor.ui.home

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sempris.videoeditor.R
import com.sempris.videoeditor.editor.model.EditProject
import com.sempris.videoeditor.media.SavedVideo
import com.sempris.videoeditor.media.VideoIntents
import com.sempris.videoeditor.media.rememberFrame
import com.sempris.videoeditor.media.rememberSavedThumbnail
import com.sempris.videoeditor.ui.components.formatTime
import com.sempris.videoeditor.ui.components.rememberHaptics
import com.sempris.videoeditor.ui.theme.ActionColors

/** One huge "+" to pick videos; below it, the videos saved so far. */
@Composable
fun HomeScreen(
    project: EditProject,
    savedVideos: List<SavedVideo>,
    onPickVideos: () -> Unit,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            ) {
                BigPlus(onClick = { haptics.tick(); onPickVideos() })
                if (!project.isEmpty) ContinueTile(project, onClick = { haptics.tick(); onContinue() })
            }
        }
        if (savedVideos.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.my_videos), style = MaterialTheme.typography.headlineMedium)
            }
        }
        items(savedVideos, key = { it.uri.toString() }) { video ->
            SavedTile(video, onClick = { haptics.tick(); VideoIntents.watch(context, video.uri) })
        }
    }
}

@Composable
private fun BigPlus(onClick: () -> Unit) {
    // Gently breathes so it's obvious where to tap.
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse",
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            color = ActionColors.Add,
            contentColor = Color.White,
            shape = CircleShape,
            shadowElevation = 8.dp,
            modifier = Modifier
                .size(180.dp)
                .graphicsLayer { scaleX = pulse; scaleY = pulse }
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.pick_videos), modifier = Modifier.size(120.dp))
            }
        }
        Text(stringResource(R.string.new_video), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

/** The video being edited, so going Home loses nothing. */
@Composable
private fun ContinueTile(project: EditProject, onClick: () -> Unit) {
    val first = project.clips.first()
    val frame by rememberFrame(first.source.uri, first.startMs, maxSidePx = 320)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(130.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(ActionColors.Split)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            frame?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.75f }) }
            Icon(painterResource(R.drawable.ic_play), contentDescription = null, tint = Color.White, modifier = Modifier.size(72.dp))
        }
        Text(stringResource(R.string.continue_editing), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun SavedTile(video: SavedVideo, onClick: () -> Unit) {
    val thumbnail by rememberSavedThumbnail(video.uri)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF3A3A3A))
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        thumbnail?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Icon(
            painterResource(R.drawable.ic_play),
            contentDescription = stringResource(R.string.watch),
            tint = Color.White,
            modifier = Modifier.align(Alignment.Center).size(44.dp),
        )
        if (video.durationMs > 0) {
            Text(
                formatTime(video.durationMs),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
