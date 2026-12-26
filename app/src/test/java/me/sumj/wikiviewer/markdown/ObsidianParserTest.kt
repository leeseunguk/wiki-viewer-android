package me.sumj.wikiviewer.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsidianParserTest {
    private fun paragraphInlines(note: ParsedNote, index: Int = 0): List<Inline> =
        (note.blocks[index] as Block.Paragraph).inlines

    @Test
    fun frontMatterIsRemovedFromBody() {
        val note = ObsidianParser.parse("---\ntitle: 테스트\ntags: [a, b]\n---\n# 제목\n본문")
        assertEquals("title: 테스트\ntags: [a, b]", note.frontMatter)
        assertEquals(2, note.blocks.size)
        assertEquals(Block.Heading(1, listOf(Inline.Text("제목"))), note.blocks[0])
        assertEquals(listOf(Inline.Text("본문")), paragraphInlines(note, 1))
    }

    @Test
    fun frontMatterWithCrlfBomAndDotsTerminator() {
        val note = ObsidianParser.parse("\uFEFF---\r\naliases: x\r\n...\r\ntext\r\n")
        assertEquals("aliases: x", note.frontMatter)
        assertEquals(listOf(Inline.Text("text")), paragraphInlines(note))
    }

    @Test
    fun unclosedFrontMatterIsNotStripped() {
        val note = ObsidianParser.parse("---\ntitle: x\nbody")
        assertNull(note.frontMatter)
        assertEquals(Block.Rule, note.blocks[0])
    }

    @Test
    fun ruleInMiddleOfBodyIsNotFrontMatter() {
        val note = ObsidianParser.parse("intro\n\n---\n\nkey: value\n\n---\n")
        assertNull(note.frontMatter)
        assertEquals(listOf(Inline.Text("intro")), paragraphInlines(note))
        assertEquals(Block.Rule, note.blocks[1])
        assertEquals(Block.Rule, note.blocks[3])
    }

    @Test
    fun calloutWithTitleBodyAndFold() {
        val note = ObsidianParser.parse("> [!Warning]- 주의 **중요**\n> 첫 줄\n> [[링크]]")
        val callout = note.blocks.single() as Block.Callout
        assertEquals("warning", callout.kind)
        assertTrue(callout.foldable)
        assertEquals(listOf(Inline.Text("주의 "), Inline.Bold(listOf(Inline.Text("중요")))), callout.title)
        val body = (callout.blocks.single() as Block.Paragraph).inlines
        assertEquals(
            listOf(Inline.Text("첫 줄"), Inline.LineBreak, Inline.WikiLink("링크", null, null)),
            body,
        )
    }

    @Test
    fun plainQuoteIsNotCallout() {
        val note = ObsidianParser.parse("> 그냥 인용")
        val quote = note.blocks.single() as Block.Quote
        assertEquals(listOf(Inline.Text("그냥 인용")), (quote.blocks.single() as Block.Paragraph).inlines)
    }

    @Test
    fun fencedCodeKeepsWikiSyntaxLiteral() {
        val note = ObsidianParser.parse("```python\nx = '[[not a link]]'\n```\n")
        assertEquals(Block.Code("python", "x = '[[not a link]]'"), note.blocks.single())
    }

    @Test
    fun standaloneEmbedLineBecomesEmbedInline() {
        val note = ObsidianParser.parse("![[Assets/그림 1.png|600]]")
        assertEquals(listOf(Inline.Embed("Assets/그림 1.png", 600, null, null)), paragraphInlines(note))
    }

    @Test
    fun listsWithTasksAndNesting() {
        val note = ObsidianParser.parse("- [ ] 할 일\n- [x] 완료\n    - 하위 [[노트]]\n1. 첫째")
        val bullets = note.blocks[0] as Block.ListBlock
        assertEquals(false, bullets.ordered)
        assertEquals(listOf(false, true, null), bullets.items.map { it.checked })
        assertEquals(listOf(0, 0, 1), bullets.items.map { it.indent })
        assertEquals(Inline.WikiLink("노트", null, null), bullets.items[2].inlines.last())
        val ordered = note.blocks[1] as Block.ListBlock
        assertTrue(ordered.ordered)
    }

    @Test
    fun tableKeepsWikiLinkAliasInsideCell() {
        val note = ObsidianParser.parse("| 이름 | 링크 |\n|---|:---:|\n| a | [[노트\\|별칭]] |")
        val table = note.blocks.single() as Block.Table
        assertEquals(listOf(
            listOf(listOf(Inline.Text("이름")), listOf(Inline.Text("링크"))),
            listOf(listOf(Inline.Text("a")), listOf(Inline.WikiLink("노트", null, "별칭"))),
        ), table.rows)
    }

    private fun text(vararg cells: String): List<List<Inline>> =
        cells.map { if (it.isEmpty()) emptyList() else listOf(Inline.Text(it)) }

    @Test
    fun tableAlignmentsComeFromDelimiterRow() {
        val table = ObsidianParser.parse("| a | b | c | d |\n|---|:---|:---:|---:|\n| 1 | 2 | 3 | 4 |")
            .blocks.single() as Block.Table
        assertEquals(
            listOf(TableAlignment.LEFT, TableAlignment.LEFT, TableAlignment.CENTER, TableAlignment.RIGHT),
            table.alignments,
        )
    }

    @Test
    fun tableRowsAreNormalizedToHeaderWidth() {
        val table = ObsidianParser.parse("| a | b | c |\n|---|---|---|\n| 1 |\n| 1 | 2 | 3 | 4 | 5 |")
            .blocks.single() as Block.Table
        assertEquals(listOf(text("a", "b", "c"), text("1", "", ""), text("1", "2", "3")), table.rows)
    }

    @Test
    fun tableWithoutEdgePipes() {
        val table = ObsidianParser.parse("a | b\n--- | ---\n1 | 2").blocks.single() as Block.Table
        assertEquals(listOf(text("a", "b"), text("1", "2")), table.rows)
    }

    @Test
    fun oneColumnTableNeedsAnEdgePipe() {
        val piped = ObsidianParser.parse("| 항목 |\n| :---: |\n| x |\n| y |").blocks.single() as Block.Table
        assertEquals(listOf(text("항목"), text("x"), text("y")), piped.rows)
        assertEquals(listOf(TableAlignment.CENTER), piped.alignments)

        val dividerOnly = ObsidianParser.parse("항목\n|---|\n| x |").blocks.single() as Block.Table
        assertEquals(listOf(text("항목"), text("x")), dividerOnly.rows)

        val setextLike = ObsidianParser.parse("제목\n---")
        assertTrue(setextLike.blocks.none { it is Block.Table })
    }

    @Test
    fun dividerWidthMustMatchHeader() {
        val note = ObsidianParser.parse("| a | b |\n|---|\n| 1 | 2 |")
        assertTrue(note.blocks.none { it is Block.Table })
        assertTrue(ObsidianParser.parse("| a | b |\n|---|-x-|").blocks.none { it is Block.Table })
    }

    @Test
    fun tableStopsAtNextBlock() {
        val note = ObsidianParser.parse("| a | b |\n|---|---|\n| 1 | 2 |\n- item | x\n# 제목")
        val table = note.blocks[0] as Block.Table
        assertEquals(listOf(text("a", "b"), text("1", "2")), table.rows)
        assertTrue(note.blocks[1] is Block.ListBlock)
        assertTrue(note.blocks[2] is Block.Heading)
    }

    @Test
    fun lineWithOnlyWikiAliasPipeEndsTable() {
        val note = ObsidianParser.parse("| a | b |\n|---|---|\n| 1 | 2 |\n[[노트|별칭]] 참고")
        assertEquals(2, (note.blocks[0] as Block.Table).rows.size)
        assertEquals(Inline.WikiLink("노트", null, "별칭"), paragraphInlines(note, 1).first())
    }

    @Test
    fun escapedPipeStaysInCellAndTrailingEscapedPipeIsNotEdge() {
        val table = ObsidianParser.parse("| a | b |\n|---|---|\n| x \\| y | z \\|").blocks.single() as Block.Table
        assertEquals(text("x | y", "z |"), table.rows[1])
    }

    @Test
    fun headingLevelsAndClosingHashes() {
        val note = ObsidianParser.parse("### 세 번째 ###\n#태그는 제목이 아님")
        assertEquals(Block.Heading(3, listOf(Inline.Text("세 번째"))), note.blocks[0])
        assertTrue(note.blocks[1] is Block.Paragraph)
    }
}
