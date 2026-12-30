package app.dozeoff.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dozeoff.core.Dozeoff
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.WarningAlert
import app.dozeoff.ui.parts.LocalToasts
import app.dozeoff.ui.parts.Toasts
import app.dozeoff.ui.screens.AboutScreen
import app.dozeoff.ui.screens.AccessScreen
import app.dozeoff.ui.screens.EditorScreen
import app.dozeoff.ui.screens.HomeScreen
import app.dozeoff.ui.screens.ProfilesScreen
import app.dozeoff.ui.screens.QuestionContent
import app.dozeoff.ui.screens.SettingsScreen
import app.dozeoff.ui.screens.WelcomeScreen
import app.dozeoff.ui.theme.DozeoffTheme
import app.dozeoff.ui.theme.Look
import app.dozeoff.ui.theme.Motion
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The places of the app. They are kept as text so that they survive a rotation or the death of the process. */
internal object Place {
    const val HOME = "home"
    const val PROFILES = "profiles"
    const val ACCESS = "access"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    private const val EDIT = "edit:"
    private const val NEW = "new:"

    fun edit(id: String) = EDIT + id
    fun new() = NEW + UUID.randomUUID()
    fun editedId(place: String): String? = if (place.startsWith(EDIT)) place.removePrefix(EDIT) else null
    fun newId(place: String): String? = if (place.startsWith(NEW)) place.removePrefix(NEW) else null
}

/**
 * The whole app. While `saved` is null it draws nothing, so that no theme flashes by: keep the splash screen until then.
 * `onTestWarning`: shows the question as an example. Without it, the buttons to try it are not there.
 */
@Composable
fun DozeoffRoot(dozeoff: Dozeoff, onTestWarning: ((WarningAlert) -> Unit)? = null) {
    val saved = dozeoff.saved.collectAsStateWithLifecycle().value ?: return
    LifecycleResumeEffect(dozeoff) {
        dozeoff.refreshAccess()
        onPauseOrDispose {}
    }
    val asking = (saved.session as? Session.Running)?.takeIf { it.asking }
    val toasts = remember { Toasts() }
    val holder = rememberSaveableStateHolder()
    var stack by rememberSaveable(stateSaver = listSaver({ it }, { it })) { mutableStateOf(listOf(Place.HOME)) }

    DozeoffTheme(saved.settings, night = asking != null) {
        Box(Modifier.fillMaxSize().background(Look.colors.bg)) {
            CompositionLocalProvider(LocalToasts provides toasts) {
                when {
                    !saved.settings.welcomed -> WelcomeScreen(dozeoff)
                    asking != null -> QuestionContent(dozeoff, asking)
                    else -> Pages(stack, { next ->
                        // What is left behind forgets its state: opening it again starts from the beginning.
                        (stack - next.toSet()).forEach(holder::removeState)
                        stack = next
                    }) { place, go, back ->
                        holder.SaveableStateProvider(place) { PlaceContent(place, dozeoff, saved, onTestWarning, go, back) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceContent(place: String, dozeoff: Dozeoff, saved: Saved, onTestWarning: ((WarningAlert) -> Unit)?, go: (String) -> Unit, back: () -> Unit) {
    when (place) {
        Place.HOME -> HomeScreen(dozeoff, saved, go)
        Place.PROFILES -> ProfilesScreen(dozeoff, saved, go, back)
        Place.ACCESS -> AccessScreen(dozeoff, saved, onTestWarning, back)
        Place.SETTINGS -> SettingsScreen(dozeoff, saved, go, back)
        Place.ABOUT -> AboutScreen(back)
        else -> EditorScreen(dozeoff, saved, Place.editedId(place), Place.newId(place), onTestWarning, back)
    }
}

@Composable
private fun Pages(stack: List<String>, onChange: (List<String>) -> Unit, content: @Composable (String, go: (String) -> Unit, back: () -> Unit) -> Unit) {
    val state = remember { SeekableTransitionState(stack) }
    val transition = rememberTransition(state, label = "pages")
    val scope = rememberCoroutineScope()
    LaunchedEffect(stack) { state.animateTo(stack) }
    PredictiveBackHandler(stack.size > 1) { gesture ->
        val previous = stack.dropLast(1)
        try {
            gesture.collect { state.seekTo(it.progress.coerceIn(0f, 1f), previous) }
            onChange(previous)
        } catch (cancelled: CancellationException) {
            // The finger went back: so does the page.
            scope.launch {
                animate(state.fraction, 0f, animationSpec = tween(Motion.OPEN, easing = Motion.ease)) { value, _ -> scope.launch { state.seekTo(value, previous) } }
                state.snapTo(stack)
            }
            throw cancelled
        }
    }
    transition.AnimatedContent(
        transitionSpec = {
            val forward = targetState.size > initialState.size
            val slide = tween<IntOffset>(Motion.PAGE, easing = Motion.ease)
            val fade = tween<Float>(Motion.PAGE, easing = Motion.ease)
            if (forward) (slideInHorizontally(slide) { it / 5 } + fadeIn(fade)) togetherWith fadeOut(fade)
            else fadeIn(fade) togetherWith (slideOutHorizontally(slide) { it / 5 } + fadeOut(fade))
        },
        contentKey = { it.last() },
    ) { shown ->
        content(shown.last(), { place -> if (stack.last() != place) onChange(stack + place) }, { if (stack.size > 1) onChange(stack.dropLast(1)) })
    }
}
