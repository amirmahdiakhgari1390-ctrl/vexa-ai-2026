package com.vexa.ai.office

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object VexaOfficeExporter {

    private val lt = "\u003c"
    private val gt = "\u003e"
    private val q = "\""

    private fun xmlTag(name: String, attrs: String = "", body: String = "", selfClosing: Boolean = false): String {
        val a = if (attrs.isEmpty()) "" else " $attrs"
        return if (selfClosing) {
            "$lt$name$a/$gt"
        } else {
            "$lt$name$a$gt$body$lt/$name$gt"
        }
    }

    private fun xmlHeader(): String =
        "$lt?xml version=${q}1.0${q} encoding=${q}UTF-8${q} standalone=${q}yes${q}?$gt"

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&")
                '<' -> sb.append("<")
                '>' -> sb.append(">")
                '"' -> sb.append(""")
                '\'' -> sb.append("'")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun writeZip(outFile: File, files: Map<String, String>) {
        FileOutputStream(outFile).use { fos ->
            ZipOutputStream(fos).use { zos ->
                for ((name, text) in files) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(text.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
        }
    }

    fun shareFile(context: Context, file: File, mimeType: String) {
        val authority = context.packageName + ".fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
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
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        val safeTitle = escapeXml(title.ifBlank { "ارائه Vexa AI" })
        val safeBody = escapeXml(rawMarkdown.take(3500))

        val ctBody =
            xmlTag("Default", "Extension=${q}rels${q} ContentType=${q}application/vnd.openxmlformats-package.relationships+xml${q}", selfClosing = true) +
            xmlTag("Default", "Extension=${q}xml${q} ContentType=${q}application/xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/ppt/presentation.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/ppt/slideLayouts/slideLayout1.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/ppt/slides/slide1.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.presentationml.slide+xml${q}", selfClosing = true)

        val relBody = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument${q} Target=${q}ppt/presentation.xml${q}",
            selfClosing = true
        )

        val slideLayoutBody = xmlTag(
            "p:cSld",
            "name=${q}Blank${q}",
            xmlTag("p:spTree", "", xmlTag("p:nvGrpSpPr", "", xmlTag("p:cNvPr", "id=${q}1${q} name=${q}${q}", selfClosing = true)) + xmlTag("p:grpSpPr", "", "", selfClosing = true))
        )

        val presBody =
            xmlTag("p:sldIdLst", "", xmlTag("p:sldId", "id=${q}256${q} r:id=${q}rId1${q}", selfClosing = true)) +
            xmlTag("p:sldSz", "cx=${q}12192000${q} cy=${q}6858000${q} type=${q}screen16x9${q}", selfClosing = true)

        val presRelsBody = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide${q} Target=${q}slides/slide1.xml${q}",
            selfClosing = true
        )

        val titleRun = xmlTag("a:r", "", xmlTag("a:rPr", "lang=${q}fa-IR${q} sz=${q}3000${q} b=${q}1${q} dirty=${q}0${q}", selfClosing = true) + xmlTag("a:t", "", safeTitle))
        val bodyRun = xmlTag("a:r", "", xmlTag("a:rPr", "lang=${q}fa-IR${q} sz=${q}1800${q} dirty=${q}0${q}", selfClosing = true) + xmlTag("a:t", "", safeBody))
        val pPrRtl = xmlTag("a:pPr", "algn=${q}r${q} rtl=${q}1${q}", selfClosing = true)

        val spTitle = xmlTag(
            "p:sp",
            "",
            xmlTag("p:nvSpPr", "", xmlTag("p:cNvPr", "id=${q}2${q} name=${q}Title${q}", selfClosing = true)) +
                xmlTag("p:spPr", "", xmlTag("a:xfrm", "", xmlTag("a:off", "x=${q}900000${q} y=${q}600000${q}", selfClosing = true) + xmlTag("a:ext", "cx=${q}10400000${q} cy=${q}900000${q}", selfClosing = true))) +
                xmlTag("p:txBody", "", xmlTag("a:bodyPr", "wrap=${q}square${q}", selfClosing = true) + xmlTag("a:lstStyle", "", "", selfClosing = true) + xmlTag("a:p", "", pPrRtl + titleRun))
        )

        val spBody = xmlTag(
            "p:sp",
            "",
            xmlTag("p:nvSpPr", "", xmlTag("p:cNvPr", "id=${q}3${q} name=${q}Body${q}", selfClosing = true)) +
                xmlTag("p:spPr", "", xmlTag("a:xfrm", "", xmlTag("a:off", "x=${q}900000${q} y=${q}1700000${q}", selfClosing = true) + xmlTag("a:ext", "cx=${q}10400000${q} cy=${q}4200000${q}", selfClosing = true))) +
                xmlTag("p:txBody", "", xmlTag("a:bodyPr", "wrap=${q}square${q}", selfClosing = true) + xmlTag("a:lstStyle", "", "", selfClosing = true) + xmlTag("a:p", "", pPrRtl + bodyRun))
        )

        val spTree = xmlTag(
            "p:spTree",
            "",
            xmlTag("p:nvGrpSpPr", "", xmlTag("p:cNvPr", "id=${q}1${q} name=${q}${q}", selfClosing = true)) +
                xmlTag("p:grpSpPr", "", "", selfClosing = true) +
                spTitle +
                spBody
        )

        val slide1Body = xmlTag("p:cSld", "", spTree) + xmlTag("p:clrMapOvr", "", xmlTag("a:masterClrMapping", "", "", selfClosing = true))
        val slide1RelsBody = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout${q} Target=${q}../slideLayouts/slideLayout1.xml${q}",
            selfClosing = true
        )

        val entries = mapOf(
            "[Content_Types].xml" to xmlHeader() + xmlTag("Types", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/content-types${q}", ctBody),
            "_rels/.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", relBody),
            "ppt/slideLayouts/slideLayout1.xml" to xmlHeader() + xmlTag("p:sldLayout", "xmlns:a=${q}http://schemas.openxmlformats.org/drawingml/2006/main${q} xmlns:p=${q}http://schemas.openxmlformats.org/presentationml/2006/main${q} type=${q}blank${q}", slideLayoutBody),
            "ppt/presentation.xml" to xmlHeader() + xmlTag("p:presentation", "xmlns:a=${q}http://schemas.openxmlformats.org/drawingml/2006/main${q} xmlns:p=${q}http://schemas.openxmlformats.org/presentationml/2006/main${q} xmlns:r=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships${q}", presBody),
            "ppt/_rels/presentation.xml.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", presRelsBody),
            "ppt/slides/slide1.xml" to xmlHeader() + xmlTag("p:sld", "xmlns:a=${q}http://schemas.openxmlformats.org/drawingml/2006/main${q} xmlns:p=${q}http://schemas.openxmlformats.org/presentationml/2006/main${q} xmlns:r=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships${q}", slide1Body),
            "ppt/slides/_rels/slide1.xml.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", slide1RelsBody)
        )

        writeZip(file, entries)
        return file
    }

    fun createDocx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Document.docx"
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)

        val paragraphs = StringBuilder()
        content.lines().filter { it.isNotBlank() }.take(80).forEach { line ->
            val safeLine = escapeXml(line.trim())
            val pPr = xmlTag("w:pPr", "", xmlTag("w:bidi", "", "", selfClosing = true))
            val rPr = xmlTag("w:rPr", "", xmlTag("w:rtl", "", "", selfClosing = true))
            val tNode = xmlTag("w:t", "xml:space=${q}preserve${q}", safeLine)
            paragraphs.append(xmlTag("w:p", "", pPr + xmlTag("w:r", "", rPr + tNode)))
        }

        val ctBody =
            xmlTag("Default", "Extension=${q}rels${q} ContentType=${q}application/vnd.openxmlformats-package.relationships+xml${q}", selfClosing = true) +
            xmlTag("Default", "Extension=${q}xml${q} ContentType=${q}application/xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/word/document.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml${q}", selfClosing = true)

        val relBody = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument${q} Target=${q}word/document.xml${q}",
            selfClosing = true
        )

        val docBody = xmlTag("w:body", "", paragraphs.toString())

        val entries = mapOf(
            "[Content_Types].xml" to xmlHeader() + xmlTag("Types", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/content-types${q}", ctBody),
            "_rels/.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", relBody),
            "word/document.xml" to xmlHeader() + xmlTag("w:document", "xmlns:w=${q}http://schemas.openxmlformats.org/wordprocessingml/2006/main${q}", docBody)
        )

        writeZip(file, entries)
        return file
    }

    fun createXlsx(
        context: Context,
        title: String,
        content: String,
        fileName: String = "Vexa_Sheet.xlsx"
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)

        val rowsBuilder = StringBuilder()
        val lines = content.lines().filter { it.isNotBlank() }.take(40)
        lines.forEachIndexed { rIdx, line ->
            val rowNum = rIdx + 1
            val cells = if (line.contains("|")) {
                line.trim('|').split("|").map { it.trim() }.filter { !it.matches(Regex("^-+$")) }
            } else {
                listOf(line.trim())
            }
            if (cells.isNotEmpty()) {
                val rowCells = StringBuilder()
                cells.forEachIndexed { cIdx, cellText ->
                    val colChar = ('A' + (cIdx % 26)).toString()
                    val ref = "$colChar$rowNum"
                    val isNode = xmlTag("is", "", xmlTag("t", "", escapeXml(cellText)))
                    rowCells.append(xmlTag("c", "r=${q}$ref${q} t=${q}inlineStr${q}", isNode))
                }
                rowsBuilder.append(xmlTag("row", "r=${q}$rowNum${q}", rowCells.toString()))
            }
        }

        val safeSheet = escapeXml(title.take(25).ifBlank { "Sheet1" })

        val ctBody =
            xmlTag("Default", "Extension=${q}rels${q} ContentType=${q}application/vnd.openxmlformats-package.relationships+xml${q}", selfClosing = true) +
            xmlTag("Default", "Extension=${q}xml${q} ContentType=${q}application/xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/xl/workbook.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml${q}", selfClosing = true) +
            xmlTag("Override", "PartName=${q}/xl/worksheets/sheet1.xml${q} ContentType=${q}application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml${q}", selfClosing = true)

        val rootRel = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument${q} Target=${q}xl/workbook.xml${q}",
            selfClosing = true
        )

        val wbBody = xmlTag(
            "sheets",
            "",
            xmlTag("sheet", "name=${q}$safeSheet${q} sheetId=${q}1${q} r:id=${q}rId1${q}", selfClosing = true)
        )

        val wbRel = xmlTag(
            "Relationship",
            "Id=${q}rId1${q} Type=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet${q} Target=${q}worksheets/sheet1.xml${q}",
            selfClosing = true
        )

        val sheetBody = xmlTag("sheetData", "", rowsBuilder.toString())

        val entries = mapOf(
            "[Content_Types].xml" to xmlHeader() + xmlTag("Types", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/content-types${q}", ctBody),
            "_rels/.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", rootRel),
            "xl/workbook.xml" to xmlHeader() + xmlTag("workbook", "xmlns=${q}http://schemas.openxmlformats.org/spreadsheetml/2006/main${q} xmlns:r=${q}http://schemas.openxmlformats.org/officeDocument/2006/relationships${q}", wbBody),
            "xl/_rels/workbook.xml.rels" to xmlHeader() + xmlTag("Relationships", "xmlns=${q}http://schemas.openxmlformats.org/package/2006/relationships${q}", wbRel),
            "xl/worksheets/sheet1.xml" to xmlHeader() + xmlTag("worksheet", "xmlns=${q}http://schemas.openxmlformats.org/spreadsheetml/2006/main${q}", sheetBody)
        )

        writeZip(file, entries)
        return file
    }
}
