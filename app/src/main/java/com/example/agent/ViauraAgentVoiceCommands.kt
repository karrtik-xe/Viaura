package com.example.agent

/**
 * Offline parser for spoken / typed Hindi-Hinglish & English commands (screen share, media playback,
 * seek, speed, sleep timer, volume, brightness, settings on/off, download).
 * Pure Kotlin so instant player commands run immediately with zero LLM latency.
 * Entry point: ViauraAgentCommandRunner. Documented in: brain/categories/settings.md.
 */
internal object ViauraAgentVoiceCommands {

    sealed class Command {
        data class ScreenShare(val on: Boolean) : Command()
        data class Setting(val key: String, val value: Boolean) : Command()
        data class Download(val utterance: String, val maxHeight: Int, val audio: Boolean) : Command()
        data class MediaControl(val action: String, val target: String = "auto") : Command()
        data class Seek(val deltaSeconds: Int = 0, val absoluteSeconds: Int? = null, val target: String = "auto") : Command()
        data class Speed(val speed: Float? = null, val delta: Float? = null, val target: String = "auto") : Command()
        data class SleepTimer(val action: String, val minutes: Int = 0) : Command()
        data class Volume(val percent: Int? = null, val delta: Int? = null, val mute: Boolean? = null) : Command()
        data class Brightness(val percent: Int? = null, val delta: Int? = null) : Command()
        object SelfMute : Command()
        data class OpenTab(val tab: String) : Command()
        object OpenOtube : Command()
        object PlayTopOtube : Command()
        object OpenVitube : Command()
    }

    private val onWords = listOf("on", "chalu", "chaalu", "enable", "start", "lagao", "laga do", "activate", "ऑन", "आन", "ओन", "चालू", "शुरू", "लगाओ", "लगा दो")
    private val offWords = listOf("off", "band", "bandh", "disable", "stop", "hatao", "hata do", "cancel", "ऑफ", "ऑफ़", "बंद", "बन्द", "हटाओ", "हटा दो", "कैंसल")
    private val doWords = listOf("karo", "kar do", "kardo", "kijiye", "kariye", "करो", "कर दो", "करें", "कीजिए", "करिए")
    private val noWords = listOf("mat", "nahi", "nahin", "don t", "dont", "मत", "नहीं")
    private val askWords = listOf("kya", "kaise", "kitna", "kitni", "क्या", "कैसे", "कितना", "कितनी")
    private val upWords = listOf("badhao", "badha do", "tez", "zyada", "jyada", "increase", "up", "faster", "fast", "बढ़ाओ", "बढ़ा दो", "तेज", "तेज़", "ज्यादा", "ज़्यादा")
    private val downWords = listOf("kam", "ghatao", "dheeme", "dhime", "slow", "slower", "decrease", "down", "कम", "घटाओ", "धीमे", "धीमा", "स्लो")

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
        " " + text.lowercase().replace(Regex("""[^\p{L}\p{M}\p{N}.]+"""), " ").trim() + " "

    private fun String.has(words: List<String>) = words.any { contains(" $it ") }
    private fun String.lastOf(words: List<String>) = words.maxOf { lastIndexOf(" $it ") }

    private fun targetOf(s: String): String = when {
        s.has(listOf("video", "वीडियो", "movie", "episode")) -> "video"
        s.has(listOf("audio", "song", "gaana", "gana", "music", "track", "ऑडियो", "गाना", "म्यूजिक", "म्यूज़िक")) -> "audio"
        else -> "auto"
    }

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
            val target = targetOf(s)

            // 0. One-way Voice Self-Mute (never unmutes via voice — only the Mute button unmutes!)
            val selfMute = listOf(
                "khud ko mute", "apne aap ko mute", "mute yourself", "mute ho jao", "mute kar lo",
                "खुद को म्यूट", "अपने आप को म्यूट", "म्यूट हो जाओ", "चुप हो जाओ"
            ).any { s.contains(it) }
            if (selfMute && !s.has(noWords)) {
                out += Command.SelfMute
                return@forEach
            }

            // 0b. Direct Otube / Vitube / Audio section navigation
            val wantsOpen = s.has(listOf("kholo", "khol", "open", "on", "chalu", "chaalu", "jao", "chalo", "side", "section", "tab", "dikhao", "खोलो", "खोल", "ओपन", "चालू", "ऑन", "जाओ", "चलो", "साइड", "सेक्शन", "टैब", "दिखाओ"))
            val wantsTop = s.has(listOf("top", "sabse upar", "upar wala", "first", "pehla", "पहला", "सबसे ऊपर", "ऊपर वाला", "टॉप"))
            val wantsPlay = s.has(listOf("play", "chalao", "chala", "bajao", "baja", "sunao", "चलाओ", "बजाओ", "सुनाओ"))
            val mentionsOtube = s.contains("otube") || s.contains("o tube") || s.contains("ओट्यूब") || s.contains("ओ ट्यूब")
            val mentionsVitube = s.contains("vitube") || s.contains("vi tube") || s.contains("वीट्यूब") || s.contains("वी ट्यूब")
            if (mentionsOtube && (wantsTop || wantsPlay)) {
                out += Command.PlayTopOtube
                return@forEach
            }
            if (mentionsOtube && wantsOpen) {
                out += Command.OpenOtube
                return@forEach
            }
            if (mentionsVitube && wantsOpen) {
                out += Command.OpenVitube
                return@forEach
            }
            if ((s.contains("online music") || s.contains("ऑनलाइन म्यूजिक") || s.contains("ऑनलाइन म्यूज़िक")) && (wantsTop || wantsPlay || wantsOpen)) {
                out += if (wantsTop || wantsPlay) Command.PlayTopOtube else Command.OpenOtube
                return@forEach
            }
            if ((s.contains("audio side") || s.contains("audio section") || s.contains("music side") || s.contains("music section") ||
                    s.contains("ऑडियो साइड") || s.contains("ऑडियो सेक्शन") || s.contains("म्यूजिक सेक्शन") || s.contains("म्यूज़िक सेक्शन")) && wantsOpen
            ) {
                out += Command.OpenTab("MUSIC")
                return@forEach
            }

            // 1. Screen Share
            val screen = (s.contains("screen") || s.contains("स्क्रीन")) &&
                listOf("share", "shar", "sevan", "sharing", "शेयर", "शेयरिंग").any { s.contains(it) }
            if (screen) {
                if (dir != null) out += Command.ScreenShare(dir)
                else if (s.has(doWords) && !s.has(noWords)) out += Command.ScreenShare(true)
                return@forEach
            }

            // 2. Sleep Timer
            if (s.contains("sleep") || s.contains("स्लीप") || s.contains("timer") || s.contains("टायमर") || s.contains("टाइमर")) {
                val mins = Regex("""(\d+)\s*(min|minute|minutes|मिनट)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""(\d+)\s*(hr|hour|hours|ghanta|ghante|घंटा|घंटे)""").find(s)?.groupValues?.get(1)?.toIntOrNull()?.times(60)
                    ?: Regex("""(\d+)""").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                when {
                    s.has(offWords) -> out += Command.SleepTimer("cancel")
                    s.has(askWords) && mins == 0 -> out += Command.SleepTimer("status")
                    s.has(upWords) && mins > 0 -> out += Command.SleepTimer("add", mins)
                    s.has(downWords) && mins > 0 -> out += Command.SleepTimer("subtract", mins)
                    mins > 0 -> out += Command.SleepTimer("set", mins)
                }
                return@forEach
            }

            // 3. Playback Speed
            if (s.contains("speed") || s.contains("स्पीड") || s.contains("रफ़्तार") || s.contains("रफ्तार")) {
                val exact = Regex("""(\d+(?:\.\d+)?)\s*x?""").find(s)?.groupValues?.get(1)?.toFloatOrNull()
                when {
                    s.has(listOf("normal", "default", "reset", "सामान्य", "नॉर्मल")) -> out += Command.Speed(speed = 1.0f, target = target)
                    exact != null && exact in 0.25f..4.0f -> out += Command.Speed(speed = exact, target = target)
                    s.has(upWords) -> out += Command.Speed(delta = 0.25f, target = target)
                    s.has(downWords) -> out += Command.Speed(delta = -0.25f, target = target)
                }
                return@forEach
            }

            // 4. Volume (when not asking to toggle volume gestures setting)
            if ((s.contains("volume") || s.contains("awaz") || s.contains("awaaz") || s.contains("sound") || s.contains("वॉल्यूम") || s.contains("आवाज़") || s.contains("आवाज")) &&
                !s.contains("gesture") && !s.contains("जेस्चर")
            ) {
                val pct = Regex("""(\d+)\s*%?""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                when {
                    s.has(listOf("unmute", "अनम्यूट")) -> out += Command.Volume(mute = false)
                    s.has(listOf("mute", "silent", "म्यूट")) -> out += Command.Volume(mute = true)
                    pct != null -> out += Command.Volume(percent = pct.coerceIn(0, 100))
                    s.has(upWords) -> out += Command.Volume(delta = 15)
                    s.has(downWords) -> out += Command.Volume(delta = -15)
                }
                return@forEach
            }

            // 5. Brightness (when not asking to toggle brightness gestures/remember settings)
            if ((s.contains("brightness") || s.contains("ब्राइटनेस") || s.contains("रोशनी")) &&
                !s.contains("gesture") && !s.contains("जेस्चर") && !s.contains("yaad") && !s.contains("remember")
            ) {
                val pct = Regex("""(\d+)\s*%?""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                when {
                    pct != null -> out += Command.Brightness(percent = pct.coerceIn(5, 100))
                    s.has(upWords) -> out += Command.Brightness(delta = 15)
                    s.has(downWords) -> out += Command.Brightness(delta = -15)
                }
                return@forEach
            }

            // 6. Seek relative (forward / rewind)
            val sec = Regex("""(\d+)\s*(sec|second|seconds|s|सेकंड|सेकेण्ड)""").find(s)?.groupValues?.get(1)?.toIntOrNull()
                ?: Regex("""(\d+)\s*(min|minute|minutes|मिनट)""").find(s)?.groupValues?.get(1)?.toIntOrNull()?.times(60)
            if (sec != null && s.has(listOf("aage", "forward", "skip", "आगे", "फ़ॉरवर्ड", "फॉरवर्ड"))) {
                out += Command.Seek(deltaSeconds = sec, target = target)
                return@forEach
            }
            if (sec != null && s.has(listOf("piche", "peeche", "back", "backward", "rewind", "पीछे", "बैक"))) {
                out += Command.Seek(deltaSeconds = -sec, target = target)
                return@forEach
            }

            // 7. Instant Media Controls (next / previous / pause / resume) — only when not naming a specific song/video to search
            val hasNamedSearch = s.has(listOf("download", "डाउनलोड", "search", "सर्च", "dhundo", "ढूंढ"))
            if (!hasNamedSearch && !s.has(noWords)) {
                val wordCount = s.trim().split(' ').count { it.isNotBlank() }
                when {
                    s.has(listOf("next", "agla", "agli", "अगला", "अगली", "नेक्स्ट")) && wordCount <= 5 -> {
                        out += Command.MediaControl("next", target); return@forEach
                    }
                    s.has(listOf("previous", "prev", "pichla", "pichli", "पिछला", "पिछली", "प्रीवियस")) && wordCount <= 5 -> {
                        out += Command.MediaControl("previous", target); return@forEach
                    }
                    s.has(listOf("pause", "roko", "rok", "rok do", "पॉज़", "पॉज", "रोको", "रोक दो")) && wordCount <= 5 -> {
                        out += Command.MediaControl("pause", target); return@forEach
                    }
                    s.has(listOf("resume", "chalu karo", "dobara chalao", "रिज्यूम", "रिज़्यूम")) && wordCount <= 5 -> {
                        out += Command.MediaControl("play", target); return@forEach
                    }
                }
            }

            // 8. Settings toggle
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
        return listOf(
            "download", "डाउनलोड", " play ", " chalao", " chala do", " चलाओ", " चला दो", " bajao", " बजाओ",
            "roko", "pause", "next", "previous", "agla", "pichla", "speed", "sleep", "timer",
            "volume", "brightness", "seek", "shuffle", "repeat", "subtitle", "lyrics",
            "search", "सर्च", "dhundo", "ढूंढ", " open ", " kholo", " khol do", " खोलो", " खोल दो",
            "rename", "रीनेम", "translate", "ट्रांसलेट"
        ).any { s.contains(it) }
    }

    /** Questions about what is on the screen right now. */
    fun looksLikeScreenQuestion(text: String): Boolean {
        val s = normalize(text)
        if (listOf(
                "screen", "स्क्रीन", "dekh", "देख", "dikh", "दिख", "scene", "सीन", "likha", "लिखा",
                " isme ", " isko ", " इसमें ", " इसको ", " page ", " पेज "
            ).any { s.contains(it) }
        ) return true
        // "yeh kya hai" / "ye video kiska hai": a pointing word together with a question
        val points = s.has(listOf("yah", "yeh", "ye", "this", "यह", "ये"))
        return points && s.has(listOf("kya", "kaun", "kiska", "kiski", "what", "who", "batao", "samjhao", "explain", "क्या", "कौन", "किसका", "किसकी", "बताओ", "समझाओ"))
    }

    private val fillers = setOf(
        "download", "karo", "kar", "do", "video", "yah", "yeh", "ye", "jo", "hai", "jismein", "jisme", "title",
        "usko", "isko", "dekho", "wala", "vah", "the", "a", "of", "screen", "share", "on",
        "डाउनलोड", "करो", "वीडियो", "यह", "ये", "है", "को"
    )

    /** Explicit user approval for a pending delete/move confirmation. */
    fun isExplicitConfirm(text: String): Boolean {
        val s = normalize(text)
        if (s.has(listOf("nahi", "nahin", "mat", "cancel", "no", "dont", "don t", "नहीं", "मत", "कैंसल", "रद्द", "रुक"))) return false
        return listOf(
            "ha ", "haa ", "haan ", "han ", "ha kar", "haa kar", "haan kar", "kar do", "kardo",
            "confirm", "yes", "bilkul", "pakka", "theek hai", "thik hai", "proceed", "ok kar", "okay kar",
            "delete kar do", "move kar do", "हाँ", "हां", "हा ", "कर दो", "कन्फर्म", "बिल्कुल", "पक्का", "ठीक है", "जी हां", "जी हाँ"
        ).any { s.contains(it) }
    }

    /** Explicit cancellation of a pending delete/move confirmation. */
    fun isExplicitCancel(text: String): Boolean {
        val s = normalize(text)
        return listOf(
            "nahi", "nahin", "mat karo", "cancel", "rehne do", "rahne do", "abort", "no ", "stop", "chhod do",
            "नहीं", "मत करो", "कैंसल", "रद्द", "रहने दो", "छोड़ दो", "रोक दो"
        ).any { s.contains(it) }
    }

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
