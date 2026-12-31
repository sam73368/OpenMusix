/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.automotive

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.CompositionLocalProvider
import dagger.hilt.android.AndroidEntryPoint
import moe.rukamori.archivetune.LocalPlayerAwareWindowInsets
import moe.rukamori.archivetune.LocalStableSystemBarsTopPadding
import moe.rukamori.archivetune.MainActivity
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.ui.screens.settings.AndroidAutoSettingsRoute
import moe.rukamori.archivetune.ui.theme.ArchiveTuneTheme

@AndroidEntryPoint
class AutomotiveSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val insets = WindowInsets.safeDrawing
            ArchiveTuneTheme(disableAnimations = true) {
                CompositionLocalProvider(
                    LocalPlayerAwareWindowInsets provides insets,
                    LocalStableSystemBarsTopPadding provides insets.asPaddingValues().calculateTopPadding(),
                ) {
                    AndroidAutoSettingsRoute(
                        onBack = ::finish,
                        onBackLongClick = ::finish,
                        titleRes = R.string.automotive_settings,
                        onOpenFullApp = { openFullApp(null) },
                        onOpenAccounts = { openFullApp("settings/account") },
                    )
                }
            }
        }
    }

    private fun openFullApp(route: String?) {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                route?.let { putExtra("navigate_to", it) }
            },
        )
    }
}
