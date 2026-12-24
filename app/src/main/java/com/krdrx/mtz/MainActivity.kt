package com.krdrx.mtz

import android.content.ClipData
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import android.content.ClipboardManager
import android.net.Uri
import android.widget.Toast
import android.os.Bundle
import rikka.shizuku.Shizuku
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.InputStream

data class MtzFile(
    val name: String,
    val file: File,
    val size: Long,
    val metadata: MtzMetadata
)

class MainActivity : ComponentActivity() {
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == SHIZUKU_PERMISSION_REQUEST) runOnUiThread { recreate() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        setContent { MaterialTheme { MtzHome() } }
    }

    fun runShizukuProbe(onResult: (String) -> Unit) {
        if (!Shizuku.pingBinder()) {
            onResult("Shizuku tidak aktif. Jalankan server Shizuku terlebih dahulu.")
            return
        }
        if (Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            onResult("Izin Shizuku belum diberikan.")
            return
        }
        val args = Shizuku.UserServiceArgs(
            ComponentName(this, ShizukuProbeService::class.java)
        ).daemon(false).processNameSuffix("mtz_probe").tag("mtz-krdrx-readonly-probe").version(2)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val probe = IShizukuProbe.Stub.asInterface(binder)
                Thread {
                    val result = runCatching { probe.inspect() }
                        .getOrElse { "Pemeriksaan gagal: ${it.message}" }
                    runOnUiThread {
                        onResult(result)
                        runCatching { Shizuku.unbindUserService(args, this, true) }
                    }
                }.start()
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                runOnUiThread { onResult("Koneksi layanan Shizuku terputus.") }
            }
        }
        runCatching { Shizuku.bindUserService(args, connection) }
            .onFailure { onResult("Gagal menghubungkan layanan Shizuku: ${it.message}") }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    companion object {
        const val SHIZUKU_PERMISSION_REQUEST = 7301
    }
}

@Composable
private fun MtzHome() {
    val context = LocalContext.current
    val themes = remember {
        mutableStateListOf<MtzFile>().apply {
            val directory = File(context.filesDir, "themes")
            directory.listFiles()?.filter { it.isFile && it.extension.equals("mtz", true) }
                ?.forEach { file ->
                    runCatching {
                        add(MtzFile(file.name, file, file.length(), MtzArchiveValidator.inspect(file)))
                    }.onFailure { file.delete() }
                }
        }
    }
    var message by remember { mutableStateOf("Impor file MTZ dari penyimpanan perangkat.") }
    var showApplyInfo by remember { mutableStateOf(false) }
    var diagnostics by remember { mutableStateOf(DeviceDiagnosticsReader.read(context)) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val temporary = File(context.cacheDir, "import-${System.currentTimeMillis()}.part")
        runCatching {
            val displayName = context.contentResolver.query(
                uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "theme-${System.currentTimeMillis()}.mtz"

            require(displayName.endsWith(".mtz", ignoreCase = true)) {
                "Pilih file dengan ekstensi .mtz."
            }

            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File tidak bisa dibaca." }
                copyWithLimit(input, temporary, MtzArchiveValidator.MAX_ARCHIVE_BYTES)
            }

            val metadata = MtzArchiveValidator.inspect(temporary)
            val directory = File(context.filesDir, "themes").apply { mkdirs() }
            val safeBaseName = displayName.substringAfterLast('/').substringAfterLast(92.toChar())
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                .take(100)
                .ifBlank { "theme.mtz" }
            val targetName = if (File(directory, safeBaseName).exists()) {
                "${System.currentTimeMillis()}-$safeBaseName"
            } else safeBaseName
            val destination = File(directory, targetName)
            check(temporary.renameTo(destination)) { "Gagal menyimpan file MTZ." }

            themes.removeAll { it.file.name == targetName }
            themes.add(
                MtzFile(targetName, destination, destination.length(), metadata)
            )
            message = "MTZ valid. ${metadata.entryCount} entri diperiksa."
        }.onFailure {
            message = "Gagal mengimpor: ${it.message ?: "format MTZ tidak valid"}"
        }
        temporary.delete()
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("MTZ-KRDRX", style = MaterialTheme.typography.headlineMedium)
            Text("Katalog dan pengelola tema MTZ", style = MaterialTheme.typography.bodyMedium)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Pemeriksaan perangkat", style = MaterialTheme.typography.titleMedium)
                    Text("${diagnostics.manufacturer} ${diagnostics.model}")
                    Text("Android ${diagnostics.androidVersion}")
                    Text("Build: ${diagnostics.buildDisplay}")
                    Text(
                        "Theme Manager: ${diagnostics.themeManagerVersion ?: "Tidak terdeteksi"}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "ApplyThemeForScreenshot: " + when {
                            diagnostics.applyThemeActivity == null -> "Tidak ditemukan"
                            diagnostics.applyThemeActivityExported == true -> "Ditemukan dan exported"
                            else -> "Ditemukan tetapi tidak exported"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Aktivitas Theme Manager yang tersedia:", style = MaterialTheme.typography.titleSmall)
                    if (diagnostics.themeManagerCandidateActivities.isEmpty()) {
                        Text("Tidak ada aktivitas exported yang cocok.")
                    } else {
                        diagnostics.themeManagerCandidateActivities.forEach { activity ->
                            Text(activity, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        "Shizuku: " + when {
                            !diagnostics.shizukuInstalled -> "Belum terpasang"
                            !diagnostics.shizukuRunning -> "Terpasang, server tidak aktif"
                            diagnostics.shizukuPermissionGranted -> "Aktif dan izin diberikan"
                            else -> "Aktif, izin belum diberikan"
                        }
                    )
                    diagnostics.shizukuUid?.let { uid ->
                        Text(if (uid == 0) "Mode akses: Root" else "Mode akses: ADB (UID $uid)")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            diagnostics = DeviceDiagnosticsReader.read(context)
                        }) { Text("Periksa ulang") }
                        OutlinedButton(onClick = {
                            (context as? MainActivity)?.runShizukuProbe { message = it }
                                ?: run { message = "Aktivitas utama tidak tersedia." }
                        }) { Text("Uji akses Shizuku") }
                        OutlinedButton(onClick = {
                            val report = buildString {
                                appendLine("MTZ-KRDRX - HASIL DIAGNOSTIK")
                                appendLine("Perangkat: ${diagnostics.manufacturer} ${diagnostics.model}")
                                appendLine("Android: ${diagnostics.androidVersion}")
                                appendLine("Build: ${diagnostics.buildDisplay}")
                                appendLine("Theme Manager: ${diagnostics.themeManagerVersion ?: "Tidak terdeteksi"}")
                                appendLine("ApplyThemeForScreenshot: ${diagnostics.applyThemeActivity ?: "Tidak ditemukan"}")
                                appendLine("ApplyThemeForScreenshot exported: ${diagnostics.applyThemeActivityExported}")
                                appendLine("Shizuku terpasang: ${diagnostics.shizukuInstalled}")
                                appendLine("Shizuku aktif: ${diagnostics.shizukuRunning}")
                                appendLine("Izin Shizuku: ${diagnostics.shizukuPermissionGranted}")
                                appendLine("Shizuku UID: ${diagnostics.shizukuUid}")
                                appendLine()
                                appendLine("AKTIVITAS THEME MANAGER:")
                                diagnostics.themeManagerCandidateActivities.forEach { appendLine(it) }
                            }
                            val clipboard = context.getSystemService(ClipboardManager::class.java)
                            clipboard.setPrimaryClip(ClipData.newPlainText("MTZ-KRDRX diagnostics", report))
                            Toast.makeText(context, "Hasil diagnostik disalin. Tempelkan ke chat.", Toast.LENGTH_LONG).show()
                        }) { Text("Salin hasil") }
                        if (diagnostics.shizukuRunning && !diagnostics.shizukuPermissionGranted) {
                            Button(onClick = {
                                runCatching {
                                    Shizuku.requestPermission(MainActivity.SHIZUKU_PERMISSION_REQUEST)
                                }.onFailure {
                                    message = "Permintaan izin gagal: ${it.message}"
                                }
                            }) { Text("Minta izin") }
                        }
                    }
                    if (!diagnostics.shizukuInstalled) {
                        Text(
                            "Pasang aplikasi Shizuku terlebih dahulu. Server Shizuku tidak disertakan di MTZ-KRDRX.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            Button(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Impor file MTZ")
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
            Text("File tersimpan (${themes.size})", style = MaterialTheme.typography.titleMedium)
            if (themes.isEmpty()) {
                Text("Belum ada file. Impor MTZ untuk memulai.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    themes.forEach { theme ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(theme.metadata.title ?: theme.name, style = MaterialTheme.typography.titleSmall)
                                Text("File: ${theme.name}", style = MaterialTheme.typography.bodySmall)
                                theme.metadata.author?.let {
                                    Text("Desainer: $it", style = MaterialTheme.typography.bodySmall)
                                }
                                theme.metadata.version?.let {
                                    Text("Versi: $it", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    "${formatSize(theme.size)} • ${theme.metadata.entryCount} entri",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        runCatching {
                                            require(Build.VERSION.SDK_INT >= 29) {
                                                "Ekspor otomatis membutuhkan Android 10 atau lebih baru."
                                            }
                                            val values = ContentValues().apply {
                                                put(MediaStore.Downloads.DISPLAY_NAME, theme.name)
                                                put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
                                                put(MediaStore.Downloads.RELATIVE_PATH, "Download/MTZ-KRDRX")
                                                put(MediaStore.Downloads.IS_PENDING, 1)
                                            }
                                            val uri = context.contentResolver.insert(
                                                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
                                            ) ?: error("Tidak bisa membuat file di folder Download.")
                                            context.contentResolver.openOutputStream(uri).use { output ->
                                                requireNotNull(output) { "Tidak bisa menulis file ekspor." }
                                                theme.file.inputStream().use { input -> input.copyTo(output) }
                                            }
                                            val complete = ContentValues().apply {
                                                put(MediaStore.Downloads.IS_PENDING, 0)
                                            }
                                            context.contentResolver.update(uri, complete, null, null)
                                            val launch = context.packageManager.getLaunchIntentForPackage(
                                                "com.android.thememanager"
                                            )
                                            if (launch != null) {
                                                context.startActivity(launch)
                                                message = "MTZ diekspor ke Download/MTZ-KRDRX. Di Theme Manager buka Akun > Tema > Impor."
                                            } else {
                                                message = "MTZ diekspor ke Download/MTZ-KRDRX, tetapi Theme Manager tidak bisa dibuka."
                                            }
                                        }.onFailure {
                                            message = "Ekspor gagal: ${it.message ?: "kesalahan tidak diketahui"}"
                                        }
                                    }) {
                                        Text("Ekspor & buka Themes")
                                    }
                                    TextButton(onClick = {
                                        if (theme.file.delete()) {
                                            themes.remove(theme)
                                            message = "File ${theme.name} dihapus."
                                        } else {
                                            message = "File gagal dihapus."
                                        }
                                    }) { Text("Hapus") }
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Status diagnostik tidak membuktikan Theme Manager mengizinkan penerapan tema langsung. Fitur Terapkan tetap dikunci sampai alur penerapan diuji.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showApplyInfo) {
        AlertDialog(
            onDismissRequest = { showApplyInfo = false },
            title = { Text("Penerapan belum tersedia") },
            text = {
                Text("Penerapan langsung belum didukung pada Theme Manager perangkat ini. Gunakan tombol Ekspor & buka Themes, lalu di Theme Manager buka Akun > Tema > Impor dan pilih file dari Download/MTZ-KRDRX.")
            },
            confirmButton = {
                TextButton(onClick = { showApplyInfo = false }) { Text("Mengerti") }
            }
        )
    }
}

private fun copyWithLimit(input: InputStream, destination: File, maxBytes: Long) {
    destination.outputStream().buffered().use { output ->
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= maxBytes) { "Ukuran file melebihi batas 100 MB." }
            output.write(buffer, 0, read)
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}
