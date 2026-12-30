package app.dozeoff.system

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import app.dozeoff.core.Access
import app.dozeoff.core.AccessState
import app.dozeoff.core.InstalledApp
import java.text.Collator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class Accesses(private val context: Context, private val notices: Notices, private val own: OwnScreen) {
    private val current = MutableStateFlow(read())
    val states: StateFlow<Map<Access, AccessState>> = current.asStateFlow()

    fun refresh() {
        current.value = read()
    }

    /** It runs as soon as the app opens: whatever a brand answers with must not close it. */
    private fun read(): Map<Access, AccessState> = Access.entries.associateWith { access ->
        try {
            state(access)
        } catch (error: RuntimeException) {
            DozeoffSystem.report("$access cannot be known", error)
            AccessState.UNKNOWN
        }
    }

    private fun state(access: Access): AccessState =
        when (access) {
            Access.NOTIFICATIONS -> granted(notices.allowed())
            Access.DND -> granted(context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
            Access.WRITE_SETTINGS -> granted(Settings.System.canWrite(context))
            Access.ACCESSIBILITY -> granted(accessibilityOn(context))
            Access.BATTERY -> granted(context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName))
            Access.AUTOSTART -> when {
                !Brand.of(context).strict -> AccessState.NOT_NEEDED
                XiaomiPermission.entries.all { it.allowed(context) == true } -> AccessState.GRANTED
                else -> AccessState.UNKNOWN
            }
        }

    private fun granted(yes: Boolean) = if (yes) AccessState.GRANTED else AccessState.MISSING

    @SuppressLint("BatteryLife") // It does not go to Google Play (D2), and a timer stopped halfway is of no use.
    fun request(access: Access) {
        when (access) {
            Access.NOTIFICATIONS ->
                // The first channel makes Android show its own dialog. From then on, only the settings are left.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notices.channelsCreated()) {
                    notices.createChannels()
                    // It only shows it to an app opened from its icon. Without the dialog, the button would do nothing.
                    Handler(Looper.getMainLooper()).postDelayed({ if (own.inFront && !notices.allowed()) open(context, notificationSettings(), details()) }, DIALOG_WAIT)
                } else open(context, notificationSettings(), details())
            Access.DND -> open(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), details())
            Access.WRITE_SETTINGS -> open(context, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, own()), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS), details())
            Access.ACCESSIBILITY -> open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Access.BATTERY -> open(
                context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, own()),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), details(),
            )
            Access.AUTOSTART -> open(context, *autostartScreens(), details())
        }
    }

    private companion object {
        const val DIALOG_WAIT = 3_000L
    }

    fun own(): Uri = Uri.fromParts("package", context.packageName, null)
    fun details() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, own())
    fun notificationSettings(): Intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /** Undocumented, and they change between versions: the ones that do not exist are skipped. */
    fun autostartScreens(): Array<Intent> = arrayOf(
        Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        screen("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        screen("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        screen("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        screen("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        screen("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        screen("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
    )

    /** Xiaomi: opening screens from the background, floating notifications and the lock screen. */
    fun permissionScreens(): Array<Intent> = arrayOf(
        Intent("miui.intent.action.APP_PERM_EDITOR").setPackage("com.miui.securitycenter").putExtra("extra_pkgname", context.packageName),
        screen("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", context.packageName),
    )

    fun xiaomiBattery(): Intent = Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")
        .putExtra("package_name", context.packageName)
        .putExtra("package_label", context.applicationInfo.loadLabel(context.packageManager).toString())

    private fun screen(packageName: String, name: String) = Intent().setClassName(packageName, name)
}

/** The permissions that MIUI and HyperOS add on top of those of Android. Nothing fails with an error without them. */
internal enum class XiaomiPermission(private val op: Int) {
    WIFI(10001), BLUETOOTH(10002), AUTOSTART(10008), LOCK_SCREEN(10020), BACKGROUND_SCREENS(10021);

    /** null: another brand, or it cannot be known. "Ask" counts as no: at night nobody answers. */
    fun allowed(context: Context): Boolean? {
        if (Brand.of(context) != Brand.XIAOMI) return null
        return try {
            val check = AppOpsManager::class.java.getMethod("checkOpNoThrow", Int::class.java, Int::class.java, String::class.java)
            check.invoke(context.getSystemService(AppOpsManager::class.java), op, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
        } catch (_: ReflectiveOperationException) {
            null
        }
    }
}

/** What is allowed in the settings, whether Android has already connected the service or not. */
internal fun accessibilityOn(context: Context): Boolean {
    val own = ComponentName(context, DozeoffAccessibility::class.java)
    return context.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { info -> info.resolveInfo?.serviceInfo?.let { ComponentName(it.packageName, it.name) } == own }
}

/** The first one that this phone has. Without any, the settings, and it is said so. */
internal fun open(context: Context, vararg intents: Intent) {
    for (intent in intents.toList() + Intent(Settings.ACTION_SETTINGS)) {
        try {
            return context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            // It does not exist, or it is only for the system: the next one.
        }
    }
    DozeoffSystem.report("No screen to open", null)
    Handler(Looper.getMainLooper()).post { Toast.makeText(context, R.string.dozeoff_no_screen, Toast.LENGTH_LONG).show() }
}

@SuppressLint("QueryPermissionsNeeded") // With targetSdk 28 every app is in sight.
internal fun launchableApps(context: Context): List<InstalledApp> {
    val packages = context.packageManager
    val order = Collator.getInstance()
    return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .map { InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packages).toString()) }
        .sortedWith { a, b -> order.compare(a.label, b.label) }
}
