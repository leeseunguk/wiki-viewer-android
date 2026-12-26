package me.sumj.wikiviewer.markdown

object InlineParser {
    private val SIZE = Regex("""^(\d+)(?:x(\d+))?$""")
    private const val ESCAPABLE = "\\`*_{}[]()#+-.!|~=<>\"'$"

    fun parse(text: String): List<Inline> = merge(Scanner(text).run())

    fun plainText(text: String): String = flatten(parse(text))

    private fun flatten(inlines: List<Inline>): String = buildString {
        for (inline in inlines) {
            when (inline) {
                is Inline.Text -> append(inline.text)
                is Inline.Bold -> append(flatten(inline.children))
                is Inline.Italic -> append(flatten(inline.children))
                is Inline.Strike -> append(flatten(inline.children))
                is Inline.Highlight -> append(flatten(inline.children))
                is Inline.CodeSpan -> append(inline.text)
                is Inline.Math -> append(inline.latex)
                Inline.LineBreak -> append(' ')
                is Inline.WikiLink -> append(inline.display)
                is Inline.Link -> append(flatten(inline.children))
                is Inline.Embed -> append(inline.alt ?: inline.target)
            }
        }
    }

    private fun merge(inlines: List<Inline>): List<Inline> {
        val out = mutableListOf<Inline>()
        for (inline in inlines) {
            val last = out.lastOrNull()
            if (inline is Inline.Text && last is Inline.Text) {
                out[out.lastIndex] = Inline.Text(last.text + inline.text)
            } else if (!(inline is Inline.Text && inline.text.isEmpty())) {
                out += inline
            }
        }
        return out
    }

    internal fun parseWikiLink(inner: String): Inline.WikiLink {
        val (targetPart, alias) = splitAlias(inner)
        val target = targetPart.substringBefore('#').trim()
        val subpath = targetPart.substringAfter('#', "").trim().ifEmpty { null }
        return Inline.WikiLink(target, subpath, alias?.trim()?.ifEmpty { null })
    }

    internal fun parseWikiEmbed(inner: String): Inline.Embed {
        val parts = inner.replace("\\|", "|").split('|')
        val target = parts.first().substringBefore('#').trim()
        return withSize(target, parts.drop(1), external = false)
    }

    private fun splitAlias(inner: String): Pair<String, String?> {
        val normalized = inner.replace("\\|", "|")
        val bar = normalized.indexOf('|')
        return if (bar < 0) normalized to null else normalized.substring(0, bar) to normalized.substring(bar + 1)
    }

    private fun withSize(target: String, options: List<String>, external: Boolean): Inline.Embed {
        var width: Int? = null
        var height: Int? = null
        val altParts = mutableListOf<String>()
        for (option in options.map { it.trim() }) {
            val size = SIZE.matchEntire(option)
            if (size != null && width == null) {
                width = size.groupValues[1].toInt()
                height = size.groupValues[2].ifEmpty { null }?.toInt()
            } else if (option.isNotEmpty()) {
                altParts += option
            }
        }
        return Inline.Embed(target, width, height, altParts.joinToString("|").ifEmpty { null }, external)
    }

    internal fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val bytes = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length && value[i + 1].isHexDigit() && value[i + 2].isHexDigit()) {
                bytes.write(value.substring(i + 1, i + 3).toInt(16))
                i += 3
            } else {
                bytes.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return bytes.toString(Charsets.UTF_8.name())
    }

    private fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun cleanUrl(raw: String): String {
        var url = raw.trim()
        if (url.startsWith("<")) return url.removePrefix("<").substringBefore('>')
        val titleStart = url.indexOfFirst { it == ' ' || it == '\t' }
        if (titleStart > 0) url = url.substring(0, titleStart)
        return url
    }

    private fun isExternal(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    internal fun mathEnd(source: String, start: Int, delimiter: String): Int {
        var end = start
        while (end < source.length) {
            if (source.startsWith(delimiter, end)) return end
            if (delimiter == "$" && source[end] == '\n') return -1
            end += if (source[end] == '\\') 2 else 1
        }
        return -1
    }

    private class Scanner(private val s: String) {
        private val out = mutableListOf<Inline>()
        private val text = StringBuilder()
        private var i = 0

        fun run(): List<Inline> {
            while (i < s.length) step()
            flushText()
            return out
        }

        private fun emit(inline: Inline) {
            flushText()
            out += inline
        }

        private fun flushText() {
            if (text.isNotEmpty()) out += Inline.Text(text.toString())
            text.clear()
        }

        private fun step() {
            val c = s[i]
            when {
                s.startsWith("\\(", i) && mathEnd(s, i + 2, "\\)") > i + 2 -> math("\\(", "\\)", false)
                s.startsWith("\\[", i) && mathEnd(s, i + 2, "\\]") > i + 2 -> math("\\[", "\\]", true)
                c == '\\' && i + 1 < s.length && s[i + 1] == '\n' -> { emit(Inline.LineBreak); i += 2 }
                c == '\\' && i + 1 < s.length && s[i + 1] in ESCAPABLE -> { text.append(s[i + 1]); i += 2 }
                c == '\n' -> { emit(Inline.LineBreak); i++ }
                c == '`' -> codeSpan()
                c == '$' -> if (s.startsWith("$$", i)) math("$$", "$$", true) else math("$", "$", false)
                s.startsWith("![[", i) -> wiki(embed = true)
                s.startsWith("[[", i) -> wiki(embed = false)
                s.startsWith("![", i) -> markdownLink(image = true)
                c == '[' -> markdownLink(image = false)
                s.startsWith("**", i) || s.startsWith("__", i) -> delimited(s.substring(i, i + 2)) { Inline.Bold(it) }
                s.startsWith("~~", i) -> delimited("~~") { Inline.Strike(it) }
                s.startsWith("==", i) -> delimited("==") { Inline.Highlight(it) }
                c == '*' || (c == '_' && (i == 0 || !s[i - 1].isLetterOrDigit())) ->
                    delimited(c.toString()) { Inline.Italic(it) }
                (s.startsWith("http://", i) || s.startsWith("https://", i)) &&
                    (i == 0 || s[i - 1].isWhitespace() || s[i - 1] == '(') -> autolink()
                else -> { text.append(c); i++ }
            }
        }

        private fun math(open: String, close: String, display: Boolean) {
            val start = i + open.length
            val end = mathEnd(s, start, close)
            val valid = end > start && (display ||
                (!s[start].isWhitespace() && !s[end - 1].isWhitespace() &&
                    (end + close.length == s.length || !s[end + close.length].isDigit())))
            if (!valid) {
                text.append(open)
                i = start
                return
            }
            emit(Inline.Math(s.substring(start, end).trim(), display))
            i = end + close.length
        }

        private fun codeSpan() {
            var run = 0
            while (i + run < s.length && s[i + run] == '`') run++
            val fence = "`".repeat(run)
            var search = i + run
            while (true) {
                val close = s.indexOf(fence, search)
                if (close < 0) { text.append(fence); i += run; return }
                val after = close + run
                if (after < s.length && s[after] == '`') { search = after; while (search < s.length && s[search] == '`') search++; continue }
                var code = s.substring(i + run, close).replace('\n', ' ')
                if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.isNotBlank()) {
                    code = code.substring(1, code.length - 1)
                }
                emit(Inline.CodeSpan(code))
                i = after
                return
            }
        }

        private fun wiki(embed: Boolean) {
            val open = if (embed) 3 else 2
            val close = s.indexOf("]]", i + open)
            val inner = if (close < 0) null else s.substring(i + open, close)
            if (inner == null || inner.isBlank() || '\n' in inner) {
                text.append(s, i, i + open)
                i += open
                return
            }
            emit(if (embed) parseWikiEmbed(inner) else parseWikiLink(inner))
            i = close + 2
        }

        private fun markdownLink(image: Boolean) {
            val labelStart = i + if (image) 2 else 1
            var depth = 1
            var k = labelStart
            while (k < s.length && depth > 0) {
                when (s[k]) {
                    '\\' -> k++
                    '[' -> depth++
                    ']' -> depth--
                }
                if (depth > 0) k++
            }
            if (k >= s.length || k + 1 >= s.length || s[k + 1] != '(') {
                text.append(s[i]); i++
                return
            }
            val urlEnd = s.indexOf(')', k + 2)
            if (urlEnd < 0) { text.append(s[i]); i++; return }
            val label = s.substring(labelStart, k)
            val url = cleanUrl(s.substring(k + 2, urlEnd))
            if (image) {
                val parts = label.split('|')
                val target = if (isExternal(url)) url else percentDecode(url)
                emit(withSize(target, parts.drop(1), isExternal(url)).let { e ->
                    val alt = listOfNotNull(parts.first().trim().ifEmpty { null }, e.alt).joinToString("|").ifEmpty { null }
                    e.copy(alt = alt)
                })
            } else {
                val target = if (isExternal(url)) url else percentDecode(url)
                emit(Inline.Link(target, merge(Scanner(label).run())))
            }
            i = urlEnd + 1
        }

        private fun delimited(delim: String, wrap: (List<Inline>) -> Inline) {
            val start = i + delim.length
            if (start >= s.length || s[start].isWhitespace()) { text.append(delim); i = start; return }
            var close = s.indexOf(delim, start)
            while (close > start && delim.length == 1 && close + 1 < s.length && s[close + 1] == delim[0]) {
                close = s.indexOf(delim, close + 2)
            }
            if (close <= start || s[close - 1].isWhitespace()) {
                text.append(delim); i = start
                return
            }
            if (delim == "_" && close + 1 < s.length && s[close + 1].isLetterOrDigit()) {
                text.append(delim); i = start
                return
            }
            emit(wrap(merge(Scanner(s.substring(start, close)).run())))
            i = close + delim.length
        }

        private fun autolink() {
            var end = i
            while (end < s.length && !s[end].isWhitespace() && s[end] != ')' && s[end] != '>') end++
            while (end > i && s[end - 1] in ".,;:!?") end--
            val url = s.substring(i, end)
            emit(Inline.Link(url, listOf(Inline.Text(url))))
            i = end
        }
    }
}
