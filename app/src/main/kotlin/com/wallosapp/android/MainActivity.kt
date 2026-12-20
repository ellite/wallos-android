package com.wallosapp.android

import com.wallosapp.core.CustomColors
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.ui.Accent
import com.wallosapp.android.ui.AppViewModel
import com.wallosapp.android.ui.ThemeMode
import com.wallosapp.android.ui.WallosApp
import com.wallosapp.android.ui.WallosTheme
import com.wallosapp.android.ui.accentOf
import com.wallosapp.android.ui.themeModeOf

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun attachBaseContext(base: Context) = super.attachBaseContext(AppLanguage.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Stays until we know which screen comes first, so nothing blank shows in between.
        splash.setKeepOnScreenCondition { viewModel.settings.value == null }
        enableEdgeToEdge()
        // Not again after rotation, or the reminder's screen would keep reopening.
        if (savedInstanceState == null) open(intent)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            WallosTheme(
                themeModeOf(settings?.themeMode), accentOf(settings?.accent), CustomColors.decode(settings?.accent),
            ) { WallosApp(viewModel) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent) {
        // The way back from signing in in the browser.
        intent.data?.takeIf { it.scheme == "wallos" && it.host == "auth" }?.let(viewModel::finishBrowserSignIn)
        intent.getLongExtra(EXTRA_SUBSCRIPTION, 0).takeIf { it > 0 }?.let(viewModel::requestOpen)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
        // Also after the permission prompt closes.
        viewModel.checkReminders()
    }
}
