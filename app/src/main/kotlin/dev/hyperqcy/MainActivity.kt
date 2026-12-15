package dev.hyperqcy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zeroui.kit.components.HighRefreshRateEffect
import com.zeroui.kit.glass.OverlayHost
import dev.hyperqcy.designsystem.HyperQCYTheme
import dev.hyperqcy.designsystem.i18n.LocalUiLanguage
import dev.hyperqcy.ui.HyperQCYApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val appearance by viewModel.appearance.collectAsStateWithLifecycle()
            val language by viewModel.uiLanguage.collectAsStateWithLifecycle()
            HyperQCYTheme(settings = appearance) {
                HighRefreshRateEffect(appearance.refreshRate)
                CompositionLocalProvider(LocalUiLanguage provides language) {
                    // Hosts dialogs and menus above the page so the HyperOS glass windows can
                    // sample the page behind them.
                    OverlayHost {
                        HyperQCYApp(viewModel)
                    }
                }
            }
        }
    }
}
