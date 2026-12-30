package com.example.agent

/**
 * Offline parser for spoken / typed Hindi-Hinglish commands (screen share, settings on/off, download).
 * Pure Kotlin so a command runs even when the live voice model only talks about it.
 * Entry point: ViauraAgentCommandRunner. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentVoiceCommands {

    sealed class Command {
        data class ScreenShare(val on: Boolean) : Command()
        data class Setting(val key: String, val value: Boolean) : Command()
        data class Download(val utterance: String, val maxHeight: Int, val audio: Boolean) : Command()
    }

    private val onWords = listOf("on", "chalu", "chaalu", "enable", "start", "lagao", "laga do", "activate", "ऑन", "आन", "ओन", "चालू", "शुरू", "लगाओ", "लगा दो")
    private val offWords = listOf("off", "band", "bandh", "disable", "stop", "hatao", "hata do", "ऑफ", "ऑफ़", "बंद", "बन्द", "हटाओ", "हटा दो")
    private val doWords = listOf("karo", "kar do", "kardo", "kijiye", "kariye", "करो", "कर दो", "करें", "कीजिए", "करिए")
    private val noWords = listOf("mat", "nahi", "nahin", "don t", "dont", "मत", "नहीं")
    private val askWords = listOf("kya", "kaise", "क्या", "कैसे")

    /** Most specific names first: the first match wins. */
    private val settingNames: List<Pair<String, List<String>>> = listOf(
        "brightnessGestures" to listOf("brightness gesture", "brightness gestures", "ब्राइटनेस जेस्चर"),
        "volumeGestures" to listOf("volume gesture", "volume gestures", "वॉल्यूम जेस्चर"),
        "rememberBrightness" to listOf("remember brightness", "brightness yaad", "ब्राइटनेस याद"),
        "amoled" to listOf("amoled", "एमोलेड", "अमोलेड"),
        "lightMode" to listOf("light mode", "light theme", "लाइट मोड", "लाइट थीम"),
        "darkMode" to listOf("dark mode", "dark theme", "darkmode", "डार्क मोड", "डार्क थीम"),
        "liquidGlass" to listOf("liquid glass", "लिक्विड ग्लास"),
        "haptics" to listOf("haptic", "haptics", "vibration", "हैप्टिक", "हैप्टिक्स", "वाइब्रेशन"),
        "backgroundPlayback" to listOf("background play", "background playback", "बैकग्राउंड प्ले", "बैकग्राउंड प्लेबैक"),
        "showRecentsTab" to listOf("recents tab", "recent tab", "रीसेंट टैब"),
        "showMediaServersTab" to listOf("media server tab", "media servers tab", "मीडिया सर्वर टैब"),
        "showMusicTab" to listOf("music tab", "म्यूजिक टैब", "म्यूज़िक टैब"),
        "autoSkipIntro" to listOf("skip intro", "intro skip", "इंट्रो स्किप", "स्किप इंट्रो"),
        "autoSkipOutro" to listOf("skip outro", "outro skip", "आउट्रो स्किप", "स्किप आउट्रो"),
        "autoPip" to listOf("pip", "picture in picture", "पिक्चर इन पिक्चर"),
        "videoMiniPlayer" to listOf("mini player", "मिनी प्लेयर"),
        "pinnedLayout" to listOf("pinned layout", "pinned player", "पिन लेआउट"),
        "deband" to listOf("deband", "डीबैंड"),
        "smoothMotion" to listOf("smooth motion", "स्मूथ मोशन"),
        "autoFrameRate" to listOf("auto frame rate", "frame rate", "फ्रेम रेट"),
        "audioPassthrough" to listOf("passthrough", "pass through", "पासथ्रू"),
        "pinchToZoom" to listOf("pinch to zoom", "pinch zoom", "ज़ूम", "जूम", "zoom"),
        "holdMultiSpeed" to listOf("hold speed", "hold to speed", "होल्ड स्पीड"),
        "lockScreenSingleTapPlayPause" to listOf("lock single tap", "lock screen tap", "लॉक स्क्रीन टैप"),
        "enableDoubleTap" to listOf("double tap", "डबल टैप"),
        "anime4k" to listOf("anime4k", "anime 4k", "एनीमे")
    )

    fun normalize(text: String): String =
        " " + text.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}]+"""), " ").trim() + " "

    private fun String.has(words: List<String>) = words.any { contains(" $it ") }
    private fun String.lastOf(words: List<String>) = words.maxOf { lastIndexOf(" $it ") }

    /** true = on, false = off, null = the sentence does not ask for either. */
    private fun direction(s: String): Boolean? {
        if (s.has(noWords)) return null
        if (s.has(askWords) && !s.has(doWords)) return null
        val on = s.lastOf(onWords)
        val off = s.lastOf(offWords)
        return if (on < 0 && off < 0) null else on > off
    }

    fun parse(text: String): List<Command> {
        val all = normalize(text)
        val out = mutableListOf<Command>()
        all.split(Regex(""" (?:aur|and|phir|fir|और|फिर) """)).forEach { part ->
            val s = " ${part.trim()} "
            val dir = direction(s)
            val screen = (s.contains("screen") || s.contains("स्क्रीन")) &&
                listOf("share", "shar", "sevan", "sharing", "शेयर", "शेयरिंग").any { s.contains(it) }
            if (screen) {
                if (dir != null) out += Command.ScreenShare(dir)
                else if (s.has(doWords) && !s.has(noWords)) out += Command.ScreenShare(true)
                return@forEach
            }
            if (s.contains("lock screen") && dir == null) return@forEach
            val key = settingNames.firstOrNull { (_, names) -> s.has(names) }?.first ?: return@forEach
            val theme = key == "darkMode" || key == "lightMode"
            val value = dir ?: if (theme && s.has(doWords) && !s.has(noWords) && !s.has(askWords)) true else return@forEach
            out += Command.Setting(key, value)
        }
        if ((all.contains("download") || all.contains("डाउनलोड")) && !all.has(noWords)) {
            val maxH = Regex(""" (144|240|360|480|720|1080|1440|2160) ?p? """).find(all)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val audio = all.has(listOf("audio", "mp3", "ऑडियो"))
            out += Command.Download(text, maxH, audio)
        }
        return out
    }

    /** Sentences that ask the app to DO something which only the full agent (tool actions) can carry out. */
    fun looksLikeAction(text: String): Boolean {
        val s = normalize(text)
        if (s.has(noWords)) return false
        return listOf("download", "डाउनलोड", " play ", " chalao", " chala do", " चलाओ", " चला दो", " bajao", " बजाओ", "search", "सर्च",
            "dhundo", "ढूंढ", " open ", " kholo", " khol do", " खोलो", " खोल दो", "rename", "रीनेम", "translate", "ट्रांसलेट").any { s.contains(it) }
    }

    /** Questions about what is on the video right now. */
    fun looksLikeScreenQuestion(text: String): Boolean {
        val s = normalize(text)
        return listOf("screen", "स्क्रीन", "dekh", "देख", "dikh", "दिख", "scene", "सीन", "video", "वीडियो", "kaun", "कौन",
            " yah ", " yeh ", " ye ", " isme ", " isko ", " यह ", " ये ", " इसमें ", " इसको ", "likha", "लिखा").any { s.contains(it) }
    }

    private val fillers = setOf("download", "karo", "kar", "do", "video", "yah", "yeh", "ye", "jo", "hai", "jismein", "jisme", "title",
        "usko", "isko", "dekho", "wala", "vah", "the", "a", "of", "screen", "share", "on", "डाउनलोड", "करो", "वीडियो", "यह", "ये", "है", "को")

    /** Index of the title the sentence names, or -1 when none (or more than one equally) matches. */
    fun matchTitle(utterance: String, titles: List<String>): Int {
        val said = normalize(utterance).trim().split(' ').filter { it.isNotBlank() && it !in fillers }.toSet()
        if (said.isEmpty()) return -1
        val scores = titles.map { t ->
            val words = normalize(t).trim().split(' ').filter { it.isNotBlank() && it !in fillers }.toSet()
            val hit = words.count { it in said }
            val enough = hit >= 2 && hit * 2 >= minOf(words.size, said.size) ||
                hit == 1 && said.size == 1 && said.first().length >= 4
            if (enough) hit * 1000 + hit * 100 / words.size.coerceAtLeast(1) else 0
        }
        val best = scores.maxOrNull() ?: 0
        return if (best == 0 || scores.count { it == best } > 1) -1 else scores.indexOf(best)
    }
}
