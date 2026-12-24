package com.krdrx.mtz

import android.net.Uri
import android.os.Bundle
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import java.util.zip.ZipFile

data class MtzFile(val name: String, val file: File, val size: Long)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MtzHome() } }
    }
}

@Composable
private fun MtzHome() {
    val context = LocalContext.current
    val themes = remember { mutableStateListOf<MtzFile>() }
    var message by remember { mutableStateOf("Impor file MTZ dari penyimpanan perangkat.") }
    var showApplyInfo by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val displayName = context.contentResolver.query(
                uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: "theme-${System.currentTimeMillis()}.mtz"
            require(displayName.endsWith(".mtz", ignoreCase = true)) {
                "Pilih file dengan ekstensi .mtz"
            }
            val destination = File(context.filesDir, "themes").apply { mkdirs() }
            val output = File(destination, displayName)
            context.contentResolver.openInputStream(uri).use { input ->
                requireNotNull(input) { "File tidak bisa dibaca." }
                output.outputStream().use { out -> input.copyTo(out) }
            }
            ZipFile(output).use { zip ->
                require(zip.entries().hasMoreElements()) { "Arsip MTZ kosong." }
            }
            themes.removeAll { it.name == displayName }
            themes.add(MtzFile(displayName, output, output.length()))
            message = "File berhasil diimpor dan lolos pemeriksaan arsip ZIP."
        }.onFailure {
            message = "Gagal mengimpor: ${it.message ?: "format file tidak valid"}"
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("MTZ-KRDRX", style = MaterialTheme.typography.headlineMedium)
            Text("Katalog dan pengelola tema MTZ", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                Text("Impor file MTZ")
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
            Text("File tersimpan (${themes.size})", style = MaterialTheme.typography.titleMedium)
            if (themes.isEmpty()) {
                Text("Belum ada file. Impor MTZ untuk memulai.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(themes, key = { it.file.absolutePath }) { theme ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(theme.name, style = MaterialTheme.typography.titleSmall)
                                Text(formatSize(theme.size), style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { showApplyInfo = true }) {
                                        Text("Terapkan")
                                    }
                                    TextButton(onClick = {
                                        if (theme.file.delete()) {
                                            themes.remove(theme)
                                            message = "File ${theme.name} dihapus."
                                        }
                                    }) { Text("Hapus") }
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Penerapan tema langsung belum diaktifkan. Kompatibilitas Theme Manager dan jalur Shizuku harus diuji pada ROM perangkat sebelum fitur ini dibuka.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showApplyInfo) {
        AlertDialog(
            onDismissRequest = { showApplyInfo = false },
            title = { Text("Penerapan belum tersedia") },
            text = { Text("File sudah tersimpan. Aplikasi belum menjalankan perintah penerapan karena akses Theme Manager berbeda antar versi MIUI dan HyperOS. Fitur akan diaktifkan setelah pemeriksaan perangkat dan izin Shizuku.") },
            confirmButton = {
                TextButton(onClick = { showApplyInfo = false }) { Text("Mengerti") }
            }
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}
