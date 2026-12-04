package com.vythera.vyxelapps.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.ConcurrentHashMap

/**
 * The app's translator: English text in, the chosen language out.
 *
 * Why a lookup rather than more fields on the string holders. Those holders are
 * data classes, and a data class with defaults compiles to one constructor argument
 * per field — AppStrings sits at the JVM's 255-slot ceiling already, and crossing it
 * crashes the app at launch. A table keyed by the English sentence has no ceiling,
 * and it covers text no holder can reach: rail titles built in the data layer, theme
 * names, source taglines.
 *
 * It also closes the gaps in the holders themselves. A field a language block never
 * set still holds its English default, so [fillEnglishDefaults] swaps each such value
 * for its translation once, when the holder is built. Anything with no entry — a
 * brand name, a word that is the same in every language — comes back unchanged.
 */
class Translator internal constructor(
    private val table: Map<String, String>,
    /** For dates and anything else the platform formats. */
    val locale: java.util.Locale = java.util.Locale.ENGLISH,
    /** False for scripts a Latin display face cannot set (Devanagari, CJK, Arabic). */
    val latinScript: Boolean = true,
) {
    operator fun invoke(english: String): String = table[english] ?: english
    fun lookup(english: String): String? = table[english]
    val isEmpty: Boolean get() = table.isEmpty()
}

private val cache = ConcurrentHashMap<String, Translator>()

/**
 * Whether the app's current language is set in a Latin (or Cyrillic) script.
 *
 * Read by theme code that is not composable to fall back to the platform face, with
 * normal letter spacing, for scripts a skin's Latin faces do not carry. Tightened tracking between Devanagari clusters broke words mid-conjunct.
 */
@Volatile
var activeLatinScript: Boolean = true
    private set

private val NON_LATIN = setOf("Hindi", "Chinese", "Japanese", "Korean", "Arabic")

private fun localeFor(language: String): java.util.Locale = java.util.Locale.forLanguageTag(
    when (language) {
        "Hindi" -> "hi"; "Spanish" -> "es"; "French" -> "fr"; "German" -> "de"
        "Japanese" -> "ja"; "Portuguese" -> "pt"; "Italian" -> "it"; "Russian" -> "ru"
        "Chinese" -> "zh"; "Korean" -> "ko"; "Arabic" -> "ar"; "Dutch" -> "nl"
        "Turkish" -> "tr"; "Polish" -> "pl"; "Swedish" -> "sv"
        "Vietnamese" -> "vi"
        else -> "en"
    }
)

/** The translator for a language as named in the settings ("Hindi", "Spanish", …). */
fun translatorFor(language: String): Translator {
    val tr = cache.getOrPut(language) {
        Translator(parseTable(TrTables.raw(language)), localeFor(language), language !in NON_LATIN)
    }
    activeLatinScript = tr.latinScript
    return tr
}

/**
 * Tables are `English ⇒ Translation` lines. Kept as text rather than as a `mapOf`
 * because four thousand pairs of map-building bytecode in one class initialiser
 * would run into the JVM's 64 KB method limit; a string constant does not.
 */
private fun parseTable(raw: String): Map<String, String> {
    if (raw.isBlank()) return emptyMap()
    val out = HashMap<String, String>(512)
    for (line in raw.lineSequence()) {
        val cut = line.indexOf(" ⇒ ")
        if (cut <= 0) continue
        // "\n" for a line break, and "§" for "$" — a raw string would read "$s" as
        // a template, and positional placeholders ("%1$s") need the dollar sign.
        val key = line.substring(0, cut).trim().replace("\\n", "\n").replace('§', '$')
        val value = line.substring(cut + 3).trim().replace("\\n", "\n").replace('§', '$')
        if (key.isNotEmpty() && value.isNotEmpty()) out[key] = value
    }
    return out
}

val LocalTr = staticCompositionLocalOf { Translator(emptyMap(), java.util.Locale.ENGLISH, true) }

/** Translates [english] into the app's chosen language. */
@Composable
fun t(english: String): String = LocalTr.current(english)

/**
 * Replaces every String field of [holder] that still holds English with its
 * translation, in place, and returns it.
 *
 * Only for freshly built string holders owned by the caller. Reflection is over the
 * holder's own declared fields, so R8 renaming them is harmless; only values found
 * in the table are touched, so a language block's own translations are left alone.
 */
fun <T : Any> fillEnglishDefaults(holder: T, tr: Translator): T {
    if (tr.isEmpty) return holder
    for (field in holder.javaClass.declaredFields) {
        if (field.type != String::class.java) continue
        if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
        runCatching {
            field.isAccessible = true
            val value = field.get(holder) as? String ?: return@runCatching
            val translated = tr.lookup(value) ?: return@runCatching
            field.set(holder, translated)
        }
    }
    return holder
}
