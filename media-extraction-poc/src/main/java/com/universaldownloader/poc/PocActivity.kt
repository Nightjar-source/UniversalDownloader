package com.universaldownloader.poc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.universaldownloader.poc.ui.PocScreen
import com.universaldownloader.poc.ui.PocTheme
import com.universaldownloader.poc.ui.PocViewModel

/**
 * Launcher activity of the isolated yt-dlp Proof of Concept. Deliberately has
 * no dependency on :app — the main application is untouched by this module.
 */
class PocActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            PocTheme {
                val viewModel: PocViewModel = viewModel()
                PocScreen(viewModel)
            }
        }
    }
}
