# MindFlow 0.2.0 · 模拟器实测记录

- 测试日期：2026-12-20
- 应用：`com.mindflow.app`，`versionName=0.2.0`，`versionCode=2`
- 构建：由当前工作区 `assembleDebug` 重新构建（与 `app-debug-0.2.0.apk` 同源）
- 设备：Android 11（API 30）AOSP x86_64 模拟器，720×1280 / 240dpi；宿主机无 `/dev/kvm`，使用 TCG 软件 CPU + SwiftShader
- 驱动方式：adb + uiautomator，点击坐标均来自 UI 树；截图保存在 `qa-screenshots/`

## 测试结果

| # | 流程 | 结果 | 证据 |
| --- | --- | --- | --- |
| 1 | 启动应用、进入笔记空状态 | 通过 | `qa-screenshots/02-home.png`（API 35 首次启动）、`12-notes-a30.png`（API 30） |
| 2 | 底部导航 Ray / 知识库 / 笔记三项切换 | 通过；标题、选中绿色图标与标签随之变化，未出现左栏 | `10-ray-a30.png`、`11-kb-a30.png`、`12-notes-a30.png`、`24-ray.png` |
| 3 | 顶栏齿轮进入设置、底栏隐藏 | 通过 | `06-settings.png`（API 35）、`13-settings-a30.png`（API 30） |
| 4 | 设置页显示版本 | 通过：`Android 0.2.0`、`应用版本 0.2.0（versionCode 2）`、页脚 `构建版本 0.2.0 (2)` | `14-settings-version.png`、`package-version.txt` |
| 5 | 从 Ray 进入设置再返回 Ray | 通过：返回后仍为 Ray 页 | `25-ray-settings-back.png` |
| 6 | 新建导图页面 | 通过：生成根节点、标签、状态 `1 个块`，底栏未遮挡画布 | `15-map.png` |
| 7 | 添加块 | 通过：出现「新文本块」子节点，状态变 `2 个块` | `16-map-add-block.png` |
| 8 | 选中节点 → 编辑 → 输入文本 | 通过：节点进入编辑态并追加 `QA-block`，输入法弹出时画布随 `adjustResize` 收缩 | `17-map-edit.png`、`18-map-edit-text.png` |
| 9 | 导图 → 文档双视图切换 | 通过：同一页面切到 Markdown 阅读，标题一致，标签图标变化 | `19-document.png` |
| 10 | 文档编辑：修改正文 | 通过：正文输入 `QA-body`，切回阅读后正确显示，字数从 17 变为 24 字符 | `20-document-edit.png`、`21-document-body.png` |
| 11 | 强制停止后重启 | 通过：标签、文档视图、正文 `QA-body` 均恢复 | `22-restart.png` |
| 12 | 返回页面列表 | 通过：页面卡片显示摘要 `QA body`，列表 / 底栏 / 状态栏无遮挡 | `23-library-with-page.png` |
| 13 | Ray 未配置模型状态 | 通过：显示「未配置模型」「笔记 · 1 篇」与配置引导，未静默失败 | `24-ray.png` |
| 14 | 数据落盘 | 通过：`files/library/library.json` 中块标题为 `新文本块QA-block`、`root.body=QA-body`、`view=document`；同目录存在 `library.backup.json` | `library-after-test.json` |
| 15 | 深色主题底栏 | 通过：底栏切换为深色 surface，选中绿色与未选中灰色均可读，内容未被遮挡 | `26-dark-bottom-nav.png` |

## 崩溃与异常

- 应用进程：本次测试期间未发现 `FATAL EXCEPTION`、`ANR in com.mindflow.app`；`logcat-crash.txt` 中无 MindFlow 崩溃记录。
- 模拟器系统：在 API 35 + Google APIs 镜像的纯软件模拟环境中，`com.android.systemui` 与 `system` 各出现 1 次 ANR，导致测试中断并换用更轻量的 API 30 AOSP 镜像。这属于模拟器系统负载问题，不是 MindFlow 进程崩溃；相关日志保留在 `logcat.txt`。
- API 30 上首次安装后 `am start` 曾报 `Activity class ... does not exist`，但 `PackageManager` 已显示 MAIN/LAUNCHER 过滤器；使用 `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK`（0x10200020）启动成功。该现象发生在系统服务尚未完全稳定的开机阶段，随后普通启动 / 强制停止后启动均正常。

## 未覆盖 / 限制

- 未测试真实模型请求、流式回答、停止 / 重试与引用跳转（无 API Key，且本次只验证未配置状态）。
- 未实测双指缩放、平移、双击复位的手势手感（adb 单点事件无法可靠模拟双指）。
- 未实测删除 / 移动 / 排序弹窗的完整流程、搜索、文件夹整理与深色主题。
- 仅在 API 30 上完成功能主路径；API 35 上完成了首次启动、三项导航、Ray / 知识库与设置页打开，但因系统 ANR 未完成后续编辑流程。
- 软件渲染下模拟器整体较慢，不能据此判断真机性能与动画流畅度。
