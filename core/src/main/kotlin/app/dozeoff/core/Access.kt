package app.dozeoff.core

/** What the person has to allow by hand. Each one is asked for only if a profile uses it. */
enum class Access {
    /** To ask before finishing. */
    NOTIFICATIONS,

    /** To change "Do not disturb". Some volumes also need it. */
    DND,

    /** Brightness and screen timeout. */
    WRITE_SETTINGS,

    /** To close apps, go home and lock the screen. */
    ACCESSIBILITY,

    /** To not be stopped halfway by the battery saver. */
    BATTERY,

    /** Only some brands (Xiaomi, Oppo, Vivo, Huawei). The system does not say whether it is allowed. */
    AUTOSTART,
}

enum class AccessState { GRANTED, MISSING, UNKNOWN, NOT_NEEDED }

fun Profile.requiredAccess(): Set<Access> = buildSet {
    add(Access.BATTERY)
    add(Access.AUTOSTART)
    // The countdown lives in a notification, with or without a warning.
    add(Access.NOTIFICATIONS)
    val silences = actions.volumes.any { (volume, percent) -> volume in setOf(Volume.RING, Volume.NOTIFICATION, Volume.SYSTEM) && percent == 0 }
    if (actions.dnd != Dnd.LEAVE || silences) add(Access.DND)
    if (actions.brightness != null || actions.screenTimeoutSeconds != null) add(Access.WRITE_SETTINGS)
    if (actions.closing.mode != CloseMode.NONE || actions.goHome || actions.lockScreen) add(Access.ACCESSIBILITY)
}
