package me.sumj.wikiviewer.markdown

import java.text.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkResolverTest {
    private val wind = "Research/wind-magnetosphere"
    private val resolver = LinkResolver(
        listOf(
            "README.md",
            "$wind/Index.md",
            "$wind/notes/Bow Shock.md",
            "$wind/notes/자기권계면.md",
            "$wind/Assets/fig 1.png",
            "Archive/Index.md",
            "Archive/Assets/fig 1.png",
            "Other/deep/folder/Bow Shock.md",
            "Assets/logo.png",
            Normalizer.normalize("$wind/notes/한글노트.md", Normalizer.Form.NFD),
        ),
    )

    @Test
    fun exactFullPath() {
        assertEquals("Archive/Index.md", resolver.resolveNote("Archive/Index", "$wind/Index.md"))
    }

    @Test
    fun relativeToCurrentFolder() {
        assertEquals("$wind/notes/Bow Shock.md", resolver.resolveNote("notes/Bow Shock", "$wind/Index.md"))
        assertEquals("$wind/Index.md", resolver.resolveNote("../Index", "$wind/notes/자기권계면.md"))
    }

    @Test
    fun basenameMatchPrefersClosestFolder() {
        assertEquals("$wind/notes/Bow Shock.md", resolver.resolveNote("Bow Shock", "$wind/notes/자기권계면.md"))
        assertEquals("Other/deep/folder/Bow Shock.md", resolver.resolveNote("Bow Shock", "Other/deep/x.md"))
    }

    @Test
    fun ambiguousBasenameWithoutContextPrefersShortestPath() {
        assertEquals("Archive/Index.md", resolver.resolveNote("Index", null))
    }

    @Test
    fun caseInsensitiveAndExplicitExtension() {
        assertEquals("README.md", resolver.resolveNote("readme.md", null))
    }

    @Test
    fun hangulNfcTargetMatchesNfdPath() {
        val nfc = Normalizer.normalize("한글노트", Normalizer.Form.NFC)
        val expected = Normalizer.normalize("$wind/notes/한글노트.md", Normalizer.Form.NFD)
        assertEquals(expected, resolver.resolveNote(nfc, "$wind/Index.md"))
    }

    @Test
    fun embedPrefersAssetsThenClosestFolder() {
        assertEquals("$wind/Assets/fig 1.png", resolver.resolveEmbed("fig 1.png", "$wind/notes/Bow Shock.md"))
        assertEquals("Archive/Assets/fig 1.png", resolver.resolveEmbed("fig 1.png", "Archive/Index.md"))
        assertEquals("Assets/logo.png", resolver.resolveEmbed("logo.png", "$wind/Index.md"))
    }

    @Test
    fun embedWithPartialPath() {
        assertEquals("Archive/Assets/fig 1.png", resolver.resolveEmbed("Archive/Assets/fig 1.png", "$wind/Index.md"))
        assertEquals("$wind/Assets/fig 1.png", resolver.resolveEmbed("wind-magnetosphere/Assets/fig 1.png", null))
    }

    @Test
    fun missingTargetsReturnNull() {
        assertNull(resolver.resolveNote("없는 노트", "$wind/Index.md"))
        assertNull(resolver.resolveNote("", "$wind/Index.md"))
        assertNull(resolver.resolveNote("../../../../etc/passwd", "$wind/Index.md"))
    }
}
