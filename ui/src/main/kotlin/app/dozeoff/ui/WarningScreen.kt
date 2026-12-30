package app.dozeoff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Session
import app.dozeoff.ui.screens.QuestionContent
import app.dozeoff.ui.theme.DozeoffTheme
import app.dozeoff.ui.theme.Look

/**
 * The question, over whatever is open and over the lock screen. Always dark: it appears by itself in a dark room.
 * `onClose`: it is no longer asking, because there was an answer or because the time came.
 */
@Composable
fun WarningScreen(dozeoff: Dozeoff, onClose: () -> Unit) {
    val saved = dozeoff.saved.collectAsStateWithLifecycle().value ?: return
    val asking = (saved.session as? Session.Running)?.takeIf { it.asking }
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(asking == null) { if (asking == null) close() }
    DozeoffTheme(saved.settings, night = true) {
        Box(Modifier.fillMaxSize().background(Look.colors.bg)) { if (asking != null) QuestionContent(dozeoff, asking) }
    }
}
