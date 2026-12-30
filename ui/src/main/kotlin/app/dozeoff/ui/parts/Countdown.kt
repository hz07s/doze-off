package app.dozeoff.ui.parts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.dozeoff.core.Session
import app.dozeoff.ui.R
import app.dozeoff.ui.text.clock
import app.dozeoff.ui.text.countdown
import app.dozeoff.ui.text.minutesLeft
import app.dozeoff.ui.text.placeOf
import app.dozeoff.ui.text.spokenDuration
import app.dozeoff.ui.text.text
import app.dozeoff.ui.text.untilNextSecond
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Type
import java.time.ZoneId
import kotlinx.coroutines.delay

/** The time of the phone, once a second and only while the screen can be seen. */
@Composable
fun rememberNow(): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(untilNextSecond(value))
            }
        }
    }
}

/** The remaining time, as big as it fits. The screen reader hears whole minutes, and only when it is asked. */
@Composable
fun Countdown(now: Long, end: Long, modifier: Modifier = Modifier, alone: Boolean = false) {
    val text = countdown(now, end)
    val spoken = stringResource(R.string.left_spoken, spokenDuration(minutesLeft(now, end)).text())
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // On a low screen it leaves room for what has to be read with it, unless it has its own pane (`alone`).
    val most = if (alone) 96.dp else with(density) { (LocalWindowInfo.current.containerSize.height.toDp() * .15f).coerceIn(52.dp, 96.dp) }
    val base = Type.figures.copy(fontSize = 100.sp, lineHeight = 108.sp)
    BoxWithConstraints(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, Alignment.Center) {
        // The shape and not the digits: all of them are equally wide, so the size does not jump every second.
        val shape = text.map { if (it.isDigit()) '0' else it }.joinToString("")
        val style = remember(shape, maxWidth, density, base) {
            val width = measurer.measure(shape, base, softWrap = false, density = density).size.width
            with(density) {
                val size = minOf(most.toPx(), base.fontSize.toPx() * maxWidth.toPx() / width * .98f)
                base.copy(fontSize = size.toSp(), lineHeight = (size * 1.08f).toSp())
            }
        }
        Text(text, color = Look.colors.now, style = style, softWrap = false, maxLines = 1)
    }
}

/** The ruler of Daynotch: from the start to the end, with the pointer of the brand at the current moment and a mark where it will ask. */
@Composable
fun TimeRuler(running: Session.Running, now: Long, modifier: Modifier = Modifier) {
    val p = Look.colors
    val h24 = LocalClock24.current
    val zone = ZoneId.systemDefault()
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val at = placeOf(now, running)
            val top = 14.dp.toPx()
            val thick = 1.5.dp.toPx()
            for (i in 0..TICKS) {
                val place = i / TICKS.toFloat()
                val x = thick / 2 + place * (size.width - thick)
                val long = i % 10 == 0
                drawLine(if (place < at) p.line else p.control, Offset(x, top), Offset(x, top + (if (long) 24.dp else 14.dp).toPx()), thick, StrokeCap.Round)
            }
            running.warnAt?.let {
                val x = thick / 2 + placeOf(it, running) * (size.width - thick)
                drawLine(p.text, Offset(x, top), Offset(x, top + 24.dp.toPx()), thick * 2, StrokeCap.Round)
            }
            val x = (at * size.width).coerceIn(7.dp.toPx(), size.width - 7.dp.toPx())
            drawPath(Path().apply {
                moveTo(x - 7.dp.toPx(), 0f); lineTo(x + 7.dp.toPx(), 0f); lineTo(x, 11.dp.toPx()); close()
            }, p.now)
            drawLine(p.now, Offset(x, 8.dp.toPx()), Offset(x, size.height), thick * 1.4f, StrokeCap.Round)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Text(clock(running.startedAt, zone, h24).text(), color = p.text3, style = Type.tiny)
            Text(clock(running.endAt, zone, h24).text(), color = p.text3, style = Type.tiny)
        }
    }
}

private const val TICKS = 60
