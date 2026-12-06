package com.sempris.videoeditor.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sempris.videoeditor.R
import com.sempris.videoeditor.engine.ExportState
import com.sempris.videoeditor.media.rememberVideoPicker
import com.sempris.videoeditor.ui.editor.EditorScreen
import com.sempris.videoeditor.ui.export.SavingScreen
import com.sempris.videoeditor.ui.home.HomeScreen

private enum class Destination { HOME, EDITOR, SAVING }

/** Three screens and no navigation library: the state decides which one shows. */
@Composable
fun App(vm: EditorViewModel) {
    val exportState by vm.exportState.collectAsStateWithLifecycle()
    val picker = rememberVideoPicker(vm::onVideosPicked)
    val destination = when {
        exportState !is ExportState.Idle -> Destination.SAVING
        vm.screen == Screen.EDITOR && !vm.project.isEmpty -> Destination.EDITOR
        else -> Destination.HOME
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AnimatedContent(
            destination,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen",
        ) { screen ->
            when (screen) {
                Destination.HOME -> HomeScreen(
                    project = vm.project,
                    savedVideos = vm.savedVideos,
                    onPickVideos = picker::open,
                    onContinue = vm::continueEditing,
                )
                Destination.EDITOR -> EditorScreen(vm, onAddVideos = picker::open)
                Destination.SAVING -> SavingScreen(
                    state = exportState,
                    onCancel = vm::cancelExport,
                    onRetry = vm::retryExport,
                    onClose = vm::closeExport,
                )
            }
        }
        if (vm.isLoading) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(Modifier.size(96.dp), color = Color.White, strokeWidth = 10.dp)
                    Text(stringResource(R.string.loading), color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
                }
            }
        }
    }
}
