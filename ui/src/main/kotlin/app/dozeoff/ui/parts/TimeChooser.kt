package app.dozeoff.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.byValue
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dozeoff.core.Goal
import app.dozeoff.ui.R
import app.dozeoff.ui.text.asDuration
import app.dozeoff.ui.text.asHour
import app.dozeoff.ui.text.atClock
import app.dozeoff.ui.text.hour12
import app.dozeoff.ui.text.phrase
import app.dozeoff.ui.text.spokenDuration
import app.dozeoff.ui.text.text
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth
import java.time.ZoneId
import kotlinx.coroutines.flow.drop

val QUICK_OPTIONS = listOf(15, 30, 45, 60, 90)

/** The longest that two wheels can show. */
private const val LONGEST = 24 * 60 - 1

/** In a while or at an hour. Changing from one to the other keeps the same end. */
@Composable
fun GoalChooser(goal: Goal, now: () -> Long, onChange: (Goal) -> Unit, modifier: Modifier = Modifier, quick: List<Int> = QUICK_OPTIONS) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Segmented(
            listOf(stringResource(R.string.goal_after), stringResource(R.string.goal_at)), if (goal is Goal.After) 0 else 1,
            { onChange(if (it == 0) goal.asDuration(now(), ZoneId.systemDefault()) else goal.asHour(now(), ZoneId.systemDefault())) },
        )
        when (goal) {
            is Goal.After -> {
                DurationChooser(goal.minutes, { onChange(Goal.After(it)) })
                QuickOptions(quick, goal.minutes) { onChange(Goal.After(it)) }
            }
            is Goal.At -> HourChooser(goal.hour, goal.minute, { h, m -> onChange(Goal.At(h, m)) })
        }
    }
}

/** In minutes, also the long ones: short and easy to compare. */
@Composable
private fun QuickOptions(options: List<Int>, chosen: Int, onChoose: (Int) -> Unit) {
    val labels = options.map { phrase(R.string.duration_minutes, it).text() }
    EvenGrid(labels, Modifier.selectableGroup(), around = 14.dp) { index, cell ->
        Chip(labels[index], options[index] == chosen, { onChoose(options[index]) }, cell, spokenDuration(options[index]).text(), padding = 4.dp)
    }
}

@Composable
fun DurationChooser(minutes: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val shown = minutes.coerceIn(0, LONGEST)
    TwoNumbers(
        modifier, first = shown / 60, second = shown % 60, firstCount = 24, firstShow = { it.toString() },
        firstLabel = stringResource(R.string.hours), secondLabel = stringResource(R.string.minutes),
        firstUnit = stringResource(R.string.unit_hours), secondUnit = stringResource(R.string.unit_minutes),
        firstSpoken = spokenDuration((shown / 60) * 60).text(), secondSpoken = spokenDuration(shown % 60).text(),
        onChange = { h, m -> onChange(h * 60 + m) },
    )
}

@Composable
fun HourChooser(hour: Int, minute: Int, onChange: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val h24 = LocalClock24.current
    val spoken = atClock(hour, minute, h24).text()
    val afternoon = hour >= 12
    Column(modifier, Arrangement.spacedBy(12.dp)) {
        TwoNumbers(
            Modifier, first = if (h24) hour else hour % 12, second = minute, firstCount = if (h24) 24 else 12,
            firstShow = { (if (h24) it else hour12(it)).toString() }, firstRead = { typed -> if (h24) typed.takeIf { it in 0..23 } else typed.takeIf { it in 1..12 }?.mod(12) },
            firstLabel = stringResource(R.string.hour), secondLabel = stringResource(R.string.minutes), firstUnit = ":", secondUnit = null,
            firstSpoken = spoken, secondSpoken = spoken,
            onChange = { h, m -> onChange(if (h24) h else h + if (afternoon) 12 else 0, m) },
        )
        if (!h24) {
            Segmented(listOf(stringResource(R.string.am), stringResource(R.string.pm)), if (afternoon) 1 else 0, { onChange(hour % 12 + it * 12, minute) })
        }
    }
}

/** Two wheels in a groove, or two fields to type in. */
@Composable
private fun TwoNumbers(
    modifier: Modifier,
    first: Int, second: Int, firstCount: Int, firstShow: (Int) -> String,
    firstLabel: String, secondLabel: String, firstUnit: String, secondUnit: String?,
    firstSpoken: String, secondSpoken: String,
    firstRead: (Int) -> Int? = { typed -> typed.takeIf { it < firstCount } },
    onChange: (Int, Int) -> Unit,
) {
    // 0: wheels. 1 and 2: typing, starting with that field.
    var typing by rememberSaveable { mutableIntStateOf(0) }
    val p = Look.colors
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().background(p.bg, Shapes.card).border(1.dp, p.lineSoft, Shapes.card).clip(Shapes.card), Alignment.Center) {
            val row = wheelRow()
            Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(row).depth(Depth.LIFT, Shapes.control))
            Row(Modifier.padding(start = 12.dp, end = if (secondUnit == null) 12.dp else 22.dp).height(row * 3), verticalAlignment = Alignment.CenterVertically) {
                val typeLabel = stringResource(R.string.type_it)
                if (typing == 0) {
                    Wheel(firstCount, first, { onChange(it, second) }, firstLabel, firstSpoken, typeLabel, { typing = 1 }, Modifier.weight(1f), firstShow)
                    UnitText(firstUnit)
                    Wheel(60, second, { onChange(first, it) }, secondLabel, secondSpoken, typeLabel, { typing = 2 }, Modifier.weight(1f))
                    if (secondUnit != null) UnitText(secondUnit)
                } else {
                    NumberField(firstShow(first), firstLabel, { typed -> firstRead(typed)?.let { onChange(it, second) } }, typing == 1, last = false, { typing = 0 }, Modifier.weight(1f))
                    UnitText(firstUnit)
                    NumberField(second.toString().padStart(2, '0'), secondLabel, { typed -> if (typed < 60) onChange(first, typed) }, typing == 2, last = true, { typing = 0 }, Modifier.weight(1f))
                    if (secondUnit != null) UnitText(secondUnit)
                }
            }
        }
        ActionButton(
            stringResource(if (typing == 0) R.string.type_it else R.string.use_wheel), { typing = if (typing == 0) 1 else 0 },
            kind = ActionKind.QUIET, icon = if (typing == 0) R.drawable.ic_keyboard else R.drawable.ic_check, height = 48.dp,
        )
    }
}

@Composable
private fun UnitText(text: String) = Text(text, color = Look.colors.text2, style = if (text == ":") Type.figures.capped() else Type.section.capped())

@Composable
private fun NumberField(shown: String, label: String, onRead: (Int) -> Unit, focused: Boolean, last: Boolean, onDone: () -> Unit, modifier: Modifier) {
    val field = remember { TextFieldState(shown) }
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val read by rememberUpdatedState(onRead)
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.drop(1).collect { text -> text.toIntOrNull()?.let { read(it) } } }
    LaunchedEffect(Unit) { if (focused) requester.requestFocus() }
    BasicTextField(
        field,
        modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) field.edit { selectAll() } }.semantics { contentDescription = label },
        inputTransformation = InputTransformation.byValue { old, new -> if (new.length <= 2 && new.all(Char::isDigit)) new else old },
        textStyle = Type.figures.capped().copy(color = Look.colors.text, textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        onKeyboardAction = { if (last) { focus.clearFocus(); onDone() } else focus.moveFocus(FocusDirection.Next) },
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(Look.colors.accent),
    )
}
