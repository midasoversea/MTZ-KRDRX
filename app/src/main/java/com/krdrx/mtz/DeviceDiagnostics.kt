package com.krdrx.mtz

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import rikka.shizuku.Shizuku

data class DeviceDiagnostics(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val buildDisplay: String,
    val shizukuInstalled: Boolean,
    val shizukuRunning: Boolean,
    val shizukuPermissionGranted: Boolean,
    val shizukuUid: Int?,
    val themeManagerVersion: String?,
    val applyThemeActivity: String?,
    val applyThemeActivityExported: Boolean?,
    val themeManagerCandidateActivities: List<String>
)

object DeviceDiagnosticsReader {
    fun read(context: Context): DeviceDiagnostics {
        val shizukuInstalled = packageInstalled(context, "moe.shizuku.privileged.api")
        val themeVersion = packageVersion(context, "com.android.thememanager")
        val themeActivities = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                "com.android.thememanager",
                PackageManager.GET_ACTIVITIES
            ).activities.orEmpty()
                .filter { it.exported && it.enabled }
                .map { it.name }
                .filter {
                    val name = it.lowercase()
                    listOf("theme", "apply", "import", "resource", "local", "file").any { token ->
                        name.contains(token)
                    }
                }
                .distinct()
                .sorted()
        }.getOrDefault(emptyList())
        val applyActivity = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(
                "com.android.thememanager", PackageManager.GET_ACTIVITIES
            ).activities?.firstOrNull {
                it.name.substringAfterLast(".") == "ApplyThemeForScreenshot"
            }
        }.getOrNull()
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val permission = if (running) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
                .getOrDefault(false)
        } else false
        val uid = if (running) runCatching { Shizuku.getUid() }.getOrNull() else null

        return DeviceDiagnostics(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            buildDisplay = Build.DISPLAY.orEmpty(),
            shizukuInstalled = shizukuInstalled,
            shizukuRunning = running,
            shizukuPermissionGranted = permission,
            shizukuUid = uid,
            themeManagerVersion = themeVersion,
            applyThemeActivity = applyActivity?.name,
            applyThemeActivityExported = applyActivity?.exported,
            themeManagerCandidateActivities = themeActivities
        )
    }

    private fun packageInstalled(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    private fun packageVersion(context: Context, packageName: String): String? =
        runCatching { context.packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
}
