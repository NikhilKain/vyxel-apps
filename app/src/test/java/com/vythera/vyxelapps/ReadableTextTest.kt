package com.vythera.vyxelapps

import com.vythera.vyxelapps.expressive.ui.readableText
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadableTextTest {
    @Test fun multiLineTagsAndBadgesDisappear() {
        val readme = "<p align=\"center\">\n  <img src=\"logo.png\"\n       width=\"512px\"\n       alt=\"Morphe\">\n</p>\n" +
            "[![Build](https://img.shields.io/x.svg)](https://ci)\n\n# Morphe\n**Patch** apps with [Morphe](https://morphe.app)."
        assertEquals("Morphe\n**Patch** apps with Morphe.".replace("**", ""), readme.readableText())
    }
    @Test fun orphanedAttributesFromAHalfStrippedTagDisappear() {
        assertEquals("Morphe patches apps.", "width=\"512px\"\n       alt=\"Morphe\">\nMorphe patches apps.".readableText())
    }
    @Test fun valuelessAttributeLinesDisappear() {
        assertEquals("Morphe\nWant to watch ads?", "src=\"\n    />\n# Morphe\nWant to watch ads?".readableText())
    }
    @Test fun numericEntitiesDecode() {
        assertEquals("\"All my housemates\" ❤", "&#34;All my housemates&#34; &#10084;".readableText())
    }
    @Test fun changelogHeadingLinksBecomeText() {
        assertEquals("2.1.0 (2026-10-23)\n• Fixed crash",
            "# [2.1.0](https://github.com/a/b/compare/v2.0.0...v2.1.0) (2026-10-23)\n- Fixed `crash`".readableText())
    }
}
