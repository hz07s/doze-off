package app.dozeoff.ui.parts

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.dozeoff.ui.R
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth

/** Decorative: what it means is always written next to it or said by its button. */
@Composable
fun Glyph(@DrawableRes id: Int, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 20.dp) =
    Icon(painterResource(id), contentDescription = null, modifier.size(size), tint)

/** An icon alone. `label` is what the screen reader says. */
@Composable
fun GlyphButton(@DrawableRes id: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier.size(48.dp).clip(Shapes.control).clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Glyph(id, tint = if (enabled) Look.colors.text2 else Look.colors.control) }
}

enum class ActionKind { MAIN, PLAIN, QUIET, DANGER }

@Composable
fun ActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ActionKind = ActionKind.PLAIN,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    style: TextStyle = Type.label,
    description: String? = null,
    padding: Dp = 14.dp,
) {
    val p = Look.colors
    val shape = if (height > 56.dp) Shapes.card else Shapes.control
    val ink = when {
        !enabled -> p.text3
        kind == ActionKind.MAIN -> p.onAccent
        kind == ActionKind.QUIET -> p.accentText
        kind == ActionKind.DANGER -> p.danger
        else -> p.text
    }
    val base = modifier.heightIn(min = height)
    val shaped = when {
        kind == ActionKind.QUIET -> base
        !enabled -> base.background(p.sunken, shape).border(1.dp, p.line, shape)
        kind == ActionKind.MAIN -> base.background(p.accent, shape)
        else -> base.depth(Depth.LIFT, shape)
    }
    Row(
        shaped.clip(shape).clickable(enabled, role = Role.Button, onClick = onClick)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .padding(horizontal = padding, vertical = 8.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, tint = ink)
        Text(text, color = ink, style = style, textAlign = TextAlign.Center)
    }
}

/** A unit that floats over the panel. A card never goes inside another one. */
@Composable
fun Card(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().depth(Depth.LIFT, Shapes.card).clip(Shapes.card).padding(padding), content = content)

/** Separates the rows of a card. */
@Composable
fun Line() = Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 1.dp, max = 1.dp).background(Look.colors.text.copy(alpha = .09f)))

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }.padding(start = 4.dp, top = 12.dp, bottom = 2.dp), Look.colors.text2, style = Type.label)

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) 16.dp else 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) GlyphButton(R.drawable.ic_arrow_left, stringResource(R.string.back), onBack)
        Text(title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, style = Type.title)
        actions()
    }
}

/**
 * The structure of every screen: the title and the main action on the frame, and between them the panel that scrolls.
 * What is pressed stays at the bottom, near the thumb.
 */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    dock: (@Composable ColumnScope.() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Frame {
    TopBar(title, onBack, actions)
    Box(Modifier.weight(1f)) {
        Panel(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp), content = content)
        }
        overlay()
    }
    if (dock != null) Dock(content = dock) else Spacer(Modifier.size(8.dp))
}

/** The background, inside the safe area and never too wide to read. */
@Composable
fun Frame(maxWidth: Dp = 600.dp, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Look.colors.bg), Alignment.TopCenter) {
        CompositionLocalProvider(LocalContentColor provides Look.colors.text) {
            Column(Modifier.widthIn(max = maxWidth).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing), content = content)
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.padding(horizontal = 8.dp).depth(Depth.PANEL, Shapes.card).clip(Shapes.card), content = content)

@Composable
fun Dock(most: Float = .55f, content: @Composable ColumnScope.() -> Unit) =
    // `most`: the part of the height it can take. With big letters on a small screen it would hide everything else: from there on it scrolls.
    Column(Modifier.fillMaxWidth().atMost(most).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), content = content)

private fun Modifier.atMost(part: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxHeight = (constraints.maxHeight * part).toInt().coerceAtLeast(constraints.minHeight)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

enum class NoticeKind { INFO, WARN, DANGER }

/** A box with a tint, an icon and words: the colour is never the only sign. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, kind: NoticeKind = NoticeKind.INFO, action: (@Composable () -> Unit)? = null) {
    val p = Look.colors
    val tone = when (kind) {
        NoticeKind.INFO -> p.text2
        NoticeKind.WARN -> p.warn
        NoticeKind.DANGER -> p.danger
    }
    Column(modifier.fillMaxWidth().background(p.sunken, Shapes.control).border(1.dp, if (kind == NoticeKind.INFO) p.line else tone.copy(alpha = .45f), Shapes.control).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = if (action == null) 12.dp else 0.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Glyph(if (kind == NoticeKind.INFO) R.drawable.ic_info else R.drawable.ic_triangle_alert, Modifier.padding(top = 1.dp), tone, 18.dp)
            Text(text, Modifier.weight(1f), p.text2, style = Type.body)
        }
        if (action != null) Box(Modifier.align(Alignment.End)) { action() }
    }
}
