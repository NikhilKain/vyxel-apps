package com.vythera.vyxelapps.i18n

/**
 * Each language written in itself, for the language pickers.
 *
 * The pickers stored and showed the English name, so someone who reads only Arabic
 * had to find "Arabic" in a list of English words to switch the app into a language
 * they could read. The stored value stays the English name; only the label changes.
 */
fun nativeLanguageName(language: String): String = when (language) {
    "English" -> "English"
    "Hindi" -> "हिन्दी"
    "Spanish" -> "Español"
    "French" -> "Français"
    "German" -> "Deutsch"
    "Japanese" -> "日本語"
    "Portuguese" -> "Português"
    "Italian" -> "Italiano"
    "Russian" -> "Русский"
    "Chinese" -> "中文"
    "Korean" -> "한국어"
    "Arabic" -> "العربية"
    "Dutch" -> "Nederlands"
    "Turkish" -> "Türkçe"
    "Polish" -> "Polski"
    "Swedish" -> "Svenska"
    "Vietnamese" -> "Tiếng Việt"
    else -> language
}
