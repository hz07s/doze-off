package app.dozeoff.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.Dnd
import app.dozeoff.core.Feature
import app.dozeoff.core.Goal
import app.dozeoff.core.MINUTE
import app.dozeoff.core.MissedCause
import app.dozeoff.core.Session
import app.dozeoff.core.Settings
import app.dozeoff.core.WarningAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What a person does, with the real rules of `Engine` behind. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-w393dp-h852dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun app(fake: FakeDozeoff = FakeDozeoff(), onTestWarning: ((WarningAlert) -> Unit)? = null) = fake.also { rule.setContent { DozeoffRoot(it, onTestWarning) } }
    private fun press(text: String) { rule.onAllNodes(hasText(text) or hasContentDescription(text)).onLast().performClick(); rule.waitForIdle() }
    private fun find(text: String) = rule.onAllNodesWithText(text).onLast()
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    @Test fun `one press starts the last profile that was used`() {
        val fake = app(FakeDozeoff(Samples.saved().copy(settings = Settings(welcomed = true, lastProfileId = "music"))))
        press("Empezar")
        val running = fake.session as Session.Running
        assertEquals("music", running.profile.id)
        assertEquals(30 * MINUTE, running.endAt - running.startedAt)
        find("Música").assertExists()
    }

    @Test fun `the time of tonight does not change the profile`() {
        val fake = app()
        press("1 hora y 30 minutos")
        press("Empezar")
        val running = fake.session as Session.Running
        assertEquals(90 * MINUTE, running.endAt - running.startedAt)
        assertEquals(Goal.After(45), fake.saved.value!!.profiles.first().goal)
    }

    @Test fun `the wheel can be moved by the screen reader and by typing`() {
        val fake = app()
        rule.onNodeWithContentDescription("Minutos").performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
        press("Escribir")
        rule.onNodeWithContentDescription("Horas").performTextReplacement("2")
        press("Usar la rueda")
        press("Empezar")
        val running = fake.session as Session.Running
        assertEquals(140 * MINUTE, running.endAt - running.startedAt)
    }

    @Test fun `it does not start with zero minutes`() {
        app()
        rule.onNodeWithContentDescription("Minutos").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.onNodeWithText("Empezar").assertIsNotEnabled()
        rule.onNodeWithText("Elige al menos 1\u00A0minuto").assertExists()
    }

    @Test fun `a missing permission is said and does not stop anything`() {
        val fake = app(FakeDozeoff(access = Samples.someMissing + (Access.NOTIFICATIONS to AccessState.GRANTED)))
        rule.onNodeWithText("Falta permiso para cerrar apps, volver al inicio y bloquear la pantalla. Lo demás funcionará.").assertExists()
        press("Empezar")
        assertTrue(fake.session is Session.Running)
    }

    @Test fun `it does not start if the question could not be seen`() {
        val fake = app(FakeDozeoff(access = Samples.someMissing))
        rule.onAllNodesWithText("Empezar").assertCountEquals(0)
        press("Permitir notificaciones")
        assertEquals(listOf(Access.NOTIFICATIONS), fake.requested)
        assertEquals(Session.Idle, fake.session)
        fake.access.value += Access.NOTIFICATIONS to AccessState.GRANTED
        press("Empezar")
        assertTrue(fake.session is Session.Running)
    }

    @Test fun `what is being done can be stopped`() {
        val fake = app(FakeDozeoff(Samples.saved(Samples.executing())))
        rule.onNodeWithText("Detener").assertHeightIsAtLeast(56.dp)
        rule.onNodeWithText("Seguir 15\u00A0min más").assertHeightIsAtLeast(64.dp).performClick()
        rule.waitForIdle()
        assertTrue(fake.session is Session.Running)
    }

    @Test fun `says why nothing was turned off`() {
        val fake = app(FakeDozeoff(Samples.saved(Samples.missed(cause = MissedCause.CANNOT_ASK)), Samples.someMissing))
        press("Permitir notificaciones")
        assertEquals(listOf(Access.NOTIFICATIONS), fake.requested)
        press("Entendido")
        assertEquals(Session.Idle, fake.session)
    }

    @Test fun `extends, asks before finishing and shows the report once`() {
        val fake = app(FakeDozeoff(Samples.saved(Samples.running())))
        val end = (fake.session as Session.Running).endAt
        press("Alargar 15 minutos")
        assertEquals(end + 15 * MINUTE, (fake.session as Session.Running).endAt)
        press("Apagar ya")
        assertTrue(fake.session is Session.Running)
        press("Sí, apagar ya")
        val finished = fake.session as Session.Finished
        rule.onNodeWithText("3 cosas no se pudieron hacer. Están primero en la lista.").assertExists()
        press("Listo")
        // It still has to put things back at 7:00: the first screen is there, but it is not forgotten.
        rule.onNodeWithText("Empezar").assertExists()
        assertEquals(finished, fake.session)
        press("Dejar como estaba")
        // Restored and read: nothing left to say.
        assertEquals(Session.Idle, fake.session)
    }

    @Test fun `the question closes once it is answered`() {
        val fake = FakeDozeoff(Samples.saved(Samples.running(asking = true)))
        var closed = 0
        rule.setContent { WarningScreen(fake) { closed++ } }
        rule.onNodeWithText("¿Sigues ahí?").assertExists()
        rule.onNodeWithContentDescription("Alargar 15 minutos").assertHeightIsAtLeast(64.dp)
        assertEquals(0, closed)
        press("Alargar 30 minutos")
        assertFalse((fake.session as Session.Running).asking)
        assertEquals(1, closed)
    }

    @Test fun `the app also shows the question, and cancelling goes back to the start`() {
        val fake = app(FakeDozeoff(Samples.saved(Samples.running(asking = true))))
        rule.onNodeWithText("¿Sigues ahí?").assertExists()
        press("Cancelar por hoy")
        assertEquals(Session.Idle, fake.session)
        rule.onNodeWithText("Empezar").assertExists()
    }

    @Test fun `changes that were not saved are not lost in silence`() {
        val fake = FakeDozeoff(Samples.saved(Samples.running()))
        val phone = StateRestorationTester(rule)
        phone.setContent { DozeoffRoot(fake) }
        press("Perfiles"); press("Dormir")
        find("Apagar Wi-Fi").performScrollTo(); press("Apagar Wi-Fi")
        phone.emulateSavedInstanceStateRestore()
        back()
        rule.onNodeWithText("¿Guardar los cambios?").assertExists()
        assertTrue(fake.saved.value!!.profiles.first().actions.wifiOff)
        press("Seguir editando")
        press("Guardar")
        assertFalse(fake.saved.value!!.profiles.first().actions.wifiOff)
        // And the one that is running keeps its copy.
        assertTrue((fake.session as Session.Running).profile.actions.wifiOff)
    }

    @Test fun `messaging apps stay open unless it is said otherwise`() {
        val fake = app()
        press("Editar el perfil Dormir")
        rule.onNodeWithText("Guardar").assertIsNotEnabled()
        find("Dejar abiertas las de mensajes").performScrollTo().performClick()
        press("Guardar")
        assertFalse(fake.saved.value!!.profiles.first().actions.closing.keepMessaging)
        rule.onNodeWithText("cierra las apps que usaste,", substring = true).assertExists()
    }

    @Test fun `what the phone does not have is explained and cannot be turned on`() {
        app(FakeDozeoff(unsupported = setOf(Feature.LOCK_SCREEN, Feature.WIFI)))
        press("Editar el perfil Dormir")
        find("Bloquear la pantalla").performScrollTo().assertIsNotEnabled()
        find("No disponible: necesita Android 9 o posterior.").assertExists()
        find("Apagar Wi-Fi").assertIsNotEnabled()
        find("Apagar Bluetooth").assertIsEnabled()
    }

    @Test fun `an app that is never closed cannot be chosen`() {
        val fake = app(FakeDozeoff(Samples.saved().let { all -> all.copy(profiles = all.profiles.map { it.copy(actions = it.actions.copy(closing = AppClosing(CloseMode.CHOSEN))) }) }))
        press("Editar el perfil Dormir")
        find("Apps que se cierran").performScrollTo().performClick()
        rule.waitForIdle()
        find("Reloj").assertIsNotEnabled()
        find("Nunca se cierra: te quedarías sin alarmas, mensajes, teclado o un permiso.").assertExists()
        find("Cerrada no recibe nada hasta que la abras.").assertExists()
        press("WhatsApp"); back(); press("Guardar")
        assertEquals(setOf("com.whatsapp"), fake.saved.value!!.profiles.first().actions.closing.packages)
    }

    @Test fun `total silence is warned about where it is chosen and where it is summed up`() {
        val fake = app()
        press("Perfiles"); press("Dormir")
        find("No molestar").performScrollTo(); press("No molestar")
        rule.onNodeWithText("Nada suena ni vibra. Tampoco tu despertador.").assertExists()
        press("silencio total")
        find("Con silencio total tu despertador no sonará. Si lo necesitas, elige «solo alarmas».").assertExists()
        press("Guardar"); back()
        assertEquals(Dnd.SILENCE, fake.saved.value!!.profiles.first().actions.dnd)
        rule.onNodeWithText("Con silencio total, tu despertador tampoco sonará.").assertExists()
    }

    @Test fun `a deleted profile can come back to its place`() {
        val fake = app()
        press("Perfiles"); press("Opciones de Película"); press("Eliminar")
        assertEquals(listOf("sleep", "music"), fake.saved.value!!.profiles.map { it.id })
        press("Deshacer")
        assertEquals(listOf("sleep", "movie", "music"), fake.saved.value!!.profiles.map { it.id })
        press("Opciones de Película"); press("Subir")
        assertEquals("movie", fake.saved.value!!.profiles.first().id)
        press("Opciones de Película"); press("Duplicar")
        assertEquals("Película, copia", fake.saved.value!!.profiles[1].name)
    }

    @Test fun `accessibility is explained before asking for it`() {
        val fake = app(FakeDozeoff(access = Samples.someMissing))
        press("Ajustes"); press("Permisos")
        rule.onAllNodesWithText("Dar permiso").onLast().performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<Access>(), fake.requested)
        press("Abrir accesibilidad")
        assertEquals(listOf(Access.ACCESSIBILITY), fake.requested)
    }

    @Test fun `the notice can be tried only if somebody knows how`() {
        val tried = mutableListOf<WarningAlert>()
        app(onTestWarning = { tried += it })
        press("Perfiles"); press("Dormir")
        find("Probar aviso").performScrollTo().performClick()
        assertEquals(listOf(WarningAlert.VIBRATE), tried)
        back(); back(); press("Ajustes"); press("Permisos")
        find("Probar aviso").performScrollTo().performClick()
        assertEquals(2, tried.size)
    }

    @Test fun `without a way to try the notice there is no button`() {
        app()
        press("Ajustes"); press("Permisos")
        rule.onAllNodesWithText("Probar aviso").assertCountEquals(0)
    }

    @Test fun `the first use ends in the first screen`() {
        val fake = app(FakeDozeoff(Samples.saved().copy(settings = Settings()), Samples.someMissing))
        press("Siguiente"); press("Siguiente")
        back()
        press("Siguiente"); press("Empezar a usarla")
        assertTrue(fake.saved.value!!.settings.welcomed)
        rule.onNodeWithText("Al llegar la hora").assertExists()
    }

    @Test fun `the countdown is not read aloud every second`() {
        app(FakeDozeoff(Samples.saved(Samples.running())))
        val speaking = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes()
        for (node in speaking) assertFalse(node.config.toString().contains(Regex("""\d:\d\d:\d\d""")))
        rule.onNodeWithContentDescription("Tiempo restante: 1 hora y 1", substring = true).assertExists()
    }

    @Test fun `while it loads there is nothing`() {
        app(FakeDozeoff(initial = null))
        rule.onAllNodesWithText("Empezar").assertCountEquals(0)
    }
}
