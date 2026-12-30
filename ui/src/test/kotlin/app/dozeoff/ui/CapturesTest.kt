package app.dozeoff.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Feature
import app.dozeoff.core.MissedCause
import app.dozeoff.core.Outcome
import app.dozeoff.core.Saved
import app.dozeoff.core.Session
import app.dozeoff.core.Step
import app.dozeoff.core.StepResult
import app.dozeoff.core.ThemeChoice
import java.io.File
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the screens to look at them. It only runs with -Pcaptures; it checks nothing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-w393dp-h852dp-xhdpi")
class CapturesTest {
    @get:Rule val rule = createComposeRule()
    private var shown by mutableStateOf<Pair<Int, @Composable () -> Unit>>(0 to {})
    private var prefix = ""

    @Before fun onlyWhenAsked() {
        assumeNotNull(System.getProperty("captures"))
        rule.setContent { key(shown.first) { shown.second() } }
    }

    private fun show(content: @Composable () -> Unit) { shown = shown.first + 1 to content; rule.waitForIdle() }
    private fun app(saved: Saved, access: Map<Access, AccessState> = Access.entries.associateWith { AccessState.GRANTED }) =
        FakeDozeoff(saved, access, Samples.guide, unsupported = if (Build.VERSION.SDK_INT < 28) setOf(Feature.LOCK_SCREEN) else emptySet()).also { fake -> show { DozeoffRoot(fake, onTestWarning = {}) } }

    private fun shot(name: String) {
        rule.waitForIdle()
        val roots = rule.onAllNodes(isRoot())
        val nodes = roots.fetchSemanticsNodes()
        var image = roots[0].captureToImage().asAndroidBitmap()
        // A sheet or a menu is another window: it is drawn by hand on top, without shadows.
        if (nodes.size > 1) rule.runOnIdle {
            image = image.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(image)
            for (node in nodes.drop(1)) {
                val window = (node.root as ViewRootForTest).view.rootView
                val at = IntArray(2).also(window::getLocationOnScreen)
                canvas.save()
                canvas.translate(at[0].toFloat(), at[1].toFloat())
                window.draw(canvas)
                canvas.restore()
            }
        }
        val file = File(System.getProperty("captures"), "$prefix$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun press(text: String) {
        val node = rule.onAllNodes(hasText(text) or hasContentDescription(text)).onLast()
        // What is in the bars does not scroll.
        runCatching { node.performScrollTo() }
        node.performClick()
        rule.waitForIdle()
    }
    private fun scrollTo(text: String) { rule.onAllNodes(hasText(text)).onFirst().performScrollTo(); rule.waitForIdle() }

    private fun everything(theme: ThemeChoice) {
        fun saved(session: Session = Session.Idle) = Samples.saved(session, theme)
        app(saved()); shot("home")
        scrollTo("A una hora"); press("A una hora"); shot("home-hour")
        app(saved(), Samples.someMissing); shot("home-mute"); scrollTo("Editar"); shot("home-missing")
        app(saved(Samples.running())); shot("running")
        press("Cambiar cuándo termina"); shot("running-change")
        app(saved(Samples.running())); press("Apagar ya"); shot("running-confirm")
        app(saved(Samples.executing())); shot("executing")
        app(saved(Samples.finished())); shot("report")
        press("Listo"); shot("home-after")
        app(saved(Samples.missed())); shot("missed")
        app(saved(Samples.missed(cause = MissedCause.CANNOT_ASK)), Samples.someMissing); shot("missed-mute")
        val question = FakeDozeoff(saved(Samples.running(asking = true)))
        show { WarningScreen(question) {} }; shot("question")
        app(saved(Samples.running())); press("Perfiles"); shot("profiles")
        press("Opciones de Película"); shot("profiles-menu")
        app(saved(Samples.running())); press("Perfiles"); press("Dormir"); shot("editor-1")
        scrollTo("Sonido y apps"); shot("editor-2")
        scrollTo("Silencio"); shot("editor-3")
        scrollTo("Dejar todo como estaba"); shot("editor-4")
        scrollTo("Cerrar apps"); press("Cerrar apps"); shot("editor-closing")
        app(saved(Samples.running())); press("Perfiles"); press("Dormir"); scrollTo("No cerrar nunca"); press("No cerrar nunca"); shot("apps")
        val closing = saved().let { all -> all.copy(profiles = all.profiles.map { it.copy(actions = it.actions.copy(closing = AppClosing(CloseMode.CHOSEN))) }) }
        app(closing); press("Editar el perfil Dormir"); press("Apps que se cierran"); shot("apps-close")
        val away = Samples.finished().copy(restoreAt = null, restoreReport = listOf(StepResult(Step.SETTING, Outcome.OTHER_OUTPUT, DeviceSetting.VOLUME_MEDIA)))
        app(saved(away)); shot("report-output")
        app(saved(), Samples.someMissing); press("Ajustes"); shot("settings")
        scrollTo("Permisos"); press("Permisos"); shot("access")
        scrollTo("Probar aviso"); shot("access-2")
        app(saved()); press("Ajustes"); scrollTo("Acerca de"); press("Acerca de"); shot("about")
        val fresh = saved().let { it.copy(settings = it.settings.copy(welcomed = false)) }
        app(fresh, Samples.someMissing); shot("welcome-1")
        press("Siguiente"); shot("welcome-2")
        press("Siguiente"); shot("welcome-3")
        rule.onAllNodes(hasText("Dar permiso")).onLast().performScrollTo().performClick(); shot("welcome-accessibility")
    }

    /** The ones that change most with the size. */
    private fun main(theme: ThemeChoice) {
        fun saved(session: Session = Session.Idle) = Samples.saved(session, theme)
        app(saved(), Samples.someMissing); shot("home-mute")
        app(saved()); shot("home")
        scrollTo("Al llegar la hora"); shot("home-plan")
        app(saved(Samples.running())); shot("running")
        press("Cambiar cuándo termina"); shot("running-change")
        app(saved(Samples.executing())); shot("executing")
        app(saved(Samples.finished())); shot("report")
        press("Listo"); shot("home-after")
        val question = FakeDozeoff(saved(Samples.running(asking = true)))
        show { WarningScreen(question) {} }; shot("question")
        app(saved()); press("Editar el perfil Dormir"); shot("editor")
        scrollTo("Cerrar apps"); shot("editor-apps")
        press("Cerrar apps"); shot("editor-closing")
        app(saved()); press("Editar el perfil Dormir"); scrollTo("Bloquear la pantalla"); shot("editor-lock")
        app(saved(), Samples.someMissing); press("Ajustes"); shot("settings")
        scrollTo("Permisos"); press("Permisos"); shot("access")
        val fresh = saved().let { it.copy(settings = it.settings.copy(welcomed = false)) }
        app(fresh, Samples.someMissing); shot("welcome-1")
        press("Siguiente"); press("Siguiente"); shot("welcome-3")
    }

    @Test @Config(sdk = [26], qualifiers = "es-w320dp-h480dp-hdpi", fontScale = 2f)
    fun tiny() { prefix = "tiny/"; main(ThemeChoice.DARK) }

    @Test @Config(sdk = [26], qualifiers = "es-w360dp-h592dp-xhdpi")
    fun oldest() { prefix = "oldest/"; main(ThemeChoice.LIGHT) }

    @Test @Config(sdk = [33], qualifiers = "es-w393dp-h380dp-xhdpi")
    fun split() { prefix = "split/"; main(ThemeChoice.DARK) }

    @Test @Config(sdk = [33], qualifiers = "es-w800dp-h1280dp-hdpi")
    fun tablet() { prefix = "tablet/"; main(ThemeChoice.LIGHT) }

    @Test @Config(sdk = [36], qualifiers = "es-w1280dp-h800dp-land-hdpi")
    fun tabletLying() { prefix = "tablet-lying/"; main(ThemeChoice.DARK) }

    @Test @Config(sdk = [36], qualifiers = "es-w673dp-h841dp-hdpi")
    fun unfolded() { prefix = "unfolded/"; main(ThemeChoice.DARK) }

    @Test @Config(sdk = [33], qualifiers = "ar-rEG-ldrtl-w360dp-h740dp-xhdpi")
    fun arabic() { prefix = "arabic/"; main(ThemeChoice.LIGHT) }

    @Test fun dark() { prefix = "dark/"; everything(ThemeChoice.DARK) }
    @Test fun light() { prefix = "light/"; everything(ThemeChoice.LIGHT) }
    @Test fun black() { prefix = "black/"; app(Samples.saved(theme = ThemeChoice.BLACK)); shot("home"); app(Samples.saved(Samples.running(), ThemeChoice.BLACK)); shot("running") }

    @Test @Config(sdk = [35], qualifiers = "es-w320dp-h568dp-xhdpi", fontScale = 2f)
    fun small() { prefix = "small/"; everything(ThemeChoice.DARK) }

    @Test @Config(sdk = [35], qualifiers = "es-w852dp-h393dp-land-xhdpi")
    fun lying() { prefix = "lying/"; everything(ThemeChoice.DARK) }
}
