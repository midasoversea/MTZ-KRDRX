package com.krdrx.mtz

import android.os.Binder
import android.os.Process
import java.io.File

class ShizukuProbeService : IShizukuProbe.Stub() {
    override fun inspect(): String {
        val uid = Process.myUid()
        val context = runCatching {
            File("/proc/self/attr/current").readText().trim()
        }.getOrDefault("tidak tersedia")
        val paths = listOf(
            "/data/system/theme",
            "/data/miui/theme",
            "/data/user/0/com.android.thememanager",
            "/storage/emulated/0/MIUI/theme",
            "/storage/emulated/0/Android/data/com.android.thememanager"
        )
        return buildString {
            appendLine("Identitas Shizuku: UID $uid")
            appendLine("SELinux: $context")
            appendLine("Pemeriksaan direktori (tanpa menulis/mengubah file):")
            paths.forEach { path ->
                val dir = File(path)
                appendLine(
                    "$path | ada=${dir.exists()} | direktori=${dir.isDirectory} | baca=${dir.canRead()} | tulis=${dir.canWrite()}"
                )
            }
        }
    }

    override fun destroy() {
        System.exit(0)
    }
}