package dev.hyperqcy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.hyperqcy.designsystem.HyperQCYTheme
import dev.hyperqcy.designsystem.i18n.LocalUiLanguage
import dev.hyperqcy.ui.HyperQCYApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val style by viewModel.interfaceStyle.collectAsStateWithLifecycle()
            val language by viewModel.uiLanguage.collectAsStateWithLifecycle()
            HyperQCYTheme(style = style) {
                CompositionLocalProvider(LocalUiLanguage provides language) {
                    HyperQCYApp(viewModel)
                }
            }
        }
    }
}
