package app.dozeoff.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Profile
import app.dozeoff.core.Saved
import app.dozeoff.ui.Place
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.ActionButton
import app.dozeoff.ui.parts.ActionKind
import app.dozeoff.ui.parts.Card
import app.dozeoff.ui.parts.Glyph
import app.dozeoff.ui.parts.GlyphButton
import app.dozeoff.ui.parts.LocalToasts
import app.dozeoff.ui.parts.Page
import app.dozeoff.ui.parts.ToastHost
import app.dozeoff.ui.text.label
import app.dozeoff.ui.text.text
import app.dozeoff.ui.theme.LocalClock24
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import java.util.UUID
import kotlin.math.abs

@Composable
internal fun ProfilesScreen(dozeoff: Dozeoff, saved: Saved, go: (String) -> Unit, back: () -> Unit) {
    val toasts = LocalToasts.current
    val resources = LocalResources.current
    val profiles = saved.profiles
    val drag = remember(profiles.map { it.id }) { Reorder(profiles.map { it.id }) }
    val haptics = LocalHapticFeedback.current

    fun duplicate(profile: Profile) {
        val copy = profile.copy(id = UUID.randomUUID().toString(), name = resources.getString(R.string.copy_of, profile.name))
        dozeoff.saveProfile(copy)
        dozeoff.moveProfile(copy.id, profiles.indexOf(profile) + 1)
    }

    fun delete(profile: Profile) {
        val at = profiles.indexOf(profile)
        dozeoff.deleteProfile(profile.id)
        toasts.show(resources.getString(R.string.deleted, profile.name), resources.getString(R.string.undo)) {
            dozeoff.saveProfile(profile)
            dozeoff.moveProfile(profile.id, at)
        }
    }

    Page(
        stringResource(R.string.profiles), back,
        dock = { ActionButton(stringResource(R.string.create_profile), { go(Place.new()) }, Modifier.fillMaxWidth(), ActionKind.MAIN, R.drawable.ic_plus, height = 60.dp, style = Type.action) },
        overlay = { ToastHost(toasts) },
    ) {
        if (profiles.isEmpty()) Text(stringResource(R.string.no_profiles_long), Modifier.padding(8.dp), Look.colors.text2)
        drag.order.forEachIndexed { index, id ->
            val profile = profiles.firstOrNull { it.id == id } ?: return@forEachIndexed
            key(id) {
                val currentIndex by rememberUpdatedState(index)
                val held = drag.held == id
                ProfileRow(
                    profile, index, profiles.size,
                    onOpen = { go(Place.edit(id)) }, onMove = { dozeoff.moveProfile(id, it) }, onDuplicate = { duplicate(profile) }, onDelete = { delete(profile) },
                    modifier = Modifier.zIndex(if (held) 1f else 0f).graphicsLayer { translationY = if (held) drag.offset else 0f }.onSizeChanged { drag.heights[id] = it.height },
                    grip = Modifier.pointerInput(drag, id) {
                        val gap = 12.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate); drag.start(id) },
                            onDragEnd = { drag.end(); dozeoff.moveProfile(id, currentIndex) },
                            onDragCancel = { drag.cancel(profiles.map { it.id }) },
                        ) { change, by ->
                            change.consume()
                            if (drag.move(by, gap)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    },
                )
            }
        }
    }
}

/** The order while a row is in the air. It is only sent when it is let go. */
internal class Reorder(ids: List<String>) {
    var order by mutableStateOf(ids)
        private set
    var held by mutableStateOf<String?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    val heights = mutableStateMapOf<String, Int>()

    fun start(id: String) { held = id; offset = 0f }
    fun end() { held = null; offset = 0f }
    fun cancel(ids: List<String>) { order = ids; end() }

    /** Changes places when more than half of the neighbour has been passed. Tells whether it did. */
    fun move(by: Float, gap: Float): Boolean {
        val id = held ?: return false
        offset += by
        val from = order.indexOf(id)
        val to = from + if (offset > 0) 1 else -1
        val step = (heights[order.getOrNull(to) ?: return false] ?: return false) + gap
        if (abs(offset) < step / 2) return false
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        offset += if (to > from) -step else step
        return true
    }
}

@Composable
private fun ProfileRow(
    profile: Profile, index: Int, count: Int,
    onOpen: () -> Unit, onMove: (Int) -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit,
    modifier: Modifier, grip: Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val up = stringResource(R.string.move_up)
    val down = stringResource(R.string.move_down)
    Card(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(grip.size(width = 40.dp, height = 64.dp), Alignment.Center) { Glyph(R.drawable.ic_grip_vertical, tint = Look.colors.text3) }
            Row(
                Modifier.weight(1f).heightIn(min = 64.dp).clickable(role = Role.Button, onClickLabel = stringResource(R.string.edit), onClick = onOpen).semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(up) { onMove(index - 1); true }.takeIf { index > 0 },
                        CustomAccessibilityAction(down) { onMove(index + 1); true }.takeIf { index < count - 1 },
                    )
                }.padding(vertical = 10.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                Glyph(profile.icon.drawable, tint = Look.colors.text2, size = 22.dp)
                Column(Modifier.weight(1f)) {
                    Text(profile.name, style = Type.strong)
                    Text(profile.goal.label(LocalClock24.current).text(), color = Look.colors.text2)
                }
            }
            Box {
                GlyphButton(R.drawable.ic_ellipsis_vertical, stringResource(R.string.options_of, profile.name), { menu = true })
                DropdownMenu(menu, { menu = false }, shape = Shapes.control, containerColor = Look.colors.raised, tonalElevation = 0.dp) {
                    @Composable
                    fun Item(text: String, icon: Int, danger: Boolean = false, action: () -> Unit) = DropdownMenuItem(
                        { Text(text, color = if (danger) Look.colors.danger else Look.colors.text, style = Type.body) }, { menu = false; action() },
                        Modifier.heightIn(min = 48.dp), leadingIcon = { Glyph(icon, tint = if (danger) Look.colors.danger else Look.colors.text2) },
                    )
                    Item(stringResource(R.string.edit), R.drawable.ic_pencil, action = onOpen)
                    if (index > 0) Item(up, R.drawable.ic_arrow_up) { onMove(index - 1) }
                    if (index < count - 1) Item(down, R.drawable.ic_arrow_down) { onMove(index + 1) }
                    Item(stringResource(R.string.duplicate), R.drawable.ic_copy, action = onDuplicate)
                    Item(stringResource(R.string.delete), R.drawable.ic_trash_2, danger = true, action = onDelete)
                }
            }
        }
    }
}
