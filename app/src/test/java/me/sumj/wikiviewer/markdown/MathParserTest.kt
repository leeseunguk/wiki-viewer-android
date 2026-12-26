package me.sumj.wikiviewer.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class MathParserTest {
    @Test
    fun inlineMathKeepsLatexCommandsAndSurroundingKoreanLinksAndEmphasis() {
        assertEquals(listOf(
            Inline.Text("수식 "), Inline.Math("\\frac{a_1}{b^2}"), Inline.Text(" 와 "),
            Inline.Bold(listOf(Inline.Math("\\alpha"))), Inline.Text(" "),
            Inline.WikiLink("노트", null, null),
        ), InlineParser.parse("수식 \$\\frac{a_1}{b^2}\$ 와 **\$\\alpha\$** [[노트]]"))
    }

    @Test
    fun codeEscapedDollarsAndCurrencyAreNotMath() {
        val literals = listOf("\\\$x\$", "가격 \$5 and \$10", "\$ spaced \$", "\$unclosed")
        val expected = listOf("\$x\$", "가격 \$5 and \$10", "\$ spaced \$", "\$unclosed")
        literals.zip(expected).forEach { (source, text) ->
            assertEquals(source, listOf(Inline.Text(text)), InlineParser.parse(source))
        }
        assertEquals(listOf(Inline.CodeSpan("\$x_1\$")), InlineParser.parse("`\$x_1\$`"))
        assertEquals(listOf(Block.Code("latex", "\$\$\\frac{a}{b}\$\$")),
            ObsidianParser.parse("```latex\n\$\$\\frac{a}{b}\$\$\n```").blocks)
    }

    @Test
    fun escapedDollarInsideFormulaDoesNotCloseMath() {
        assertEquals(listOf(Inline.Math("x + \\$")),
            InlineParser.parse("\$x + \\\$\$"))
        assertEquals(listOf(Inline.Math("\\frac{x}{2}")),
            InlineParser.parse("\\(\\frac{x}{2}\\)"))
    }

    @Test
    fun displayMathKeepsBlankLinesUnderscoresAndAlignmentCommands() {
        val latex = "\\begin{aligned}\nx_1 &= \\frac{a}{b} \\\\\n\nx_2 &= \\sqrt{2}\n\\end{aligned}"
        assertEquals(listOf(Block.Math(latex)),
            ObsidianParser.parse("\$\$\n$latex\n\$\$").blocks)
    }

    @Test
    fun displayBlocksDoNotSwallowSurroundingParagraphs() {
        assertEquals(listOf(
            Block.Paragraph(listOf(Inline.Text("앞"))),
            Block.Math("E=mc^2"),
            Block.Paragraph(listOf(Inline.Text("뒤"))),
            Block.Math("\\sum_{i=1}^{n} i"),
        ), ObsidianParser.parse("앞\n\$\$E=mc^2\$\$\n뒤\n\\[\\sum_{i=1}^{n} i\\]").blocks)
        assertEquals(listOf(Inline.Text("앞 "), Inline.Math("x", display = true), Inline.Text(" 뒤")),
            InlineParser.parse("앞 \$\$x\$\$ 뒤"))
    }

    @Test
    fun mathInQuotesListsAndTablesUsesTheSameInlineGrammar() {
        val quote = ObsidianParser.parse("> \$a_1\$").blocks.single() as Block.Quote
        assertEquals(listOf(Block.Paragraph(listOf(Inline.Math("a_1")))), quote.blocks)
        val list = ObsidianParser.parse("- 값 \$b^2\$").blocks.single() as Block.ListBlock
        assertEquals(listOf(Inline.Text("값 "), Inline.Math("b^2")), list.items.single().inlines)
        val table = ObsidianParser.parse("| 수식 | 원문 |\n|---|---|\n| \$\\alpha\$ | `\$x\$` |").blocks.single() as Block.Table
        assertEquals(listOf(listOf(Inline.Math("\\alpha")), listOf(Inline.CodeSpan("\$x\$"))), table.rows[1])
    }

    @Test
    fun unclosedDisplayDelimiterRemainsReadableText() {
        assertEquals(listOf(Block.Paragraph(listOf(
            Inline.Text("\$\$"), Inline.LineBreak, Inline.Text("x + 1"),
        ))), ObsidianParser.parse("\$\$\nx + 1").blocks)
    }

    @Test
    fun plainTextExposesTheFormulaBodyWithoutInterpretingLatexAsMarkdown() {
        assertEquals("\\frac{x_1}{y^2}", InlineParser.plainText("\$\\frac{x_1}{y^2}\$"))
    }
}
