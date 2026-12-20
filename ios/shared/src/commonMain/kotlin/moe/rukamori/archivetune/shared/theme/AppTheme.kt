/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeNeutral
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score

data class ThemeSeed(
    val id: String,
    val name: String,
    val argb: Long,
) {
    val color: Color get() = Color(argb)
}

enum class DarkMode(
    val label: String,
) {
    AUTO("Comme l'iPhone"),
    ON("Sombre"),
    OFF("Clair"),
}

object ThemeCatalog {
    const val OPENMUSIX = "openmusix"
    const val ARTWORK = "artwork"

    val openMusixCyan = Color(0xFF4FE3FF)
    val openMusixPink = Color(0xFFFF5FB4)
    val openMusixNavy = Color(0xFF0B1428)

    val seeds: List<ThemeSeed> =
        listOf(
            ThemeSeed("default", "Rouge ArchiveTune", 0xFFED5564),
            ThemeSeed("ocean_blue", "Bleu océan", 0xFF4A90D9),
            ThemeSeed("arctic_blue", "Arctique", 0xFF00BFFF),
            ThemeSeed("midnight_navy", "Minuit", 0xFF2C3E50),
            ThemeSeed("sky_blue", "Bleu ciel", 0xFF87CEEB),
            ThemeSeed("cobalt_blue", "Bleu cobalt", 0xFF0047AB),
            ThemeSeed("electric_blue", "Bleu électrique", 0xFF7DF9FF),
            ThemeSeed("emerald_green", "Émeraude", 0xFF2ECC71),
            ThemeSeed("teal_wave", "Vague sarcelle", 0xFF1ABC9C),
            ThemeSeed("forest_green", "Vert forêt", 0xFF228B22),
            ThemeSeed("spotify_green", "Spotify", 0xFF1DB954),
            ThemeSeed("mint_fresh", "Menthe", 0xFF98FF98),
            ThemeSeed("olive_garden", "Olive", 0xFF808000),
            ThemeSeed("sage_green", "Sauge", 0xFF9CAF88),
            ThemeSeed("sunset_orange", "Coucher de soleil", 0xFFE67E22),
            ThemeSeed("golden_hour", "Heure dorée", 0xFFF39C12),
            ThemeSeed("warm_amber", "Ambre", 0xFFFFBF00),
            ThemeSeed("tangerine_blast", "Mandarine", 0xFFFF9800),
            ThemeSeed("peach", "Pêche", 0xFFFFDAB9),
            ThemeSeed("mango", "Mangue", 0xFFFF8243),
            ThemeSeed("royal_purple", "Violet royal", 0xFF9B59B6),
            ThemeSeed("lavender_dream", "Lavande", 0xFFB39DDB),
            ThemeSeed("grape_purple", "Raisin", 0xFF6B5B95),
            ThemeSeed("violet", "Violet", 0xFFEE82EE),
            ThemeSeed("amethyst", "Améthyste", 0xFF9966CC),
            ThemeSeed("ultra_violet", "Ultraviolet", 0xFF645394),
            ThemeSeed("cherry_blossom", "Sakura", 0xFFFFB7C5),
            ThemeSeed("rose_quartz", "Quartz rose", 0xFFF7CAC9),
            ThemeSeed("magenta_pop", "Magenta", 0xFFFF00FF),
            ThemeSeed("hot_pink", "Rose vif", 0xFFFF69B4),
            ThemeSeed("blush", "Rouge", 0xFFDE5D83),
            ThemeSeed("coral", "Corail", 0xFFFF7F50),
            ThemeSeed("bubblegum", "Chewing-gum", 0xFFFFC1CC),
            ThemeSeed("crimson_red", "Cramoisi", 0xFFDC143C),
            ThemeSeed("youtube_red", "YouTube", 0xFFFF0000),
            ThemeSeed("wine_red", "Bordeaux", 0xFF722F37),
            ThemeSeed("ruby_red", "Rouge rubis", 0xFFE0115F),
            ThemeSeed("scarlet", "Écarlate", 0xFFFF2400),
            ThemeSeed("charcoal", "Charbon", 0xFF36454F),
            ThemeSeed("silver", "Argent", 0xFFC0C0C0),
            ThemeSeed("slate", "Ardoise", 0xFF708090),
            ThemeSeed("graphite", "Graphite", 0xFF474747),
            ThemeSeed("terracotta", "Terre cuite", 0xFFE2725B),
            ThemeSeed("coffee", "Café", 0xFF6F4E37),
            ThemeSeed("mocha", "Moka", 0xFF967969),
            ThemeSeed("sand", "Sable", 0xFFC2B280),
            ThemeSeed("clay", "Argile", 0xFFB66A50),
            ThemeSeed("pastel_pink", "Rose pastel", 0xFFFFD1DC),
            ThemeSeed("pastel_blue", "Bleu pastel", 0xFFAEC6CF),
            ThemeSeed("pastel_green", "Vert pastel", 0xFF77DD77),
            ThemeSeed("pastel_yellow", "Jaune pastel", 0xFFFDFD96),
            ThemeSeed("pastel_purple", "Violet pastel", 0xFFB19CD9),
            ThemeSeed("neon_green", "Vert néon", 0xFF39FF14),
            ThemeSeed("neon_pink", "Rose néon", 0xFFFF10F0),
            ThemeSeed("neon_blue", "Bleu néon", 0xFF00F5FF),
            ThemeSeed("neon_orange", "Orange néon", 0xFFFF5F1F),
            ThemeSeed("synthwave", "Synthwave", 0xFFFF6EC7),
            ThemeSeed("ocean", "Océan", 0xFF006994),
            ThemeSeed("forest", "Forêt profonde", 0xFF0B3D0B),
            ThemeSeed("autumn", "Automne", 0xFFD2691E),
            ThemeSeed("winter", "Hiver", 0xFFADD8E6),
            ThemeSeed("spring", "Printemps", 0xFF98FB98),
            ThemeSeed("summer", "Été", 0xFFFFD700),
            ThemeSeed("twilight", "Crépuscule", 0xFF4B0082),
            ThemeSeed("aurora", "Aurore", 0xFF00FF7F),
        )

    fun seed(id: String): ThemeSeed? = seeds.firstOrNull { it.id == id }

    fun label(id: String): String =
        when (id) {
            OPENMUSIX -> "OpenMusix"
            ARTWORK -> "Couleur de la pochette"
            else -> seed(id)?.name ?: "OpenMusix"
        }

    fun randomId(exclude: String?): String = seeds.filter { it.id != exclude }.random().id

    fun darkMode(value: String): DarkMode = DarkMode.entries.firstOrNull { it.name == value } ?: DarkMode.ON

    private val openMusixDark =
        darkColorScheme(
            primary = openMusixCyan,
            onPrimary = Color(0xFF00222B),
            primaryContainer = Color(0xFF123A52),
            onPrimaryContainer = Color(0xFFCDF6FF),
            secondary = openMusixPink,
            onSecondary = Color(0xFF3E0024),
            background = openMusixNavy,
            surface = openMusixNavy,
            surfaceVariant = Color(0xFF1A2440),
            surfaceContainerHigh = Color(0xFF1A2440),
        )

    fun colorScheme(
        themeId: String,
        artworkSeed: Int?,
        dark: Boolean,
        pureBlack: Boolean,
    ): ColorScheme {
        val base =
            when {
                themeId == ARTWORK && artworkSeed != null -> fromSeed(artworkSeed, dark)
                themeId == OPENMUSIX || themeId == ARTWORK || seed(themeId) == null ->
                    if (dark) openMusixDark else fromSeed(openMusixCyan.toArgbInt(), false).copy(secondary = Color(0xFFB0006A))
                else -> fromSeed(seed(themeId)!!.argb.toInt(), dark)
            }
        return if (dark && pureBlack) {
            base.copy(background = Color.Black, surface = Color.Black)
        } else {
            base
        }
    }

    fun fromSeed(
        argb: Int,
        dark: Boolean,
    ): ColorScheme {
        val hct = Hct.fromInt(argb)
        val scheme: DynamicScheme =
            when {
                hct.chroma < 4.0 -> SchemeMonochrome(hct, dark, 0.0)
                hct.chroma < 12.0 -> SchemeNeutral(hct, dark, 0.0)
                else -> SchemeTonalSpot(hct, dark, 0.0)
            }
        return scheme.toColorScheme(dark)
    }

    fun seedFromPixels(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        val quantized = QuantizerCelebi.quantize(pixels, 128)
        return Score.score(quantized, desired = 1, fallbackColorArgb = null).firstOrNull()
    }

    private fun Color.toArgbInt(): Int {
        val a = (alpha * 255f + 0.5f).toInt()
        val r = (red * 255f + 0.5f).toInt()
        val g = (green * 255f + 0.5f).toInt()
        val b = (blue * 255f + 0.5f).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun c(argb: Int): Color = Color(argb.toLong() and 0xFFFFFFFFL)

    private fun DynamicScheme.toColorScheme(dark: Boolean): ColorScheme =
        if (dark) {
            darkColorScheme(
                primary = c(primary),
                onPrimary = c(onPrimary),
                primaryContainer = c(primaryContainer),
                onPrimaryContainer = c(onPrimaryContainer),
                inversePrimary = c(inversePrimary),
                secondary = c(secondary),
                onSecondary = c(onSecondary),
                secondaryContainer = c(secondaryContainer),
                onSecondaryContainer = c(onSecondaryContainer),
                tertiary = c(tertiary),
                onTertiary = c(onTertiary),
                tertiaryContainer = c(tertiaryContainer),
                onTertiaryContainer = c(onTertiaryContainer),
                background = c(background),
                onBackground = c(onBackground),
                surface = c(surface),
                onSurface = c(onSurface),
                surfaceVariant = c(surfaceVariant),
                onSurfaceVariant = c(onSurfaceVariant),
                surfaceTint = c(surfaceTint),
                inverseSurface = c(inverseSurface),
                inverseOnSurface = c(inverseOnSurface),
                error = c(error),
                onError = c(onError),
                errorContainer = c(errorContainer),
                onErrorContainer = c(onErrorContainer),
                outline = c(outline),
                outlineVariant = c(outlineVariant),
                scrim = c(scrim),
                surfaceBright = c(surfaceBright),
                surfaceContainer = c(surfaceContainer),
                surfaceContainerHigh = c(surfaceContainerHigh),
                surfaceContainerHighest = c(surfaceContainerHighest),
                surfaceContainerLow = c(surfaceContainerLow),
                surfaceContainerLowest = c(surfaceContainerLowest),
                surfaceDim = c(surfaceDim),
            )
        } else {
            lightColorScheme(
                primary = c(primary),
                onPrimary = c(onPrimary),
                primaryContainer = c(primaryContainer),
                onPrimaryContainer = c(onPrimaryContainer),
                inversePrimary = c(inversePrimary),
                secondary = c(secondary),
                onSecondary = c(onSecondary),
                secondaryContainer = c(secondaryContainer),
                onSecondaryContainer = c(onSecondaryContainer),
                tertiary = c(tertiary),
                onTertiary = c(onTertiary),
                tertiaryContainer = c(tertiaryContainer),
                onTertiaryContainer = c(onTertiaryContainer),
                background = c(background),
                onBackground = c(onBackground),
                surface = c(surface),
                onSurface = c(onSurface),
                surfaceVariant = c(surfaceVariant),
                onSurfaceVariant = c(onSurfaceVariant),
                surfaceTint = c(surfaceTint),
                inverseSurface = c(inverseSurface),
                inverseOnSurface = c(inverseOnSurface),
                error = c(error),
                onError = c(onError),
                errorContainer = c(errorContainer),
                onErrorContainer = c(onErrorContainer),
                outline = c(outline),
                outlineVariant = c(outlineVariant),
                scrim = c(scrim),
                surfaceBright = c(surfaceBright),
                surfaceContainer = c(surfaceContainer),
                surfaceContainerHigh = c(surfaceContainerHigh),
                surfaceContainerHighest = c(surfaceContainerHighest),
                surfaceContainerLow = c(surfaceContainerLow),
                surfaceContainerLowest = c(surfaceContainerLowest),
                surfaceDim = c(surfaceDim),
            )
        }
}
