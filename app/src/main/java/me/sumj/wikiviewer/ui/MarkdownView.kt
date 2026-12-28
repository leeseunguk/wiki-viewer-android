package me.sumj.wikiviewer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.sumj.wikiviewer.data.WikiRepository
import me.sumj.wikiviewer.markdown.*

@Composable
fun MarkdownBlock(
    block: Block, repository: WikiRepository, resolver: LinkResolver, path: String,
    onWiki: (String) -> Unit, onExternal: (String) -> Unit, onRefresh: () -> Unit,
) {
    val inlines: @Composable (List<Inline>, TextStyle) -> Unit = { value, style ->
        MarkdownInlines(value, style, repository, resolver, path, onWiki, onExternal, onRefresh)
    }
    when (block) {
        is Block.Heading -> inlines(block.inlines, when (block.level) {
            1 -> MaterialTheme.typography.headlineLarge
            2 -> MaterialTheme.typography.headlineMedium
            3 -> MaterialTheme.typography.headlineSmall
            4 -> MaterialTheme.typography.titleLarge
            else -> MaterialTheme.typography.titleMedium
        }.copy(fontWeight = FontWeight.Bold))
        is Block.Paragraph -> inlines(block.inlines, MaterialTheme.typography.bodyLarge)
        is Block.Math -> DisplayMath(block.latex)
        is Block.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEachIndexed { index, item ->
                Row(Modifier.padding(start = (item.indent.coerceIn(0, 16) * 12).dp)) {
                    Text(when (item.checked) {
                        true -> "☑ "
                        false -> "☐ "
                        null -> if (block.ordered) "${index + 1}. " else "• "
                    })
                    Box(Modifier.weight(1f)) { inlines(item.inlines, MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        is Block.Code -> Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.small) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                block.language?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(block.text, Modifier.horizontalScroll(rememberScrollState()),
                    fontFamily = FontFamily.Monospace, fontSize = 14.sp)
            }
        }
        is Block.Quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                block.blocks.forEach { MarkdownBlock(it, repository, resolver, path, onWiki, onExternal, onRefresh) }
            }
        }
        is Block.Callout -> {
            val warning = block.kind in setOf("warning", "danger", "error", "caution", "failure", "bug")
            val tip = block.kind in setOf("tip", "success", "hint", "check", "done")
            Card(colors = CardDefaults.cardColors(containerColor =
                if (warning) MaterialTheme.colorScheme.errorContainer else if (tip) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(if (warning) Icons.Default.Warning else if (tip) Icons.Default.Lightbulb else Icons.Default.Info, null)
                        Box(Modifier.weight(1f)) { inlines(
                            block.title.ifEmpty { listOf(Inline.Text(block.kind)) },
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        ) }
                    }
                    block.blocks.forEach { MarkdownBlock(it, repository, resolver, path, onWiki, onExternal, onRefresh) }
                }
            }
        }
        is Block.Table -> MarkdownTable(block) { cell, style ->
            InlineText(cell, style, onWiki, onExternal, Modifier.fillMaxWidth())
        }
        Block.Rule -> HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
}

@Composable
private fun MarkdownInlines(
    values: List<Inline>, style: TextStyle, repository: WikiRepository, resolver: LinkResolver,
    path: String, onWiki: (String) -> Unit, onExternal: (String) -> Unit, onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var start = 0
        values.forEachIndexed { index, inline ->
            if (inline is Inline.Embed || inline is Inline.Math && inline.display) {
                if (index > start) InlineText(values.subList(start, index), style, onWiki, onExternal)
                when (inline) {
                    is Inline.Embed -> EmbedView(inline, repository, resolver, path, onWiki, onExternal, onRefresh)
                    is Inline.Math -> DisplayMath(inline.latex)
                    else -> error("Expected an embed or display formula")
                }
                start = index + 1
            }
        }
        if (start < values.size) InlineText(values.subList(start, values.size), style, onWiki, onExternal)
    }
}

@Composable
private fun InlineText(
    values: List<Inline>, style: TextStyle, onWiki: (String) -> Unit, onExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val highlight = MaterialTheme.colorScheme.tertiaryContainer
    val code = MaterialTheme.colorScheme.surfaceContainerHighest
    val mathError = MaterialTheme.colorScheme.error
    val formulas = mutableMapOf<String, org.scilab.forge.jlatexmath.TeXIcon?>()
    @Composable
    fun collect(items: List<Inline>) {
        items.forEach { inline ->
            when (inline) {
                is Inline.Math -> formulas[inline.latex] = rememberMathFormula(inline.latex, style.fontSize, inline.display)
                is Inline.Bold -> collect(inline.children)
                is Inline.Italic -> collect(inline.children)
                is Inline.Strike -> collect(inline.children)
                is Inline.Highlight -> collect(inline.children)
                is Inline.Link -> collect(inline.children)
                else -> Unit
            }
        }
    }
    collect(values)
    val density = LocalDensity.current
    val inlineContent = formulas.mapNotNull { (latex, icon) ->
        icon?.let {
            latex to InlineTextContent(Placeholder(
                with(density) { icon.iconWidth.toSp() }, with(density) { icon.iconHeight.toSp() },
                PlaceholderVerticalAlign.TextCenter,
            )) { MathCanvas(icon, Modifier.fillMaxSize()) }
        }
    }.toMap()
    val text = buildAnnotatedString {
        fun AnnotatedString.Builder.link(label: String, action: () -> Unit, body: AnnotatedString.Builder.() -> Unit) {
            withLink(LinkAnnotation.Clickable(label,
                TextLinkStyles(style = SpanStyle(color = primary, textDecoration = TextDecoration.Underline))) { action() }, body)
        }
        fun AnnotatedString.Builder.render(items: List<Inline>) {
            items.forEach { inline ->
                when (inline) {
                    is Inline.Text -> append(inline.text)
                    is Inline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { render(inline.children) }
                    is Inline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { render(inline.children) }
                    is Inline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { render(inline.children) }
                    is Inline.Highlight -> withStyle(SpanStyle(background = highlight)) { render(inline.children) }
                    is Inline.CodeSpan -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(inline.text) }
                    is Inline.Math -> if (inline.latex in inlineContent) {
                        appendInlineContent(inline.latex, inline.latex)
                    } else withStyle(SpanStyle(color = mathError)) { append("$${inline.latex}$") }
                    Inline.LineBreak -> append("\n")
                    is Inline.WikiLink -> link("wiki:${inline.target}", { onWiki(inline.target) }) { append(inline.display) }
                    is Inline.Link -> link("link:${inline.url}", {
                        if (inline.url.startsWith("https://") || inline.url.startsWith("http://")) onExternal(inline.url)
                        else onWiki(android.net.Uri.decode(inline.url))
                    }) { render(inline.children) }
                    is Inline.Embed -> link("embed:${inline.target}", {
                        if (inline.external) onExternal(inline.target) else onWiki(inline.target)
                    }) { append(inline.alt ?: inline.target) }
                }
            }
        }
        render(values)
    }
    Text(text, modifier = modifier, style = style, inlineContent = inlineContent)
}

@Composable
private fun EmbedView(
    embed: Inline.Embed, repository: WikiRepository, resolver: LinkResolver, path: String,
    onWiki: (String) -> Unit, onExternal: (String) -> Unit, onRefresh: () -> Unit,
) {
    if (embed.external) {
        TextButton(onClick = { onExternal(embed.target) }) { Text(embed.alt ?: embed.target) }
        return
    }
    val resolved = resolver.resolveEmbed(embed.target, path)
    if (resolved == null || !resolved.isImagePath()) {
        OutlinedCard(onClick = { onWiki(embed.target) }, modifier = Modifier.fillMaxWidth()) {
            Text(embed.alt ?: embed.target, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
        }
        return
    }
    val screenWidth = LocalConfiguration.current.screenWidthDp.coerceAtLeast(1)
    val width = (embed.width ?: screenWidth).coerceIn(1, screenWidth)
    EmbeddedImage(resolved, embed.alt ?: embed.target, width, embed.height, repository, onRefresh)
}
