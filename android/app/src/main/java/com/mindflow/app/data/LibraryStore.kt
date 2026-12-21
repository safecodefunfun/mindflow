package com.mindflow.app.data

import android.content.Context
import android.util.AtomicFile
import com.mindflow.core.model.Library
import java.io.File
import java.util.concurrent.Executors

/**
 * 本地库存储。
 *
 * 选择 JSON 文件而不是 Room / DataStore：
 * - 库本身是页面 / 块树，读写的是一整份文档，不是高频结构化查询；
 * - PC 端的 `.mindflow.json` 导出格式就是 v4 JSON，直接复用同一份契约，
 *   后续接 `/sync-api` 时不需要再做 Room 实体到同步载荷的映射；
 * - 体量在 KB 级，整体写入足够快，且能保留 `currentDocId / lastOpenedAt` 等库级状态。
 *
 * 可靠性：
 * - `AtomicFile` 保证写入中断时旧文件仍然完整；
 * - 每次写新版本前把上一版复制到 `library.backup.json`，对应 PC 的
 *   `mindflow.library.v3.backup`；
 * - 单线程串行写入，避免连续输入时多个快照交错。
 */
class LibraryStore(context: Context) {

    private val dir = File(context.filesDir, "library")
    private val primaryFile = File(dir, "library.json")
    private val backupFile = File(dir, "library.backup.json")

    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "mindflow-library-writer").apply { isDaemon = true }
    }

    /** 读取失败时依次回退到备份；两者都不可用时返回 null。 */
    fun load(): Library? = read(primaryFile) ?: read(backupFile)

    /** 异步写入一版快照；调用方传入的是不可变 [Library]。 */
    fun save(library: Library) {
        val snapshot = library
        writer.execute {
            runCatching { write(snapshot) }
        }
    }

    private fun write(library: Library) {
        dir.mkdirs()
        if (primaryFile.exists() && primaryFile.length() > 0L) {
            runCatching { primaryFile.copyTo(backupFile, overwrite = true) }
        }

        val atomicFile = AtomicFile(primaryFile)
        val output = atomicFile.startWrite()
        try {
            output.write(LibraryCodec.encode(library).toByteArray(Charsets.UTF_8))
            output.flush()
            atomicFile.finishWrite(output)
        } catch (error: Throwable) {
            atomicFile.failWrite(output)
            throw error
        }
    }

    private fun read(file: File): Library? {
        if (!file.exists()) return null
        return runCatching {
            LibraryCodec.decode(file.readText(Charsets.UTF_8))
        }.getOrNull()
    }
}
