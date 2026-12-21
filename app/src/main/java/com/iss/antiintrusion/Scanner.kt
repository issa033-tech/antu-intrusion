package com.iss.antiintrusion

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager

data class AppRisk(
    val pkg: String,
    val label: String,
    val granted: List<String>,
    val sideloaded: Boolean,
    val accessibility: Boolean,
    val deviceAdmin: Boolean,
    val known: Boolean,
    val score: Int,
)

object Scanner {
    private val weights = mapOf(
        "RECORD_AUDIO" to 2, "CAMERA" to 2, "ACCESS_FINE_LOCATION" to 1,
        "ACCESS_BACKGROUND_LOCATION" to 3, "READ_SMS" to 2, "READ_CALL_LOG" to 2,
        "READ_CONTACTS" to 1, "SYSTEM_ALERT_WINDOW" to 2,
    )
    private val trustedStores = setOf(
        "com.android.vending", "com.xiaomi.mipicks", "com.miui.packageinstaller",
        "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.amazon.venezia",
    )
    private var knownSet: Set<String>? = null

    private fun known(ctx: Context): Set<String> = knownSet ?: ctx.assets.open("stalkerware_packages.txt")
        .bufferedReader().readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        .also { knownSet = it }

    @Suppress("DEPRECATION")
    fun scan(ctx: Context): List<AppRisk> {
        val pm = ctx.packageManager
        val bad = known(ctx)
        val a11y = (ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .map { it.resolveInfo.serviceInfo.packageName }.toSet()
        val admins = (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager)
            .activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()

        val packages: List<PackageInfo> = if (Build.VERSION.SDK_INT >= 33)
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        else pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)

        return packages.filter { (it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != ctx.packageName }
            .map { p ->
                val req = p.requestedPermissions ?: emptyArray()
                val flags = p.requestedPermissionsFlags ?: IntArray(0)
                val granted = req.indices
                    .filter { flags.getOrElse(it) { 0 } and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
                    .map { req[it].substringAfterLast('.') }
                    .filter { it in weights }
                val installer = try {
                    if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(p.packageName).installingPackageName
                    else pm.getInstallerPackageName(p.packageName)
                } catch (e: Exception) { null }
                val side = installer == null || installer !in trustedStores
                val acc = p.packageName in a11y
                val adm = p.packageName in admins
                val kn = p.packageName in bad
                val score = granted.sumOf { weights[it] ?: 0 } +
                    (if (side) 2 else 0) + (if (acc) 4 else 0) + (if (adm) 3 else 0) + (if (kn) 50 else 0)
                AppRisk(p.packageName, p.applicationInfo.loadLabel(pm).toString(), granted, side, acc, adm, kn, score)
            }
            .filter { it.score > 0 }
            .sortedByDescending { it.score }
    }

    fun globalScore(list: List<AppRisk>): Int {
        var s = 100
        for (a in list) s -= when { a.known -> 40; a.score >= 10 -> 6; a.score >= 6 -> 2; else -> 0 }
        return s.coerceIn(0, 100)
    }

    fun label(score: Int) = when { score >= 80 -> "Appareil sain"; score >= 50 -> "À surveiller"; else -> "Risque élevé" }

    /** Résumé minimal et anonymisé : aucun nom d'utilisateur, aucune donnée personnelle, aucune localisation. */
    fun summary(a: AppRisk) = buildString {
        append("Application: ${a.pkg}\n")
        append("Permissions sensibles accordées: ${a.granted.joinToString().ifEmpty { "aucune" }}\n")
        append("Installée hors boutique officielle: ${a.sideloaded}\n")
        append("Service d'accessibilité actif: ${a.accessibility}\n")
        append("Administrateur d'appareil: ${a.deviceAdmin}\n")
        append("Présente dans la base de stalkerwares connus: ${a.known}")
    }
}
