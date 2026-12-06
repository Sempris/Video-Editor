package com.sempris.videoeditor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.sempris.videoeditor.ui.App
import com.sempris.videoeditor.ui.EditorViewModel
import com.sempris.videoeditor.ui.theme.VideoEditorTheme

/** The single Activity. Everything else is Compose. */
class MainActivity : ComponentActivity() {
    private val viewModel: EditorViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoEditorTheme {
                App(viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Don't keep playing the preview in the background.
        viewModel.preview.pause()
    }
}
