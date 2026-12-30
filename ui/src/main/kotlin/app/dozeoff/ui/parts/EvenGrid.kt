package app.dozeoff.ui.parts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dozeoff.ui.theme.Type

private val GAP = 8.dp

/**
 * Cells of the same width, as many in a row as fit with their words whole. `around`: what each cell needs besides its text.
 * With big letters there are fewer per row, and never one alone after a full row if it can be avoided.
 */
@Composable
fun EvenGrid(labels: List<String>, modifier: Modifier = Modifier, around: Dp = 20.dp, style: TextStyle = Type.label, cell: @Composable (index: Int, modifier: Modifier) -> Unit) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widest = remember(labels, density, style) { labels.maxOfOrNull { measurer.measure(it, style, softWrap = false, density = density).size.width } ?: 0 }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = with(density) { columnsFor(labels.size, maxWidth.toPx(), widest + around.toPx(), GAP.toPx()) }
        Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
            labels.indices.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(GAP)) { row.forEach { cell(it, Modifier.weight(1f).fillMaxHeight()) } }
            }
        }
    }
}

internal fun columnsFor(count: Int, width: Float, cell: Float, gap: Float): Int {
    var columns = (count downTo 1).firstOrNull { (width - gap * (it - 1)) / it >= cell } ?: 1
    while (columns > 2 && count % columns == 1) columns--
    return columns
}
