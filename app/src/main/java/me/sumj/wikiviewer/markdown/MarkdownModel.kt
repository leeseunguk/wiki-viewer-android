package me.sumj.wikiviewer.markdown

data class ParsedNote(
    /** YAML front matter text without the `---` fences, or null when the note has none. Never rendered. */
    val frontMatter: String?,
    val blocks: List<Block>,
)

sealed interface Block {
    data class Heading(val level: Int, val inlines: List<Inline>) : Block
    data class Paragraph(val inlines: List<Inline>) : Block
    data class ListBlock(val ordered: Boolean, val items: List<ListItem>) : Block
    data class Code(val language: String?, val text: String) : Block
    data class Math(val latex: String) : Block
    data class Quote(val blocks: List<Block>) : Block

    /** `> [!note] Title` callout. [kind] is lower-cased (note, warning, tip, ...). */
    data class Callout(
        val kind: String,
        val title: List<Inline>,
        val foldable: Boolean,
        val blocks: List<Block>,
    ) : Block

    /**
     * GFM pipe table. [rows] holds the header row first; every row has exactly the header width.
     * [alignments] has one entry per column, taken from the delimiter row.
     */
    data class Table(val rows: List<List<List<Inline>>>, val alignments: List<TableAlignment>) : Block
    data object Rule : Block
}

enum class TableAlignment { LEFT, CENTER, RIGHT }

data class ListItem(
    /** null = plain item, false = `[ ]`, true = `[x]`. */
    val checked: Boolean?,
    val indent: Int,
    val inlines: List<Inline>,
)

sealed interface Inline {
    data class Text(val text: String) : Inline
    data class Bold(val children: List<Inline>) : Inline
    data class Italic(val children: List<Inline>) : Inline
    data class Strike(val children: List<Inline>) : Inline
    data class Highlight(val children: List<Inline>) : Inline
    data class CodeSpan(val text: String) : Inline
    data class Math(val latex: String, val display: Boolean = false) : Inline
    data object LineBreak : Inline

    /**
     * `[[target#heading|alias]]`. [target] is the raw link target without the `#...` part,
     * [subpath] is the part after `#` (heading or `^block`), [alias] is the display text if given.
     */
    data class WikiLink(val target: String, val subpath: String?, val alias: String?) : Inline {
        val display: String
            get() = alias ?: when {
                subpath == null -> target
                target.isEmpty() -> subpath
                else -> "$target > $subpath"
            }
    }

    /** `[text](url)`. [url] may be external (http/https) or a repository-relative path. */
    data class Link(val url: String, val children: List<Inline>) : Inline

    /**
     * `![[target|600]]`, `![[target|600x400]]`, `![[target|alt]]` or `![alt](url)`.
     * [external] is true for markdown images whose url starts with http(s)://.
     */
    data class Embed(
        val target: String,
        val width: Int?,
        val height: Int?,
        val alt: String?,
        val external: Boolean = false,
    ) : Inline
}

val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "svg")

fun String.fileExtension(): String = substringAfterLast('/').substringAfterLast('.', "").lowercase()

fun String.isImagePath(): Boolean = fileExtension() in IMAGE_EXTENSIONS

fun String.isMarkdownPath(): Boolean = fileExtension() == "md"
