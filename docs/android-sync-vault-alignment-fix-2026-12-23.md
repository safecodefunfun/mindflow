# 「同步没落地」修复记录：Android 单库 ↔ PC 多仓库的 vault 对齐

- 日期：2026-12-23
- 现象：桌面端 6 个页面已推上服务器（revision 1），Android 登录同一账号并同步后，
  **本机仍显示 0 个页面**；服务器 `vaultCount` 从 1 变 2。
- 结论：**根因是两端仓库 id 对不上**。PC 端每个仓库有自己的随机 id
  （本例 `dmxwop5eju7tk` / Computer_Science），Android 端只有一个库、把 id 固定写成
  `"default"`。两端各写各的 vault → 服务器上出现两个互不相干的仓库，
  Android 永远拉不到 PC 的页面，PC 也看不到 Android 的页面。

## 1. 证据链

| 时刻 | 操作 | 服务器状态 |
| --- | --- | --- |
| 09:59 | 给桌面端配好 `pjr` 账号 + `http://111.229.195.154/sync-api` + 自动同步 | `revision=1`, `vaultCount=1`, 6 页在 vault `dmxwop5eju7tk` |
| 10:03 | Android（旧 APK）清理数据 → 登录 `pjr` → 自动同步 | `revision=2`, **`vaultCount=2`**：`default`(0 页) + `dmxwop5eju7tk`(6 页) |
| 10:03 | Android 界面 | 「还没有页面」0 页 —— 它只读了 `merged.vaults["default"]` |

同步前的 payload（服务端）：

```json
{
  "registry": { "currentId": "default",
    "vaults": [{"id":"default","name":"我的笔记"},{"id":"dmxwop5eju7tk","name":"Computer_Science"}] },
  "vaults": {
    "default":        { "files": {} },
    "dmxwop5eju7tk":  { "files": ["开始记录.md","Java.md","词法分析.md","编译原理.md","词法分析 2.md","标记类型.md"] }
  }
}
```

## 2. 修复（`android/.../sync/`）

### 2.1 对齐规则 —— `SyncEngine.alignedVaultId(remote)`

无状态、每次按远端现状算，保证换设备 / 换仓库都收敛：

1. 远端没有数据或没有仓库 → `default`；
2. 远端已有**有内容**的 `default` 仓库 → `default`（兼容 Android↔Android、id 恰为 default 的 PC 仓库）；
3. 否则：远端是有内容的随机 id 仓库（PC）→ 跟随 —— 优先 `registry.currentId`，
   否则取文件最多的（并列取 id 字典序最小，确定性）。

`alignLocalVault(payload, targetId)`：把本地单库的 vault 数据与 registry 元信息一起
改挂到目标 id（幂等）。`pruneEmptyVault`：对齐后清掉服务器上残留的空 `default` 壳
（上一个 bug 版本推上去的），有内容的仓库一律不动。

### 2.2 记住对齐结果 —— `SyncSettings.vaultId`

- `SyncSettings` 新增 `vaultId`（只属于 Android，存 `mindflow.android.sync.v1` 的 settings JSON）；
- `SyncPayload.fromLibrary(..., vaultId)` 按它构建本地载荷（首次为空 → `default`）；
- 同步成功后 ViewModel 把 `run.vaultId` 写回 `SyncSettings.vaultId`；
- 换服务器时 `vaultId` 自动作废（`SyncStore.SettingsJson.save`: `changedServer → ""`）。

### 2.3 迁移保护：旧基线不可信

上一版 bug 会把「PC 仓库的指纹」写进 Android 的基线，而本地库其实是空的
（只应用了空的 default）。修复后的**第一次**同步是「换挂」（`targetVault != localVaultId`）：
这时按 `base = null` 做首次合并（union），**不能**拿旧基线判定删除 —— 否则会把
PC 的 6 个页面当成本地已删除而删掉。换挂完成后基线重建，之后正常三方合并。

`SyncRun` 新增 `vaultId`；`MindFlowViewModel.applyMergedPayload(merged, vaultId)`
从 `merged.vaults[vaultId]` 回写本地库（不再硬编码 `"default"`）。

## 3. 测试

新增 `android/app/src/test/java/com/mindflow/app/sync/SyncVaultAlignmentTest.kt`（13 条）：

- `alignedVaultId`：无远端 / 空仓库 / default 有内容 / default 空壳 + PC 仓库 / currentId 优先 /
  文件最多者 / 全空回退；
- `alignLocalVault`：重命名 vault + registry、幂等、目标已存在时不覆盖；
- `pruneEmptyVault`：清空壳、保留有内容的；
- 整条 `sync`：空库 + PC 6 页 → 对齐 dmxwop、拉到 3 页、清掉 default、二次同步幂等不再推送；
- 本地已有页面 + PC 页面 → 同一仓库合并，两边都不丢；
- **迁移场景**：带着「坏基线」的旧状态首次同步，PC 的页面**不会被当成本地删除**。

| 结果 | 值 |
| --- | --- |
| 全量 `:app:testDebugUnitTest` | **251 用例 / 0 失败**（31 个测试类；离线时 17 条集成用例按 Assume 跳过） |
| 新增 sync 测试 | 13/13 通过 |

## 4. 真机（模拟器）端到端验证

1. 模拟器安装修复后的 `app-debug.apk`（10:08 构建），保留旧数据（空库 + 坏基线 + vaultId 为空）；
2. 启动 → 自动同步：
   - 服务器：`revision 2 → 3`，`vaultCount 2 → 1`，只剩 `dmxwop5eju7tk`，6 个页面；
   - Android 界面：**「6 个页面」** —— 编译原理 / 标记类型 / 词法分析 / 词法分析 2 / 开始记录 / Java
     （修复前是「还没有页面」）；
   - Android `mindflow.android.sync.v1`：`vaultId=dmxwop5eju7tk`, `lastRevision=3`；
3. 开关桌面端再同步：`revision 3 → 4`，`vaultCount=1`，`pageCount=6`，桌面仍显示「6 篇笔记」；
4. 截图：`docs/screenshots/android-sync-before-0pages.png`（修复前）→
   `docs/screenshots/android-sync-6pages.png`（修复后）。

## 5. 已做的运行配置（本机）

- 桌面端（Electron，`%LOCALAPPDATA%\Programs\MindFlow`）：
  - 账户：`pjr`；账户服务器 `http://111.229.195.154`；已登录（会话存 localStorage）；
  - 同步服务器 `http://111.229.195.154/sync-api`，`auto: true`；已首次同步（`lastRevision: 4`）。
- 服务器 `pjr` 账户快照：`revision=4`，1 个仓库、6 页、1 个知识库元信息。
- 模拟器上的 Android：同一账户 + 自动同步；已拉到 6 页。

## 5.1 自动同步（2026-12-23 10:20 补）

**已有的自动触发**（两端一直有，只是 Android 默认没开）：

| 端 | 触发点 |
| --- | --- |
| 桌面端 `App.tsx` | 编辑停止 6s 防抖（`markSyncDirty`）→ `runSync`；启动 2.5s；`visibilitychange` 回前台 0.8s；设置变更 1.2s |
| Android `MindFlowViewModel` | 编辑/删除/新建后 `scheduleAutoSync(1500)`；启动 `scheduleAutoSync(2500)`；`auto && syncConfigured` 才执行 |

**缺的两块（本次补上）**：

1. **登录后不会自动开**：`SyncSettings.auto` 默认 `false`，`AuthScreen` 的 `onLoggedIn` 只写会话，
   用户还得自己去设置里拨「自动同步」、再点「立即同步」。
   - Android：`MindFlowViewModel.enableAutoSyncAfterLogin()` → 登录成功回调里调用：`auto = true` + 200ms 后补一次同步；
   - 桌面端：`SettingsModal.runAuth` 登录成功后，若同步地址是 http(s) 且 `auto` 为 false → 自动置 true 并派发 `mindflow:sync-settings`（立即触发一次同步）。
2. **Android 回前台不补同步**：桌面端有 `visibilitychange → schedule(800)`，Android 没有。
   - `MainActivity.onStart()` → `viewModel.syncOnForeground()` → `scheduleAutoSync(800)`（`scheduleAutoSync` 内部自己看开关/是否配置，无条件调用安全）。

**实测**：重装桌面端后 `mindflow.sync.v1` 仍是 `auto:true`，用户新建的两页
（`ZYNQ.md`、`未命名思维导图.md`）已自动同步到服务器（`revision 4 → 9`，pageCount 6 → 8，桌面显示「8 篇笔记」）。

**Android 端要生效需装 10:16 构建的新 APK**（含 `enableAutoSyncAfterLogin` + `onStart` 补同步）：
装好 → 登录 `pjr` → 不用拨开关，登录成功后会自动 `auto=true` 并同步一次；
之后每次改完 6 秒防抖、每次回到前台 0.8 秒后各补一次。

## 5.2 手机看不到桌面新页面（2026-12-23 10:30 补）

**现象**：桌面有 `ZYNQ` 文档（内容「ZYNQ的要义 / hello world」），Android 端没有。

**排查**：

- 服务器 `revision 11` 的 payload 里确实有 `ZYNQ.md`（8 页，`folders:["ZYNQ"]`）；
- 两端原来的自动触发只有「编辑 / 启动 / 回前台 / 设置变更」——**没有定时轮询**。
  两端都开着不动时：桌面新建的页，手机不会自己来拉（反之亦然）。用户遇到的就是这个。

**修复**：

| 端 | 新增 |
| --- | --- |
| Android | `MindFlowViewModel.startAutoSyncPoll()`：`while(isActive) { delay(30_000); if (auto && syncConfigured && !syncRunning) performSync() }`；`setAutoSync(true)` 时立即 `scheduleAutoSync(200)`；常量 `AUTO_SYNC_POLL_MS = 30_000L` |
| 桌面端 | `App.tsx` 自动同步 effect 里加 `setInterval(60_000)`：`!document.hidden && auto && configured → runSync()` |

都是「签名相同 → 只更新水位、不推送」的轻量 GET，不会造成写入抖动。

**验证**（模拟器，10:25 构建的 APK）：

1. 模拟器保留旧数据（6 页、vaultId=dmxwop…、auto=true），装上 10:25 APK 后启动；
2. `onStart` → `syncOnForeground()` → 0.8s 后同步 → 列表变成 **8 个页面**（多出 `ZYNQ`、`未命名思维导图`）；
3. 点开 `ZYNQ` → 内容与桌面一致：「ZYNQ的要义 / hello world」——截图 `docs/screenshots/android-zynq-synced.png`；
4. 服务器 `revision 21` 在桌面 60s 轮询下 **70 秒内没有变化**（无重复推送抖动）；
5. 桌面端已重装（10:26 构建，含 60s 轮询）；Android 端 APK 为 10:25 构建。

## 5.3 桌面端右下角同步状态徽标（2026-12-23 10:40 补）

需求：桌面端右下角加一个「绿圈对勾」图标展示当前同步状态。

**新增 `src/components/SyncBadge.tsx`**（纯函数 `syncBadgeView()` + 组件 + 5 态 SVG 图标）：

| 态 | 图标 | 文案 | 判定 |
| --- | --- | --- | --- |
| 已同步 | 绿圈对勾（与用户给的那张参考图同形） | 已同步 | 有 `lastSyncAt`（含持久化水位）且无错误 |
| 同步中 | 圆环 + 旋转弧（CSS `sync-badge-spin`） | 同步中… | `status.running` |
| 同步失败 | 红圈叹号 | 同步失败 | `status.lastError` |
| 未同步 / 等待同步 | 灰圈圆点 | 未同步 / 等待同步 | 已配置、已登录，但还没同步过（或自动同步关） |
| 未配置 / 未登录 | 灰圈斜杠 | 未配置同步 / 未登录 | 没填同步地址，或既无账户会话也无同步令牌 |

- **位置**：笔记页放进 `.statusbar-right`（「已保存到本地」之后，即窗口右下角）；
  Ray / 知识库页没有底部状态栏 → 用 `floating` 形态固定在窗口右下角（`.sync-badge.is-floating`，`right:16px; bottom:14px`）。
- **交互**：`<button>`，悬停 `title` 写明状态细节（如 `已同步 · 10:36 · r27` / `同步失败：…`），点击打开「AI 与同步」设置；
  `aria-label="同步状态：已同步"`、`data-sync-state="ok|busy|err|idle|off"` 便于自动化断言。
- **数据源**：`getSyncStatus()` + `subscribeSyncStatus()`，并监听 `mindflow:sync-settings`（登录 / 改地址 / 改开关时重算）；
  设置里的 `lastSyncAt / lastRevision` 作为刷新后的水位回落（`SyncStatus` 是内存态，刷新后为空）。
- **验证**（CDP）：笔记页 `.statusbar .sync-badge` → 文案「已同步」、title「已同步 · 10:36 · r27」、`data-sync-state=ok`；
  Ray 页 `.sync-badge.is-floating` → 「已同步」；截图 `docs/screenshots/desktop-sync-badge-notes.png` / `desktop-sync-badge-ray.png`。
- 已重装桌面端（10:39 构建），运行中。
- 备注：idle 时桌面 `syncStatus` 是内存态 —— 刷新页面后 `lastSyncAt` 从设置水位回落，徽标仍是「已同步」。

## 6. 用户需要做的

1. 手机上装新的 `android/app/build/outputs/apk/debug/app-debug.apk`（10:16 那版，含 vault 对齐 + 自动同步）；
2. 手机上**登录**（不是注册）`pjr` 账户 —— 登录成功会**自动打开「自动同步」并立刻同步一次**，
   不用再手动拨开关/点「立即同步」；首次同步会把桌面端页面拉下来（旧坏基线自动作废，不丢数据）。
3. 之后 PC 改完，手机自动同步；手机改完，PC 下次启动/回到前台自动拉取。

> 备注：本次之前 `pjr` 账号在服务器上没有任何快照（`exists:false, revision:0`），
> 说明同步从未成功执行过 —— 不是数据丢失，而是「从没跑通过」。
