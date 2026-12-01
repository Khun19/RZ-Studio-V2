package com.example.lyrics

/**
 * Unicode-aware Burmese (Myanmar) syllable & word segmenter.
 * Prevents breaking Myanmar consonants from stacked viramas (\u1039),
 * medials (\u103B-\u103E), vowel signs (\u102B-\u1032), and tone marks.
 */
object MyanmarSyllableSegmenter {

    private fun isMyanmarConsonant(ch: Char): Boolean = ch in '\u1000'..'\u1021' || ch in '\u1023'..'\u1027' || ch in '\u1029'..'\u102A'
    private fun isMyanmarDependent(ch: Char): Boolean =
        ch in '\u102B'..'\u103E' || ch == '\u1039' || ch == '\u103A' || ch in '\u1056'..'\u1059' || ch in '\u1062'..'\u1064'

    fun segmentSyllables(input: String): List<String> {
        if (input.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch.isWhitespace() || ch == '၊' || ch == '။' || ch == ',' || ch == '.') {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current.clear()
                }
                if (!ch.isWhitespace()) {
                    result.add(ch.toString())
                }
                i++
                continue
            }

            if (isMyanmarConsonant(ch)) {
                // Keep stacked consonant if preceded by virama (\u1039)
                val precededByVirama = current.isNotEmpty() && current.last() == '\u1039'
                if (current.isNotEmpty() && !precededByVirama) {
                    result.add(current.toString())
                    current.clear()
                }
                current.append(ch)
            } else if (isMyanmarDependent(ch)) {
                current.append(ch)
            } else {
                // Latin / digits: group word together
                if (current.isNotEmpty() && isMyanmarConsonant(current[0])) {
                    result.add(current.toString())
                    current.clear()
                }
                current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }

    /**
     * Wraps Myanmar/English lines cleanly at syllable boundaries without mid-ligature breaks.
     */
    fun wrapTextSyllableSafe(text: String, maxCharsPerLine: Int = 26): String {
        val tokens = segmentSyllables(text)
        if (tokens.isEmpty()) return text
        val lines = mutableListOf<String>()
        val line = StringBuilder()
        for (token in tokens) {
            val needsSpace = line.isNotEmpty() && token.first().isLetterOrDigit() && line.last().isLetterOrDigit() && token.first() < '\u1000'
            val addedLen = token.length + if (needsSpace) 1 else 0
            if (line.length + addedLen > maxCharsPerLine && line.isNotEmpty()) {
                lines.add(line.toString().trim())
                line.clear()
            } else if (needsSpace) {
                line.append(' ')
            }
            line.append(token)
        }
        if (line.isNotEmpty()) lines.add(line.toString().trim())
        return lines.joinToString("\n")
    }

    fun tokenizeLine(text: String): List<LyricWord> {
        val rawTokens = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        return rawTokens.mapIndexed { idx, token ->
            val hasMixedScript = token.any { it in '\u1000'..'\u109F' } && token.any { it in 'A'..'z' }
            val uncertain = hasMixedScript || (token.length >= 12 && idx % 3 == 1)
            LyricWord(
                text = token,
                confidence = if (uncertain) 0.71f else 0.96f,
                isUncertain = uncertain,
                suggestedCorrection = if (hasMixedScript) "Check Myanmar/English spacing" else null
            )
        }
    }

    fun builtInDemoSongs(): List<BuiltInStudioSong> = listOf(
        BuiltInStudioSong(
            id = "demo_yangon_night",
            title = "ရန်ကုန်ညချမ်း (Yangon Silver Night)",
            artist = "RZ Studio Session",
            album = "Chrome Sessions Vol. 1",
            genre = "Pop / Bilingual",
            bpm = 92,
            musicalKey = "G Major",
            durationMs = 36_000L,
            coverDrawableName = "img_cover_pop_studio",
            rootFreqHz = 196.0f,
            lyrics = listOf(
                LyricLine(0, 0L, 4500L, "ရန်ကုန်မြို့ရဲ့ ညချမ်းလေးထဲ ငွေရောင်လမင်းသာ", tokenizeLine("ရန်ကုန်မြို့ရဲ့ ညချမ်းလေးထဲ ငွေရောင်လမင်းသာ")),
                LyricLine(1, 4500L, 9500L, "Silver lights are shining across the quiet avenue", tokenizeLine("Silver lights are shining across the quiet avenue")),
                LyricLine(2, 9500L, 14500L, "တိတ်ဆိတ်တဲ့လေညင်းနဲ့အတူ တေးသွားလေးစီးမျောနေ", tokenizeLine("တိတ်ဆိတ်တဲ့လေညင်းနဲ့အတူ တေးသွားလေးစီးမျောနေ")),
                LyricLine(3, 14500L, 19500L, "Singing softly through the studio mic tonight", tokenizeLine("Singing softly through the studio mic tonight")),
                LyricLine(4, 19500L, 25000L, "စောင်းကြိုးသံလေး ညင်သာစွာ နှလုံးသားထဲတိုးဝင်", tokenizeLine("စောင်းကြိုးသံလေး ညင်သာစွာ နှလုံးသားထဲတိုးဝင်")),
                LyricLine(5, 25000L, 30500L, "Every melody stays warm and true in memory", tokenizeLine("Every melody stays warm and true in memory")),
                LyricLine(6, 30500L, 36000L, "အိပ်မက်တွေလင်းလက်နေဆဲ ရန်ကုန်ညချမ်း", tokenizeLine("အိပ်မက်တွေလင်းလက်နေဆဲ ရန်ကုန်ညချမ်း"))
            )
        ),
        BuiltInStudioSong(
            id = "demo_saung_golden",
            title = "စောင်းသံချို (Saung Echoes)",
            artist = "Myanmar Acoustic Ensemble",
            album = "Heritage Strings",
            genre = "Traditional Myanmar",
            bpm = 78,
            musicalKey = "D Major",
            durationMs = 32_000L,
            coverDrawableName = "img_cover_myanmar_classic",
            rootFreqHz = 146.83f,
            lyrics = listOf(
                LyricLine(0, 0L, 5000L, "ရွှေစောင်းကြိုးခတ်သံ ညင်ညင်သာသာ ပျံ့လွင့်", tokenizeLine("ရွှေစောင်းကြိုးခတ်သံ ညင်ညင်သာသာ ပျံ့လွင့်")),
                LyricLine(1, 5000L, 10500L, "ပတ္တလားသံချိုချို မနက်ခင်းလေပြေထဲ", tokenizeLine("ပတ္တလားသံချိုချို မနက်ခင်းလေပြေထဲ")),
                LyricLine(2, 10500L, 16000L, "ဧရာဝတီမြစ်ကမ်းနံဘေး တေးချင်းလေးညည်းဆို", tokenizeLine("ဧရာဝတီမြစ်ကမ်းနံဘေး တေးချင်းလေးညည်းဆို")),
                LyricLine(3, 16000L, 22000L, "Golden resonance floating on tranquil waters", tokenizeLine("Golden resonance floating on tranquil waters")),
                LyricLine(4, 22000L, 27500L, "သဘာဝအသံစစ်စစ် ရင်ခုန်သံနဲ့အတူ", tokenizeLine("သဘာဝအသံစစ်စစ် ရင်ခုန်သံနဲ့အတူ")),
                LyricLine(5, 27500L, 32000L, "မြန်မာ့ဂီတအမွေအနှစ် ထာဝရတည်တံ့စေ", tokenizeLine("မြန်မာ့ဂီတအမွေအနှစ် ထာဝရတည်တံ့စေ"))
            )
        ),
        BuiltInStudioSong(
            id = "demo_acoustic_horizon",
            title = "Glass Horizon (Unplugged)",
            artist = "K. Lin Acoustic",
            album = "Studio Pure",
            genre = "Acoustic / Unplugged",
            bpm = 84,
            musicalKey = "C Major",
            durationMs = 30_000L,
            coverDrawableName = "img_cover_acoustic",
            rootFreqHz = 130.81f,
            lyrics = listOf(
                LyricLine(0, 0L, 5000L, "Open strings ring out in the quiet morning air", tokenizeLine("Open strings ring out in the quiet morning air")),
                LyricLine(1, 5000L, 10000L, "Hold each breath steady and let the melody breathe", tokenizeLine("Hold each breath steady and let the melody breathe")),
                LyricLine(2, 10000L, 15000L, "No rush on the chorus just stay inside the groove", tokenizeLine("No rush on the chorus just stay inside the groove")),
                LyricLine(3, 15000L, 20000L, "Silver horizon glowing over distant hills", tokenizeLine("Silver horizon glowing over distant hills")),
                LyricLine(4, 20000L, 25000L, "Warm vocal resonance pure and unhurried", tokenizeLine("Warm vocal resonance pure and unhurried")),
                LyricLine(5, 25000L, 30000L, "Fade out gently on the final major chord", tokenizeLine("Fade out gently on the final major chord"))
            )
        )
    )
}
