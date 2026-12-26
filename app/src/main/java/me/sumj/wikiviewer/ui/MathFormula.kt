package me.sumj.wikiviewer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import org.scilab.forge.jlatexmath.ParseException
import org.scilab.forge.jlatexmath.TeXConstants
import org.scilab.forge.jlatexmath.TeXFormula
import org.scilab.forge.jlatexmath.TeXIcon
import ru.noties.jlatexmath.awt.AndroidGraphics2D
import ru.noties.jlatexmath.awt.Color

@Composable
internal fun rememberMathFormula(latex: String, size: TextUnit, display: Boolean = false): TeXIcon? {
    val pixels = with(LocalDensity.current) { size.toPx() }
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    return remember(latex, pixels, color, display) {
        try {
            TeXFormula(latex).createTeXIcon(
                if (display) TeXConstants.STYLE_DISPLAY else TeXConstants.STYLE_TEXT, pixels,
            ).apply { setForeground(Color(color)) }
        } catch (_: ParseException) {
            null
        }
    }
}

@Composable
internal fun MathCanvas(icon: TeXIcon, modifier: Modifier = Modifier) {
    val graphics = remember(icon) { AndroidGraphics2D() }
    Canvas(modifier) {
        graphics.setCanvas(drawContext.canvas.nativeCanvas)
        icon.paintIcon(null, graphics, 0, 0)
    }
}

@Composable
internal fun DisplayMath(latex: String) {
    val icon = rememberMathFormula(latex, MaterialTheme.typography.bodyLarge.fontSize, display = true)
    if (icon == null) {
        Text("표시할 수 없는 수식: $latex", color = MaterialTheme.colorScheme.error)
    } else {
        val density = LocalDensity.current
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            MathCanvas(icon, Modifier.size(
                with(density) { icon.iconWidth.toDp() },
                with(density) { icon.iconHeight.toDp() },
            ).semantics { contentDescription = "수식: $latex" })
        }
    }
}
