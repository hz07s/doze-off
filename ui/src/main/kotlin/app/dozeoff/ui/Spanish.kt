package app.dozeoff.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The texts are only in Spanish. On a phone in another language, the plurals, the figures and the direction of the screen
 * have to be Spanish too; from the phone it only takes the region. Call it from `attachBaseContext`, after `super`.
 */
fun Activity.speakSpanish(base: Context) {
    val phone = base.resources.configuration.locales[0]
    applyOverrideConfiguration(Configuration().apply {
        // 0: the size of the letters chosen in the phone is kept.
        fontScale = 0f
        setLocale(spanishFor(phone))
    })
}

internal fun spanishFor(phone: Locale): Locale =
    if (phone.language == "es") phone else Locale.Builder().setLanguage("es").setRegion(phone.country.takeIf { it.length == 2 }.orEmpty()).build()
