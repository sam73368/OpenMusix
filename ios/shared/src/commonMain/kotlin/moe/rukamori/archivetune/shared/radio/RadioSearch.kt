/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Ranking of radio stations for the Radio tab's search, and the name matching
 * that links a curated station to its directory entry. Pure Kotlin: the
 * Android and iOS copies of this file only differ by their package name.
 */

package moe.rukamori.archivetune.shared.radio

import kotlin.math.abs
import kotlin.math.log10

/** What the search knows about a station, whatever it comes from. */
data class RadioSearchEntry(
    val mediaId: String,
    val name: String,
    /** City, province, frequency, description: matched, but worth less than the name. */
    val details: String = "",
    val tags: String = "",
    val countryCode: String = "",
    val popularity: Int = 0,
    val curated: Boolean = false,
)

object RadioSearch {
    private val accents =
        mapOf(
            'à' to 'a', 'â' to 'a', 'ä' to 'a', 'á' to 'a', 'ã' to 'a', 'å' to 'a', 'ç' to 'c', 'é' to 'e', 'è' to 'e',
            'ê' to 'e', 'ë' to 'e', 'î' to 'i', 'ï' to 'i', 'í' to 'i', 'ì' to 'i', 'ô' to 'o', 'ö' to 'o', 'ó' to 'o',
            'ò' to 'o', 'õ' to 'o', 'ø' to 'o', 'ù' to 'u', 'û' to 'u', 'ü' to 'u', 'ú' to 'u', 'ÿ' to 'y', 'ñ' to 'n',
        )
    private val separators = Regex("[^a-z0-9.]+")

    /** A dot is only kept inside a number: "JAZZ.FM91" is two words, "98.5" is one. */
    private val looseDot = Regex("(?<![0-9])\\.|\\.(?![0-9])")
    private val bandNumber = Regex("(fm|am)([0-9][0-9.]*)")
    private val fmFrequency = Regex("(8[7-9]|9[0-9]|10[0-8])\\.[0-9]")
    private val gluedFrequency = Regex("(8[7-9]|9[0-9]|10[0-8])[0-9]")
    private val callSign = Regex("[ckw][a-z]{3}")

    /** Words that say nothing about which station is wanted. */
    private val noise =
        setOf("radio", "fm", "am", "la", "le", "les", "the", "de", "du", "des", "et", "station", "web", "live", "en", "direct")

    /** Words a directory adds to a name without making it another station. */
    private val decoration =
        noise +
            setOf(
                "hd", "hq", "hd1", "aac", "aac+", "mp3", "kbps", "kbs", "128", "192", "256", "320", "64", "48", "96", "canada", "qc",
                "quebec", "montreal", "on", "bc", "ab", "usa", "us", "stream", "online", "hls", "stereo",
            )

    /** What people type, against the words the directory uses. */
    private val synonyms =
        mapOf(
            "info" to listOf("news", "nouvelles", "talk"),
            "infos" to listOf("news", "nouvelles", "info"),
            "nouvelles" to listOf("news", "info"),
            "news" to listOf("info", "nouvelles"),
            "sport" to listOf("sports"),
            "sports" to listOf("sport"),
            "classique" to listOf("classical", "classic"),
            "classical" to listOf("classique"),
            "retro" to listOf("oldies", "80s", "nostalgie"),
            "oldies" to listOf("retro", "80s"),
            "hits" to listOf("top 40", "pop"),
            "anglais" to listOf("english"),
            "francais" to listOf("french", "francophone"),
            "communautaire" to listOf("community"),
            "chretienne" to listOf("christian", "gospel"),
            "electro" to listOf("electronic", "dance", "house"),
            "detente" to listOf("chillout", "lounge", "ambient"),
            "noel" to listOf("christmas"),
            "rap" to listOf("hip hop", "hiphop"),
        )

    /** Lower case, no accents, "98,5" as "98.5", everything else separated by single spaces. */
    fun fold(value: String): String =
        buildString {
            value.lowercase().forEach { char ->
                when {
                    char == ',' -> append('.')
                    char == '’' || char == '\'' -> append(' ')
                    else -> append(accents[char] ?: char)
                }
            }
        }.replace(looseDot, " ")
            .replace(separators, " ")
            .split(' ')
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    /** Words of a name or query; "98 5" becomes one frequency word. */
    fun tokens(value: String): List<String> {
        val raw = fold(value).split(' ').filter { it.isNotEmpty() }
        val result = ArrayList<String>(raw.size)
        var index = 0
        while (index < raw.size) {
            val joined = if (index + 1 < raw.size && raw[index + 1].length == 1) "${raw[index]}.${raw[index + 1]}" else null
            if (joined != null && fmFrequency.matches(joined)) {
                result += joined
                index += 2
            } else {
                result += raw[index]
                index++
            }
        }
        return result
    }

    /** The words of [query] that must be found; only noise words when there is nothing else. */
    fun wantedTokens(query: String): List<String> {
        val all = tokens(query)
        return all.filterNot { it in noise }.ifEmpty { all }.distinct()
    }

    /**
     * Best stations for [query], best first. Every meaningful word has to be found in a station
     * (with typos and prefixes allowed); when no station has them all, those with at least half.
     */
    fun rank(
        query: String,
        entries: List<RadioSearchEntry>,
        limit: Int = 80,
    ): List<RadioSearchEntry> {
        val wanted = wantedTokens(query)
        if (wanted.isEmpty()) return emptyList()
        val foldedQuery = tokens(query).joinToString(" ")
        val scored = entries.mapNotNull { entry -> score(entry, wanted, foldedQuery) }
        val complete = scored.filter { it.found == wanted.size }
        val kept = complete.ifEmpty { scored.filter { it.found * 2 >= wanted.size } }
        return dedupe(kept.sortedByDescending { it.score }.map { it.entry }).take(limit)
    }

    private class Scored(
        val entry: RadioSearchEntry,
        val score: Double,
        val found: Int,
    )

    private fun score(
        entry: RadioSearchEntry,
        wanted: List<String>,
        foldedQuery: String,
    ): Scored? {
        val nameTokens = tokens(entry.name)
        val detailTokens = tokens(entry.details)
        val tagTokens = tokens(entry.tags.replace(',', ' '))
        val compactName = nameTokens.joinToString("")
        var found = 0
        var nameHits = 0
        var sum = 0.0
        wanted.forEach { token ->
            val inName = nameScore(token, nameTokens, compactName)
            var best = inName
            best = maxOf(best, wordScore(token, detailTokens) * if (token.isFrequency()) 0.9 else 0.7)
            best = maxOf(best, wordScore(token, tagTokens) * 0.5)
            if (best < 0.5) {
                synonyms[token]?.forEach { other ->
                    val parts = other.split(' ')
                    if (parts.all { it in nameTokens }) best = maxOf(best, 0.5)
                    if (parts.all { it in tagTokens || it in detailTokens }) best = maxOf(best, 0.45)
                }
            }
            if (best > 0.0) found++
            if (inName > 0.0) nameHits++
            sum += best
        }
        if (found == 0) return null
        val foldedName = nameTokens.joinToString(" ")
        var total = sum / wanted.size * 100
        if (foldedName == foldedQuery) {
            total += 40
        } else if (foldedName.startsWith("$foldedQuery ")) {
            total += 20
        }
        // "CKOI" before "Les amis de CKOI, l'émission".
        if (nameTokens.isNotEmpty()) total += 10.0 * nameHits / maxOf(nameTokens.size, wanted.size)
        if (entry.curated) total += 20
        // Stations from here first: "Radio X" is Québec City's before Greece's.
        total +=
            when {
                entry.countryCode == "CA" && RadioPlaces.isQuebec(entry.details) -> 45
                entry.countryCode == "CA" -> 35
                entry.countryCode == "US" -> 15
                else -> 0
            }
        total += (log10(1.0 + entry.popularity) * 4).coerceAtMost(16.0)
        return Scored(entry, total, found)
    }

    private fun nameScore(
        token: String,
        nameTokens: List<String>,
        compactName: String,
    ): Double {
        val word = wordScore(token, nameTokens)
        if (word >= 0.95) return word
        // "rougefm", "fm93", "cbcradio": words the station writes apart.
        if (token.length >= 4 && compactName.contains(token)) return maxOf(word, 0.7)
        return word
    }

    private fun wordScore(
        token: String,
        words: List<String>,
    ): Double {
        var best = 0.0
        words.forEach { word ->
            val value =
                when {
                    word == token -> 1.0
                    // "985" for "98.5", and the other way round.
                    gluedFrequency.matches(token) && word == token.glueToFrequency() -> 0.95
                    gluedFrequency.matches(word) && token == word.glueToFrequency() -> 0.95
                    token[0].isDigit() -> if (token.length >= 2 && word.startsWith("$token.")) 0.8 else 0.0
                    token.length >= 2 && word.startsWith(token) -> 0.75
                    token.length >= 4 && isTypo(token, word) -> 0.6
                    else -> 0.0
                }
            if (value > best) best = value
        }
        return best
    }

    private fun String.isFrequency() = fmFrequency.matches(this)

    private fun String.glueToFrequency() = dropLast(1) + "." + last()

    /** One wrong, missing, extra or swapped letter (two from eight letters), also while still typing the word. */
    private fun isTypo(
        typed: String,
        word: String,
    ): Boolean {
        if (word.length < 4 || word[0].isDigit()) return false
        // Four-letter call signs are one letter apart from each other: CKOI is not CKOY.
        if (typed.length == 4 && callSign.matches(typed) && callSign.matches(word)) return typed.toSet() == word.toSet() && distance(typed, word, 1) <= 1
        val allowed = if (typed.length >= 8) 2 else 1
        if (distance(typed, word, allowed) <= allowed) return true
        return typed.length >= 5 && word.length > typed.length && distance(typed, word.take(typed.length), 1) <= 1
    }

    /** Edit distance where swapping two neighbours counts once; stops early above [limit]. */
    fun distance(
        a: String,
        b: String,
        limit: Int,
    ): Int {
        if (abs(a.length - b.length) > limit) return limit + 1
        var beforePrevious = IntArray(b.length + 1)
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowBest = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var value = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) value = minOf(value, beforePrevious[j - 2] + 1)
                current[j] = value
                rowBest = minOf(rowBest, value)
            }
            if (rowBest > limit) return limit + 1
            val spare = beforePrevious
            beforePrevious = previous
            previous = current
            current = spare
        }
        return previous[b.length]
    }

    /** Removes the copies of a station the directory lists several times (one per bitrate, usually); keeps the first. */
    private fun dedupe(entries: List<RadioSearchEntry>): List<RadioSearchEntry> {
        val seen = HashSet<String>()
        return entries.filter { seen.add(it.countryCode + "|" + identity(it.name)) }
    }

    /** What is left of a name without its decoration: equal for "CKOI 96.9 FM", "ckoi 96,9" and "CKOI 96.9 (AAC)". */
    fun identity(name: String): String {
        val all = tokens(name)
        return all
            .filterNot { it in decoration }
            .ifEmpty { all }
            .distinct()
            .sorted()
            .joinToString(" ")
    }

    /**
     * True when [candidate] is a directory or logo entry of the station called [name]: it holds every
     * meaningful word of [name], city included ("98.5 Montreal" is not Kitchener's 98.5), or the same call
     * sign and frequency.
     */
    fun sameStation(
        name: String,
        candidate: String,
    ): Boolean {
        val wanted = tokens(name).filterNot { it in noise }
        val words = tokens(candidate)
        if (wanted.isEmpty()) return tokens(name) == words
        if (wanted.all { token -> words.any { it.isWord(token) } || isSplitIn(token, words) }) return true
        // A lone call sign is unique in North America, but "coin" or "cash" is only a word: ask for the frequency too.
        val sign = wanted.firstOrNull { callSign.matches(it) } ?: return false
        val frequency = wanted.firstOrNull { it.isFrequency() } ?: return false
        return sign in words && frequency in words
    }

    /** "fm91" is the word "91", "chomfm" is the word "chom". */
    private fun String.isWord(token: String) =
        this == token || (length == token.length + 2 && startsWith(token) && (endsWith("fm") || endsWith("am"))) ||
            bandNumber.matchEntire(this)?.groupValues?.get(2) == token

    /** "fm93" written "FM 93" by the other side. */
    private fun isSplitIn(
        token: String,
        words: List<String>,
    ): Boolean = (0 until words.size - 1).any { words[it] + words[it + 1] == token }

    /** True when [candidate] adds nothing to the curated station, so the list shows it once. */
    fun isCopyOf(
        curatedName: String,
        curatedQuery: String?,
        curatedDetails: String,
        candidate: String,
    ): Boolean {
        if (!sameStation(curatedQuery ?: curatedName, candidate) && !sameStation(curatedName, candidate)) return false
        val known = (tokens(curatedName) + tokens(curatedQuery.orEmpty()) + tokens(curatedDetails)).toSet() + decoration
        return tokens(candidate).all { word -> word in known || callSign.matches(word) }
    }

    /** Queries sent to the directory: it only finds one exact piece of a name, so several spellings are tried. */
    fun directoryNames(query: String): List<String> {
        val trimmed = query.trim()
        val folded = tokens(trimmed).joinToString(" ")
        val longest = wantedTokens(trimmed).filter { it.length >= 3 }.maxByOrNull { it.length }
        return listOfNotNull(trimmed, folded, longest).filter { it.length >= 2 }.distinctBy { it.lowercase() }
    }

    /** Directory tags worth asking for [query] ("info" finds the stations tagged "news"). */
    fun directoryTags(query: String): List<String> {
        val wanted = wantedTokens(query)
        if (wanted.size != 1) return emptyList()
        val word = wanted.single()
        if (word.length < 3 || word[0].isDigit()) return emptyList()
        return (listOf(word) + synonyms[word].orEmpty()).take(2)
    }
}

/** The kinds of station offered as filters. */
enum class RadioGenre(
    val nameFr: String,
    val nameEn: String,
    private val words: List<String>,
    /** Tag asked to the directory for countries that are not indexed on the device. */
    val directoryTag: String,
) {
    NEWS("Info", "News", listOf("news", "info", "talk", "nouvelles", "opinion", "debats", "public"), "news"),
    SPORTS("Sports", "Sports", listOf("sports", "sport", "hockey"), "sports"),
    HITS("Hits", "Hits", listOf("pop", "hits", "top40", "chr", "adulte", "contemporary", "succes"), "pop"),
    ROCK("Rock", "Rock", listOf("rock", "alternative", "metal", "indie", "punk"), "rock"),
    COUNTRY("Country", "Country", listOf("country", "folk", "bluegrass"), "country"),
    JAZZ("Jazz et blues", "Jazz and blues", listOf("jazz", "blues", "soul", "swing"), "jazz"),
    CLASSICAL("Classique", "Classical", listOf("classical", "classique", "opera", "baroque"), "classical"),
    OLDIES("Rétro", "Oldies", listOf("oldies", "retro", "80s", "70s", "60s", "90s", "nostalgie"), "oldies"),
    DANCE("Électro", "Dance", listOf("dance", "electronic", "electro", "house", "techno", "trance"), "dance"),
    URBAN("Hip-hop", "Hip-hop", listOf("hiphop", "hip", "rap", "rnb", "urban"), "hip hop"),
    COMMUNITY("Communautaire", "Community", listOf("community", "communautaire", "campus", "college", "etudiante", "university"), "community"),
    ;

    fun label(french: Boolean): String = if (french) nameFr else nameEn

    fun matches(
        tags: String,
        details: String = "",
    ): Boolean {
        val found = RadioSearch.tokens(tags.replace(',', ' ')) + RadioSearch.tokens(details)
        return found.any { it in words }
    }
}

/** Where a directory entry really is: contributors write "QC", "Montréal" or "Quebec, Canada". */
object RadioPlaces {
    private val quebec =
        listOf(
            "quebec", "qc", "montreal", "laval", "gatineau", "sherbrooke", "saguenay", "chicoutimi", "trois rivieres", "longueuil",
            "rimouski", "levis", "drummondville", "granby", "saint jean", "saint jerome", "rouyn", "val d or", "sept iles", "gaspe",
        )

    private val provinceAliases =
        mapOf(
            "ontario" to listOf("ontario", "on", "toronto", "ottawa", "hamilton", "london", "kitchener", "windsor", "sudbury", "kingston", "barrie"),
            "british columbia" to listOf("british columbia", "bc", "vancouver", "victoria", "kelowna", "kamloops"),
            "alberta" to listOf("alberta", "ab", "calgary", "edmonton", "red deer", "lethbridge"),
            "manitoba" to listOf("manitoba", "mb", "winnipeg", "brandon"),
            "saskatchewan" to listOf("saskatchewan", "sk", "saskatoon", "regina"),
            "new brunswick" to listOf("new brunswick", "nouveau brunswick", "nb", "moncton", "fredericton", "saint john"),
            "nova scotia" to listOf("nova scotia", "nouvelle ecosse", "ns", "halifax", "cape breton", "sydney"),
            "prince edward island" to listOf("prince edward island", "pei", "pe", "charlottetown"),
            "newfoundland" to listOf("newfoundland", "labrador", "nl", "st john s", "st johns"),
            "yukon" to listOf("yukon", "yt", "whitehorse"),
            "northwest territories" to listOf("northwest territories", "nt", "nwt", "yellowknife"),
            "nunavut" to listOf("nunavut", "nu", "iqaluit"),
        )

    /** A state whose name is part of another one's: "Virginia" must not list West Virginia. */
    private val lookalikes =
        mapOf(
            "virginia" to listOf("west virginia"),
            "washington" to listOf("washington dc", "washington d c", "washington d.c", "district of columbia"),
        )

    fun isQuebec(place: String): Boolean = contains(place, quebec)

    /** True when the directory's free-text [place] belongs to the state or province called [state]. */
    fun matches(
        place: String,
        state: String,
    ): Boolean {
        val wanted = RadioSearch.fold(state)
        if (wanted == "quebec") return isQuebec(place)
        val folded = RadioSearch.fold(place)
        if (lookalikes[wanted].orEmpty().any { folded.contains(it) }) return false
        return contains(place, provinceAliases[wanted] ?: listOf(wanted))
    }

    private fun contains(
        place: String,
        names: List<String>,
    ): Boolean {
        val padded = " " + RadioSearch.fold(place) + " "
        return names.any { padded.contains(" $it ") }
    }
}

/** Reads the size of a picture from its first bytes, to refuse a logo that is an error page or a 16 px icon. */
object RadioImageProbe {
    /** Smallest side in pixels, or null when the bytes are not a picture the app can draw. */
    fun smallestSide(bytes: ByteArray): Int? {
        fun at(index: Int): Int = if (index in bytes.indices) bytes[index].toInt() and 0xFF else 0

        fun big16(index: Int) = (at(index) shl 8) or at(index + 1)

        fun little16(index: Int) = at(index) or (at(index + 1) shl 8)

        fun ascii(
            index: Int,
            text: String,
        ) = text.indices.all { at(index + it) == text[it].code }

        if (bytes.size < 24) return null
        return when {
            at(0) == 0x89 && ascii(1, "PNG") -> minOf((big16(16) shl 16) or big16(18), (big16(20) shl 16) or big16(22))
            ascii(0, "GIF8") -> minOf(little16(6), little16(8))
            ascii(0, "RIFF") && ascii(8, "WEBP") -> webp(::at, ::little16, ::ascii)
            at(0) == 0xFF && at(1) == 0xD8 -> jpeg(bytes.size, ::at, ::big16)
            little16(0) == 0 && little16(2) == 1 && little16(4) in 1..64 ->
                (0 until little16(4)).maxOfOrNull { entry -> at(6 + entry * 16).let { if (it == 0) 256 else it } }
            else -> null
        }?.takeIf { it > 0 }
    }

    private fun webp(
        at: (Int) -> Int,
        little16: (Int) -> Int,
        ascii: (Int, String) -> Boolean,
    ): Int? =
        when {
            ascii(12, "VP8X") -> minOf(little16(24) or (at(26) shl 16), little16(27) or (at(29) shl 16)) + 1
            ascii(12, "VP8L") -> {
                val width = (little16(21) and 0x3FFF) + 1
                val height = ((at(22) shr 6) or (at(23) shl 2) or ((at(24) and 0x0F) shl 10)) + 1
                minOf(width, height)
            }
            ascii(12, "VP8 ") -> minOf(little16(26) and 0x3FFF, little16(28) and 0x3FFF)
            else -> null
        }

    private fun jpeg(
        size: Int,
        at: (Int) -> Int,
        big16: (Int) -> Int,
    ): Int? {
        var index = 2
        while (index + 9 < size) {
            if (at(index) != 0xFF) return null
            val marker = at(index + 1)
            when {
                marker == 0xFF -> index++
                marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC -> return minOf(big16(index + 5), big16(index + 7))
                else -> index += 2 + big16(index + 2)
            }
        }
        return null
    }
}

/** Where to look for a logo, and which answer to believe. */
object RadioLogoRules {
    /** Sites that host many stations: their icon is not the station's. */
    val sharedSites =
        listOf(
            "facebook.com", "twitter.com", "x.com", "instagram.com", "youtube.com", "tunein.com", "radio.net", "radio.garden", "zeno.fm",
            "streamtheworld.com", "live365.com", "google.com", "wikipedia.org", "blogspot.com", "wordpress.com", "github.com", "linktr.ee",
            "shoutcast.com", "mytuner-radio.com", "iheart.com", "iheartradio.ca", "onlineradiobox.com", "radiomast.io", "torontocast.com",
        )

    fun siteIconUrl(host: String): String = "https://www.google.com/s2/favicons?domain=$host&sz=128"

    fun tuneInUrl(encodedQuery: String): String =
        "https://opml.radiotime.com/Search.ashx?query=$encodedQuery&types=station&formats=mp3,aac,hls&render=json"

    private val callSign = Regex("c[bf-ky][a-z]{2}|[kw][a-z]{3}")

    /** Starts that no word has, so the sign is believed even in lower case. */
    private val obviousSign = Regex("c[bfgjk][a-z]{2}")

    /** The picture TuneIn shows for a station without one. */
    private const val NO_LOGO = "/s0q."
    private val quoted = Regex("[\"“]([^\"”]{3,})[\"”]")
    private val stationId = Regex("/(s[0-9]+)")
    private val frequency = Regex("(8[7-9]|9[0-9]|10[0-8])\\.[0-9]")

    /** The call signs in [name]. "Calm" and "Kiss" are words: most signs must be in capitals to count. */
    private fun callSigns(name: String): List<String> =
        RadioSearch.tokens(name).filter { obviousSign.matches(it) || (callSign.matches(it) && it.uppercase() in name) }

    /**
     * The other names of a directory entry such as `CKGF 102.3 "Juice FM" Grand Forks, BC`: its nickname
     * with the frequency, the part before the slogan, and the call sign alone.
     */
    private fun variants(name: String): List<String> {
        val words = RadioSearch.tokens(name)
        val number = words.firstOrNull { frequency.matches(it) }
        val nickname =
            quoted.find(name)?.groupValues?.get(1)?.let { text ->
                if (number == null || number in RadioSearch.tokens(text)) text else "$text $number"
            }
        val short = name.split(" - ", " | ", "(", "[", "\"", ", ").first().trim()
        return listOfNotNull(nickname, short.takeIf { it.length >= 3 }, callSigns(name).firstOrNull()?.uppercase())
    }

    fun tuneInQueries(vararg names: String): List<String> = names.flatMap(::variants).distinctBy { RadioSearch.fold(it) }.take(4)

    /**
     * The result that really is the station, from (name, logo address) pairs. A shortened name is only
     * believed when it still says something precise: "Calm" is not "Calm Radio - Opera".
     */
    fun pick(
        names: List<String>,
        results: List<Pair<String, String>>,
    ): String? {
        val real = results.filterNot { NO_LOGO in it.second }.map { (text, logo) -> text.substringBefore(" - Not Supported") to logo }
        val precise = names.flatMap(::variants).filter { isPrecise(it) }
        val full = (names + precise).map { RadioSearch.identity(it) }
        val signs = names.flatMap(::callSigns)
        val match =
            real.firstOrNull { (text, _) -> RadioSearch.identity(text) in full }
                ?: real.firstOrNull { (text, _) ->
                    val otherSign = signs.isNotEmpty() && callSigns(text).any { it !in signs }
                    !otherSign && (names.filter { isPrecise(it) } + precise).any { RadioSearch.sameStation(it, text) }
                }
        return match?.second?.let(::larger)
    }

    /** The 300 px version of a TuneIn logo. */
    fun larger(logo: String): String =
        logo.replaceFirst("http://", "https://").substringBefore('?').let { url ->
            when {
                url.endsWith("/logoq.png") || url.endsWith("/logoq.jpg") -> url.dropLast(5) + "d" + url.takeLast(4)
                "cdn-radiotime-logos" in url && url.endsWith("q.png") -> url.dropLast(5) + "d.png"
                else -> url
            }
        }

    /** The TuneIn id in a logo address, to ask where the station is. */
    fun tuneInId(logo: String): String? = stationId.find(logo)?.groupValues?.get(1)

    fun tuneInDescribeUrl(id: String): String = "https://opml.radiotime.com/Describe.ashx?id=$id&render=json"

    /** "Montreal, Canada" or "Seattle, WA": Montréal's The Beat 92.5 must not get the logo of Utah's. */
    fun isInCountry(
        location: String,
        countryCode: String,
    ): Boolean {
        val place = location.substringAfterLast(',').trim()
        return when {
            location.isBlank() || countryCode.isBlank() -> true
            countryCode == "CA" -> place == "Canada"
            countryCode == "US" -> place.length == 2 || place == "United States"
            else -> place.length != 2 && place != "Canada"
        }
    }

    /** Has a call sign, a frequency, or at least two words of its own. */
    private fun isPrecise(name: String): Boolean {
        val words = RadioSearch.identity(name).split(' ').filter { it.isNotEmpty() }
        return words.size >= 2 || callSigns(name).isNotEmpty() || RadioSearch.tokens(name).any { frequency.matches(it) }
    }

    /** Shown while there is no logo: the frequency when the name has one, else the call sign or initials. */
    fun initials(name: String): String {
        val words = RadioSearch.tokens(name)
        words.firstOrNull { frequency.matches(it) }?.let { return it.replace('.', ',') }
        callSigns(name).firstOrNull()?.let { return it.uppercase() }
        val useful = RadioSearch.wantedTokens(name)
        return when {
            useful.isEmpty() -> "FM"
            useful.size == 1 -> useful.single().take(4).uppercase()
            else -> useful.take(3).joinToString("") { it.take(1) }.uppercase()
        }
    }

    /** A color of the station's own, always the same (0 to 360). */
    fun hue(name: String): Float = (RadioSearch.identity(name).fold(7) { sum, char -> (sum * 31 + char.code) and 0xFFFF } % 360).toFloat()
}
