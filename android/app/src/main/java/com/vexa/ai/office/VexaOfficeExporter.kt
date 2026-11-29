package com.vexa.ai.office

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object VexaOfficeExporter {

    private fun escapeXml(s: String): String = s
        .replace("&", "&")
        .replace("<", "<")
        .replace(">", ">")
        .replace("\"", """)
        .replace("'", "'")

    private fun writeZipEntries(outFile: File, entries: Map<String, String>) {
        FileOutputStream(outFile).use { fos ->
            ZipOutputStream(fos).use { zos ->
                for ((path, content) in entries) {
                    zos.putNextEntry(ZipEntry(path))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل"))
    }

    fun createPptx(
        context: Context,
        title: String,
        rawMarkdown: String,
        fileName: String = "Vexa_Presentation.pptx"
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(outDir, fileName)

        val blocks = rawMarkdown
            .split(Regex("(?=###\\s*اسلاید|###\\s*Slide)", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(rawMarkdown) }

        val slides = blocks.take(12).mapIndexed { idx, block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            val heading = lines.firstOrNull()
                ?.replace(Regex("^#+\\s*"), "")
                ?.ifBlank { "اسلاید ${idx + 1}" }
                ?: "اسلاید ${idx + 1}"
            val bullets = lines.drop(1)
                .map { it.replace(Regex("^[-*•]+\\s*"), "").replace("**", "").trim() }
                .filter { it.isNotBlank() }
                .take(6)
            Pair(heading, bullets)
        }

        val entries = linkedMapOf<String, String>()
        entries["[Content_Types].xml"] = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
            append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
            append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
            append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>")
            append("<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>")
            slides.indices.forEach { i ->
                val n = i + 1
                append("<Override PartName=\"/ppt/slides/slide")
                append(n)
                append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>")
            }
            append("</Types>")
        }

        entries["_rels/.rels"] = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>" +
            "</Relationships>"

        entries["ppt/slideLayouts/slideLayout1.xml"] = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
            "<p:sldLayout xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" type=\"blank\">" +
            "<p:cSld name=\"Blank\"><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>" +
            "</p:sldLayout>"

        entries["ppt/presentation.xml"] = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<p:presentation xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">")
            append("<p:sldIdLst>")
            slides.indices.forEach { i ->
                append("<p:sldId id=\"")
                append(256 + i)
                append("\" r:id=\"rId")
                append(i + 1)
                append("\"/>")
            }
            append("</p:sldIdLst>")
            append("<p:sldSz cx=\"12192000\" cy=\"6858000\" type=\"screen16x9\"/>")
            append("</p:presentation>")
        }

        entries["ppt/_rels/presentation.xml.rels"] = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            slides.indices.forEach { i ->
                val n = i + 1
                append("<Relationship Id=\"rId")
                append(n)
                append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide")
                append(n)
                append(".xml\"/>")
            }
            append("</Relationships>")
        }

        slides.forEachIndexed { idx, pair ->
            val slideNum = idx + 1
            val headingText = pair.first
            val bulletsList = pair.second

            val bulletXml = buildString {
                bulletsList.forEachIndexed { bIdx, bText ->
                    val yPos = 1900000 + bIdx * 620000
                    append("<p:sp><p:nvSpPr><p:cNvPr id=\"")
                    append(bIdx + 3)
                    append("\" name=\"Bullet ")
                    append(bIdx)
                    append("\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"900000\" y=\"")
                    append(yPos)
                    append("\"/><a:ext cx=\"10400000\" cy=\"560000\"/></a:xfrm></p:spPr><p:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/><a:p><a:pPr algn=\"r\" rtl=\"1\"/><a:r><a:rPr lang=\"fa-IR\" sz=\"2000\" dirty=\"0\"/><a:t>• ")
                    append(escapeXml(bText))
                    append("</a:t></a:r></a:p></p:txBody></p:sp>")
                }
            }

            entries["ppt/slides/slide$slideNum.xml"] = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<p:sld xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                "<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>" +
                "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Title\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>" +
                "<p:spPr><a:xfrm><a:off x=\"900000\" y=\"600000\"/><a:ext cx=\"10400000\" cy=\"950000\"/></a:xfrm></p:spPr>" +
                "<p:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/><a:p><a:pPr algn=\"r\" rtl=\"1\"/><a:r><a:rPr lang=\"fa-IR\" sz=\"3200\" b=\"1\" dirty=\"0\"/><a:t>" +
                escapeXml(headingText) +
                "</a:t></a:r></a:p></p:txBody></p:sp>" +
                bulletXml +
                "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"

            entries["ppt/slides/_rels/slide$slideNum.xml.rels"] = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                "</Relationships>"
        }

        writeZipEntries(outFile, entries)
        return outFile
    }

    fun createDocx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Document.docx"
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(outDir, fileName)

        val paragraphsXml = buildString {
            content.lines().filter { it.isNotBlank() }.forEach { line ->
                val clean = line.replace(Regex("^#+\\s*"), "").replace("**", "").trim()
                val isHeading = line.trim().startsWith("#")
                val size = if (isHeading) "30" else "24"
                val bold = if (isHeading) "<w:b/>" else ""
                append("<w:p><w:pPr><w:bidi/></w:pPr><w:r><w:rPr><w:rtl/>")
                append(bold)
                append("<w:sz w:val=\"")
                append(size)
                append("\"/><w:szCs w:val=\"")
                append(size)
                append("\"/></w:rPr><w:t xml:space=\"preserve\">")
                append(escapeXml(clean))
                append("</w:t></w:r></w:p>")
            }
        }

        val entries = mapOf(
            "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                "</Types>",
            "_rels/.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                "</Relationships>",
            "word/document.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">" +
                "<w:body>" + paragraphsXml + "</w:body></w:document>"
        )

        writeZipEntries(outFile, entries)
        return outFile
    }

    fun createXlsx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Sheet.xlsx"
    ): File {
        val outDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val outFile = File(outDir, fileName)

        val rows = content.lines()
            .map { it.trim() }
            .filter { it.startsWith("|") && !it.contains("---") }
            .map { row ->
                row.trim('|').split("|").map { cell -> cell.trim() }
            }
            .ifEmpty {
                content.lines().filter { it.isNotBlank() }.take(30).map { listOf(it.trim()) }
            }

        val sheetRowsXml = buildString {
            rows.forEachIndexed { rIdx, cols ->
                val rowNum = rIdx + 1
                append("<row r=\"")
                append(rowNum)
                append("\">")
                cols.forEachIndexed { cIdx, valText ->
                    val colLetter = ('A' + (cIdx % 26)).toString()
                    append("<c r=\"")
                    append(colLetter)
                    append(rowNum)
                    append("\" t=\"inlineStr\"><is><t>")
                    append(escapeXml(valText))
                    append("</t></is></c>")
                }
                append("</row>")
            }
        }

        val safeSheetName = escapeXml(title.take(28).ifBlank { "Sheet1" })

        val entries = mapOf(
            "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                "</Types>",
            "_rels/.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                "</Relationships>",
            "xl/workbook.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                "<sheets><sheet name=\"" + safeSheetName + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                "</Relationships>",
            "xl/worksheets/sheet1.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                "<sheetData>" + sheetRowsXml + "</sheetData></worksheet>"
        )

        writeZipEntries(outFile, entries)
        return outFile
    }
}
