/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.settings

enum class PlayerDesign(
    val label: String,
    val description: String,
) {
    IMMERSIVE("Immersion", "La pochette remplit l'écran, commandes en blanc par-dessus"),
    CINEMATIC("Cinématique", "Grande pochette carrée, fond et curseur au choix"),
    APPLE_MUSIC("Apple Music", "Fond flou aux couleurs de la pochette, qui rétrécit en pause"),
    EXPANDED("Contenu étendu", "Couleurs de la pochette, curseur ondulé et grandes commandes"),
    EDITORIAL("Éditorial", "Grand titre en italique, comme une page de magazine"),
    LOOPER("Looper", "Noir et sobre, commandes en pastilles"),
    LITTLE("Petit", "Très grand titre, l'avancement remplit l'écran"),
    ;

    val coversScreen: Boolean
        get() = this == IMMERSIVE || this == APPLE_MUSIC || this == LOOPER

    val usesArtworkColors: Boolean
        get() = this == EXPANDED || this == EDITORIAL || this == LITTLE || this == CINEMATIC
}

enum class PlayerBackdrop(
    val label: String,
) {
    THEME("Thème"),
    GRADIENT("Dégradé"),
    BLUR("Flou"),
    COLORING("Couleur"),
    BLUR_GRADIENT("Flou et dégradé"),
    GLOW("Lueur"),
    GLOW_ANIMATED("Lueur animée"),
}

enum class SliderLook(
    val label: String,
) {
    STANDARD("Standard"),
    WAVY("Ondulé"),
    THICK("Épais"),
    CIRCULAR("Circulaire"),
    SIMPLE("Simple"),
}

val AppSettings.design: PlayerDesign
    get() =
        PlayerDesign.entries.firstOrNull { it.name == playerDesign }
            ?: if (immersivePlayer) PlayerDesign.IMMERSIVE else PlayerDesign.CINEMATIC

val AppSettings.backdrop: PlayerBackdrop
    get() = PlayerBackdrop.entries.firstOrNull { it.name == playerBackdrop } ?: PlayerBackdrop.THEME

val AppSettings.slider: SliderLook
    get() = SliderLook.entries.firstOrNull { it.name == sliderLook } ?: SliderLook.STANDARD
