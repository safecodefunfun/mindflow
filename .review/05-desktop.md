# Electron 与构建链审查

> 只读审查，未修改任何源码，未运行写 dist 的构建命令。证据均来自当前工作区文件，行号已逐一核对。

## 结论摘要

- 桌面端采用「本地 HTTP 服务 + 纯渲染窗口」架构：全仓库无 ipcMain/ipcRenderer/contextBridge/preload（grep 零命中），IPC 攻击面基本为零；webPreferences 三项安全开关（contextIsolation/nodeIntegration/sandbox）配置正确。
- 最严重的问题是功能性的：**桌面端本地服务未挂载 /auth-api**（main.cjs 只路由 /file-api 与 /model-proxy），导致桌面内无法注册/登录，文件上传/删除全部 401，与 main.cjs 头注释「上传的文件落在用户数据目录，不需要外部服务器」直接矛盾。
- 安全加固缺口：无 CSP、生产保留 F12 DevTools、dev/preview 服务器绑定 0.0.0.0 且关闭 Host 检查、mock 服务监听所有网卡且请求体无上限。
- 打包链基本健康：依赖全部由 Vite 内联进 dist（实测 dist 381 文件 / 5.36MB），electron-builder files 白名单干净，不会把 node_modules/storage/.env 打进产物；主要缺口是未签名与桥代码不在 tsc 检查范围。
- 未发现路径穿越、任意文件读写、命令执行、开放代理转发（模型代理有白名单）等高危问题。

## 缺陷清单

### E-01 桌面端未挂载认证服务，本地登录与文件上传整体不可用
- 位置：`electron/main.cjs:110-131`（路由只处理 /file-api、/model-proxy，其余走 serveStatic）；`electron/bridge.ts:6-8`（未导出 authServiceHandler）
- 严重度：高（功能性）｜类型：功能缺失｜置信度：高（已推演触发路径）
- 触发条件：桌面端打包后（`npm run dist:win`），用户添加任意文件（`src/lib/kb-ingest.ts:181-188` 调 uploadKbFile）或打开登录面板。
- 代码证据：
  - main.cjs:120-128 仅 `url.pathname.startsWith('/file-api')` 与 `/model-proxy` 两个分支，其余全部落入 `serveStatic`；
  - serveStatic（main.cjs:263-266）对 POST 直接返回 405，因此 `/auth-api/login` 不可能成功；
  - `server/file-service.ts:77-80`：无 identity 时上传返回 401「上传文件需要先登录账户」；
  - 而 `src/lib/auth.ts:57-64` 在未配置服务器时回退同源 `/auth-api`，桌面端没有任何途径取得会话令牌。
- 影响：桌面端所有文件上传失败（UI 表现为「原文件未上传」warning），文件预览/删除同样不可用；用户只能配置远端同步服务器才能用文件功能，违背 main.cjs:7-9 声明的「不需要外部服务器」设计目标。
- 建议修复：在 bridge.ts 增加 `export { authServiceHandler, AUTH_API_PREFIX } from '../server/auth-service.ts'`，main.cjs 增加 `/auth-api` 路由；同时把 `USERS_DIR` 也指到 userData（现 `server/auth-service.ts:26` 默认相对 CWD，打包后落在启动目录）。

### E-02 开发/预览服务器绑定 0.0.0.0 且 allowedHosts 全放行
- 位置：`vite.config.ts:168-175`（server.host `'0.0.0.0'`、allowedHosts `true`）、`:176-182`（preview 同）
- 严重度：中（仅开发环境）｜类型：安全暴露｜置信度：高
- 触发条件：在办公网/家庭 Wi-Fi 下运行 `npm run dev` 或 `npm run preview`，局域网内任意设备即可访问。
- 代码证据：vite.config.ts:169 `host: '0.0.0.0'`；:173 `allowedHosts: true`（注释自述为「允许云端预览域名通过反向代理访问」，代价是关闭 Host 头校验，即放弃 DNS-rebinding 防护）。同进程还挂载了 :83-95 的 fileServicePlugin 与 :97-111 的 modelProxy。
- 影响：局域网设备可访问 /file-api（读旧版根目录文件）与 /model-proxy/<已登记服务商>/*（可作为开放中继消耗用户 API key 额度）； Host 校验关闭后任意 Host 头均可命中。
- 建议修复：默认 `host: 'localhost'`，需要局域网预览时用独立脚本显式传 `--host`；allowedHosts 改为显式域名列表而非 `true`。

### E-03 会话令牌经 URL 查询串传递
- 位置：`src/lib/kb-files.ts:26-30`（filePreviewUrl 拼 `?token=`）；服务端消费在 `server/file-service.ts:300`
- 严重度：中低｜类型：凭据处理｜置信度：高
- 触发条件：任何已登录用户的文件预览（img/iframe 无法带 Authorization 头）。
- 代码证据：`return token ? \`${base}?token=${encodeURIComponent(token)}\` : base`；令牌是 30 天长效会话令牌（server/auth-service.ts:29 SESSION_TTL_MS）。
- 影响：令牌进入 URL：桌面端会出现在渲染进程 URL 历史/日志，Web 部署会随 Referer 泄露给页面内嵌第三方资源；拿到令牌即可读写该用户全部文件（server/file-service.ts:145-155）。
- 建议修复：改为一次性短时效下载票据（POST 换取 60 秒有效的签名 URL），或对预览流走 fetch + Range 自行拼 blob；至少给令牌加「仅 file-api 可用」的作用域限制。

### E-04 mock 模型服务监听所有网卡且请求体无上限
- 位置：`mock/model-server.mjs:152-153`（`server.listen(PORT)` 未限定 host）、`:10-25`（readJson 无大小限制）
- 严重度：中低（仅开发工具）｜类型：安全暴露/DoS｜置信度：高
- 触发条件：在多网卡机器上直接 `npm run mock:model`（脚本无 host 参数，Node 默认绑定全部接口）。
- 代码证据：:153 `server.listen(PORT, …)`；:12-23 `req.on('data')` 无条件累加 `raw += chunk`，无 MAX_BYTES 校验（对比 server/auth-service.ts:130-137 有 10KB 上限）。
- 影响：局域网任意设备可无鉴权调用 mock 端点；单个超大 POST 即可耗尽内存（DoS）。
- 建议修复：`server.listen(PORT, '127.0.0.1')`；readJson 增加 10MB 上限；文件头注释标注「严禁部署到公网」。

### E-05 主进程缺少崩溃恢复与全局异常兜底
- 位置：`electron/main.cjs:356-401`（createWindow 无 crashed/unresponsive 处理）；全文无 `uncaughtException`/`unhandledRejection` 注册
- 严重度：中｜类型：健壮性｜置信度：高
- 触发条件：渲染进程崩溃（OOM、PDF worker 异常）或主进程未捕获异常。
- 代码证据：createWindow 仅注册 ready-to-show/closed（:376-379）；`app.on('before-quit')` 只做了 server.close()（:91-93）。
- 影响：渲染进程崩溃后窗口白屏且不会自动重载，用户只能手动重启；主进程异常直接带崩整个应用且无日志落盘。
- 建议修复：`webContents.on('render-process-gone', () => reload 或重建窗口)`；注册 `uncaughtException` 写日志文件；至少 console.error + 提示弹窗。

### E-06 生产构建无内容安全策略
- 位置：`index.html:1-15`（无任何 CSP meta）；main.cjs 未设置 session CSP
- 严重度：低中｜类型：安全加固｜置信度：高
- 触发条件：应用内出现任意 XSS（如 Markdown/HTML 导入未净化）。
- 代码证据：index.html 仅有 charset/viewport/theme-color；本地服务对 .svg 以 `image/svg+xml` 下发（main.cjs:33），SVG 内脚本在无 CSP 时可直接执行并读取同源 localStorage 中的会话令牌（src/lib/auth.ts:19）。
- 影响：XSS 可直接窃取会话令牌、调用 /file-api、/model-proxy。
- 建议修复：index.html 增加 `default-src 'self'; script-src 'self'; connect-src 'self' https://api.deepseek.com …（按白名单）`；桌面端可用 session.defaultSession.webRequest 统一注入。

### E-07 生产版保留 F12 / Ctrl+Shift+I 打开 DevTools
- 位置：`electron/main.cjs:392-399`（before-input-event .toggleDevTools）
- 严重度：低｜类型：安全加固｜置信度：高
- 触发条件：终端用户按 F12。
- 代码证据：:395-398 对 `input.key === 'F12'` 或 `control+shift+i` 直接 toggleDevTools。
- 影响：用户可查看全部本地数据、绕过任何「仅展示」限制；也便于调试但属生产面暴露。
- 建议修复：用 `app.isPackaged` 门控，仅开发模式启用。

### E-08 Windows 安装包未配置签名
- 位置：`electron-builder.yml:28-42`（win/nsis 无证书配置）；`:24` publish: null
- 严重度：低（本地分发可接受）｜类型：发布流程｜置信度：高
- 触发条件：向他人分发 nsis 产物。
- 代码证据：win 段只有 target/icon；nsis 段无 signingHashParameters 等；publish 为 null（无自动更新，也意味着无更新通道）。
- 影响：未签名 exe 触发 SmartScreen/杀软警告，降低可信分发成功率。
- 建议修复：本地自签或 EV 证书走 `win.certificateFile`；若仅自用，在文档中说明 SmartScreen 提示属预期。

### E-09 electron/bridge.ts 不在 TypeScript 检查范围
- 位置：`tsconfig.app.json:25`（include 仅 src）、`tsconfig.node.json:22`（include 仅 vite.config.ts 与 server）
- 严重度：低｜类型：构建链｜置信度：高
- 触发条件：bridge.ts 出现类型错误（它对 vite.config 与桌面端是同一份实现的出口）。
- 代码证据：`npm run build` = `tsc -b && vite build`（package.json:14），tsc -b 只覆盖上述两个 project；electron/ 目录不在任何 include 中。
- 影响：桥代码类型错误不会在 CI 暴露，可能静默进入 bridge.cjs。
- 建议修复：新建 tsconfig.electron.json 覆盖 electron/ 并加入 references。

### E-10 构建脚本无失败清理与产物新鲜度校验
- 位置：`scripts/build-electron.mjs:8-17`（无 try/catch、无清理）、`scripts/build-app.mjs:9-11`（直接 build，不清空 dist）
- 严重度：低｜类型：构建链｜置信度：高
- 触发条件：build-electron 失败后直接跑 dist:win（脚本链本身顺序正确，package.json:22）。
- 代码证据：build-electron.mjs 失败时旧 bridge.cjs 保留（.gitignore:21 也说明它是生成物）；build-app 不做 emptyOutDir，dist 中陈旧 chunk 会随 `dist/**/*` 打进产物（electron-builder.yml:11）。
- 影响：可能把上一次的桥代码/旧资源打进安装包，排查困难。
- 建议修复：build-electron 失败时删除 electron/bridge.cjs 再抛错；build-app 传 `build({ emptyOutDir: true })` 或构建前 rm -rf dist。

### E-11 窗口状态不持久化、日志仅 console
- 位置：`electron/main.cjs:358-374`（固定 1440x920，无 bounds 持久化）；全文无日志文件写入
- 严重度：低｜类型：开发体验/可维护性｜置信度：高
- 触发条件：用户调整窗口大小后重启应用；需要排查线上问题时。
- 代码证据：createWindow 硬编码 width/height（:359-360）；错误仅 console.error（server/file-service.ts:309 等）。
- 影响：每次重启回到默认尺寸；用户数据目录（userData）里没有任何日志可回传。
- 建议修复：用 electron-store 风格的小 JSON 存 bounds；主进程错误写 userData/logs/desktop.log。

### E-12 file-api 的 CORS 全放开在桌面端无必要
- 位置：`server/file-service.ts:279`（`Access-Control-Allow-Origin: *`）
- 严重度：低｜类型：安全加固｜置信度：高
- 触发条件：桌面端（同源 127.0.0.1）本不需要跨域；任意本机页面/浏览器标签页都能读旧版根目录文件（server/file-service.ts:215 无鉴权回退）。
- 代码证据：:279 无条件 `*`；桌面端 LEGACY_TOKEN 为空（main.cjs 未设 SYNC_TOKEN），根目录理论上无文件，但 Web 部署下旧版根文件对所有来源可读。
- 影响：桌面端放大了「任意本机 origin 可读文件」面；Web 端旧版文件可被任意网站读取。
- 建议修复：桌面端路由时把 CORS 收紧为 `http://127.0.0.1:${port}`；Web 端对根目录旧文件也要求令牌。

## 改进建议（非缺陷，按价值排序）

1. **给桌面端补上本地账户体系**（E-01 的修复），这是桌面版「离线可用」承诺成立的前提。
2. **加 CSP**（E-06）：投入最小、收益最大的一条。
3. **vite 开发服务器默认 localhost**（E-02），保留 `mf:dev --host` 显式开关。
4. **预览令牌改短时效票据**（E-03），顺带消除 Referer 泄露。
5. **渲染进程崩溃自愈**（E-05），本地应用「白屏即事故」的观感很差。
6. **窗口状态持久化 + 日志落盘**（E-11），为后续崩溃排查打基础。
7. **bridge.cjs 删除 auth-service 死代码**：bridge.ts 不导出 auth，但编译产物里整段打进去了（bridge.cjs:41-80），白白增大产物；可用 rolldown treeshake 或显式只 re-export 需要的三个符号（现状已做到，只是 auth 模块仍被 file-service 引用带入）。
8. **构建产物体积**：dist/assets 实测 pdf.worker.min 1.3MB、index.js 602KB、pdf 488KB（381 文件共 5.36MB）。pdf worker 已按需分块，可接受；若要再压，可评估 pdfjs legacy 构建的 wasm 裁剪与 react 拆分 manualChunks。
9. **tsc 覆盖 electron/**（E-09）。
10. **签名与自动更新通道**（E-08）：publish: null 意味着永远手工升级，长期看建议接入 generic provider。

## 已检查但未发现问题的点

- **IPC 暴露面**：全仓库 grep `ipcMain|ipcRenderer|contextBridge|preload` 零命中（无 preload 文件，electron/ 目录仅 main.cjs/bridge.cjs/bridge.ts/icon.png）。渲染进程与主进程完全通过 HTTP 通信，不存在 ipcMain.handle 入参校验问题。
- **webPreferences**：main.cjs:368-373 contextIsolation:true、nodeIntegration:false、sandbox:true 三项均正确。
- **单实例锁**：main.cjs:56-64 正确，second-instance 聚焦已有窗口。
- **静态服务路径穿越**：main.cjs:278-283 `path.relative(root, filePath).startsWith('..')` 拦截有效；decodeURIComponent 异常有兜底（:270-276）；仅 GET/HEAD（:263-266）。
- **模型代理白名单**：main.cjs:104-108 与 :193-203 只转发 PROVIDER_PRESETS 中登记的前缀，未登记路径 404；请求头删除 origin/referer/connection（:207-210）；上游错误统一 502 诊断体（:216-223）。
- **协议注册**：未注册任何自定义协议（grep 无 protocol.register*）。
- **新窗口/导航**：setWindowOpenHandler（:382-385）仅 http(s) 交系统浏览器并 deny；will-navigate（:386-391）只放行 appUrl（带尾斜杠，前缀匹配安全）；无 webview 标签。
- **打包 files 白名单**：electron-builder.yml:10-16 只含 dist、electron 三件套、package.json，显式排除 node_modules；jszip/mammoth/pdfjs-dist 均被 Vite 内联（src/lib/kb-parse.ts:1,77、vault-zip.ts:1），产物中无运行时 node_modules 依赖。
- **敏感文件入产物**：仓库根无 .env/.env.*（glob 确认）；storage/ 被 .gitignore:15 忽略且不在 files 白名单；release/ 输出目录独立（electron-builder.yml:6）。
- **图标资源链**：export-brand-icons.mjs:104-105 同时写 build/ 与 electron/icon.png；build/icon.png、build/icon.ico 已存在，electron-builder.yml:7 buildResources 可用；win.icon 指向有效。
- **上传大小限制**：server/file-service.ts:104-108 200MB 上限 + 413 处理正确；临时文件 .part 失败清理（:128-133）正确。
- **密码存储**：server/auth-service.ts:63-65 scrypt 加盐；登录失败统一提示（:250-253）；会话 30 天过期并顺带清理（:158-164）。
- **同步进程管理**：桌面端无外部进程（同步/文件/认证全部内嵌），无进程泄漏面。
- **代理/证书**：server/upstream-proxy.ts:48-57 本机/内网直连规则正确；NO_PROXY 解析（:36-46）支持通配；agent 缓存（:59-83）避免重复建连。
- **tsconfig**：app/node 两个 project 分离合理，erasableSyntaxOnly/verbatimModuleSyntax 与 Node 24 type stripping 兼容（gen-sync-fixtures.mjs:12 注释印证）。
- **Windows 路径**：脚本全部用 path.join/posix 风格，无盘符硬编码；export-brand-icons 用 fileURLToPath 定位 ROOT（:14）。

## 疑似但未确认

1. **will-navigate 不覆盖子框架**：main.cjs:386 的 handler 只对主框架生效；若页面将来引入 iframe加载外部内容，需另加 `will-frame-navigate`。当前 src 中未发现 iframe 使用（未逐一核查全部组件）→ 验证方法：grep -r "iframe" src/。
2. **serveStatic 的 Accept 回退**：main.cjs:292-301 任何 Accept 含 text/html 的 GET 都回退 index.html，理论上可被诱导把任意路径当 SPA 路由。低风险 → 验证方法：构造 Accept: text/html + 任意路径请求观察返回。
3. **bridge.cjs 中 auth-service 为死代码**：bridge.ts 未导出 authServiceHandler，但 file-service.ts:5 静态导入 auth-service 导致整段进入产物（bridge.cjs:41-80）。确认行为：产物体积增大、功能无影响 → 验证方法：`grep -c "auth-api" electron/bridge.cjs`。
4. **旧版根目录文件在 Web 部署下完全无鉴权可读**（server/file-service.ts:215）：设计上「兼容旧链接」，但若生产环境存在根目录文件，任意网站可读 → 验证方法：确认线上 storage/files 根目录是否仍有文件、是否计划迁移完毕。

## 复核清单

- [ ] E-01：桌面端 `npm run dist:win` 安装后，添加文件观察是否 401；确认修复后 USERS_DIR 落在 userData。
- [ ] E-02：dev 环境下从另一台设备访问 `http://<本机IP>:5173/`，确认可达；修复后应为 localhost only。
- [ ] E-03：登录后打开任一文件预览，检查 URL 是否含 `?token=`；确认票据方案后回归预览功能。
- [ ] E-04：`npm run mock:model` 后 `netstat` 确认监听地址；修复后应为 127.0.0.1。
- [ ] E-05：DevTools 里执行 `location.reload()` 之外的崩溃注入（如 OOM）验证白屏行为；修复后应自动恢复。
- [ ] E-06：加 CSP 后全量回归：PDF 预览（worker）、mammoth 解析、/model-proxy XHR、外部链接打开。
- [ ] E-09：`npx tsc -b` 验证 electron/ 是否被覆盖。
- [ ] E-10：故意让 build-electron 失败一次，再跑 dist:win，确认产物不含旧 bridge.cjs。
- [ ] 打包回归：解包 asar 确认仅含 dist + electron 三件套 + package.json；确认无 storage/、无 .env、无 node_modules。
