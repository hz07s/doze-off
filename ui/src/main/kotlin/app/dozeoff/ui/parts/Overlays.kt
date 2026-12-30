package app.dozeoff.ui.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.dozeoff.ui.R
import app.dozeoff.ui.theme.Depth
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Shapes
import app.dozeoff.ui.theme.Type
import app.dozeoff.ui.theme.depth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Comes from below, near the thumb. `close` hides it first and then calls `after`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClosed: () -> Unit, content: @Composable ColumnScope.(close: (after: () -> Unit) -> Unit) -> Unit) {
    val p = Look.colors
    val state = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onClosed,
        sheetState = state,
        sheetMaxWidth = 560.dp,
        shape = Shapes.sheet,
        containerColor = p.surface,
        contentColor = p.text,
        scrimColor = Color.Black.copy(alpha = .6f),
        dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 4.dp).size(36.dp, 4.dp).background(p.control, Shapes.full)) },
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.semantics { heading() }.padding(horizontal = 4.dp, vertical = 4.dp), style = Type.title)
            content { after -> scope.launch { state.hide() }.invokeOnCompletion { onClosed(); after() } }
        }
    }
}

/** A question with its answers written as what they do. */
@Composable
fun ConfirmSheet(title: String, text: String, confirm: String, onConfirm: () -> Unit, onClosed: () -> Unit, danger: Boolean = false) {
    Sheet(title, onClosed) { close ->
        Text(text, Modifier.padding(horizontal = 4.dp), Look.colors.text2)
        ActionButton(confirm, { close(onConfirm) }, Modifier.fillMaxWidth(), if (danger) ActionKind.DANGER else ActionKind.MAIN, height = 60.dp, style = Type.action)
        ActionButton(stringResource(R.string.go_back), { close {} }, Modifier.fillMaxWidth(), ActionKind.QUIET)
    }
}

class Toasts {
    data class Toast(val text: String, val action: String?, val onAction: () -> Unit, val id: Long)

    var shown by mutableStateOf<Toast?>(null)
        private set
    private var last = 0L

    fun show(text: String, action: String? = null, onAction: () -> Unit = {}) { shown = Toast(text, action, onAction, ++last) }
    fun hide() { shown = null }
}

val LocalToasts = staticCompositionLocalOf { Toasts() }

/** The message with "Deshacer": 6 seconds, or more if the accessibility settings ask for it. */
@Composable
fun BoxScope.ToastHost(toasts: Toasts, modifier: Modifier = Modifier) {
    val toast = toasts.shown
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(toast?.id) {
        if (toast == null) return@LaunchedEffect
        delay(accessibility?.calculateRecommendedTimeoutMillis(6000, containsIcons = false, containsText = true, containsControls = toast.action != null) ?: 6000)
        toasts.hide()
    }
    // Always there, so that the screen reader notices the change.
    Box(modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 560.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        if (toast != null) {
            Row(Modifier.fillMaxWidth().depth(Depth.POP, Shapes.card).padding(start = 16.dp, end = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(toast.text, Modifier.weight(1f).padding(vertical = 14.dp))
                if (toast.action != null) ActionButton(toast.action, { toast.onAction(); toasts.hide() }, kind = ActionKind.QUIET, height = 48.dp)
            }
        }
    }
}
