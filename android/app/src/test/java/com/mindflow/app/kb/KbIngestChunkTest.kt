package com.mindflow.app.kb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 切分边界（与任务契约：600 字上限、超长段落每 500 字切 600 字、空文本跳过）。
 */
class KbIngestChunkTest {

    @Test
    fun emptyTextIsSkipped() {
        assertTrue(KbIngest.chunkText("").isEmpty())
        assertTrue(KbIngest.chunkText("   \n\n  ").isEmpty())
    }

    @Test
    fun exactlySixHundredCharsIsOneChunk() {
        val text = "字".repeat(600)
        val chunks = KbIngest.chunkText(text)
        assertEquals(1, chunks.size)
        assertEquals(600, chunks[0].length)
    }

    @Test
    fun overSixHundredSlicesWithFiveHundredStep() {
        val text = "字".repeat(601)
        val chunks = KbIngest.chunkText(text)
        // 步长 500：第 1 段 [0,600)，第 2 段 [500,601)——窗口允许重叠
        assertEquals(2, chunks.size)
        assertEquals(600, chunks[0].length)
        assertEquals(101, chunks[1].length)
        assertEquals(text.substring(0, 600), chunks[0])
        assertEquals(text.substring(500), chunks[1])
    }

    @Test
    fun longParagraphSlicesSixHundredWindows() {
        val text = "字".repeat(1300)
        val chunks = KbIngest.chunkText(text)
        assertEquals(listOf(600, 600, 300), chunks.map { it.length })
    }

    @Test
    fun paragraphsAccumulateUntilSixHundred() {
        val first = "a".repeat(400)
        val second = "b".repeat(300)
        val chunks = KbIngest.chunkText("$first\n\n$second")
        assertEquals(2, chunks.size)
        assertEquals(first, chunks[0])
        assertEquals(second, chunks[1])
    }

    @Test
    fun bufferFlushesWhenNextParagraphWouldOverflow() {
        val first = "a".repeat(400)
        val second = "b".repeat(250)
        // 400 + 250 + 1 > 600，下一段先进缓冲前先落盘
        val chunks = KbIngest.chunkText("$first\n\n$second")
        assertEquals(2, chunks.size)
        assertEquals(first, chunks[0])
        assertEquals(second, chunks[1])
    }

    @Test
    fun smallParagraphsStayInOneChunk() {
        val chunks = KbIngest.chunkText("第一段\n\n第二段\n\n第三段")
        assertEquals(1, chunks.size)
        assertEquals("第一段\n第二段\n第三段", chunks[0])
    }

    @Test
    fun cleanTextNormalizesLineBreaksAndBlanks() {
        assertEquals("a\nb", KbIngest.cleanText("a\r\nb"))
        assertEquals("a\nb", KbIngest.cleanText("a\rb"))
        assertEquals("ab", KbIngest.cleanText("a\u0000b"))
        assertEquals("a\nb", KbIngest.cleanText("a \t\nb"))
        assertEquals("a\n\nb", KbIngest.cleanText("a\n\n\n\nb"))
        assertEquals("a b", KbIngest.cleanText("  a b  "))
    }

    @Test
    fun emptyTextFallsBackToTitleChunk() {
        val source = KbSource(
            id = "src1",
            kbId = "default",
            title = "空资料",
            kind = KbSourceKind.TEXT,
            source = "粘贴文本",
            tags = emptyList(),
            createdAt = 1L,
            updatedAt = 1L,
            status = KbSourceStatus.DONE,
            text = "   ",
        )
        // 与 PC kb-ingest 一致：正文为空时用标题 / 类型做占位片段
        val chunks = KbIngest.chunk(source)
        assertEquals(1, chunks.size)
        assertEquals("src1:0", chunks[0].id)
        assertTrue(chunks[0].text.contains("空资料"))
    }

    @Test
    fun chunkIdsFollowSourceAndIndex() {
        val source = KbSource(
            id = "src2",
            kbId = "default",
            title = "两份资料",
            kind = KbSourceKind.TXT,
            source = "本地文件 · a.txt",
            tags = listOf("t1"),
            createdAt = 1L,
            updatedAt = 1L,
            status = KbSourceStatus.DONE,
            text = "第一段\n\n第二段",
        )
        // kb-parse 的 buffer 合并语义：两个短段落合成一段
        val chunks = KbIngest.chunk(source)
        assertEquals(1, chunks.size)
        assertEquals("src2:0", chunks[0].id)
        assertEquals("default", chunks[0].kbId)
        assertEquals("src2", chunks[0].sourceId)
        assertEquals(0, chunks[0].index)
        assertEquals("第一段\n第二段", chunks[0].text)
    }

    @Test
    fun fallbackChunkListsTitleKindAndWarning() {
        val chunk = KbIngest.fallbackChunk("扫描件", KbSourceKind.PDF, "PDF 没有文本层（可能是扫描件），未提取到正文")
        assertEquals("资料：扫描件", chunk.lineSequence().first())
        assertEquals("类型：PDF", chunk.lineSequence().elementAt(1))
        assertTrue(chunk.contains("PDF 没有文本层"))
    }
}
