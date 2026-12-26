package me.sumj.wikiviewer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.sumj.wikiviewer.markdown.Block
import me.sumj.wikiviewer.markdown.Inline
import me.sumj.wikiviewer.markdown.TableAlignment

@Composable
internal fun MarkdownTable(table: Block.Table, cellContent: @Composable (List<Inline>, TextStyle) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val line = colors.outlineVariant
    val body = MaterialTheme.typography.bodyMedium
    val alignments = table.alignments.map {
        when (it) {
            TableAlignment.LEFT -> TextAlign.Left
            TableAlignment.CENTER -> TextAlign.Center
            TableAlignment.RIGHT -> TextAlign.Right
        }
    }
    // Keep column boundaries stable across rows, including rows whose text wraps.
    val cellWidth = if (alignments.size == 1) 260.dp else 148.dp
    Column(Modifier.horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(cellWidth * alignments.size + alignments.lastIndex.dp + 2.dp)
            .border(1.dp, line).padding(1.dp)) {
            table.rows.forEachIndexed { rowIndex, row ->
                val header = rowIndex == 0
                if (!header) HorizontalDivider(color = line)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max)
                    .background(if (header) colors.surfaceContainerHighest else colors.surface)) {
                    row.forEachIndexed { columnIndex, cell ->
                        if (columnIndex > 0) VerticalDivider(Modifier.fillMaxHeight(), color = line)
                        Box(Modifier.width(cellWidth).defaultMinSize(minHeight = 36.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp)) {
                            cellContent(cell, body.copy(
                                textAlign = alignments[columnIndex],
                                fontWeight = if (header) FontWeight.Bold else body.fontWeight,
                            ))
                        }
                    }
                }
            }
        }
    }
}
