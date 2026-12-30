package app.dozeoff.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.ui.text.HomeView
import app.dozeoff.ui.text.homeView
import app.dozeoff.ui.theme.Motion

/**
 * The last report that was closed. The contract keeps a finished session until everything is put back, so without this
 * the same report would come up each time the app is opened before the morning.
 */
private class SeenReport(context: Context) {
    private val file = context.getSharedPreferences("dozeoff_ui", Context.MODE_PRIVATE)
    var finishedAt by mutableLongStateOf(file.getLong(KEY, 0))
        private set

    fun remember(time: Long) {
        finishedAt = time
        file.edit { putLong(KEY, time) }
    }

    private companion object { const val KEY = "seenReport" }
}

@Composable
internal fun HomeScreen(dozeoff: Dozeoff, saved: Saved, go: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val seen = remember { SeenReport(context) }
    var opened by rememberSaveable { mutableStateOf(false) }
    val session = saved.session
    val view = homeView(session, saved.settings.showReport, seen.finishedAt, opened)

    // Read, and with nothing left to put back: it can be forgotten.
    val forgettable = view is HomeView.Idle && session is Session.Finished && !session.canRestore && (session.finishedAt == seen.finishedAt || !saved.settings.showReport && session.restoredAt != null)
    LaunchedEffect(forgettable) { if (forgettable) dozeoff.dismiss() }

    AnimatedContent(
        view, contentKey = { it::class },
        transitionSpec = { fadeIn(tween(Motion.PAGE, easing = Motion.ease)) togetherWith fadeOut(tween(Motion.OPEN, easing = Motion.ease)) },
        label = "session",
    ) { shown ->
        when (shown) {
            is HomeView.Idle -> IdleContent(dozeoff, saved, shown.report, go, onOpenReport = { opened = true })
            is HomeView.Running -> RunningContent(dozeoff, shown.session, go)
            // The root shows the question over everything; here only while it fades.
            is HomeView.Asking -> RunningContent(dozeoff, shown.session, go)
            is HomeView.Executing -> ExecutingContent(dozeoff, shown.session)
            is HomeView.Report -> ReportContent(dozeoff, shown.session, go) {
                seen.remember(shown.session.finishedAt)
                opened = false
            }
            is HomeView.Missed -> MissedContent(dozeoff, shown.session, go)
        }
    }
}
