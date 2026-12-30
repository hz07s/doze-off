package app.dozeoff.system

/**
 * Apps whose whole point is that somebody reaches the person. Social networks that also have messages (Instagram, TikTok)
 * are not here: they are what keeps people awake. The ones that handle `smsto:` are added at run time.
 */
internal fun isMessaging(packageName: String): Boolean = packageName in MESSAGING || PREFIXES.any(packageName::startsWith)

/** Telegram and its variants, Element and its flavours. */
private val PREFIXES = listOf("org.telegram.", "org.thunderdog.challegram", "im.vector.", "io.element.")

private val MESSAGING = setOf(
    "com.whatsapp", "com.whatsapp.w4b",
    "tw.nekomimi.nekogram", "nekox.messenger", "com.exteragram.messenger", "uz.unnarsx.cherrygram", "org.forkgram.messenger",
    "org.thoughtcrime.securesms",
    "com.facebook.orca", "com.facebook.mlite", "com.facebook.talk",
    "com.discord", "com.microsoft.teams", "com.Slack", "com.skype.raider", "com.viber.voip",
    "jp.naver.line.android", "com.tencent.mm", "com.tencent.mobileqq", "com.kakao.talk", "com.zing.zalo", "com.imo.android.imoim",
    "ch.threema.app", "network.loki.messenger", "com.wire", "com.beeper.android", "chat.simplex.app",
    "com.google.android.apps.messaging", "com.google.android.apps.dynamite", "com.google.android.apps.tachyon", "com.google.android.apps.meetings",
    "com.google.android.apps.googlevoice", "com.google.android.talk",
    "us.zoom.videomeetings", "com.cisco.webex.meetings", "com.webex.teams", "org.jitsi.meet", "com.zoho.cliq", "com.mattermost.rn", "chat.rocket.android",
    "com.samsung.android.messaging", "com.android.mms", "com.android.messaging", "com.oneplus.mms", "com.coloros.mms",
)
