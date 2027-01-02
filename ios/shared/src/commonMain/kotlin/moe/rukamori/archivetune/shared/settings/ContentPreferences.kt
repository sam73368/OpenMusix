/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.settings

import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.YouTubeLocale

/** The settings that change what YouTube Music answers, for the code that has no access to the settings. */
object ContentPreferences {
    var hideExplicit = false
        private set

    private var hideAi = false
    private var hideAiModerate = false

    fun apply(settings: AppSettings) {
        hideExplicit = settings.hideExplicit
        hideAi = settings.hideAiContent
        hideAiModerate = settings.hideAiModerate
        val locale = YouTubeLocale(gl = settings.contentCountry, hl = settings.contentLanguage)
        if (YouTube.innerTube.locale != locale) YouTube.innerTube.locale = locale
    }

    fun <T : YTItem> allowed(items: List<T>): List<T> =
        if (!hideExplicit && !hideAi) {
            items
        } else {
            items.filterNot { (hideExplicit && it.explicit) || (hideAi && AiContentFilter.shared.hides(it, hideAiModerate)) }
        }

    val languages =
        listOf(
            "fr" to "Français",
            "en" to "English",
            "es" to "Español",
            "de" to "Deutsch",
            "it" to "Italiano",
            "pt" to "Português",
            "nl" to "Nederlands",
            "ar" to "العربية",
            "ja" to "日本語",
            "ko" to "한국어",
            "zh-CN" to "中文",
            "ru" to "Русский",
            "hi" to "हिन्दी",
            "tr" to "Türkçe",
            "pl" to "Polski",
        )

    val countries =
        listOf(
            "CA" to "Canada",
            "FR" to "France",
            "BE" to "Belgique",
            "CH" to "Suisse",
            "US" to "États-Unis",
            "GB" to "Royaume-Uni",
            "DE" to "Allemagne",
            "ES" to "Espagne",
            "IT" to "Italie",
            "PT" to "Portugal",
            "NL" to "Pays-Bas",
            "BR" to "Brésil",
            "MX" to "Mexique",
            "JP" to "Japon",
            "KR" to "Corée du Sud",
            "IN" to "Inde",
            "AU" to "Australie",
            "MA" to "Maroc",
            "DZ" to "Algérie",
            "TN" to "Tunisie",
            "SN" to "Sénégal",
            "CI" to "Côte d'Ivoire",
            "HT" to "Haïti",
        )
}
