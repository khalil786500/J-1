package com.jarvis.assistant.domain.util

import java.util.Locale

data class DetectedLanguageInfo(
    val code: String,
    val displayName: String,
    val speechTag: String,
    val ttsTag: String,
    val isRomanUrdu: Boolean = false
)

object LanguageDetector {

    private val urduSpecificChars = setOf('ٹ', 'ڈ', 'ڑ', 'ے', 'ں', 'ہ', 'ھ', 'پ', 'چ', 'ژ', 'گ')
    private val romanUrduTokens = setOf(
        "kya", "kaise", "hai", "hain", "aap", "tum", "mera", "meri", "shukriya",
        "karo", "karein", "batao", "samjhao", "madad", "waqt", "tareekh", "nahi",
        "haan", "subah", "raat", "yaad", "dehani", "task", "kaam"
    )

    fun detect(text: String): DetectedLanguageInfo {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return DetectedLanguageInfo("en", "English", "en-US", "en-US")
        }

        var devanagariCount = 0
        var arabicScriptCount = 0
        var urduCharCount = 0
        var latinCount = 0

        for (ch in trimmed) {
            when {
                ch in '\u0900'..'\u097F' -> devanagariCount++
                ch in urduSpecificChars -> {
                    urduCharCount++
                    arabicScriptCount++
                }
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' -> arabicScriptCount++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latinCount++
            }
        }

        if (devanagariCount >= 2 && devanagariCount >= latinCount / 2) {
            return DetectedLanguageInfo("hi", "Hindi (हिन्दी)", "hi-IN", "hi-IN")
        }

        if (arabicScriptCount >= 2 && arabicScriptCount >= latinCount / 2) {
            val urduWords = listOf("ہے", "ہیں", "اور", "کیا", "کیسے", "میرا", "آپ", "شکریہ", "نہیں", "ہاں", "گفتگو")
            val containsUrduCue = urduCharCount > 0 || urduWords.any { trimmed.contains(it) }
            return if (containsUrduCue) {
                DetectedLanguageInfo("ur", "Urdu (اردو)", "ur-PK", "ur-PK")
            } else {
                DetectedLanguageInfo("ar", "Arabic (العربية)", "ar-SA", "ar-SA")
            }
        }

        val words = trimmed.lowercase(Locale.ROOT)
            .split(Regex("[^a-zA-Z]+"))
            .filter { it.isNotEmpty() }
        val romanUrduHits = words.count { it in romanUrduTokens }
        if (romanUrduHits >= 2 || (words.size in 1..4 && romanUrduHits >= 1 && words.any { it in setOf("kya", "kaise", "shukriya", "batao", "samjhao") })) {
            return DetectedLanguageInfo("ur", "Roman Urdu", "ur-PK", "ur-PK", isRomanUrdu = true)
        }

        return DetectedLanguageInfo("en", "English", "en-US", "en-US")
    }
}
