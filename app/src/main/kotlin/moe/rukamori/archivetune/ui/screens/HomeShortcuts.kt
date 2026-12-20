/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.musicrecognition.MusicRecognitionRoute

@Immutable
data class HomeShortcut(
    val key: String,
    @DrawableRes val icon: Int,
    val title: String,
    val accent: Color,
    val onClick: () -> Unit,
)

object HomeShortcutAccents {
    val Pink = Color(0xFFFF4FA3)
    val Cyan = Color(0xFF2FD8FF)
    val Violet = Color(0xFF8B6CFF)
    val Amber = Color(0xFFFFB547)
    val Green = Color(0xFF3EE6A0)
}

@Composable
fun rememberHomeTopBarShortcuts(
    navController: NavController,
    showListenTogether: Boolean,
): List<HomeShortcut> {
    val newReleasesTitle = stringResource(R.string.new_release_albums)
    val listenTogetherTitle = stringResource(R.string.listen_together)
    val recognitionTitle = stringResource(R.string.music_recognition)
    val alarmsTitle = stringResource(R.string.music_alarms)
    return remember(navController, showListenTogether, newReleasesTitle, listenTogetherTitle, recognitionTitle, alarmsTitle) {
        listOfNotNull(
            HomeShortcut(
                key = "new_release",
                icon = R.drawable.new_release,
                title = newReleasesTitle,
                accent = HomeShortcutAccents.Pink,
                onClick = { navController.navigate("new_release") },
            ),
            if (showListenTogether) {
                HomeShortcut(
                    key = "listen_together",
                    icon = R.drawable.diversity_listen_together,
                    title = listenTogetherTitle,
                        accent = HomeShortcutAccents.Cyan,
                    onClick = { navController.navigate("listen_together_from_topbar") },
                )
            } else {
                null
            },
            HomeShortcut(
                key = "music_recognition",
                icon = R.drawable.mic,
                title = recognitionTitle,
                accent = HomeShortcutAccents.Violet,
                onClick = { navController.navigate(MusicRecognitionRoute) },
            ),
            HomeShortcut(
                key = "music_alarms",
                icon = R.drawable.alarm,
                title = alarmsTitle,
                accent = HomeShortcutAccents.Amber,
                onClick = { navController.navigate("alarms") },
            ),
        )
    }
}
