package com.mindflow.app.integration

import com.mindflow.app.sync.SyncClient
import com.mindflow.app.sync.SyncEngine
import com.mindflow.app.sync.SyncPayload
import com.mindflow.app.sync.SyncSettings
import com.mindflow.app.sync.VaultCodec
import com.mindflow.app.auth.AuthClient
import com.mindflow.core.model.Block
import com.mindflow.core.model.Folder
import com.mindflow.core.model.Library
import com.mindflow.core.model.LIBRARY_FORMAT
import com.mindflow.core.model.LIBRARY_VERSION
import com.mindflow.core.model.Page
import com.mindflow.core.model.PageView
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 同步功能端到端集成测试：真实 SyncClient 打真实服务端（node server/start.ts）。
 *
 * 守卫：没有服务端时整类跳过（Assume），保证 `./gradlew test` 在无服务环境下依然全绿。
 * 端口：系统属性 `mindflow.test.syncBase`，默认 http://127.0.0.1:8799。
 * 每个用例注册独立随机账户，避免互相污染；数据目录由一键脚本用独立临时目录提供。
 */
class SyncServerIntegrationTest {

    private val base: String =
        System.getProperty("mindflow.test.syncBase")
            ?: System.getenv("MINDFLOW_TEST_SYNC_BASE")
            ?: "http://127.0.0.1:8799"

    /** 服务端存活探测：能建立 TCP/HTTP 连接即认为在跑（401 也算存活）。 */
    private fun serverAlive(): Boolean = runCatching {
        val connection = (URL("$base/sync-api/meta").openConnection() as HttpURLConnection).apply {
            connectTimeout = 1500
            readTimeout = 1500
            requestMethod = "GET"
        }
        connection.connect()
        connection.responseCode
        connection.disconnect()
        true
    }.getOrDefault(false)

    @Before
    fun serverPresent() {
        assumeTrue("同步服务端未运行（$base），跳过集成测试", serverAlive())
    }

    /* ---------------------------------------------------------------- 基础设施 */

    private fun settings(): SyncSettings = SyncSettings(
        baseUrl = base,
        token = "",
        auto = true,
        deviceId = "qa-android",
    )

    private fun now(): Long = System.currentTimeMillis()

    /** 注册 + 登录，返回会话 token（账户体系；SyncClient 的同步接口只认 Bearer）。 */
    private fun newSession(): String {
        val username = "qa_${now().toString(36)}_${(Math.random() * 1e6).toInt()}"
        val password = "secret123"
        val register = request("POST", "/auth-api/register", null, """
            {"username":"$username","password":"$password"}
        """.trimIndent())
        assertEquals("注册应返回 201", 201, register.first)
        val login = request("POST", "/auth-api/login", null, """
            {"username":"$username","password":"$password"}
        """.trimIndent())
        assertEquals("登录应返回 200", 200, login.first)
        val body = JSONObject(login.second)
        assertTrue("登录应返回 token", body.has("token"))
        return body.getString("token")
    }

    /** 极简 HTTP 客户端：返回 (状态码, 响应正文)。 */
    private fun request(
        method: String,
        path: String,
        token: String?,
        body: String? = null,
    ): Pair<Int, String> {
        val connection = (URL("$base$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            requestMethod = method
            setRequestProperty("Accept", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            status to text
        } finally {
            connection.disconnect()
        }
    }

    /** encodeURIComponent 语义的空格编码：URLEncoder 会把空格写成 '+'，服务端
     *  decodeURIComponent 不还原 '+'，必须手动替换成 %20（这正是 A-06 的坑）。 */
    private fun encodeFileName(name: String): String =
        java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    /* ---------------------------------------------------------------- 测试库 */

    private fun block(id: String, text: String, body: String? = null, children: List<Block> = emptyList()) = Block(
        id = id,
        text = text,
        body = body,
        children = children,
    )

    private fun page(
        id: String,
        title: String,
        view: PageView,
        body: String? = null,
        rootChildren: List<Block> = emptyList(),
        updatedAt: Long = 0L,
        folderId: String? = null,
    ) = Page(
        id = id,
        title = title,
        view = view,
        root = Block(id = id, text = title, body = body, children = rootChildren),
        folderId = folderId,
        updatedAt = updatedAt,
    )

    /** 2 个页面（其一带子块）+ 1 个文件夹：覆盖 Markdown 序列化的主要结构。 */
    private fun twoPageLibrary(): Library = Library(
        format = LIBRARY_FORMAT,
        version = LIBRARY_VERSION,
        docs = listOf(
            page("p-1", "首页", PageView.Map, body = "首页正文", rootChildren = listOf(block("b-1", "子块", body = "子块正文"))),
            page("p-2", "第二页", PageView.Document, body = "第二页正文", folderId = "f-1"),
        ),
        folders = listOf(Folder(id = "f-1", name = "归档", createdAt = 1L)),
        currentDocId = "p-1",
        updatedAt = now(),
    )

    private fun kbJson(): JSONObject = JSONObject().apply {
        put("metas", org.json.JSONArray())
        put("sources", org.json.JSONArray())
        put("chunks", org.json.JSONArray())
        put("messages", org.json.JSONArray())
    }

    /** 服务器上 default 仓库的文件路径集合。 */
    private fun serverPagePaths(payload: SyncPayload): Set<String> =
        payload.vaults.getValue("default").files.keys

    /**
     * 模拟真实客户端「同步完成后把 merged 回写本地库」：ViewModel 的
     * `applyMergedPayload` 就是 VaultCodec.parse(merged.vaults["default"])。
     * 多设备用例如果不回写，会拿旧本地库 + 新基线去算三方合并，把远端改动
     * 误判成「本地改过」，属于测试模拟失真。
     */
    private fun libraryFrom(payload: SyncPayload): Library =
        VaultCodec.parse(payload.vaults.getValue("default"))

    /* ---------------------------------------------------------------- a1 */

    @Test
    fun a1_firstSyncPushesTwoPagesAndServerStoresThem() = runBlocking {
        val token = newSession()
        val engine = SyncEngine()
        val local = twoPageLibrary()

        val run = engine.sync(settings(), local, kbJson(), base = null, sessionToken = token)

        assertNull("首次同步不应失败：${run.error}", run.error)
        assertNotNull("首次同步应返回合并载荷", run.merged)
        assertTrue("首次同步应推送", run.pushed)
        assertFalse("首次同步不应拉取（服务器原本为空）", run.pulled)
        assertTrue("首次同步 revision 应 >= 1，实际 ${run.revision}", run.revision >= 1)
        assertNotNull("首次同步应返回新基线", run.newBase)

        // 直接读服务器：payload 里确有这 2 个页面（default 仓库的 Markdown 文件）
        val snapshot = SyncClient.data(base, token).getOrThrow()
        val serverPaths = serverPagePaths(snapshot.payload)
        assertEquals("服务器应保存 2 个页面", setOf("首页.md", "归档/第二页.md"), serverPaths)
        val stored = snapshot.payload.vaults.getValue("default").files.getValue("首页.md")
        assertTrue("服务器页面应含页面 id frontmatter", stored.contains("id: p-1"))
        assertTrue("服务器页面应含子块标记", stored.contains("b:b-1"))
    }

    /* ---------------------------------------------------------------- a2 */

    @Test
    fun a2_secondSyncIsIdempotent() = runBlocking {
        val token = newSession()
        val engine = SyncEngine()
        val local = twoPageLibrary()

        val first = engine.sync(settings(), local, kbJson(), base = null, sessionToken = token)
        assertNull("首次同步不应失败", first.error)
        val revisionAfterFirst = first.revision
        assertTrue("首次应推送", first.pushed)

        // 同样的本地内容 + 首次同步返回的基线：签名一致，只更新基线不推送
        val second = engine.sync(
            settings(),
            local,
            kbJson(),
            base = first.newBase,
            sessionToken = token,
        )

        assertNull("二次同步不应失败", second.error)
        assertFalse("内容一致不应推送", second.pushed)
        assertFalse("内容一致不应拉取", second.pulled)
        assertEquals("revision 应不变", revisionAfterFirst, second.revision)
    }

    /* ---------------------------------------------------------------- a3 */

    @Test
    fun a3_remoteChangeIsPulledIntoLocal() = runBlocking {
        val token = newSession()
        val deviceA = SyncEngine()
        val deviceB = SyncEngine()
        val shared = twoPageLibrary()

        // 设备 A 完成首次同步
        val first = deviceA.sync(settings(), shared, kbJson(), base = null, sessionToken = token)
        assertNull("A 首次同步不应失败", first.error)

        // 设备 B（另一台设备，同一 token）推入一个新页面
        val withNewPage = shared.copy(
            docs = listOf(shared.docs[0], shared.docs[1], page("p-3", "新页面", PageView.Map, body = "新页面正文")),
            updatedAt = now(),
        )
        val fromB = deviceB.sync(settings(), withNewPage, kbJson(), base = null, sessionToken = token)
        assertNull("B 首次同步不应失败", fromB.error)
        assertTrue("B 应推入新页面", fromB.pushed)

        // 设备 A 再次同步：应拉取到新页面
        val after = deviceA.sync(
            settings(),
            shared,
            kbJson(),
            base = first.newBase,
            sessionToken = token,
        )
        assertNull("A 二次同步不应失败", after.error)
        assertTrue("A 应拉取远端变更", after.pulled)
        val paths = serverPagePaths(after.merged!!)
        assertTrue("A 的合并结果应包含新页面 $paths", paths.contains("新页面.md"))
    }

    /* ---------------------------------------------------------------- a4 */

    @Test
    fun a4_bidirectionalEditsConvergeOnBothDevices() = runBlocking {
        val token = newSession()
        val deviceA = SyncEngine()
        val deviceB = SyncEngine()
        val shared = twoPageLibrary()

        val first = deviceA.sync(settings(), shared, kbJson(), base = null, sessionToken = token)
        assertNull("首次同步不应失败", first.error)
        val baseAB = first.newBase!!

        // 设备 A 改页面 1 的正文
        val editedByA = shared.copy(
            docs = listOf(
                page("p-1", "首页", PageView.Map, body = "A 改的正文", rootChildren = shared.docs[0].root.children, updatedAt = now()),
                shared.docs[1],
            ),
            updatedAt = now(),
        )
        val runA1 = deviceA.sync(settings(), editedByA, kbJson(), base = baseAB, sessionToken = token)
        assertNull("A 第一次修改同步不应失败", runA1.error)
        assertTrue("A 应推送自己的修改", runA1.pushed)

        // 设备 B 改页面 2 的标题（保留文件夹归属）
        val editedByB = shared.copy(
            docs = listOf(
                shared.docs[0],
                page("p-2", "B 改的标题", PageView.Document, body = "第二页正文", folderId = "f-1", updatedAt = now()),
            ),
            updatedAt = now(),
        )
        val runB1 = deviceB.sync(settings(), editedByB, kbJson(), base = baseAB, sessionToken = token)
        assertNull("B 同步不应失败", runB1.error)
        assertTrue("B 应推送自己的修改", runB1.pushed)

        // 真实客户端在同步后会把 merged 回写本地。B 若仍拿同步前的本地库去算
        // 三方合并，会把 A 已同步的正文误判成「本地改过」而回滚——所以这里
        // 先把 B1 的合并结果回写，再继续收敛。
        val bLocalAfterB1 = libraryFrom(runB1.merged!!)
        assertTrue("B 回写 merged 后应含 A 的正文修改", bLocalAfterB1.docs.first { it.id == "p-1" }.root.body == "A 改的正文")

        // 两台设备再各同步一次：内容应收敛一致，且两处修改都保留
        val runA2 = deviceA.sync(settings(), editedByA, kbJson(), base = runA1.newBase, sessionToken = token)
        assertNull("A 收敛同步不应失败", runA2.error)
        val runB2 = deviceB.sync(settings(), bLocalAfterB1, kbJson(), base = runB1.newBase, sessionToken = token)
        assertNull("B 收敛同步不应失败", runB2.error)

        val mergedA = runA2.merged!!
        val mergedB = runB2.merged!!
        val filesA = mergedA.vaults.getValue("default").files
        val filesB = mergedB.vaults.getValue("default").files

        // A 改的正文保留
        val page1A = filesA.getValue("首页.md")
        assertTrue("A 的正文修改应保留", page1A.contains("A 改的正文"))
        // B 改的标题保留（标题生成文件名，文件夹归属不变）
        assertTrue("B 的标题修改应保留", filesA.contains("归档/B 改的标题.md"))
        // 收敛：两台设备最终内容一致
        assertEquals("两台设备应收敛到同一份内容", filesA, filesB)
        assertTrue("收敛后 A 应拉取到 B 的修改", runA2.pulled)
    }

    /* ---------------------------------------------------------------- a5 */

    @Test
    fun a5_deletionPropagatesToOtherDevice() = runBlocking {
        val token = newSession()
        val deviceA = SyncEngine()
        val deviceB = SyncEngine()
        val shared = twoPageLibrary()

        val first = deviceA.sync(settings(), shared, kbJson(), base = null, sessionToken = token)
        assertNull("首次同步不应失败", first.error)
        val baseAB = first.newBase!!

        // 设备 B 删除页面 2（本地只剩 1 页）
        val withoutPage2 = shared.copy(docs = listOf(shared.docs[0]), updatedAt = now())
        val runB = deviceB.sync(settings(), withoutPage2, kbJson(), base = baseAB, sessionToken = token)
        assertNull("B 删除同步不应失败", runB.error)
        assertTrue("B 应推送删除", runB.pushed)

        // 设备 A 同步：页面 2 应消失
        val runA = deviceA.sync(settings(), shared, kbJson(), base = first.newBase, sessionToken = token)
        assertNull("A 拉取删除不应失败", runA.error)
        assertTrue("A 应拉取删除", runA.pulled)
        val paths = serverPagePaths(runA.merged!!)
        assertFalse("A 的合并结果里页面 2 应消失：$paths", paths.contains("第二页.md"))
        assertTrue("页面 1 应保留", paths.contains("首页.md"))
    }

    /* ---------------------------------------------------------------- a6 */

    @Test
    fun a6_badTokenFailsWithActionableMessage() = runBlocking {
        val token = newSession()
        val result = SyncClient.meta(base, "definitely-not-a-valid-token")
        assertTrue("错误 token 应返回失败 Result", result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("错误文案应包含「令牌」，实际：$message", message.contains("令牌"))
    }

    /* ---------------------------------------------------------------- a7 */

    @Test
    fun a7_staleBaseRevisionReturnsConflict() = runBlocking {
        val token = newSession()
        val engine = SyncEngine()
        val local = twoPageLibrary()

        val first = engine.sync(settings(), local, kbJson(), base = null, sessionToken = token)
        assertNull("首次同步不应失败", first.error)
        assertTrue("首次同步后服务器 revision 应 > 0", first.revision >= 1)

        // 服务器 revision 已 > 0，客户端却拿 baseRevision = 0 提交 → 409
        val payload = SyncPayload.fromLibrary(local, "qa-stale", kbJson())
        val result = SyncClient.postData(base, token, baseRevision = 0, payload = payload)
        assertTrue("过期 baseRevision 应返回成功 Result（Conflict 是业务结果）", result.isSuccess)
        assertEquals(
            "应返回 PostResult.Conflict",
            SyncClient.PostResult.Conflict,
            result.getOrNull(),
        )
    }

    /* ---------------------------------------------------------------- a8 */

    @Test
    fun a8_vaultCodecRoundTripPreservesContent() {
        val library = twoPageLibrary()

        val vault = VaultCodec.serialize(library)
        val parsed = VaultCodec.parse(vault)

        assertEquals("页面数量应还原", library.docs.size, parsed.docs.size)
        assertEquals("文件夹数量应还原", library.folders.size, parsed.folders.size)
        assertEquals("当前页应还原", library.currentDocId, parsed.currentDocId)

        val page1 = parsed.docs[0]
        assertEquals("页面标题应还原", "首页", page1.title)
        assertEquals("子块数量应还原", 1, page1.root.children.size)
        assertEquals("子块标题应还原", "子块", page1.root.children[0].text)
        assertEquals("根正文应还原", "首页正文", page1.root.body)
        assertEquals("子块正文应还原", "子块正文", page1.root.children[0].body)

        val page2 = parsed.docs[1]
        assertEquals("文档页正文应还原", "第二页正文", page2.root.body)
        assertEquals("文档页视图应还原", PageView.Document, page2.view)

        assertEquals("文件夹名应还原", "归档", parsed.folders[0].name)
        // 文件夹 id 由 UUID 重新生成（PC 用时间戳 id），页面归属应落到「归档」文件夹
        val archivedPage = parsed.docs.first { it.folderId != null }
        assertEquals("页面应归属归档文件夹", parsed.folders[0].id, archivedPage.folderId)

        // 往返两遍仍然稳定（跨端同步的实际载体是这份 Markdown）
        val again = VaultCodec.parse(VaultCodec.serialize(parsed))
        assertEquals("二次往返页面数量应一致", library.docs.size, again.docs.size)
        assertEquals("二次往返正文应一致", "首页正文", again.docs[0].root.body)
    }

    /* ---------------------------------------------------------------- a9 */

    @Test
    fun a9_fileUploadKeepsSpacedChineseName() {
        val token = newSession()
        val fileName = "报告 1.pdf"
        val bytes = "%PDF-1.4 mock bytes".toByteArray(Charsets.UTF_8)

        val connection = (URL("$base/file-api/files").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/pdf")
            // 空格必须编码成 %20；URLEncoder 默认写 '+'，服务端 decodeURIComponent 不还原 '+'
            setRequestProperty("X-File-Name", encodeFileName(fileName))
        }
        val response = ByteArrayOutputStream()
        connection.outputStream.use { it.write(bytes) }
        val status = connection.responseCode
        val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader().use { it?.readText() }.orEmpty()
        connection.disconnect()

        assertEquals("上传应返回 200", 200, status)
        val meta = JSONObject(body)
        assertEquals("返回的 name 应是「$fileName」而不是「报告+1.pdf」", fileName, meta.getString("name"))
        val url = meta.getString("url")
        assertTrue("应返回下载 url", url.startsWith("/file-api/files/"))

        // GET 该 url：200 且字节一致
        val download = request("GET", url, token)
        assertEquals("按 url 下载应返回 200", 200, download.first)
        assertEquals("下载内容应与上传字节一致", "%PDF-1.4 mock bytes", download.second)
    }

    /* ---------------------------------------------------------------- a10 */

    @Test
    fun a10_duplicateRegisterSurfacesServerErrorMessage() = runBlocking {
        // 线上真实反馈：重复注册「pjr」时界面只显示
        // 「服务器返回 HTTP 409（.../auth-api/register）」，看不到服务端的
        // 「用户名已存在」。根因是 AuthClient 在非 2xx 时读了 inputStream
        // （会抛 IOException），服务端 JSON 在 errorStream 里被吞掉了。
        val username = "qa_dup_${now().toString(36)}_${(Math.random() * 1e6).toInt()}"
        val password = "secret123"

        val first = AuthClient.register(base, username, password)
        assertTrue("首次注册应成功：${first.exceptionOrNull()}", first.isSuccess)

        val duplicate = AuthClient.register(base, username, password)
        assertTrue("重复注册应失败", duplicate.isFailure)
        val message = duplicate.exceptionOrNull()?.message.orEmpty()
        assertTrue(
            "重复注册应透传服务端文案「用户名已存在」，实际：$message",
            message.contains("用户名已存在"),
        )

        // 密码错误时也应看到「用户名或密码不正确」，而不是裸 HTTP 401
        val badLogin = AuthClient.login(base, username, "wrong-password")
        assertTrue("错误密码登录应失败", badLogin.isFailure)
        val loginMessage = badLogin.exceptionOrNull()?.message.orEmpty()
        assertTrue(
            "登录失败应透传服务端文案「用户名或密码不正确」，实际：$loginMessage",
            loginMessage.contains("用户名或密码不正确"),
        )
    }
}
