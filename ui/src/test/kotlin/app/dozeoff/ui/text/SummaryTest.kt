package app.dozeoff.ui.text

import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.Actions
import app.dozeoff.core.AppClosing
import app.dozeoff.core.CloseMode
import app.dozeoff.core.Dnd
import app.dozeoff.core.Feature
import app.dozeoff.core.InstalledApp
import app.dozeoff.core.Profile
import app.dozeoff.core.Profiles
import app.dozeoff.core.Restore
import app.dozeoff.core.Volume
import app.dozeoff.core.Warning
import app.dozeoff.core.WarningAlert
import app.dozeoff.ui.Samples
import app.dozeoff.ui.said
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryTest {
    private val nothing = Actions(stopMedia = false, goHome = false)
    private fun listed(vararg words: String) = Phrase.Listed(words.map { Phrase.Raw(it) }).said()

    @Test fun `joins with y, and with e before the sound i`() {
        assertEquals("", listed())
        assertEquals("Wi-Fi", listed("Wi-Fi"))
        assertEquals("a, b y c", listed("a", "b", "c"))
        assertEquals("Spotify e Instagram", listed("Spotify", "Instagram"))
        assertEquals("agua y hielo", listed("agua", "hielo"))
        assertEquals("padre e hijo", listed("padre", "hijo"))
    }

    @Test fun `a sentence has a capital letter and only one full stop`() {
        assertEquals("Hola.", Phrase.Sentence(Phrase.Raw("hola")).said())
        assertEquals("A las 7:00 p. m.", Phrase.Sentence(Phrase.Raw("a las 7:00 p. m.")).said())
    }

    @Test fun `says what the sleep profile does`() {
        assertEquals(
            "Detiene lo que suena, silencia multimedia, activa No molestar (solo alarmas), apaga Wi-Fi y Bluetooth, " +
                "cierra las apps que usaste (menos las de mensajes), vuelve al inicio y bloquea la pantalla.",
            actionsSummary(Samples.sleep.actions).said(),
        )
    }

    @Test fun `says percentages, apps and the empty profile`() {
        assertEquals("No hace nada al terminar. Edita el perfil para elegir qué apagar.", actionsSummary(nothing).said())
        val some = nothing.copy(
            volumes = mapOf(Volume.ALARM to 30, Volume.RING to 0, Volume.NOTIFICATION to 0), brightness = 10, screenTimeoutSeconds = 30,
            closing = AppClosing(CloseMode.CHOSEN, setOf("a")), syncOff = true,
        )
        assertEquals(
            "Silencia el timbre y las notificaciones, pone las alarmas al 30 %, pone el brillo al 10 %, " +
                "apaga la pantalla a los 30 s sin uso, apaga la sincronización y cierra la app que elegiste.",
            actionsSummary(some).said(),
        )
        assertEquals("No hace nada al terminar. Edita el perfil para elegir qué apagar.", actionsSummary(nothing.copy(closing = AppClosing(CloseMode.CHOSEN))).said())
    }

    @Test fun `warns when the alarm clock may not sound`() {
        assertEquals("Con silencio total, tu despertador tampoco sonará.", alarmRisk(nothing.copy(dnd = Dnd.SILENCE))!!.said())
        assertEquals("Con las alarmas al 0 %, puede que tu despertador no se oiga.", alarmRisk(nothing.copy(volumes = mapOf(Volume.ALARM to 0)))!!.said())
        assertEquals(null, alarmRisk(Samples.sleep.actions))
    }

    @Test fun `the notice is never announced earlier than it will come`() {
        assertEquals("Pregunta 10 min antes, con vibración.", warningSummary(Warning(), 45).said())
        assertEquals("Pregunta 5 min antes, con vibración.", warningSummary(Warning(), 10).said())
        assertEquals("Pregunta 1 min antes, sin sonido.", warningSummary(Warning(alert = WarningAlert.SILENT), 1).said())
        assertEquals("No pregunta antes de terminar.", warningSummary(Warning(leadMinutes = 0)).said())
    }

    @Test fun `says when everything goes back`() {
        val lima = ZoneId.of("America/Lima")
        fun at(text: String) = LocalDateTime.parse(text).atZone(lima).toInstant().toEpochMilli()
        fun summary(restore: Restore, now: String, end: String) = restoreSummary(restore, at(end), at(now), lima, true).said()
        assertEquals("Deja todo como estaba a las 7:00.", summary(Restore.At(7, 0), "2027-01-10T00:30", "2027-01-10T01:15"))
        assertEquals("Deja todo como estaba mañana a las 7:00.", summary(Restore.At(7, 0), "2027-01-10T23:30", "2027-01-11T00:15"))
        // The hour passes while the timer runs.
        assertEquals("Deja todo como estaba mañana a las 7:00.", summary(Restore.At(7, 0), "2027-01-10T06:50", "2027-01-10T07:35"))
        assertEquals("Deja todo como estaba pasado mañana a las 7:00.", summary(Restore.At(7, 0), "2027-01-10T10:00", "2027-01-11T09:00"))
        assertEquals("Deja todo como estaba a las 7:00 a. m.", restoreSummary(Restore.At(7, 0), at("2027-01-10T01:15"), at("2027-01-10T00:30"), lima, false).said())
        assertEquals("Deja todo como estaba 8 h después.", summary(Restore.After(480), "2027-01-10T23:30", "2027-01-11T00:15"))
        assertEquals(23, longRestore(Restore.At(7, 0), at("2027-01-10T07:35"), lima))
        assertEquals(null, longRestore(Restore.At(7, 0), at("2027-01-10T22:00"), lima))
        assertEquals(null, longRestore(Restore.After(1440), at("2027-01-10T22:00"), lima))
        assertTrue(Samples.sleep.actions.changesSomething())
        assertFalse(nothing.copy(goHome = true).changesSomething())
    }

    @Test fun `says what will not work without a permission`() {
        val access = Samples.someMissing
        val missing = missingAccess(Samples.sleep, access)
        // What cannot be known is not shown as a problem.
        assertEquals(listOf(Access.NOTIFICATIONS, Access.ACCESSIBILITY), missing)
        assertEquals("preguntarte antes, cerrar apps, volver al inicio y bloquear la pantalla", lostWithout(missing, Samples.sleep).said())
        assertEquals(emptyList<Access>(), missingAccess(Samples.sleep, emptyMap()))
    }

    @Test fun `nothing is promised that the phone cannot do`() {
        val here = Samples.sleep.within(setOf(Feature.LOCK_SCREEN, Feature.BLUETOOTH, Feature.VOLUME, Feature.VIBRATION))
        assertEquals("Detiene lo que suena, activa No molestar (solo alarmas), apaga Wi-Fi, cierra las apps que usaste (menos las de mensajes) y vuelve al inicio.", actionsSummary(here.actions).said())
        assertEquals("Pregunta 10 min antes, sin sonido.", warningSummary(here.warning).said())
        assertEquals(Samples.sleep, Samples.sleep.within(emptySet()))
    }

    @Test fun `only a question that cannot be seen stops the start`() {
        val all = Access.entries.associateWith { AccessState.MISSING }
        assertTrue(cannotAsk(Samples.sleep, all))
        assertFalse(cannotAsk(Samples.sleep.copy(warning = Warning(leadMinutes = 0)), all))
        assertFalse(cannotAsk(Samples.sleep, all + (Access.NOTIFICATIONS to AccessState.GRANTED)))
        assertFalse(cannotAsk(Samples.sleep, all + (Access.NOTIFICATIONS to AccessState.UNKNOWN)))
    }

    @Test fun `every missing permission of every profile has an explanation`() {
        val silent = Profile("x", "x", actions = Actions(volumes = mapOf(Volume.RING to 0), brightness = 5, dnd = Dnd.LEAVE))
        val all = Access.entries.associateWith { AccessState.MISSING }
        for (profile in Profiles.initial() + silent) for (one in missingAccess(profile, all)) {
            assertTrue("$one in ${profile.name}", lostWithout(listOf(one), profile).said().isNotBlank())
        }
    }

    @Test fun `finds apps without accents and by how they start`() {
        val apps = listOf(InstalledApp("a", "Reloj de música"), InstalledApp("b", "Música"), InstalledApp("c", "Notas"))
        assertEquals(listOf("b", "a"), apps.matching(" MUSICA ").map { it.packageName })
        assertEquals(apps, apps.matching(""))
        assertEquals(emptyList<InstalledApp>(), apps.matching("zzz"))
    }
}
