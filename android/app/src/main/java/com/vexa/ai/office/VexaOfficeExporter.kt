package com.vexa.ai.office

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object VexaOfficeExporter {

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

        val contentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
              <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
              <Override PartName="/ppt/slides/slide1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>
            </Types>
        """.trimIndent()

        val rootRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
            </Relationships>
        """.trimIndent()

        val slideLayout = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank">
              <p:cSld name="Blank"><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
            </p:sldLayout>
        """.trimIndent()

        val presentationXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
              <p:sldSz cx="12192000" cy="6858000" type="screen16x9"/>
            </p:presentation>
        """.trimIndent()

        val presentationRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
            </Relationships>
        """.trimIndent()

        val slide1Xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <p:cSld>
                <p:spTree>
                  <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                  <p:grpSpPr/>
                  <p:sp>
                    <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                    <p:spPr><a:xfrm><a:off x="900000" y="600000"/><a:ext cx="10400000" cy="900000"/></a:xfrm></p:spPr>
                    <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/><a:p><a:pPr algn="r" rtl="1"/><a:r><a:rPr lang="fa-IR" sz="3000" b="1" dirty="0"/><a:t>$safeTitle</a:t></a:r></a:p></p:txBody>
                  </p:sp>
                  <p:sp>
                    <p:nvSpPr><p:cNvPr id="3" name="Body"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
                    <p:spPr><a:xfrm><a:off x="900000" y="1700000"/><a:ext cx="10400000" cy="4200000"/></a:xfrm></p:spPr>
                    <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/><a:p><a:pPr algn="r" rtl="1"/><a:r><a:rPr lang="fa-IR" sz="1800" dirty="0"/><a:t>$safeBody</a:t></a:r></a:p></p:txBody>
                  </p:sp>
                </p:spTree>
              </p:cSld>
              <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
            </p:sld>
        """.trimIndent()

        val slide1Rels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
            </Relationships>
        """.trimIndent()

        val entries = mapOf(
            "[Content_Types].xml" to contentTypes,
            "_rels/.rels" to rootRels,
            "ppt/slideLayouts/slideLayout1.xml" to slideLayout,
            "ppt/presentation.xml" to presentationXml,
            "ppt/_rels/presentation.xml.rels" to presentationRels,
            "ppt/slides/slide1.xml" to slide1Xml,
            "ppt/slides/_rels/slide1.xml.rels" to slide1Rels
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

        val bodyBuilder = StringBuilder()
        content.lines().filter { it.isNotBlank() }.take(80).forEach { line ->
            val safeLine = escapeXml(line.trim())
            bodyBuilder.append("<w:p><w:pPr><w:bidi/></w:pPr><w:r><w:rPr><w:rtl/></w:rPr><w:t xml:space=\"preserve\">")
            bodyBuilder.append(safeLine)
            bodyBuilder.append("</w:t></w:r></w:p>")
        }

        val docContentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>
        """.trimIndent()

        val docRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            </Relationships>
        """.trimIndent()

        val wordDoc = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>$bodyBuilder</w:body>
            </w:document>
        """.trimIndent()

        val entries = mapOf(
            "[Content_Types].xml" to docContentTypes,
            "_rels/.rels" to docRels,
            "word/document.xml" to wordDoc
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
                rowsBuilder.append("<row r=\"")
                rowsBuilder.append(rowNum)
                rowsBuilder.append("\">")
                cells.forEachIndexed { cIdx, cellText ->
                    val colChar = ('A' + (cIdx % 26)).toString()
                    rowsBuilder.append("<c r=\"")
                    rowsBuilder.append(colChar)
                    rowsBuilder.append(rowNum)
                    rowsBuilder.append("\" t=\"inlineStr\"><is><t>")
                    rowsBuilder.append(escapeXml(cellText))
                    rowsBuilder.append("</t></is></c>")
                }
                rowsBuilder.append("</row>")
            }
        }

        val safeSheet = escapeXml(title.take(25).ifBlank { "Sheet1" })

        val sheetContentTypes = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
              <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            </Types>
        """.trimIndent()

        val sheetRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
        """.trimIndent()

        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets><sheet name="$safeSheet" sheetId="1" r:id="rId1"/></sheets>
            </workbook>
        """.trimIndent()

        val workbookRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            </Relationships>
        """.trimIndent()

        val sheet1Xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>$rowsBuilder</sheetData>
            </worksheet>
        """.trimIndent()

        val entries = mapOf(
            "[Content_Types].xml" to sheetContentTypes,
            "_rels/.rels" to sheetRels,
            "xl/workbook.xml" to workbookXml,
            "xl/_rels/workbook.xml.rels" to workbookRels,
            "xl/worksheets/sheet1.xml" to sheet1Xml
        )

        writeZip(file, entries)
        return file
    }
}
