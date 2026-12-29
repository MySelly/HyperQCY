package dev.hyperqcy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroui.kit.glass.OverlayHost
import dev.hyperqcy.designsystem.HyperQCYTheme
import dev.hyperqcy.designsystem.i18n.LocalUiLanguage
import dev.hyperqcy.ui.HyperQCYApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applicationContext.headset.onScreenOpened()
        setContent {
            val viewModel = remember { applicationContext.headset }
            val appearance by viewModel.appearance.collectAsStateWithLifecycle()
            val language by viewModel.uiLanguage.collectAsStateWithLifecycle()
            ApplyRefreshRate(appearance.refreshRate)
            HyperQCYTheme(settings = appearance) {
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

    override fun onDestroy() {
        // Not on a rotation or when Android reclaims the activity: only when it is really over.
        if (isFinishing) applicationContext.headsetOrNull?.onScreenClosed()
        super.onDestroy()
    }
}
