package com.krdrx.mtz

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipFile

data class MtzMetadata(
    val title: String?,
    val author: String?,
    val version: String?,
    val entryCount: Int
)

object MtzArchiveValidator {
    const val MAX_ARCHIVE_BYTES = 100L * 1024 * 1024
    private const val MAX_ENTRIES = 10_000
    private const val MAX_ENTRY_BYTES = 128L * 1024 * 1024
    private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 512L * 1024 * 1024

    fun inspect(file: File): MtzMetadata {
        require(file.isFile) { "File tidak ditemukan." }
        require(file.length() in 1..MAX_ARCHIVE_BYTES) {
            "Ukuran MTZ harus antara 1 byte dan 100 MB."
        }

        var count = 0
        var totalSize = 0L
        var hasFile = false

        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                count++
                require(count <= MAX_ENTRIES) { "Arsip memiliki terlalu banyak entri." }

                val normalized = entry.name.replace(92.toChar(), '/')
                require(!normalized.startsWith("/") && !Regex("^[A-Za-z]:").containsMatchIn(normalized)) {
                    "Arsip berisi jalur file absolut."
                }
                require(normalized.split('/').none { it == ".." }) {
                    "Arsip berisi jalur direktori yang tidak aman."
                }

                if (!entry.isDirectory) {
                    hasFile = true
                    require(entry.size >= 0 && entry.size <= MAX_ENTRY_BYTES) {
                        "Ada file di dalam MTZ yang ukurannya tidak valid atau melebihi 128 MB."
                    }
                    totalSize = Math.addExact(totalSize, entry.size)
                    require(totalSize <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                        "Ukuran total isi arsip melebihi 512 MB."
                    }
                }
            }
            require(hasFile) { "Arsip MTZ tidak berisi file." }
        }

        return MtzMetadata(
            title = readDescriptionValue(file, setOf("title", "name")),
            author = readDescriptionValue(file, setOf("author", "designer")),
            version = readDescriptionValue(file, setOf("version")),
            entryCount = count
        )
    }

    private fun readDescriptionValue(file: File, acceptedTags: Set<String>): String? {
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("description.xml") ?: return@use null
                zip.getInputStream(entry).use { input ->
                    val parser = Xml.newPullParser()
                    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
                    parser.setInput(input, "UTF-8")
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG &&
                            parser.name.lowercase() in acceptedTags
                        ) {
                            return@use parser.nextText().trim().takeIf { it.isNotEmpty() }
                        }
                        event = parser.next()
                    }
                    null
                }
            }
        }.getOrNull()
    }
}
