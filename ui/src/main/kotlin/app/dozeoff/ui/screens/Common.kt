package app.dozeoff.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.dozeoff.core.Access
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.ProfileIcon
import app.dozeoff.ui.Place
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type

internal val ProfileIcon.drawable: Int
    get() = when (this) {
        ProfileIcon.MOON -> R.drawable.ic_moon
        ProfileIcon.BED -> R.drawable.ic_bed
        ProfileIcon.FILM -> R.drawable.ic_film
        ProfileIcon.MUSIC -> R.drawable.ic_music
        ProfileIcon.BOOK -> R.drawable.ic_book_open
        ProfileIcon.HEADPHONES -> R.drawable.ic_headphones
        ProfileIcon.SOFA -> R.drawable.ic_sofa
        ProfileIcon.LEAF -> R.drawable.ic_leaf
        ProfileIcon.BOLT -> R.drawable.ic_zap
        ProfileIcon.STAR -> R.drawable.ic_star
    }

internal val ProfileIcon.label: Int
    get() = when (this) {
        ProfileIcon.MOON -> R.string.icon_moon
        ProfileIcon.BED -> R.string.icon_bed
        ProfileIcon.FILM -> R.string.icon_film
        ProfileIcon.MUSIC -> R.string.icon_music
        ProfileIcon.BOOK -> R.string.icon_book
        ProfileIcon.HEADPHONES -> R.string.icon_headphones
        ProfileIcon.SOFA -> R.string.icon_sofa
        ProfileIcon.LEAF -> R.string.icon_leaf
        ProfileIcon.BOLT -> R.string.icon_bolt
        ProfileIcon.STAR -> R.string.icon_star
    }

/** Accessibility is explained before asking for it, and the start of the brand has steps: both live in their screen. */
internal fun Dozeoff.requestAccessOrExplain(access: Access, go: (String) -> Unit) =
    if (access == Access.ACCESSIBILITY || access == Access.AUTOSTART) go(Place.ACCESS) else requestAccess(access)

@Composable
internal fun Field(state: TextFieldState, label: String, modifier: Modifier = Modifier, icon: Int? = null, most: Int = 40) {
    val p = Look.colors
    val focus = LocalFocusManager.current
    BasicTextField(
        state, modifier.fillMaxWidth().semantics { contentDescription = label },
        inputTransformation = InputTransformation.maxLengthTrim(most),
        textStyle = Type.strong.copy(color = p.text), cursorBrush = SolidColor(p.accent), lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        onKeyboardAction = { focus.clearFocus() },
        decorator = { inner ->
            Row(
                Modifier.heightIn(min = 52.dp).background(p.sunken, Shapes.control).border(1.dp, p.control, Shapes.control).padding(horizontal = 14.dp, vertical = 10.dp),
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                if (icon != null) Glyph(icon, tint = p.text3)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(label, color = p.text3, style = Type.body)
                    inner()
                }
            }
        },
    )
}

/** Text under a title, inside the padding of a card. */
@Composable
internal fun Explained(title: String, text: String, modifier: Modifier = Modifier) = Column(modifier) {
    Text(title, style = Type.strong)
    Text(text, color = Look.colors.text2)
}
