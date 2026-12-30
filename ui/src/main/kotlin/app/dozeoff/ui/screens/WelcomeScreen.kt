package app.dozeoff.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.Dozeoff
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.Page
import app.dozeoff.ui.text.phrase
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth

private const val LAST = 2

/** Three short pages. Any of them can be the last one that is read. */
@Composable
internal fun WelcomeScreen(dozeoff: Dozeoff) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val access by dozeoff.access.collectAsStateWithLifecycle()
    fun finish() = dozeoff.changeSettings { it.copy(welcomed = true) }
    BackHandler(step > 0) { step-- }

    // Each page starts at the top.
    key(step) {
        Page(
            stringResource(R.string.brand_name),
            actions = { if (step < LAST) ActionButton(stringResource(R.string.skip), ::finish, kind = ActionKind.QUIET, height = 48.dp) },
            dock = {
                ActionButton(stringResource(if (step < LAST) R.string.next else R.string.start_using), { if (step < LAST) step++ else finish() }, Modifier.fillMaxWidth(), ActionKind.MAIN, height = 64.dp, style = Type.action)
            },
        ) {
            when (step) {
                0 -> {
                    Mark(Modifier.padding(top = 24.dp))
                    Told(R.string.welcome_title, R.string.welcome_text)
                }
                1 -> {
                    Told(R.string.welcome_ask_title, R.string.welcome_ask_text)
                    Column(Modifier.padding(4.dp), Arrangement.spacedBy(16.dp)) {
                        PlanLine(R.drawable.ic_bell, phrase(R.string.welcome_ask_1))
                        PlanLine(R.drawable.ic_moon, phrase(R.string.welcome_ask_2))
                        PlanLine(R.drawable.ic_undo_2, phrase(R.string.welcome_ask_3))
                    }
                }
                else -> {
                    Told(R.string.welcome_access_title, R.string.welcome_access_text)
                    AccessCard(dozeoff, listOf(Access.NOTIFICATIONS, Access.ACCESSIBILITY, Access.DND, Access.BATTERY).filter { access[it] != null && access[it] != AccessState.NOT_NEEDED }, access, emptyList())
                }
            }
        }
    }
}

@Composable
private fun Told(title: Int, text: Int) = Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp)) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = Type.display)
    Text(stringResource(text), color = Look.colors.text2, style = Type.lead)
}

/** The icon of the app, in the colours of the theme: the moon over the line where everything goes off. */
@Composable
private fun Mark(modifier: Modifier) {
    val now = Look.colors.now
    Box(modifier.padding(start = 4.dp).size(84.dp).depth(Depth.LIFT, Shapes.card), Alignment.Center) {
        Glyph(R.drawable.brand_moon, Modifier.padding(bottom = 12.dp), Look.colors.text, 42.dp)
        Box(Modifier.padding(top = 50.dp).size(40.dp, 6.dp).background(now, Shapes.full))
    }
}
