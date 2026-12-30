package app.dozeoff.ui.text

import app.dozeoff.core.Access
import app.dozeoff.core.Actions
import app.dozeoff.core.AppResult
import app.dozeoff.core.DeviceSetting
import app.dozeoff.core.Feature
import app.dozeoff.core.Outcome
import app.dozeoff.core.Session
import app.dozeoff.core.Step
import app.dozeoff.core.StepResult
import app.dozeoff.core.Volume
import app.dozeoff.ui.Samples
import app.dozeoff.ui.said
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {
    private fun rows(vararg report: StepResult, actions: Actions = Samples.sleep.actions) =
        reportRows(Samples.finished(0).copy(report = report.toList(), profile = Samples.sleep.copy(actions = actions))) { it.substringAfterLast('.') }

    @Test fun `explains each failure and what to do`() {
        val (wifi, home) = rows(StepResult(Step.SETTING, Outcome.FAILED, DeviceSetting.WIFI), StepResult(Step.GO_HOME, Outcome.NO_ACCESS))
        assertEquals("No se hizo: se detuvo a la mitad, había una llamada o Android no lo permitió. Puedes apagarlo a mano.", wifi.detail.said())
        assertFalse(wifi.ok)
        assertNull(wifi.fix)
        assertEquals("No se hizo: falta el permiso «Accesibilidad».", home.detail.said())
        assertEquals(Access.ACCESSIBILITY, home.fix)
    }

    @Test fun `counts apart the apps that were closed and the ones that were not`() {
        val apps = listOf(AppResult("x.YouTube", Outcome.DONE), AppResult("x.TikTok", Outcome.ALREADY), AppResult("x.Spotify", Outcome.LOCKED))
        val row = rows(StepResult(Step.CLOSE_APPS, Outcome.LOCKED, apps = apps)).single()
        assertEquals("Se cerraron 2: YouTube y TikTok. Sin cerrar: Spotify. El celular estaba bloqueado; para la próxima, déjalo con la pantalla encendida.", row.detail.said())
        assertFalse(row.ok)
        assertEquals("No había apps que cerrar.", rows(StepResult(Step.CLOSE_APPS, Outcome.ALREADY)).single().detail.said())
    }

    @Test fun `says the values of the profile`() {
        val actions = Actions(brightness = 10, screenTimeoutSeconds = 30, volumes = mapOf(Volume.RING to 20))
        val said = rows(
            StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.AUTO_BRIGHTNESS), StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.BRIGHTNESS),
            StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.SCREEN_TIMEOUT), StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.VOLUME_RING),
            actions = actions,
        ).map { it.detail.said() }
        assertEquals(listOf("Quedó al 10 %.", "La pantalla se apaga a los 30 s sin uso.", "Quedó al 20 %."), said)
    }

    @Test fun `no combination is left without words`() {
        for (outcome in Outcome.entries) {
            for (step in Step.entries.filter { it != Step.SETTING }) assertTrue(rows(StepResult(step, outcome)).single().detail.said().isNotBlank())
            for (setting in DeviceSetting.entries) rows(StepResult(Step.SETTING, outcome, setting)).forEach {
                assertTrue(it.title.said().isNotBlank() && it.detail.said().isNotBlank())
                assertEquals(outcome.isGood || outcome == Outcome.PROTECTED, it.ok)
            }
        }
    }

    @Test fun `says what could not be put back`() {
        val failed = Samples.finished(0).copy(restoreReport = listOf(StepResult(Step.SETTING, Outcome.FAILED, DeviceSetting.WIFI), StepResult(Step.SETTING, Outcome.DONE, DeviceSetting.DND)))
        assertEquals(listOf("Wi-Fi"), failed.restoreFailures().map { it.said() })
        assertTrue(failed.copy(restoredAt = 5).restoreFailures().isEmpty())
    }

    @Test fun `what was left open on purpose is said and is not a failure`() {
        val close = StepResult(Step.CLOSE_APPS, Outcome.PROTECTED, apps = listOf(AppResult("a", Outcome.DONE), AppResult("clock", Outcome.PROTECTED)))
        val row = reportRows(Samples.finished(0).copy(report = listOf(close))) { if (it == "clock") "Reloj" else "Netflix" }.single()
        assertTrue(row.ok)
        assertTrue(row.detail.said(), row.detail.said().endsWith("Sin cerrar a propósito: Reloj. Cerrarlas te dejaría sin alarmas, mensajes, teclado o un permiso."))
    }

    @Test fun `the volume of some headphones waits for them`() {
        val away = Samples.finished(0).copy(restoreReport = listOf(StepResult(Step.SETTING, Outcome.OTHER_OUTPUT, DeviceSetting.VOLUME_MEDIA)))
        assertTrue(away.restoreProblem()!!.said().startsWith("Sin devolver: Volumen multimedia. Ahora el sonido sale por otro lado."))
        assertEquals(null, away.copy(restoredAt = 5).restoreProblem())
    }

    @Test fun `each outcome and each feature has its own words`() {
        val said = Outcome.entries.filter { it != Outcome.PROTECTED }.map { rows(StepResult(Step.SETTING, it, DeviceSetting.VOLUME_MEDIA)).single().detail.said() }
        assertEquals(said.size, said.toSet().size)
        assertEquals(Feature.entries.size, Feature.entries.map { phrase(it.reason).said() }.toSet().size)
    }

    @Test fun `the first screen depends on the session`() {
        val finished = Samples.finished(1_000_000_000)
        assertEquals(HomeView.Idle(null), homeView(Session.Idle, true, 0, false))
        assertEquals(HomeView.Report(finished), homeView(finished, true, 0, false))
        // Already read, or not wanted: only a line, unless it is asked for.
        assertEquals(HomeView.Idle(finished), homeView(finished, true, finished.finishedAt, false))
        assertEquals(HomeView.Idle(finished), homeView(finished, false, 0, false))
        assertEquals(HomeView.Report(finished), homeView(finished, false, finished.finishedAt, true))
        assertTrue(homeView(Samples.running(0, asking = true), true, 0, false) is HomeView.Asking)
        assertTrue(homeView(Samples.running(0), true, 0, false) is HomeView.Running)
    }
}
