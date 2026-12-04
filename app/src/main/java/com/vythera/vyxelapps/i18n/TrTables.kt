package com.vythera.vyxelapps.i18n

/**
 * Which table a language reads, by the name the language picker stores.
 * English has none: the keys are the English text.
 */
internal object TrTables {
    fun raw(language: String): String = when (language) {
        "Hindi" -> TR_HINDI + TR_HINDI_F + TR_HINDI_G + TR_HINDI_H
        "Spanish" -> TR_SPANISH + TR_SPANISH_F + TR_SPANISH_G + TR_SPANISH_H
        "French" -> TR_FRENCH + TR_FRENCH_F + TR_FRENCH_G + TR_FRENCH_H
        "German" -> TR_GERMAN + TR_GERMAN_F + TR_GERMAN_G + TR_GERMAN_H
        "Japanese" -> TR_JAPANESE + TR_JAPANESE_F + TR_JAPANESE_G + TR_JAPANESE_H
        "Portuguese" -> TR_PORTUGUESE + TR_PORTUGUESE_F + TR_PORTUGUESE_G + TR_PORTUGUESE_H
        "Italian" -> TR_ITALIAN + TR_ITALIAN_F + TR_ITALIAN_G + TR_ITALIAN_H
        "Russian" -> TR_RUSSIAN + TR_RUSSIAN_F + TR_RUSSIAN_G + TR_RUSSIAN_H
        "Chinese" -> TR_CHINESE + TR_CHINESE_F + TR_CHINESE_G + TR_CHINESE_H
        "Korean" -> TR_KOREAN + TR_KOREAN_F + TR_KOREAN_G + TR_KOREAN_H
        "Arabic" -> TR_ARABIC + TR_ARABIC_F + TR_ARABIC_G + TR_ARABIC_H
        "Dutch" -> TR_DUTCH + TR_DUTCH_F + TR_DUTCH_G + TR_DUTCH_H
        "Turkish" -> TR_TURKISH + TR_TURKISH_F + TR_TURKISH_G + TR_TURKISH_H
        "Polish" -> TR_POLISH + TR_POLISH_F + TR_POLISH_G + TR_POLISH_H
        "Swedish" -> TR_SWEDISH + TR_SWEDISH_F + TR_SWEDISH_G + TR_SWEDISH_H
        "Vietnamese" -> TR_VIETNAMESE + TR_VIETNAMESE_H + TR_VIETNAMESE_I
        else -> ""
    }
}
