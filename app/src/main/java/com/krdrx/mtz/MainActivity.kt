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
import java.io.InputStream

data class MtzFile(
    val name: String,
    val file: File,
    val size: Long,
    val metadata: MtzMetadata
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MtzHome() } }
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
                                    OutlinedButton(onClick = { showApplyInfo = true }) {
                                        Text("Terapkan")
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
                "Penerapan langsung belum diaktifkan. Kompatibilitas Theme Manager dan Shizuku harus diuji pada ROM perangkat.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showApplyInfo) {
        AlertDialog(
            onDismissRequest = { showApplyInfo = false },
            title = { Text("Penerapan belum tersedia") },
            text = {
                Text("File sudah lolos pemeriksaan arsip. Integrasi Theme Manager belum dijalankan karena jalur penerapan berbeda antar versi MIUI dan HyperOS.")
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
