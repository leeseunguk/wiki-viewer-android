package me.sumj.wikiviewer.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class InlineParserTest {
    private fun parse(text: String) = InlineParser.parse(text)

    @Test
    fun embedWithWidth() {
        assertEquals(
            listOf(Inline.Embed("Assets/fig1.png", 600, null, null)),
            parse("![[Assets/fig1.png|600]]"),
        )
    }

    @Test
    fun embedWithWidthAndHeight() {
        assertEquals(
            listOf(Inline.Embed("diagram.png", 600, 400, null)),
            parse("![[diagram.png|600x400]]"),
        )
    }

    @Test
    fun embedWithAltTextAndNoSize() {
        assertEquals(
            listOf(Inline.Embed("자기권 그림.png", null, null, "설명")),
            parse("![[자기권 그림.png|설명]]"),
        )
    }

    @Test
    fun embedOfNoteDropsHeadingSubpath() {
        assertEquals(listOf(Inline.Embed("Other Note", null, null, null)), parse("![[Other Note#Section]]"))
    }

    @Test
    fun wikiLinkVariants() {
        assertEquals(
            listOf(
                Inline.WikiLink("Note", null, null),
                Inline.Text(" "),
                Inline.WikiLink("Folder/Note", null, "별칭"),
                Inline.Text(" "),
                Inline.WikiLink("Note", "Heading", null),
                Inline.Text(" "),
                Inline.WikiLink("Note", "^blockid", "b"),
            ),
            parse("[[Note]] [[Folder/Note|별칭]] [[Note#Heading]] [[Note#^blockid|b]]"),
        )
    }

    @Test
    fun wikiLinkDisplayText() {
        assertEquals("별칭", Inline.WikiLink("Note", "H", "별칭").display)
        assertEquals("Note > H", Inline.WikiLink("Note", "H", null).display)
        assertEquals("H", Inline.WikiLink("", "H", null).display)
    }

    @Test
    fun wikiSyntaxInsideCodeSpanIsLiteral() {
        assertEquals(
            listOf(Inline.Text("use "), Inline.CodeSpan("[[x]]"), Inline.Text(" ok")),
            parse("use `[[x]]` ok"),
        )
    }

    @Test
    fun unclosedWikiLinkStaysText() {
        assertEquals(listOf(Inline.Text("[[broken")), parse("[[broken"))
    }

    @Test
    fun markdownImageWithEncodedPathAndSize() {
        assertEquals(
            listOf(Inline.Embed("Assets/그림 1.png", 300, null, "alt")),
            parse("![alt|300](Assets/%EA%B7%B8%EB%A6%BC%201.png)"),
        )
    }

    @Test
    fun externalImageIsFlagged() {
        assertEquals(
            listOf(Inline.Embed("https://example.com/a.png", null, null, null, external = true)),
            parse("![](https://example.com/a.png)"),
        )
    }

    @Test
    fun emphasisAndLinks() {
        assertEquals(
            listOf(
                Inline.Bold(listOf(Inline.Text("굵게"))),
                Inline.Text(" "),
                Inline.Italic(listOf(Inline.Text("기울임"))),
                Inline.Text(" "),
                Inline.Strike(listOf(Inline.Text("취소"))),
                Inline.Text(" "),
                Inline.Highlight(listOf(Inline.Text("강조"))),
                Inline.Text(" "),
                Inline.Link("https://a.b/c", listOf(Inline.Text("링크"))),
            ),
            parse("**굵게** *기울임* ~~취소~~ ==강조== [링크](https://a.b/c)"),
        )
    }

    @Test
    fun snakeCaseUnderscoresAreNotItalic() {
        assertEquals(listOf(Inline.Text("file_name_here")), parse("file_name_here"))
    }

    @Test
    fun bareUrlBecomesLink() {
        assertEquals(
            listOf(Inline.Text("see "), Inline.Link("https://x.y/z", listOf(Inline.Text("https://x.y/z"))), Inline.Text(".")),
            parse("see https://x.y/z."),
        )
    }

    @Test
    fun escapedBracketsAreLiteral() {
        assertEquals(listOf(Inline.Text("[[not]]")), parse("\\[\\[not]]"))
    }
}
