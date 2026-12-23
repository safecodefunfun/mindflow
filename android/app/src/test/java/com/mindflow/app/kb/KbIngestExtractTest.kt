package com.mindflow.app.kb

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 解析抽取：txt / md（去 BOM）、docx（ZipOutputStream 造最小 docx）、
 * image（无 OCR warning）、pdf / url 缺输入时的错误文案。
 *
 * JVM 单测无法跑 PDFBox-Android（依赖 Android Context 资源），
 * PDF 的真实抽取留给真机验证；这里覆盖错误路径。
 */
class KbIngestExtractTest {

    private val context: Context? = null

    @Test
    fun txtStripsBomAndNormalizes() {
        val result = KbIngest.extract(
            context,
            KbSourceKind.TXT,
            "a.txt",
            "﻿正文第一行\r\n第二行".toByteArray(Charsets.UTF_8),
            null,
        )
        assertNull(result.error)
        assertNull(result.warning)
        assertEquals("正文第一行\n第二行", result.text)
    }

    @Test
    fun markdownUsesUtf8() {
        val result = KbIngest.extract(
            context,
            KbSourceKind.MD,
            "note.md",
            "# 标题\n\n正文 **加粗** 与中文".toByteArray(Charsets.UTF_8),
            null,
        )
        assertEquals("# 标题\n\n正文 **加粗** 与中文", result.text)
    }

    @Test
    fun docxExtractsParagraphs() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p><w:r><w:t>第一段</w:t></w:r></w:p>
                <w:p><w:r><w:t>第二段</w:t><w:tab/><w:t>制表</w:t></w:r></w:p>
                <w:p><w:r><w:t xml:space="preserve">  前后空格  </w:t></w:r></w:p>
                <w:tbl>
                  <w:tr><w:tc><w:p><w:r><w:t>表格里的文字</w:t></w:r></w:p></w:tc></w:tr>
                </w:tbl>
                <w:p/>
              </w:body>
            </w:document>
        """.trimIndent()
        val result = KbIngest.extract(
            context,
            KbSourceKind.DOCX,
            "doc.docx",
            docxOf(xml),
            null,
        )
        assertNull(result.error)
        assertEquals("第一段\n第二段\t制表\n前后空格\n表格里的文字", result.text)
    }

    @Test
    fun docxWithoutDocumentXmlFailsSoftly() {
        val result = KbIngest.extract(
            context,
            KbSourceKind.DOCX,
            "empty.docx",
            zipOf("[Content_Types].xml" to "<types/>"),
            null,
        )
        assertNull(result.error)
        assertNotNull(result.warning)
        assertTrue(result.warning!!.contains("Word"))
        assertTrue(result.text.isEmpty())
    }

    @Test
    fun imageKeepsNoTextWithWarning() {
        val result = KbIngest.extract(
            context,
            KbSourceKind.IMAGE,
            "photo.png",
            byteArrayOf(1, 2, 3),
            null,
        )
        assertEquals("", result.text)
        assertNull(result.error)
        assertEquals("图片暂不做文字识别，仅保存原图", result.warning)
    }

    @Test
    fun pdfWithoutBytesReportsError() {
        val result = KbIngest.extract(context, KbSourceKind.PDF, "a.pdf", null, null)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("PDF"))
    }

    @Test
    fun urlWithoutLinkReportsError() {
        val result = KbIngest.extract(context, KbSourceKind.URL, "标题", null, null)
        assertNotNull(result.error)
        assertTrue(result.error!!.contains("网页链接"))
    }

    @Test
    fun normalizeUrlAndTitleFromUrlMatchPc() {
        assertEquals("https://example.com/a/b", KbIngest.normalizeUrl("example.com/a/b"))
        assertEquals("http://x.io", KbIngest.normalizeUrl("http://x.io"))
        assertEquals("", KbIngest.normalizeUrl("  "))
        assertEquals("release notes", KbIngest.titleFromUrl("https://example.com/docs/release-notes"))
        assertEquals("example.com", KbIngest.titleFromUrl("https://example.com"))
        // PC `titleFromUrl` 在 new URL() 抛错时原样返回输入
        assertEquals("not a url at all", KbIngest.titleFromUrl("not a url at all"))
    }

    @Test
    fun kindLabelMatchesPc() {
        assertEquals("图片", KbIngest.kindLabel(KbSourceKind.IMAGE))
        assertEquals("PDF", KbIngest.kindLabel(KbSourceKind.PDF))
        assertEquals("Word", KbIngest.kindLabel(KbSourceKind.DOCX))
        assertEquals("Markdown", KbIngest.kindLabel(KbSourceKind.MD))
        assertEquals("网页", KbIngest.kindLabel(KbSourceKind.URL))
        assertEquals("文本", KbIngest.kindLabel(KbSourceKind.TEXT))
        assertEquals("TXT", KbIngest.kindLabel(KbSourceKind.TXT))
    }

    // ---------------------------------------------------------------- helpers

    private fun docxOf(documentXml: String): ByteArray = zipOf("word/document.xml" to documentXml)

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
