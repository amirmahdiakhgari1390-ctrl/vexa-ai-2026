package com.vexa.ai.office

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object VexaOfficeExporter {

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل"))
    }

    private fun writeTextArchive(outFile: File, entryName: String, text: String) {
        outFile.parentFile?.mkdirs()
        FileOutputStream(outFile).use { fos ->
            ZipOutputStream(fos).use { zos ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(text.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }

    fun createPptx(
        context: Context,
        title: String,
        rawMarkdown: String,
        fileName: String = "Vexa_Presentation.pptx"
    ): File {
        val outFile = File(File(context.cacheDir, "exports"), fileName)
        val content = buildString {
            appendLine(title.ifBlank { "ارائه Vexa AI" })
            appendLine("----------------------------------------")
            appendLine(rawMarkdown)
        }
        writeTextArchive(outFile, "presentation_content.txt", content)
        return outFile
    }

    fun createDocx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Document.docx"
    ): File {
        val outFile = File(File(context.cacheDir, "exports"), fileName)
        val docText = buildString {
            appendLine(title.ifBlank { "سند Vexa AI" })
            appendLine("========================================")
            appendLine(content)
        }
        writeTextArchive(outFile, "document_content.txt", docText)
        return outFile
    }

    fun createXlsx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Sheet.xlsx"
    ): File {
        val outFile = File(File(context.cacheDir, "exports"), fileName)
        val csvLike = content.lines()
            .filter { it.isNotBlank() }
            .joinToString("\n") { line ->
                if (line.contains("|")) {
                    line.trim('|').split("|").joinToString(",") { cell ->
                        "\"${cell.trim().replace("\"", "\"\"")}\""
                    }
                } else {
                    "\"${line.trim().replace("\"", "\"\"")}\""
                }
            }
        writeTextArchive(outFile, "sheet1.csv", csvLike)
        return outFile
    }
}
