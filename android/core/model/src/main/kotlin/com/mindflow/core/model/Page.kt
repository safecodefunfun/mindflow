package com.mindflow.core.model

/**
 * 页面默认视图。与 PC 端 `src/types.ts` 的 `PageView = 'map' | 'document'` 一一对应。
 *
 * 在 PC 端「导图」和「文档」不是两种文件，而是同一个页面的两种打开方式；
 * Android 端沿用同一语义，切换视图不会复制页面数据。
 */
enum class PageView {
    Map,
    Document,
}

/**
 * 块：页面的最小内容单位。
 *
 * 字段与 PC 端 `Block` 对齐：
 * - text    块标题，导图节点上显示的文字
 * - body    块正文（Markdown 源码）
 * - noteId  关联的笔记页面 id；有值时节点标题跟随该页面标题
 *
 * PC 端的 `image` 字段只用于旧数据迁移，阶段一不引入。
 */
data class Block(
    val id: String,
    val text: String,
    val collapsed: Boolean = false,
    val children: List<Block> = emptyList(),
    val body: String? = null,
    val noteId: String? = null,
)

/**
 * 侧栏文件夹。只影响页面组织，不属于页面内容。
 * 与 PC 端 `Folder` 对齐；`parentId = null` 表示根级。
 */
data class Folder(
    val id: String,
    val name: String,
    val parentId: String? = null,
    val createdAt: Long = 0L,
)

/**
 * 页面：库中唯一的内容实体。
 *
 * 与 PC 端 `Page` 对齐。文档视图的正文保存在 `root.body` 中，
 * 导图视图编辑的是 `root` 及其子树，两者共享同一份数据。
 */
data class Page(
    val id: String,
    val title: String,
    val view: PageView = PageView.Map,
    val root: Block,
    val folderId: String? = null,
    val lastOpenedAt: Long? = null,
    val updatedAt: Long = 0L,
)

/**
 * 库文件版本。PC 端当前导出格式为 `mindflow-library` v4，
 * 导入时兼容 v3 并迁移为 v4；Android 端阶段一只读建模，不做迁移。
 */
const val LIBRARY_FORMAT: String = "mindflow-library"
const val LIBRARY_VERSION: Int = 4

/**
 * 库：页面 + 文件夹。字段名与 PC 端导出的 `.mindflow.json` 保持一致，
 * 便于阶段二直接复用导入 / 导出与 /sync-api 的三方合并载荷。
 */
data class Library(
    val format: String = LIBRARY_FORMAT,
    val version: Int = LIBRARY_VERSION,
    val docs: List<Page> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val currentDocId: String = "",
    val updatedAt: Long = 0L,
)

/**
 * 同步契约占位：PC 端 `/sync-api` 使用 SYNC_TOKEN 鉴权并做三方合并。
 * 阶段一仅记录端点与鉴权头，实际请求在阶段二由数据层实现。
 */
object SyncContract {
    const val BASE_PATH: String = "/sync-api"
    const val TOKEN_HEADER: String = "X-Sync-Token"
}
