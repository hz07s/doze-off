package app.dozeoff.ui.parts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Type
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Enough turns in each direction for nobody to reach the end. */
private const val TURNS = 1000

/** Big letters do not need to grow as much as the small ones, or they would not fit. */
@Composable
fun TextStyle.capped(most: Float = 1.25f): TextStyle = with(LocalDensity.current) {
    copy(
        fontSize = minOf(fontSize.toPx(), fontSize.value * most * density).toSp(),
        lineHeight = minOf(lineHeight.toPx(), lineHeight.value * most * density).toSp(),
    )
}

@Composable
fun wheelRow(): Dp = with(LocalDensity.current) { Type.figures.capped().lineHeight.toDp() + 6.dp }

/**
 * A wheel of numbers from 0 to `count - 1` that goes round. With three rows in sight, the one in the middle is chosen.
 * For the screen reader it is a control that goes up and down; pressing the middle lets the person type (`onType`).
 */
@Composable
fun Wheel(
    count: Int,
    value: Int,
    onChange: (Int) -> Unit,
    label: String,
    spoken: String,
    typeLabel: String,
    onType: () -> Unit,
    modifier: Modifier = Modifier,
    show: (Int) -> String = { it.toString().padStart(2, '0') },
) {
    val row = wheelRow()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // The first in sight is the one above the chosen one.
    val list = rememberLazyListState(count * TURNS + value - 1)
    val middle by remember(list) { derivedStateOf { list.middle() } }
    val change by rememberUpdatedState(onChange)
    val chosen by rememberUpdatedState(value)

    LaunchedEffect(list, count) {
        snapshotFlow { list.middle() }.distinctUntilChanged().drop(1).collect {
            // A change from outside moves the wheel to a value that is already the chosen one.
            if (it.mod(count) != chosen) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                change(it.mod(count))
            }
        }
    }
    LaunchedEffect(value) {
        if (!list.isScrollInProgress && list.middle().mod(count) != value) list.scrollToItem(nearest(list.middle(), value, count) - 1)
    }

    Box(
        modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = spoken
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..(count - 1).toFloat(), count - 2)
            setProgress { target -> onChange(target.roundToInt().coerceIn(0, count - 1)); true }
            onClick(typeLabel) { onType(); true }
        }.onKeyEvent {
            val by = when (it.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
            if (by != 0 && it.type == KeyEventType.KeyDown) onChange((value + by).mod(count))
            by != 0
        }.focusable(),
    ) {
        LazyColumn(
            Modifier.fillMaxWidth().height(row * 3).nestedScroll(KeepsItsScroll),
            state = list, flingBehavior = rememberSnapFlingBehavior(list),
        ) {
            items(count * TURNS * 2) { index ->
                Box(
                    Modifier.fillMaxWidth().height(row).clickable(remember { MutableInteractionSource() }, indication = null) {
                        if (index == middle) onType() else scope.launch { list.animateScrollToItem(index - 1) }
                    },
                    Alignment.Center,
                ) {
                    Text(show(index.mod(count)), color = if (index == middle) Look.colors.text else Look.colors.control, style = Type.figures.capped(), softWrap = false)
                }
            }
        }
    }
}

/** The sheet or the page under the wheel must not move with it. */
private object KeepsItsScroll : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset = available
    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

private fun LazyListState.middle(): Int {
    val info = layoutInfo
    val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: (firstVisibleItemIndex + 1)
}

/** The index with this value that is closest to where the wheel is. */
internal fun nearest(from: Int, value: Int, count: Int): Int {
    val ahead = (value - from).mod(count)
    return if (ahead <= count / 2) from + ahead else from + ahead - count
}
