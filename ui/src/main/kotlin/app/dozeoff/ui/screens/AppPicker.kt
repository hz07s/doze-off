package app.dozeoff.ui.screens

import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.InstalledApp
import app.dozeoff.ui.R
import app.dozeoff.ui.parts.CheckMark
import app.dozeoff.ui.parts.Dock
import app.dozeoff.ui.parts.Frame
import app.dozeoff.ui.parts.Panel
import app.dozeoff.ui.parts.TopBar
import app.dozeoff.ui.text.matching
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Each press is already kept in the draft of the profile: going back is enough. */
@Composable
internal fun AppPicker(dozeoff: Dozeoff, title: String, explained: String, chosen: Set<String>, onChange: (Set<String>) -> Unit, keeping: Boolean, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val apps by produceState<List<InstalledApp>?>(null, dozeoff) { value = dozeoff.installedApps() }
    val query = rememberTextFieldState()
    // The ones already chosen go first, but they do not jump while they are being chosen.
    val first = rememberSaveable { ArrayList(chosen) }
    val all = remember(apps) { apps?.let { list -> first.filter { id -> list.none { it.packageName == id } }.map { InstalledApp(it, it) } + list }?.sortedBy { it.packageName !in first } }
    val missing = remember(apps) { apps?.let { list -> first.filter { id -> list.none { it.packageName == id } }.toSet() }.orEmpty() }

    Frame {
        TopBar(title, onBack)
        Dock {
            Field(query, stringResource(R.string.search_app), icon = R.drawable.ic_search)
        }
        Panel(Modifier.weight(1f).padding(bottom = 8.dp).imePadding()) {
            val shown = all?.matching(query.text.toString())
            when {
                shown == null -> Unit
                shown.isEmpty() -> Text(stringResource(R.string.no_app_found, query.text.toString()), Modifier.padding(20.dp), Look.colors.text2)
                else -> LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                    item(key = " explained") { Text(explained, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), Look.colors.text2) }
                    items(shown, key = { it.packageName }) { app ->
                        AppRow(app, app.packageName in chosen, app.packageName in missing, keeping) { on -> onChange(if (on) chosen + app.packageName else chosen - app.packageName) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(app: InstalledApp, chosen: Boolean, gone: Boolean, keeping: Boolean, onChange: (Boolean) -> Unit) {
    // In the list of what stays open it is there from the start; in the other one it cannot be added, only taken out.
    val checked = chosen || (keeping && app.neverClosed)
    val enabled = !app.neverClosed || (chosen && !keeping)
    val note = when {
        gone -> R.string.not_installed
        app.neverClosed -> R.string.never_closed
        app.messaging && !keeping -> R.string.receives_nothing
        else -> null
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, enabled, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        AppIcon(app)
        Column(Modifier.weight(1f)) {
            Text(app.label, color = if (enabled) Look.colors.text else Look.colors.text2, style = Type.strong)
            if (note != null) Text(stringResource(note), color = Look.colors.text2, style = Type.tiny)
        }
        Box(Modifier.alpha(if (enabled) 1f else .45f)) { CheckMark(checked) }
    }
}

@Composable
private fun AppIcon(app: InstalledApp) {
    val packageName = app.packageName
    val context = LocalContext.current
    val side = with(LocalDensity.current) { 40.dp.roundToPx() }
    val icon by produceState<ImageBitmap?>(null, packageName, side) {
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName).toBitmap(side, side).asImageBitmap()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
        }
    }
    Box(Modifier.size(40.dp), Alignment.Center) {
        val ready = icon
        if (ready != null) Image(ready, contentDescription = null, Modifier.size(40.dp))
        else Box(Modifier.size(36.dp).background(Look.colors.sunken, Shapes.control).border(1.dp, Look.colors.line, Shapes.control).clearAndSetSemantics {}, Alignment.Center) {
            Text(app.label.take(1).uppercase(), color = Look.colors.text2, style = Type.label)
        }
    }
}
