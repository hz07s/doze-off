package app.dozeoff.system

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.dozeoff.core.GuideStep

/** `strict`: without some steps by hand, that brand stops the apps it does not know. */
internal enum class Brand(val strict: Boolean) {
    XIAOMI(true), HUAWEI(true), OPPO(true), VIVO(true), TRANSSION(true), SAMSUNG(false), OTHER(false);

    companion object {
        /** `miui`: a Xiaomi with plain Android (the Mi A ones, or a system installed by hand) has none of those permissions. */
        fun of(manufacturer: String, miui: Boolean): Brand {
            val name = manufacturer.lowercase()
            fun has(vararg brands: String) = brands.any { it in name }
            return when {
                has("xiaomi", "redmi", "poco") -> if (miui) XIAOMI else OTHER
                has("huawei", "honor") -> HUAWEI
                has("oppo", "realme", "oneplus") -> OPPO
                has("vivo", "iqoo") -> VIVO
                has("tecno", "infinix", "itel", "transsion") -> TRANSSION
                has("samsung") -> SAMSUNG
                else -> OTHER
            }
        }

        fun of(context: Context): Brand = of(Build.MANUFACTURER, hasPackage(context, "com.miui.securitycenter"))

        private fun hasPackage(context: Context, name: String) = try {
            context.packageManager.getPackageInfo(name, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}

/** Menus in Spanish, as each brand names them. */
internal class BrandGuide(private val context: Context, private val accesses: Accesses) {
    private class Step(val text: Int, vararg val screens: Intent)

    /** The ones shown last: one that is solved disappears, and the numbers must not move under the finger. */
    private var shown = emptyList<Step>()

    private fun missing(vararg permissions: XiaomiPermission) = permissions.any { it.allowed(context) != true }

    private fun all(): List<Step> {
        val details = accesses.details()
        val brand = when (Brand.of(context)) {
            Brand.XIAOMI -> listOfNotNull(
                Step(R.string.dozeoff_guide_xiaomi_autostart, *accesses.autostartScreens()).takeIf { missing(XiaomiPermission.AUTOSTART) },
                // Without it, the details of the apps do not open from the background and nothing is closed.
                Step(R.string.dozeoff_guide_xiaomi_popups, *accesses.permissionScreens(), details)
                    .takeIf { missing(XiaomiPermission.BACKGROUND_SCREENS, XiaomiPermission.LOCK_SCREEN) },
                // As they come, it asks on screen each time, and at night nobody answers.
                Step(R.string.dozeoff_guide_xiaomi_radios, *accesses.permissionScreens(), details)
                    .takeIf { missing(XiaomiPermission.WIFI, XiaomiPermission.BLUETOOTH) },
                Step(R.string.dozeoff_guide_xiaomi_battery, accesses.xiaomiBattery(), details),
                Step(R.string.dozeoff_guide_xiaomi_notifications, accesses.notificationSettings(), details),
                Step(R.string.dozeoff_guide_xiaomi_recents),
            )
            Brand.HUAWEI -> listOf(Step(R.string.dozeoff_guide_huawei_start, *accesses.autostartScreens(), details))
            Brand.OPPO -> listOf(Step(R.string.dozeoff_guide_oppo_battery, details))
            Brand.VIVO -> listOf(
                Step(R.string.dozeoff_guide_vivo_autostart, *accesses.autostartScreens(), details),
                Step(R.string.dozeoff_guide_vivo_battery, details),
            )
            Brand.TRANSSION -> listOf(
                Step(R.string.dozeoff_guide_transsion_autostart, *accesses.autostartScreens(), details),
                Step(R.string.dozeoff_guide_vivo_battery, details),
            )
            Brand.SAMSUNG -> listOf(Step(R.string.dozeoff_guide_samsung_sleep))
            Brand.OTHER -> emptyList()
        }
        // Android 13 blocks this access in apps that do not come from a store, and only says so after trying.
        val blocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !accessibilityOn(context)
        return if (blocked) listOf(Step(R.string.dozeoff_guide_restricted, details)) + brand else brand
    }

    fun steps(): List<GuideStep> {
        val name = context.applicationInfo.loadLabel(context.packageManager)
        shown = all()
        return shown.map { GuideStep(context.getString(it.text, name), it.screens.isNotEmpty()) }
    }

    fun open(index: Int) {
        shown.ifEmpty(::all).getOrNull(index)?.let { if (it.screens.isNotEmpty()) open(context, *it.screens) }
    }
}
