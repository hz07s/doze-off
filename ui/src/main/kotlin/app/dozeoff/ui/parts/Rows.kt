package app.dozeoff.ui.parts

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.dozeoff.ui.R
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Motion
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth
import kotlin.math.roundToInt

@Composable
private fun RowText(title: String, detail: String?, modifier: Modifier) = Column(modifier) {
    Text(title, style = Type.strong)
    if (!detail.isNullOrEmpty()) Text(detail, color = Look.colors.text2, style = Type.tiny)
}

/** Opens something. Under the title, what is chosen now. */
@Composable
fun OpenRow(title: String, detail: String?, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, tint = Look.colors.text2)
        RowText(title, detail, Modifier.weight(1f))
        Glyph(R.drawable.ic_chevron_right, tint = Look.colors.text3, size = 18.dp)
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, detail: String? = null, @DrawableRes icon: Int? = null, enabled: Boolean = true) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, enabled, role = Role.Switch) {
            haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            onChange(it)
        }.padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, tint = Look.colors.text2)
        RowText(title, detail, Modifier.weight(1f))
        SwitchMark(checked, enabled)
    }
}

@Composable
private fun SwitchMark(on: Boolean, enabled: Boolean) {
    val p = Look.colors
    val x by animateDpAsState(if (on) 22.dp else 4.dp, tween(Motion.OPEN, easing = Motion.ease), label = "switch")
    Box(Modifier.alpha(if (enabled) 1f else .45f).size(48.dp, 30.dp).background(if (on) p.accent else p.sunken, Shapes.full).border(1.5.dp, if (on) p.accent else p.control, Shapes.full)) {
        Box(Modifier.offset { IntOffset(x.roundToPx(), 4.dp.roundToPx()) }.size(22.dp).background(if (on) p.onAccent else p.control, Shapes.full))
    }
}

@Composable
fun RadioRow(title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        val p = Look.colors
        Box(Modifier.size(22.dp).border(if (selected) 6.5.dp else 1.5.dp, if (selected) p.accent else p.control, Shapes.full))
        RowText(title, detail, Modifier.weight(1f))
    }
}

/** The square of a list where several can be chosen. */
@Composable
fun CheckMark(checked: Boolean) {
    val p = Look.colors
    val shape = Shapes.small
    Box(Modifier.size(24.dp).background(if (checked) p.accent else p.raised, shape).border(1.5.dp, if (checked) p.accent else p.control, shape), Alignment.Center) {
        if (checked) Glyph(R.drawable.ic_check, tint = p.onAccent, size = 16.dp)
    }
}

/** A groove with the chosen option raised. If a word does not fit, the options go one under the other. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widest = remember(options, density) {
        options.maxOf { option -> option.split(' ').maxOf { measurer.measure(it, Type.label, density = density).size.width } }
    }
    @Composable
    fun Option(index: Int, modifier: Modifier) {
        val chosen = index == selected
        Box(
            modifier.heightIn(min = 48.dp).then(if (chosen) Modifier.depth(Depth.LIFT, Shapes.small) else Modifier).clip(Shapes.small)
                .selectable(chosen, role = Role.RadioButton) { if (!chosen) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(index) } }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            Alignment.Center,
        ) { Text(options[index], color = if (chosen) Look.colors.text else Look.colors.text2, style = Type.label, textAlign = TextAlign.Center) }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cell = with(density) { (maxWidth / options.size - 20.dp).toPx() }
        val groove = Modifier.fillMaxWidth().background(Look.colors.bg, Shapes.control).border(1.dp, Look.colors.lineSoft, Shapes.control).padding(3.dp).selectableGroup()
        if (widest <= cell) Row(groove.height(IntrinsicSize.Min)) { options.indices.forEach { Option(it, Modifier.weight(1f).fillMaxHeight()) } }
        else Column(groove) { options.indices.forEach { Option(it, Modifier.fillMaxWidth()) } }
    }
}

/** Something that can be chosen on its own, or among several. */
@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, description: String? = null, role: Role = Role.RadioButton, padding: Dp = 14.dp) {
    val p = Look.colors
    val base = if (selected) Modifier.background(p.accentSoft, Shapes.control).border(1.dp, p.accentText, Shapes.control) else Modifier.depth(Depth.LIFT, Shapes.control)
    Box(
        modifier.heightIn(min = 48.dp).then(base).clip(Shapes.control)
            .then(if (role == Role.Checkbox) Modifier.toggleable(selected, role = role) { onClick() } else Modifier.selectable(selected, role = role, onClick = onClick))
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = padding, vertical = 8.dp),
        Alignment.Center,
    ) { Text(text, color = if (selected) p.accentText else p.text, style = Type.label, textAlign = TextAlign.Center, softWrap = false) }
}

/** Less, the value, more. Pressing the value lets the person choose it exactly. */
@Composable
fun StepperRow(title: String, value: String, spoken: String, onLess: (() -> Unit)?, onMore: (() -> Unit)?, onExact: () -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp)) {
        RowText(title, detail, Modifier.padding(end = 8.dp))
        Row(Modifier.fillMaxWidth().padding(end = 8.dp, top = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            StepButton(R.drawable.ic_minus, stringResource(R.string.less, title), onLess)
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).background(Look.colors.sunken, Shapes.control).border(1.dp, Look.colors.line, Shapes.control).clip(Shapes.control)
                    .clickable(onClickLabel = stringResource(R.string.choose_exact), role = Role.Button, onClick = onExact)
                    .semantics { contentDescription = title; stateDescription = spoken }.padding(8.dp),
                Alignment.Center,
            ) { Text(value, style = Type.strong, textAlign = TextAlign.Center) }
            StepButton(R.drawable.ic_plus, stringResource(R.string.more, title), onMore)
        }
    }
}

@Composable
private fun StepButton(@DrawableRes icon: Int, label: String, onClick: (() -> Unit)?) {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.depth(Depth.LIFT, Shapes.control)) {
        GlyphButton(icon, label, { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onClick?.invoke() }, enabled = onClick != null)
    }
}

/** A percentage, in steps of 5. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PercentSlider(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = Look.colors
    val haptics = LocalHapticFeedback.current
    val state = remember { SliderState(value.toFloat(), STEPS, 0f..100f) }
    state.value = value.toFloat()
    val spoken = stringResource(R.string.percent, value)
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Slider(
            state = state,
            onValueChange = {
                val next = (it / 5).roundToInt() * 5
                if (next != value) { haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick); onChange(next) }
            },
            modifier = Modifier.weight(1f).semantics { contentDescription = label; stateDescription = spoken },
            thumb = { Box(Modifier.size(26.dp).background(p.raised, Shapes.full).border(7.dp, p.accent, Shapes.full)) },
            track = { slider ->
                Box(Modifier.fillMaxWidth().height(6.dp).background(p.control.copy(alpha = .5f), Shapes.full)) {
                    Box(Modifier.fillMaxWidth(slider.value / 100f).height(6.dp).background(p.accent, Shapes.full))
                }
            },
        )
        Text(spoken, style = Type.strong)
    }
}

private const val STEPS = 19
