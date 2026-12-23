package com.mindflow.app.kb

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.zip.ZipInputStream

/**
 * 资料解析与切分，与 PC `src/lib/kb-ingest.ts` + `src/lib/kb-parse.ts` 对齐：
 *
 * - txt / md：UTF-8（去 BOM）后 [cleanText] 归一化；
 * - docx：zip 包内 `word/document.xml`，按 `w:p` 段落抽文本，段落用 `\n` 连接；
 * - pdf：PDFBox-Android（`PDFBoxResourceLoader.init(context)` 后 `PDFTextStripper`），
 *   无文本层时给 warning；
 * - image：不 OCR，text 留空 + warning；
 * - url：HttpURLConnection 抓取，去掉 script / style 等噪声，标签转文本；
 *   失败时保留标题 + 链接并给 warning（语义同 PC 的 CORS 提示）。
 *
 * 切分规则（任务契约）：段落按空行拆分；单段超过 600 字时按 500 字步长切 600 字窗口；
 * 空文本跳过。PC `kb-parse.ts` 的 `chunkText` 默认 700/100，而 PC `note-search.ts`
 * 的 Markdown 分段是 600/500——本实现按任务契约取 600/500，与 note-search 一致。
 */
object KbIngest {

    /** 解析结果：[error] 非空表示彻底失败；[warning] 为可降级提示（如扫描件 PDF）。 */
    data class ExtractResult(
        val text: String,
        val warning: String?,
        val error: String?,
    )

    // ---------------------------------------------------------------- 解析

    fun extract(
        context: Context?,
        kind: String,
        name: String,
        bytes: ByteArray?,
        url: String?,
    ): ExtractResult {
        when (kind) {
            KbSourceKind.IMAGE -> return ExtractResult(
                text = "",
                warning = "图片暂不做文字识别，仅保存原图",
                error = null,
            )

            KbSourceKind.PDF -> return extractPdf(context, bytes)

            KbSourceKind.DOCX -> {
                val data = bytes
                    ?: return ExtractResult("", null, "缺少 Word 文件内容，无法解析")
                return runCatching { extractDocx(data) }
                    .fold(
                        onSuccess = { text ->
                            if (text.isBlank()) {
                                ExtractResult("", "Word 文档中没有可提取的正文", null)
                            } else {
                                ExtractResult(cleanText(text), null, null)
                            }
                        },
                        onFailure = { ExtractResult("", null, failureMessage(it, "Word 解析失败")) },
                    )
            }

            KbSourceKind.URL -> return extractUrl(url, name)

            KbSourceKind.TXT, KbSourceKind.MD, KbSourceKind.TEXT -> {
                val data = bytes ?: return ExtractResult("", null, "缺少文件内容，无法解析")
                val text = String(data, Charsets.UTF_8).removePrefix(BOM)
                return ExtractResult(cleanText(text), null, null)
            }

            else -> return ExtractResult("", null, "不支持的资料类型：$kind")
        }
    }

    /** PDF：PDFBox-Android 抽取；无文本层（扫描件）时降级为 warning。 */
    private fun extractPdf(context: Context?, bytes: ByteArray?): ExtractResult {
        val data = bytes ?: return ExtractResult("", null, "缺少 PDF 文件内容，无法解析")
        val appContext = context
            ?: return ExtractResult("", null, "PDF 解析需要 Android 环境")
        return runCatching {
            // 字体资源需要初始化一次，重复调用无副作用
            PDFBoxResourceLoader.init(appContext)
            PDDocument.load(data).use { document ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val text = stripper.getText(document)
                if (text.isBlank()) {
                    ExtractResult("", "PDF 没有文本层（可能是扫描件），未提取到正文", null)
                } else {
                    ExtractResult(cleanText(text), null, null)
                }
            }
        }.getOrElse { ExtractResult("", null, failureMessage(it, "PDF 解析失败")) }
    }

    /** docx：读 word/document.xml，按 w:p 段落抽文本。 */
    private fun extractDocx(bytes: ByteArray): String {
        val documentXml = readZipEntry(bytes, "word/document.xml")
            ?: return ""
        return docxParagraphs(String(documentXml, Charsets.UTF_8)).joinToString("\n")
    }

    /** url：抓取网页正文；失败保留标题 + 链接（与 PC CORS 降级语义一致）。 */
    private fun extractUrl(url: String?, fallbackTitle: String): ExtractResult {
        val target = url
            ?: return ExtractResult("", null, "缺少网页链接，无法解析")
        val normalized = normalizeUrl(target)
        if (normalized.isEmpty()) {
            return ExtractResult("", null, "缺少网页链接，无法解析")
        }
        return runCatching {
            val connection = (URL(normalized).openConnection() as HttpURLConnection).apply {
                connectTimeout = URL_TIMEOUT_MS
                readTimeout = URL_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("User-Agent", "MindFlow/1.0")
                setRequestProperty("Accept", "text/html,text/plain;q=0.9,*/*;q=0.1")
                useCaches = false
            }
            try {
                val status = connection.responseCode
                if (status !in 200..299) {
                    return@runCatching ExtractResult(
                        "",
                        "网页返回 $status，已保留标题与链接",
                        null,
                    )
                }
                val type = connection.contentType ?: ""
                if (!type.contains("text/html", ignoreCase = true) &&
                    !type.contains("text/plain", ignoreCase = true) &&
                    !type.contains("application/xhtml", ignoreCase = true)
                ) {
                    return@runCatching ExtractResult(
                        "",
                        "该链接不是网页正文（可能是附件或接口），已保留标题与链接",
                        null,
                    )
                }
                val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                extractHtml(html).let { parsed ->
                    if (parsed.text.isBlank()) {
                        ExtractResult("", "没有抓到可读正文，已保留标题与链接", null)
                    } else {
                        ExtractResult(cleanText(parsed.text), null, null)
                    }
                }
            } finally {
                connection.disconnect()
            }
        }.getOrElse { ExtractResult("", null, urlFailureMessage(it)) }
    }

    /** 从 HTML 提取正文（去掉 script / style 等噪声，标签转文本）。 */
    private fun extractHtml(html: String): HtmlText {
        val withoutNoise = NOISE_TAG_REGEX.replace(html, "")
        val title = TITLE_TAG_REGEX.find(withoutNoise)?.groupValues?.get(1)?.trim().orEmpty()
        val body = if (ARTICLE_REGEX.containsMatchIn(withoutNoise)) {
            ARTICLE_REGEX.find(withoutNoise)?.groupValues?.get(1).orEmpty()
        } else if (MAIN_REGEX.containsMatchIn(withoutNoise)) {
            MAIN_REGEX.find(withoutNoise)?.groupValues?.get(1).orEmpty()
        } else {
            withoutNoise
        }
        val text = TAG_REGEX.replace(body, " ").replace(NBSP, " ")
        return HtmlText(title, decodeEntities(text))
    }

    private data class HtmlText(val title: String, val text: String)

    // ---------------------------------------------------------------- 切分

    /**
     * 把一条资料切成检索片段。
     *
     * 空文本直接跳过（返回空列表）；图片 / 扫描件等无正文的资料可用
     * [fallbackChunk] 生成占位片段，与 PC `fallbackChunk` 语义一致。
     */
    fun chunk(source: KbSource): List<KbChunk> {
        val text = source.text ?: ""
        // 与 PC kb-ingest 的 parseAndIndex 一致：正文为空时用标题 / 类型 / 提示做占位片段，
        // 否则图片这类资料在检索里完全不可见。
        val pieces = if (text.trim().isNotEmpty()) {
            chunkText(text)
        } else {
            listOf(fallbackChunk(source.title, source.kind, source.warning))
        }
        return pieces.mapIndexed { index, piece ->
            KbChunk(
                id = "${source.id}:$index",
                kbId = source.kbId,
                sourceId = source.id,
                index = index,
                text = piece,
            )
        }
    }

    /** 图片 / 无法提取正文资料的占位片段（资料标题 + 类型 + 提示）。 */
    fun fallbackChunk(sourceTitle: String, kind: String, warning: String?): String {
        return listOf("资料：$sourceTitle", "类型：${kindLabel(kind)}", warning ?: "")
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * 切分规则（任务契约，与 PC note-search 的 Markdown 分段一致）：
     * 先 [cleanText] 归一化，按空行拆段；单段超过 [size]（600）字时按 [step]（500）字
     * 步长切 600 字窗口（窗口允许重叠）；未超长段落累加进缓冲，缓冲加下一段会
     * 超过 600 字时先落盘；空文本跳过。
     */
    fun chunkText(text: String, size: Int = CHUNK_SIZE, step: Int = CHUNK_STEP): List<String> {
        val normalized = cleanText(text)
        if (normalized.isEmpty()) return emptyList()
        val chunks = ArrayList<String>()
        val buffer = StringBuilder()
        fun flush() {
            val value = buffer.toString().trim()
            if (value.isNotEmpty()) chunks += value
            buffer.clear()
        }
        for (paragraph in normalized.split(PARAGRAPH_GAP)) {
            val value = paragraph.trim()
            if (value.isEmpty()) continue
            if (value.length > size) {
                flush()
                var start = 0
                while (start < value.length) {
                    chunks += value.substring(start, minOf(start + size, value.length)).trim()
                    if (start + size >= value.length) break
                    start += step
                }
                continue
            }
            if (buffer.length + value.length + 1 > size) flush()
            if (buffer.isEmpty()) buffer.append(value) else buffer.append('\n').append(value)
        }
        flush()
        return chunks
    }

    // ---------------------------------------------------------------- 工具

    /** 与 PC `cleanText` 一致：归一换行、去 NUL、清行尾空白、折叠空行。 */
    fun cleanText(value: String): String =
        value
            .replace(Regex("\r\n?"), "\n")
            .replace('\u0000'.toString(), "")
            .replace(Regex("[ \t]+\n"), "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    /** 与 PC `normalizeUrl` 一致：裸域名补 https://。 */
    fun normalizeUrl(input: String): String {
        val value = input.trim()
        if (value.isEmpty()) return ""
        if (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)) {
            return value
        }
        return "https://$value"
    }

    /** 与 PC `titleFromUrl` 一致：取最后一段路径，连字符转空格；失败回退主机名。 */
    fun titleFromUrl(url: String): String {
        return runCatching {
            val parsed = URL(url)
            val last = parsed.path.split('/').filter { it.isNotEmpty() }.lastOrNull()
            if (last != null && last.isNotEmpty()) {
                URLDecoder.decode(last, "UTF-8").replace(Regex("[-_]+"), " ")
            } else {
                parsed.host
            }
        }.getOrElse { url }
    }

    /** 与 PC `kindLabel` 一致。 */
    fun kindLabel(kind: String): String = when (kind) {
        KbSourceKind.IMAGE -> "图片"
        KbSourceKind.PDF -> "PDF"
        KbSourceKind.DOCX -> "Word"
        KbSourceKind.MD -> "Markdown"
        KbSourceKind.URL -> "网页"
        KbSourceKind.TEXT -> "文本"
        else -> "TXT"
    }

    private fun failureMessage(error: Throwable, prefix: String): String =
        (error.message ?: prefix).take(300)

    private fun urlFailureMessage(error: Throwable): String {
        val message = error.message ?: "抓取失败"
        return if (message.contains("timeout", ignoreCase = true)) {
            "抓取超时（${URL_TIMEOUT_MS / 1000} 秒），已保留标题与链接"
        } else {
            "抓取失败（跨域限制或网络不可达），已保留标题与链接"
        }
    }

    private fun readZipEntry(bytes: ByteArray, name: String): ByteArray? {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == name) return zip.readBytes()
            }
        }
        return null
    }

    /**
     * docx 段落抽取：极简 pull 式扫描器（语义等价 XmlPullParser 的
     * START_TAG / TEXT / END_TAG 事件流）。XmlPullParser 本身来自 android.jar，
     * JVM 单测里是 Stub! 实现，无法直接跑；这里用纯 Kotlin 扫描器保证
     * 单测与真机行为一致：进入 w:p 收集文本，w:p 结束落一段。
     */
    private fun docxParagraphs(xml: String): List<String> {
        val paragraphs = ArrayList<String>()
        val current = StringBuilder()
        var paragraphDepth = 0
        var i = 0
        while (i < xml.length) {
            val open = xml.indexOf('<', i)
            if (open < 0) {
                if (paragraphDepth > 0) current.append(xml, i, xml.length)
                break
            }
            if (open > i && paragraphDepth > 0) current.append(xml, i, open)
            val close = xml.indexOf('>', open)
            if (close < 0) break
            val raw = xml.substring(open + 1, close)
            val selfClosing = raw.endsWith('/')
            val body = if (selfClosing) raw.dropLast(1) else raw
            val closing = body.startsWith('/')
            val name = body.removePrefix("/").substringBefore(' ').let { tag ->
                val cut = tag.indexOf(':')
                if (cut >= 0) tag.substring(cut + 1) else tag
            }
            when {
                name.equals("p", ignoreCase = true) -> {
                    if (closing) {
                        paragraphDepth--
                        if (paragraphDepth == 0) {
                            val value = current.toString().trim()
                            if (value.isNotEmpty()) paragraphs += value
                            current.clear()
                        }
                    } else if (!selfClosing) {
                        if (paragraphDepth == 0) current.clear()
                        paragraphDepth++
                    }
                    // 自闭合 <w:p/> 是空段落，不产生文本
                }

                // 换行 / 制表符按文本近似处理
                name.equals("br", ignoreCase = true) -> {
                    if (paragraphDepth > 0) current.append('\n')
                }

                name.equals("tab", ignoreCase = true) -> {
                    if (paragraphDepth > 0) current.append('\t')
                }

                name.equals("cr", ignoreCase = true) -> {
                    if (paragraphDepth > 0) current.append('\n')
                }

                // 处理指令 / 注释（<?xml ?>、<!-- -->）不参与正文
                name.startsWith("?") || name.startsWith("!") -> Unit
            }
            i = close + 1
        }
        return paragraphs
    }

    /** 常见 HTML 实体解码（PC 走 DOMParser，这里覆盖正文常见集合）。 */
    private fun decodeEntities(text: String): String {
        if (!text.contains('&')) return text
        return ENTITY_REGEX.replace(text) { match ->
            when (match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> match.value
            }
        }
    }

    private const val BOM = "\uFEFF"
    private const val CHUNK_SIZE = 600
    private const val CHUNK_STEP = 500
    private const val URL_TIMEOUT_MS = 12_000

    private val PARAGRAPH_GAP = Regex("\n{2,}")
    private val NOISE_TAG_REGEX =
        Regex("<(script|style|noscript|svg|iframe|nav|header|footer|aside|form|button)\\b[^>]*>[\\s\\S]*?</\\s*\\1\\s*>", RegexOption.IGNORE_CASE)
    private val TITLE_TAG_REGEX = Regex("<title\\b[^>]*>([\\s\\S]*?)</title\\s*>", RegexOption.IGNORE_CASE)
    private val ARTICLE_REGEX = Regex("<article\\b[^>]*>([\\s\\S]*?)</article\\s*>", RegexOption.IGNORE_CASE)
    private val MAIN_REGEX = Regex("<main\\b[^>]*>([\\s\\S]*?)</main\\s*>", RegexOption.IGNORE_CASE)
    private val TAG_REGEX = Regex("<[^>]*>")
    private val NBSP = "\u00A0"
    private val ENTITY_REGEX = Regex("&(#?[a-zA-Z0-9]+);")
}
