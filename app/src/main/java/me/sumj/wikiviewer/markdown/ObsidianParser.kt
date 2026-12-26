package me.sumj.wikiviewer.markdown

object ObsidianParser {
    private val HEADING = Regex("""^[ \t]{0,3}(#{1,6})(?:[ \t]+(.*?))?[ \t]*$""")
    private val FENCE = Regex("""^[ \t]{0,3}(`{3,}|~{3,})[ \t]*([^\s`]*).*$""")
    private val RULE = Regex("""^[ \t]{0,3}([-*_])(?:[ \t]*\1){2,}[ \t]*$""")
    private val BULLET = Regex("""^([ \t]*)[-*+][ \t]+(.*)$""")
    private val ORDERED = Regex("""^([ \t]*)\d{1,9}[.)][ \t]+(.*)$""")
    private val TASK = Regex("""^\[([ xX])\][ \t]+(.*)$""")
    private val CALLOUT = Regex("""^\[!([^\]\s]+)\]([+-]?)[ \t]*(.*)$""")
    private val TABLE_DIVIDER_CELL = Regex("""^(:?)-+(:?)$""")
    private val QUOTE = Regex("""^[ \t]{0,3}>[ ]?(.*)$""")

    fun parse(text: String): ParsedNote {
        val lines = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val (frontMatter, bodyStart) = splitFrontMatter(lines)
        return ParsedNote(frontMatter, parseBlocks(lines.subList(bodyStart, lines.size)))
    }

    private fun splitFrontMatter(lines: List<String>): Pair<String?, Int> {
        if (lines.isEmpty() || lines[0].trimEnd() != "---") return null to 0
        for (i in 1 until lines.size) {
            val line = lines[i].trimEnd()
            if (line == "---" || line == "...") return lines.subList(1, i).joinToString("\n") to i + 1
        }
        return null to 0
    }

    private fun parseBlocks(lines: List<String>): List<Block> {
        val blocks = mutableListOf<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.isBlank() -> i++
                FENCE.matches(line) -> i = parseFence(lines, i, blocks)
                mathOpening(line) != null -> {
                    val end = parseMath(lines, i, blocks)
                    i = if (end != null) end else parseParagraph(lines, i, blocks)
                }
                HEADING.matches(line) -> {
                    val match = HEADING.matchEntire(line)!!
                    val content = (match.groupValues[2]).replace(Regex("""[ \t]+#+$"""), "")
                    blocks += Block.Heading(match.groupValues[1].length, InlineParser.parse(content))
                    i++
                }
                RULE.matches(line) -> {
                    blocks += Block.Rule
                    i++
                }
                QUOTE.matches(line) -> i = parseQuote(lines, i, blocks)
                isTableStart(lines, i) -> i = parseTable(lines, i, blocks)
                BULLET.matches(line) || ORDERED.matches(line) -> i = parseList(lines, i, blocks)
                else -> i = parseParagraph(lines, i, blocks)
            }
        }
        return blocks
    }

    private fun mathOpening(line: String): Pair<String, String>? = when {
        line.trimStart().startsWith("$$") -> "$$" to "$$"
        line.trimStart().startsWith("\\[") -> "\\[" to "\\]"
        else -> null
    }

    private fun parseMath(lines: List<String>, start: Int, out: MutableList<Block>): Int? {
        val (open, close) = mathOpening(lines[start]) ?: return null
        val body = StringBuilder()
        var i = start
        while (i < lines.size) {
            val part = if (i == start) lines[i].trimStart().removePrefix(open) else lines[i]
            val end = InlineParser.mathEnd(part, 0, close)
            if (end >= 0) {
                if (part.substring(end + close.length).isNotBlank()) return null
                body.append(part.substring(0, end))
                if (body.isBlank()) return null
                out += Block.Math(body.toString().trim())
                return i + 1
            }
            body.append(part).append('\n')
            i++
        }
        return null
    }

    private fun parseFence(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val match = FENCE.matchEntire(lines[start])!!
        val fence = match.groupValues[1]
        val language = match.groupValues[2].ifBlank { null }
        val body = mutableListOf<String>()
        var i = start + 1
        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.length >= fence.length && trimmed.all { it == fence[0] }) {
                i++
                break
            }
            body += lines[i]
            i++
        }
        out += Block.Code(language, body.joinToString("\n"))
        return i
    }

    private fun parseQuote(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val inner = mutableListOf<String>()
        var i = start
        while (i < lines.size) {
            val match = QUOTE.matchEntire(lines[i]) ?: break
            inner += match.groupValues[1]
            i++
        }
        val callout = CALLOUT.matchEntire(inner.first().trim())
        out += if (callout != null) {
            Block.Callout(
                kind = callout.groupValues[1].lowercase(),
                title = InlineParser.parse(callout.groupValues[3]),
                foldable = callout.groupValues[2].isNotEmpty(),
                blocks = parseBlocks(inner.drop(1)),
            )
        } else {
            Block.Quote(parseBlocks(inner))
        }
        return i
    }

    /** Cells of one pipe-table line; [edgePipe] is true when the line has a leading or trailing pipe. */
    private class TableRow(val cells: List<String>, val edgePipe: Boolean)

    private fun isTableStart(lines: List<String>, i: Int): Boolean = tableAlignments(lines, i) != null

    /**
     * Alignments when [i] is a table header followed by a valid delimiter row of the same width.
     * A one-column table needs an edge pipe on the header or delimiter so `text\n---` stays non-table.
     */
    private fun tableAlignments(lines: List<String>, i: Int): List<TableAlignment>? {
        if (i + 1 >= lines.size) return null
        val header = splitRow(lines[i])
        val divider = splitRow(lines[i + 1])
        val width = header.cells.size
        if (width == 0 || divider.cells.size != width) return null
        if (width == 1 && !header.edgePipe && !divider.edgePipe) return null
        return divider.cells.map { cell ->
            val match = TABLE_DIVIDER_CELL.matchEntire(cell) ?: return null
            val left = match.groupValues[1].isNotEmpty()
            val right = match.groupValues[2].isNotEmpty()
            when {
                left && right -> TableAlignment.CENTER
                right -> TableAlignment.RIGHT
                else -> TableAlignment.LEFT
            }
        }
    }

    private fun parseTable(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val alignments = tableAlignments(lines, start)!!
        val width = alignments.size
        fun normalized(row: TableRow): List<List<Inline>> =
            List(width) { col -> row.cells.getOrNull(col)?.let { InlineParser.parse(it) } ?: emptyList() }

        val rows = mutableListOf(normalized(splitRow(lines[start])))
        var i = start + 2
        while (i < lines.size && lines[i].isNotBlank() && !startsNonTableBlock(lines[i])) {
            val row = splitRow(lines[i])
            if (!row.edgePipe && row.cells.size < 2) break
            rows += normalized(row)
            i++
        }
        out += Block.Table(rows, alignments)
        return i
    }

    private fun splitRow(line: String): TableRow {
        val row = line.trim()
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var depth = 0
        var endsWithPipe = false
        var k = 0
        while (k < row.length) {
            endsWithPipe = false
            val c = row[k]
            when {
                row.startsWith("[[", k) -> { depth++; cell.append("[["); k += 2; continue }
                row.startsWith("]]", k) && depth > 0 -> { depth--; cell.append("]]"); k += 2; continue }
                c == '\\' && k + 1 < row.length && row[k + 1] == '|' -> { cell.append('|'); k += 2; continue }
                c == '|' && depth == 0 -> { cells += cell.toString(); cell.clear(); endsWithPipe = true }
                else -> cell.append(c)
            }
            k++
        }
        cells += cell.toString()
        val startsWithPipe = row.startsWith("|")
        if (endsWithPipe && cells.size > 1) cells.removeAt(cells.lastIndex)
        if (startsWithPipe) cells.removeAt(0)
        return TableRow(cells.map { it.trim() }, startsWithPipe || endsWithPipe)
    }

    private fun listMatch(line: String): Triple<Boolean, Int, String>? {
        ORDERED.matchEntire(line)?.let { return Triple(true, indentWidth(it.groupValues[1]), it.groupValues[2]) }
        BULLET.matchEntire(line)?.let { return Triple(false, indentWidth(it.groupValues[1]), it.groupValues[2]) }
        return null
    }

    private fun indentWidth(prefix: String): Int = prefix.sumOf { if (it == '\t') 4 else 1 }

    private fun parseList(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val ordered = listMatch(lines[start])!!.first
        val items = mutableListOf<ListItem>()
        val indentStack = mutableListOf<Int>()
        var pendingText: StringBuilder? = null
        var pendingChecked: Boolean? = null
        var pendingLevel = 0

        fun flush() {
            pendingText?.let { items += ListItem(pendingChecked, pendingLevel, InlineParser.parse(it.toString())) }
            pendingText = null
        }

        var i = start
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) break
            val match = listMatch(line)
            if (match != null) {
                val (isOrdered, width, content) = match
                if (isOrdered != ordered && indentStack.isNotEmpty() && width <= indentStack.first()) break
                flush()
                while (indentStack.isNotEmpty() && width < indentStack.last()) indentStack.removeAt(indentStack.lastIndex)
                if (indentStack.isEmpty() || width > indentStack.last()) indentStack += width
                pendingLevel = indentStack.size - 1
                val task = TASK.matchEntire(content)
                pendingChecked = task?.let { it.groupValues[1] != " " }
                pendingText = StringBuilder(task?.groupValues?.get(2) ?: content)
            } else if (line.first().isWhitespace() && pendingText != null) {
                pendingText!!.append('\n').append(line.trim())
            } else {
                break
            }
            i++
        }
        flush()
        out += Block.ListBlock(ordered, items)
        return i
    }

    private fun startsNonTableBlock(line: String): Boolean =
        FENCE.matches(line) || HEADING.matches(line) || RULE.matches(line) ||
            QUOTE.matches(line) || BULLET.matches(line) || ORDERED.matches(line) ||
            mathOpening(line) != null

    private fun startsOtherBlock(lines: List<String>, i: Int): Boolean =
        startsNonTableBlock(lines[i]) || isTableStart(lines, i)

    private fun parseParagraph(lines: List<String>, start: Int, out: MutableList<Block>): Int {
        val text = mutableListOf(lines[start].trim())
        var i = start + 1
        while (i < lines.size && lines[i].isNotBlank() && !startsOtherBlock(lines, i)) {
            text += lines[i].trim()
            i++
        }
        out += Block.Paragraph(InlineParser.parse(text.joinToString("\n")))
        return i
    }
}
