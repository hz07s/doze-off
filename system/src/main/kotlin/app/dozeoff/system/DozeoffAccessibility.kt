package app.dozeoff.system

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.RequiresApi
import app.dozeoff.core.AppResult
import app.dozeoff.core.Outcome
import app.dozeoff.core.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** null: it is not allowed. In a new process, Android takes a moment to connect the service even if it is. */
internal suspend fun connectedAccessibility(context: Context): DozeoffAccessibility? {
    if (!accessibilityOn(context)) return null
    return withTimeoutOrNull(CONNECT_WAIT) {
        while (DozeoffAccessibility.current == null) delay(100)
        DozeoffAccessibility.current
    }
}

private const val CONNECT_WAIT = 4_000L

/** The hands of the app. It does nothing on its own: only what the controller orders when a timer finishes. */
class DozeoffAccessibility : AccessibilityService() {
    private val windows get() = getSystemService(WindowManager::class.java)
    private var cover: View? = null

    @Volatile
    private var closing = false

    /** The person touched the cover. */
    @Volatile
    private var touched = false

    override fun onServiceConnected() {
        current = this
        rootInActiveWindow?.packageName?.let { remember(it.toString()) }
        dozeoff?.accessibilityChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (closing || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        event.packageName?.let { remember(it.toString()) }
    }

    private fun remember(packageName: String) {
        val system = dozeoff ?: return
        val session = system.saved.value?.session
        system.opened.add(packageName, System.currentTimeMillis(), history = session is Session.Running || session is Session.Executing)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        forget()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        forget()
        super.onDestroy()
    }

    private fun forget() {
        if (current !== this) return
        current = null
        dozeoff?.accessibilityChanged()
    }

    internal fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)
    @RequiresApi(Build.VERSION_CODES.P)
    internal fun lock(): Boolean = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    /** More than one with the screen split or a floating video. */
    internal fun packagesOnScreen(): List<String> = appWindows().mapNotNull { it.root?.packageName?.toString() }.distinct()

    private fun appWindows(): List<AccessibilityWindowInfo> = try {
        getWindows().filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
    } catch (error: RuntimeException) {
        DozeoffSystem.report("The windows cannot be read", error)
        emptyList()
    }

    internal suspend fun closeApps(packages: List<String>, giveUp: () -> Outcome?, personLeft: () -> Unit, isStopped: (String) -> Boolean): List<AppResult> {
        closing = true
        touched = false
        try {
            withContext(Dispatchers.Main) { showCover() }
            val hands = SettingsHands(isStopped)
            return AppCloser(hands, words(), SystemClock::elapsedRealtime, giveUp, personLeft).close(packages)
        } finally {
            withContext(NonCancellable) {
                // Not over what the person has opened in the meantime. Outside the main thread: reading may take seconds.
                if (packagesOnScreen().any { it in settingsPackages() } && goHome()) delay(HOME_WAIT)
                // Whoever stops it is awake, with things already turned off: here is the report, and how to put them back.
                if (touched) showReport()
                withContext(Dispatchers.Main) { hideCover() }
                closing = false
            }
        }
    }

    private suspend fun showReport() {
        try {
            packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity) ?: return
            delay(HOME_WAIT)
        } catch (error: RuntimeException) {
            DozeoffSystem.report("The report did not open", error)
        }
    }

    /** The exact words of this phone, in its language, taken from its own settings: they change with the brand and the country. */
    private fun words() = ForceStop(
        labels("force_stop", "menu_item_force_stop"), labels("app_manager_dlg_ok", "dlg_ok", "okay"),
        labels("force_stop_dlg_title", "app_manager_force_stop_dlg_title"),
    )

    @SuppressLint("DiscouragedApi") // They belong to another app: there is no number to use.
    private fun labels(vararg names: String): List<String> = settingsPackages().flatMap { owner ->
        try {
            val resources = packageManager.getResourcesForApplication(owner)
            names.mapNotNull { name -> resources.getIdentifier(name, "string", owner).takeIf { it != 0 }?.let(resources::getString) }
        } catch (_: Exception) {
            // This phone does not have that app.
            emptyList()
        }
    }

    private fun details(packageName: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    private fun settingsPackages(): Set<String> = SETTINGS +
        listOfNotNull(packageManager.resolveActivity(details(packageName), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName).filter { it != "android" }

    /**
     * Dark, so that a row of white screens does not light up the room, and any touch stops everything. It also keeps the
     * screen on: without anybody touching it, it would turn off halfway. And with a window in sight, Xiaomi should let the
     * details of the apps open even without its own permission.
     */
    private fun showCover() {
        if (cover != null) return
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF000000.toInt())
            for ((text, size) in listOf(R.string.dozeoff_closing_title to 20f, R.string.dozeoff_closing_text to 15f)) {
                addView(TextView(context).apply {
                    setText(text)
                    textSize = size
                    setTextColor(0xFF8A8F9C.toInt())
                    gravity = Gravity.CENTER
                    setPadding(48, 12, 48, 12)
                })
            }
            setOnClickListener {
                touched = true
                dozeoff?.cancel()
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Without the focus: it has to stay in the settings, or they could not be read.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE,
        )
        try {
            windows.addView(view, params)
            cover = view
            // Whatever happens with the rest, nobody is left without a phone.
            view.postDelayed(::hideCover, COVER_LIMIT)
        } catch (error: RuntimeException) {
            DozeoffSystem.report("No cover", error)
        }
    }

    private fun hideCover() {
        try {
            cover?.let(windows::removeViewImmediate)
        } catch (error: RuntimeException) {
            DozeoffSystem.report("The cover was already gone", error)
        }
        cover = null
    }

    private inner class SettingsHands(private val stopped: (String) -> Boolean) : Hands {
        private val owners = settingsPackages()
        private var seen = emptyList<AccessibilityNodeInfo>()
        private var labels = mutableMapOf<String, String>()

        override fun open(packageName: String): Boolean = try {
            startActivity(
                details(packageName).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_HISTORY or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                ),
            )
            true
        } catch (error: RuntimeException) {
            DozeoffSystem.report("The details did not open", error)
            false
        }

        override fun look(packageName: String): Front {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) clearCache()
            val roots = appWindows().mapNotNull { window -> window.root?.let { window.id to it } }
            val own = roots.filter { (_, root) -> root.packageName?.toString() in owners }
            if (own.isEmpty()) {
                val others = roots.mapNotNull { (_, root) -> root.packageName?.toString() }.filter { it != this@DozeoffAccessibility.packageName && it !in NEUTRAL }
                return if (others.isEmpty()) Front.Unknown else Front.Elsewhere
            }
            val infos = mutableListOf<AccessibilityNodeInfo>()
            val nodes = mutableListOf<UiNode>()
            for ((window, root) in own) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) root.refresh()
                walk(root, window, -1, infos, nodes, 0)
            }
            seen = infos
            val name = ForceStop.plain(labels.getOrPut(packageName) { nameOf(packageName) })
            return Front.Details(nodes, nodes.any { ForceStop.plain(it.text) == name })
        }

        private fun nameOf(packageName: String): String = try {
            packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }

        private fun walk(info: AccessibilityNodeInfo, window: Int, parent: Int, infos: MutableList<AccessibilityNodeInfo>, nodes: MutableList<UiNode>, depth: Int) {
            if (nodes.size >= MAX_NODES || depth > MAX_DEPTH || !info.isVisibleToUser && depth > 0) return
            val index = nodes.size
            infos += info
            nodes += UiNode(
                window, parent, info.viewIdResourceName, (info.text ?: info.contentDescription)?.toString(),
                info.isEnabled, info.isClickable, info.className?.contains("Button") == true,
            )
            for (i in 0 until info.childCount) info.getChild(i)?.let { walk(it, window, index, infos, nodes, depth + 1) }
        }

        override fun press(index: Int): Boolean = seen.getOrNull(index)?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        override fun isStopped(packageName: String): Boolean = stopped(packageName)
        override fun scroll() {
            seen.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        }

        override fun leave() {
            if (packagesOnScreen().any { it in owners }) performGlobalAction(GLOBAL_ACTION_BACK)
        }

    }

    internal companion object {
        /** null: turned off, or Android has not connected it yet. */
        @SuppressLint("StaticFieldLeak") // Let go of as soon as Android disconnects it.
        @Volatile
        var current: DozeoffAccessibility? = null
            private set

        /** The start screen takes a moment, and what is behind is bright. */
        private const val HOME_WAIT = 400L
        private const val COVER_LIMIT = AppCloser.TOTAL_LIMIT + 10_000L
        private const val MAX_NODES = 800
        private const val MAX_DEPTH = 40
        private val SETTINGS = setOf("com.android.settings", "com.miui.securitycenter")

        /** Notices of the system on top of everything: nobody has left. */
        private val NEUTRAL = setOf("android", "com.android.systemui")
    }
}
