package app.dozeoff.core

import kotlinx.serialization.Serializable

enum class ThemeChoice { SYSTEM, LIGHT, DARK, BLACK }

/** `AUTO` follows the clock of the phone. */
enum class ClockChoice { AUTO, H12, H24 }

@Serializable
data class Settings(
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val clock: ClockChoice = ClockChoice.AUTO,
    /** The one proposed when opening the app: the last one used. */
    val lastProfileId: String? = null,
    val haptics: Boolean = true,
    /** Shows what was done the first time the app is opened after finishing. */
    val showReport: Boolean = true,
    val welcomed: Boolean = false,
)

/** Everything saved, in a single file. */
@Serializable
data class Saved(
    val version: Int = 1,
    val profiles: List<Profile> = Profiles.initial(),
    val settings: Settings = Settings(),
    val session: Session = Session.Idle,
)
