package com.hyperjoker.beam

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hyperjoker.beam.ui.BeamApp
import com.hyperjoker.beam.ui.BeamViewModel
import com.hyperjoker.beam.ui.theme.BeamTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            BeamTheme {
                BeamApp(
                    viewModel = viewModel(),
                    onExit = { finish() },
                )
            }
        }
    }
}
