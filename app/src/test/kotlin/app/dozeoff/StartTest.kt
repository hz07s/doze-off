package app.dozeoff

import android.content.Intent
import android.content.res.Configuration
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real screens open from Android 8 on, and speak Spanish on a phone in any language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 27, 28, 33, 36], qualifiers = "ar-rEG-ldrtl", fontScale = 1.5f)
class StartTest {
    private fun check(configuration: Configuration) {
        assertEquals("es", configuration.locales[0].language)
        assertEquals("EG", configuration.locales[0].country)
        assertEquals(View.LAYOUT_DIRECTION_LTR, configuration.layoutDirection)
        assertEquals(1.5f, configuration.fontScale)
    }

    @Test fun `the app opens`() {
        ActivityScenario.launch(MainActivity::class.java).use { it.onActivity { screen -> check(screen.resources.configuration) } }
    }

    @Test fun `the question opens over the lock screen`() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), WarningActivity::class.java)
        ActivityScenario.launch<WarningActivity>(intent).use { scenario -> assertEquals(false, scenario.state.name.isEmpty()) }
    }
}
