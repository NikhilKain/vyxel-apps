package com.vythera.vyxelapps.expressive.ui

/**
 * README and release-note text made readable as plain prose.
 *
 * Repo descriptions arrive as raw README HTML and Markdown. A single-line tag pattern
 * left multi-line tags half stripped, so a page opened on `width="512px" alt="Morphe"`;
 * changelogs showed `# [2.1.0](https://…/compare/…)`. This keeps the words and drops
 * the markup: whole tags (across lines), images and badges, link targets, heading and
 * emphasis markers, and the blank-line runs they leave behind.
 */
fun String.readableText(): String = this
    .replace(ReadableTextPatterns.comments, "")
    .replace(ReadableTextPatterns.tags, " ")
    // Attributes whose "<img" an earlier single-line strip already removed upstream.
    // One line per value: an unmatched quote must not swallow the paragraphs after it.
    .replace(ReadableTextPatterns.orphanAttributes, " ")
    // ...and their leftovers when the value went too: a lone `src="` line, a lone `/>`.
    .replace(ReadableTextPatterns.attributeLines, "")
    .replace(ReadableTextPatterns.tagEndLines, "")
    .replace(ReadableTextPatterns.linkedBadges, "")
    .replace(ReadableTextPatterns.images, "")
    .replace(ReadableTextPatterns.emptyLinks, "")
    .replace(ReadableTextPatterns.links, "$1")
    .replace(ReadableTextPatterns.headings, "")
    .replace(ReadableTextPatterns.bullets, "• ")
    .replace(ReadableTextPatterns.emphasis, "")
    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    // Numeric entities, which store listings use for quotes ("&#34;") and emoji.
    .replace(ReadableTextPatterns.numericEntities) { m -> m.groupValues[1].toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) } ?: m.value }
    .replace(ReadableTextPatterns.horizontalWhitespace, " ")
    .replace(ReadableTextPatterns.lineEdges, "")
    .replace(ReadableTextPatterns.blankLines, "\n\n")
    .trim()

/** Compiled once; descriptions and feed cards reuse the same rules. */
private object ReadableTextPatterns {
    val comments = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    val tags = Regex("<[^>]*>", RegexOption.DOT_MATCHES_ALL)
    val orphanAttributes = Regex("(?:\\s*[\\w:-]+=\"[^\"\\n]{0,200}\")+[ \\t]*/?>?")
    val attributeLines = Regex("(?m)^[ \\t]*[\\w:-]+=\\S*[ \\t]*$")
    val tagEndLines = Regex("(?m)^[ \\t]*/?>[ \\t]*$")
    val linkedBadges = Regex("\\[!\\[[^\\]]*]\\([^)]*\\)]\\([^)]*\\)")
    val images = Regex("!\\[[^\\]]*]\\([^)]*\\)")
    val emptyLinks = Regex("\\[]\\([^)]*\\)")
    val links = Regex("\\[([^\\]]+)]\\((?:[^)]*)\\)")
    val headings = Regex("(?m)^\\s{0,3}#{1,6}\\s*")
    val bullets = Regex("(?m)^\\s*[-*+]\\s+")
    val emphasis = Regex("(\\*\\*|__|~~|`{1,3})")
    val numericEntities = Regex("&#(\\d{1,7});")
    val horizontalWhitespace = Regex("[ \\t]+")
    val lineEdges = Regex("(?m)^ +| +$")
    val blankLines = Regex("\\n{3,}")
}
