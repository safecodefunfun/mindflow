# 服务端与部署安全审查

> 审查范围：server/{start,auth-service,sync-service,file-service,upstream-proxy,mcp-server,mcp-bridge,mcp-snapshot}.ts、deploy/{install,apply-sync,remote-setup}.sh、deploy/file-service/、vite.config.ts，并只读核对 src/lib/auth.ts、src/lib/kb-files.ts 的客户端契约。
> 方式：只读审查，未修改任何源码，未启动服务。行号均经 read 工具逐行核对。

## 结论摘要

- 账户体系整体设计合理：scrypt 加盐哈希、会话令牌 UUIDv4 落盘、登录失败统一提示、下载/删除按 userId 强校验、同步用 baseRevision 乐观并发、上传字节流临时文件+rename 原子落盘。
- 最高风险集中在三处：① 旧版根目录文件**完全无鉴权可读**（file-service.ts:158-171）；② 上传文件 Content-Type 客户端可控且以 inline 同源返回，可形成**存储型 XSS**，而会话令牌存在 localStorage（auth.ts:79），XSS 可直接窃取令牌完成账户接管；③ MCP 快照服务**无鉴权 + CORS `*` + 监听全部网卡**，任意网站可跨源读走/覆盖本地整库快照。
- 部署侧：systemd 单元以 root 运行且无任何加固，SYNC_TOKEN 明文写入全局可读的单元文件；Node 包下载无校验和；deploy/file-service 下仍是旧版无账户隔离的编译产物，与 server/ 源码不一致。
- 认证缺少登录速率限制与失败锁定，scryptSync 同步阻塞事件_loop，并发登录还会丢会话；改密不失效旧会话。

## 缺陷清单

### S-01 旧版根目录文件无鉴权可读（含已登录用户跨用户回退读取）
- 位置：server/file-service.ts:158-171（下载回退）、:299-302（路由只校验 key 格式）
- 严重度：高 | 类型：授权缺失 / 敏感数据暴露 | 置信度：确认可利用（条件：存在旧版根目录文件）
- 触发条件/攻击路径：
  - `curl http://<host>/file-api/files/<key>`（不带任何 Authorization）。identityOf 返回 null → handleDownload 中 sessionUser=null → scoped=null → rest 不含 `/` → 跳过本人目录检查 → `downloadFrom(req, res, path.join(STORAGE_ROOT, rest), rest)`（file-service.ts:171）直接返回根目录文件字节。
  - 已登录用户同样走到 :171：自己的 users/<uid>/ 找不到同名 key 时回退读根目录（:164-170 仅在找到本人文件时 return），即任意登录用户可读任意根目录文件。
- 代码证据：
  ```ts
  // file-service.ts:171
  downloadFrom(req, res, path.join(STORAGE_ROOT, rest), rest)
  ```
  该行对 identity 为 null / legacy / 账户用户三种情况一律可达，且全程无 401。
- 影响：迁移期之前经 SYNC_TOKEN 上传到根目录的文件（用户笔记附件、PDF 等）对任何能拿到 key 的人永久可读；key 一旦出现在笔记导出、浏览器历史、反向代理日志中即等于公开。多人部署时构成跨用户数据泄露。
- 建议修复：根目录文件读取强制要求有效身份（Bearer 会话或 SYNC_TOKEN），或迁移完成后拒绝根路径读取；至少在响应加 `Cache-Control: no-store` 并对未认证请求 404。

### S-02 上传文件 Content-Type 客户端可控 → 同源存储型 XSS，可窃取会话令牌
- 位置：server/file-service.ts:90（取请求头 Content-Type 存元信息）、:193（读回作为响应 Content-Type）、:198（inline 导出）；客户端 src/lib/kb-files.ts:102（`'Content-Type': file.type`）
- 严重度：高 | 类型：存储型 XSS | 置信度：确认可利用（同源部署时）
- 触发条件/攻击路径：
  1. 攻击者（或被诱导的用户）上传一个 `evil.html`/`evil.svg`，浏览器给出 `file.type=text/html` 或 `image/svg+xml`，随上传头原样落盘。
  2. 受害者打开该文件预览：`GET /file-api/files/<key>` 返回 `Content-Type: text/html` + `Content-Disposition: inline`（file-service.ts:193-199），脚本在文件服务同源执行。
  3. XSS 脚本读 `localStorage['mindflow.auth.v1']`（src/lib/auth.ts:79 确认令牌存于此），拿到 Bearer 会话令牌后调用 `/auth-api/*`，完成账户接管，并可读写该用户全部同步数据。
- 代码证据：
  ```ts
  // file-service.ts:90
  const type = headerText(req.headers['content-type']) || 'application/octet-stream'
  // file-service.ts:193
  res.setHeader('Content-Type', meta?.type || 'application/octet-stream')
  ```
- 影响：账户接管 + 整库数据泄露/篡改；且 ACAO:`*`（:279）使攻击可跨源发起。
- 建议修复：服务端按扩展名/魔数重算 Content-Type 并做白名单；对 html/svg 等危险类型强制 `Content-Disposition: attachment` 或拒绝上传；加 `X-Content-Type-Options: nosniff`。

### S-03 MCP 快照服务无鉴权 + CORS * + 监听全部网卡
- 位置：server/mcp-snapshot.ts:128-130（CORS `*`）、:140-149（GET snapshot）、:152-161（GET info 泄露绝对路径）、:186-209（POST snapshot 覆盖）；server/mcp-bridge.ts:11-21（`server.listen(port)` 默认绑全部网卡，端口 8791）
- 严重度：高 | 类型：未授权访问 / CSRF 数据外泄与投毒 | 置信度：确认可利用
- 触发条件/攻击路径：
  - 本地：用户访问任意恶意网页，页面执行 `fetch('http://localhost:8791/mcp-api/snapshot')` —— `Access-Control-Allow-Origin: *` 允许跨源读取响应，整库（页面/资料/片段全文）静默外泄；`POST` 用 `Content-Type: text/plain`（简单请求，不触发预检）即可覆盖快照，向后续 MCP 查询注入投毒内容（提示注入）。
  - 公网：若 8791 被安全组放行，任何人都能读写快照。
- 代码证据：
  ```ts
  // mcp-snapshot.ts:128-130
  res.setHeader('Access-Control-Allow-Origin', '*')
  // mcp-snapshot.ts:196 —— POST 直接落盘，无任何身份校验
  await fs.writeFile(SNAPSHOT_FILE, JSON.stringify(parsed), 'utf8')
  ```
- 影响：知识库全文泄露；快照可被任意网站静默篡改；GET /info 泄露服务器绝对路径。
- 建议修复：桥接服务仅绑 `127.0.0.1` 并校验请求来源/加共享密钥；至少给 POST/GET 加令牌校验并将 ACAO 收窄。

### S-04 systemd 单元以 root 运行且无加固，SYNC_TOKEN 明文写入全局可读单元文件
- 位置：deploy/install.sh:90-109（生成的单元）、:101（`Environment=SYNC_TOKEN=${TOKEN}`）；deploy/mindflow-files.service:5-13 同样无 User=、无沙箱指令
- 严重度：中高 | 类型：权限过大 / 机密落盘 | 置信度：确认存在
- 触发条件/攻击路径：单元文件默认 0644 root:root，任何本地用户 `cat /etc/systemd/system/mindflow-files.service` 即可读到 SYNC_TOKEN，进而调用 /sync-api 读写快照、以 legacy 身份上传/删除根目录文件（file-service.ts:92、:260-262）。服务进程本身以 root 运行，一旦出现路径穿越类缺陷即直接得到 root。
- 代码证据：
  ```sh
  # install.sh:101
  Environment=SYNC_TOKEN=${TOKEN}
  # install.sh:104-105
  Restart=always
  RestartSec=3      # 无 User=/ProtectSystem=/NoNewPrivileges/MemoryMax/TimeoutSec
  ```
- 影响：同机任何用户可获取同步令牌；root 运行放大任意服务漏洞的后果。
- 建议修复：`User=mindflow` + `DynamicUser=yes`、`ProtectSystem=strict`、`PrivateTmp`、`NoNewPrivileges`、`MemoryMax`、`TimeoutSec=30`；令牌改经 `LoadCredential=` 或 0600 文件注入。

### S-05 登录无速率限制/失败锁定，scryptSync 同步阻塞事件循环
- 位置：server/auth-service.ts:63-65（`scryptSync`）、:231-264（login 无任何限流）
- 严重度：中 | 类型：暴力破解 / 可用性 | 置信度：确认存在
- 触发条件/攻击路径：对 `/auth-api/login` 高速并发提交口令字典；每次 `scryptSync`（默认 N=16384，约几十 MB 内存、数十毫秒）同步占用事件循环，并发一高即拖垮整个单进程服务（auth/file/sync 同进程，start.ts:21-27）；字典式撞库无锁定、无验证码、无来源限速。
- 代码证据：
  ```ts
  // auth-service.ts:63-65
  function hashPassword(password: string, salt: string): string {
    return crypto.scryptSync(password, salt, 64).toString('hex')
  }
  ```
- 影响：在线口令爆破 + 登录接口成为廉价 DoS 入口。
- 建议修复：改用 `crypto.scrypt`（异步）；按 IP+用户名做失败计数/指数退避/临时锁定；加 `server.maxConnections` 与请求超时。

### S-06 修改密码不失效已签发的会话令牌
- 位置：server/auth-service.ts:289-330（password 端点只更新 users.json，无 sessions 清理）
- 严重度：中 | 类型：会话管理缺陷 | 置信度：确认存在
- 触发条件/攻击路径：令牌泄露（详见 S-02/S-12）后受害者改密，旧 Bearer 令牌仍有效 30 天（SESSION_TTL_MS，:29），攻击者不掉线。
- 影响：改密无法作为泄露后的止损手段。
- 建议修复：改密成功后删除该用户全部会话（或除当前会话外全部会话）。

### S-07 并发登录互相覆盖，会话丢失
- 位置：server/auth-service.ts:258-260（`pruneSessions` → push → `saveSessions`）
- 严重度：低 | 类型：数据一致性 | 置信度：确认存在
- 触发条件/攻击路径：两台设备同时登录（常见：手机+电脑），两者都读到同一 sessions 数组，各自 push 后顺序落盘，先写者的新会话被覆盖丢失，用户表现为"莫名其妙被登出/某端令牌失效"。
- 建议修复：写回改为读-改-写加进程内串行队列（当前单进程内已用缓存，但并发请求仍交错），或按 token 增量合并写回。

### S-08 元信息/快照写入非原子，崩溃留下半成品
- 位置：server/file-service.ts:121-123（字节 rename 原子，但 `${target}.json` 直接 writeFile）；server/mcp-snapshot.ts:196（快照直接 writeFile）
- 严重度：低 | 类型：数据一致性 | 置信度：确认存在
- 触发条件/攻击路径：进程在 writeFile 中途被杀 → snapshot.json 截断损坏。sync 读损坏文件时 readSlot 返回 null（sync-service.ts:86-88）表现为"没有同步数据"，用户被迫整库重传；mcp 快照损坏则 MCP 无数据。
- 建议修复：同样走 `临时文件 + fsync + rename`。

### S-09 500 响应回显内部错误原文
- 位置：server/auth-service.ts:333-338、server/sync-service.ts:260-265（`error.message` 直接进响应体）
- 严重度：低 | 类型：信息泄露 | 置信度：确认存在
- 触发条件/攻击路径：触发底层异常（如磁盘错误、ENOENT）即可从响应读到文件系统路径与错误细节，辅助后续攻击。
- 建议修复：生产环境只回固定文案，详情仅写服务端日志。

### S-10 开发服务器绑定 0.0.0.0 且 allowedHosts 全放行
- 位置：vite.config.ts:168-175（`host: '0.0.0.0'`、`allowedHosts: true`）、:176-182（preview 同）
- 严重度：中（仅开发/预览环境）| 类型：暴露面 / Host 校验绕过 | 置信度：确认存在
- 触发条件/攻击路径：dev/preview 进程把 /auth-api、/file-api、/sync-api、/mcp-api 一起暴露在局域网；`allowedHosts: true` 关闭 Vite 的 Host 白名单，配合 DNS 重绑定可让公网页面以用户浏览器直连本机 dev 服务（含 S-03 的无鉴权快照接口）。
- 建议修复：本地开发绑 `localhost`；确需远程时用 `allowedHosts: ['域名']` 白名单。

### S-11 deploy/file-service 编译产物是旧版（无账户隔离），与 server/ 源码不一致
- 位置：deploy/file-service/sync-service.js:21-44（单文件共享快照、`authorized()` 仅认 SYNC_TOKEN，未设令牌则**全部放行**）、start.js:16-20（无 auth-api 挂载）；对照 server/sync-service.ts:67-75 的账户隔离实现
- 严重度：中 | 类型：供应链一致性 / 部署回退风险 | 置信度：确认存在（产物确与源码不一致）
- 触发条件/攻击路径：经 remote-setup.sh + /tmp/pkg.tar.gz 走旧产物路径部署时，得到的是无账户隔离、SYNC_TOKEN 未设则不鉴权的同步服务；install.sh 内嵌 payload（已解码核对）才是与 server/ 一致的新版，二者并存极易误用旧产物。
- 建议修复：删除 deploy/file-service 旧产物或标注废弃，统一以 install.sh 内嵌 bundle 为唯一发布物；CI 增加"产物与 TS 源码一致性"校验。

### S-12 会话令牌以查询参数出现在预览 URL 中
- 位置：server/file-service.ts:144-146（`?token=` 换取会话）；客户端 src/lib/kb-files.ts:26-30、src/lib/note-blocks.ts:117-119 拼 `?token=`
- 严重度：中 | 类型：令牌泄露面 | 置信度：确认存在
- 触发条件/攻击路径：预览 URL 会进浏览器历史、反向代理 access log、Referer（若预览页成为顶层页面后点击外链）；任何拿到 URL 的人可用该令牌冒充用户（有效期 30 天）。
- 建议修复：改为短时效（分钟级）的一次性预览令牌，或由页面同源 fetch 拉字节后用 blob URL 渲染。

### S-13 上传无配额/无磁盘保护，服务端无超时配置
- 位置：server/file-service.ts:28（仅单文件 200MB 上限，无每用户总量/文件数限制）；server/start.ts:21-29（无 `server.requestTimeout`/`headersTimeout`/`maxConnections` 显式配置）
- 严重度：中 | 类型：资源耗尽 DoS | 置信度：确认存在
- 触发条件/攻击路径：已登录用户循环上传 200MB 文件撑爆磁盘；慢速上传（Node 默认 requestTimeout 300s）长期占用连接。单进程服务被拖垮即全部 API 不可用。
- 建议修复：每用户配额 + 磁盘水位保护；显式设置 `server.requestTimeout=30s`、`headersTimeout=10s`、`maxConnections`。

### S-14 install.sh / remote-setup.sh 下载 Node 无校验和
- 位置：deploy/install.sh:33（npmmirror 下载 tar.xz 后直接解压运行）、deploy/remote-setup.sh:7（同）
- 严重度：中 | 类型：供应链 | 置信度：确认存在
- 触发条件/攻击路径：镜像源被劫持/投毒即在服务器执行任意代码（以 root 运行，S-04 叠加）。
- 建议修复：下载后按官方 SHASUMS256.txt 校验，或改用系统包管理器安装。

### S-15 users.json / sessions.json 默认 0644 全局可读
- 位置：server/auth-service.ts:84-90、:105-111（`fs.writeFile` 未指定 mode）
- 严重度：低 | 类型：本地信息泄露 | 置信度：确认存在
- 触发条件/攻击路径：同机任意用户可读到全部 scrypt 口令哈希与全部有效会话令牌（后者可直接冒充）。
- 建议修复：`writeFile(..., { mode: 0o600 })` + `mkdir(..., { recursive: true, mode: 0o700 })`。

## 改进建议（非缺陷，按价值排序）

1. 全链路限流与超时：登录限速、上传配额、`requestTimeout`/`headersTimeout`（与 S-05/S-13 合并实施）。
2. 上传内容治理：服务端按魔数/扩展名定 Content-Type，危险类型强制 attachment 或拒绝（与 S-02 合并）。
3. systemd 加固 + 非 root 运行 + 令牌经 `LoadCredential` 注入（与 S-04 合并）。
4. 预览改短时效令牌或同源 fetch blob URL（与 S-12 合并）。
5. 统一发布物：废弃 deploy/file-service 旧产物，install.sh bundle 加 SHA256 校验（与 S-11/S-14 合并）。
6. 改密即失效旧会话；写回统一"临时文件+fsync+rename"（S-06/S-07/S-08）。
7. dev/preview 默认绑 localhost，allowedHosts 用白名单（S-10）。
8. 500 统一脱敏文案（S-09）；users/sessions 文件 0600（S-15）。

## 已检查但未发现问题的点

- 路径穿越：下载/删除经 `KEY_PATTERN=^[a-z0-9]{8,40}$`（file-service.ts:29）与 `scopedPattern`（:292）双保险；scoped 路径先比对 `scoped[0] !== sessionUser?.userId`（:151、:252）再拼路径，userId 取自服务端会话文件，无外部输入注入面；含 `/` 的 rest 一律 404（:159-162、:256-259）。
- 用户隔离：users/<userId> 目录拼接本身安全；跨用户 scoped 访问被 userId 相等校验阻断。
- 用户枚举：登录对用户不存在与密码错误统一 401 文案（auth-service.ts:250-253）；注册 409 属固有行为。
- 令牌生成：`crypto.randomUUID()`（:218、:256），熵充足；登出确实删除令牌（:276-287）。
- scrypt 参数：默认 N=16384/r=8/p=1、加盐 16 字节（:63-69），强度可接受。
- 请求体限制：auth 10KB（:30）、sync 100MB（:30）、mcp 200MB，超限即 `req.destroy()`（:135、:123、:96）。
- 同步并发：baseRevision 必须等于当前版本否则 409（sync-service.ts:236-242），乐观并发正确；快照写入 temp+rename 原子（:92-99）。
- 上传原子性：字节先写 `.part` 再 rename（file-service.ts:95-121）。
- JSON 解析异常：三个服务均有 try/catch 返回 400。
- Range 请求解析：`^bytes=(\d*)-(\d*)$` + 边界钳制，越界 416（file-service.ts:201-229）。
- MCP 工具输入：limit 全部 clamp（mcp-server.ts:135、:174、:214），无命令执行/文件写入面，快照只读。
- SSRF：model-proxy 白名单前缀匹配（vite.config.ts:48-63），upstream-proxy 对 https 目标且 `shouldBypassProxy` 屏蔽本机/内网（upstream-proxy.ts:49-57），目标地址来自固定预设，无用户可控目标。
- 请求走私：Node http 默认按 CL/TE 规范解析，未见自实现解析风险。
- Bearer 解析（auth-service.ts:58-61）宽松但无害（非 Bearer 时拿整串与会话比对）。

## 疑似但未确认

- 口令哈希比较非常量时间（auth-service.ts:251、:320 用 `!==` 比较 hex 串）：理论上存在时序侧信道，但被比较的是 scrypt 输出（64 字节），且 scrypt 本身耗时抖动远大于比较差异，实际可利用性极低。验证方法：对 `/auth-api/login` 大量采样正确/错误口令的响应时间分布做统计检验（预期无显著差异）。
- 大量并发登录的 scrypt 内存峰值：`scryptSync` 默认 maxmem 32MB/次，并发 50 次约 1.6GB 峰值，可能触发 OOM。验证方法：`ab -n 200 -c 50` 打 /auth-api/login 观察 RSS。
- mcp-server 快照缓存按 mtime 判断（mcp-server.ts:47-50）：同毫秒内两次写入会读到旧缓存。验证方法：脚本连续两次写快照后立即调用工具对比。
- install.sh 第 81 行 80 端口探测的 `grep -qE '(:|\])80[[:space:]]'`：对 `*:8000` 之类不会误匹配，但 `[::]:80` 与非标准 ss 输出格式可能漏判。验证方法：在目标机执行 `ss -ltn` 观察输出格式。

## 复核清单

- [ ] S-01：`curl -si http://<host>/file-api/files/<旧key>`（无 Authorization）应 404/401，实际 200。
- [ ] S-02：上传含 `<script>` 的 .html（Content-Type: text/html），浏览器打开返回 URL 确认脚本执行、`localStorage['mindflow.auth.v1']` 可读。
- [ ] S-03：起 `npm run mcp-bridge`，从任意网页 `fetch('http://localhost:8791/mcp-api/snapshot')` 确认可跨源读取；`POST text/plain` 确认可覆盖。
- [ ] S-04：`systemctl cat mindflow-files` 确认 `User=` 缺失与 `Environment=SYNC_TOKEN=` 明文；`id` 确认进程 root。
- [ ] S-05：对 /auth-api/login 并发 50 并发 200 次请求观察事件循环停顿与内存。
- [ ] S-06：登录拿 token → 改密 → 用旧 token 调 /auth-api/verify，确认仍 200。
- [ ] S-07：两并发 POST /auth-api/login，检查 sessions.json 是否只保留一个会话。
- [ ] S-08：上传中途 `kill -9` 服务进程，检查 snapshot.json / `<key>.json` 是否截断。
- [ ] S-10：`vite` 启动后从局域网另一台机器访问 5173 与任意 Host 头确认可达。
- [ ] S-11：比对 deploy/file-service/sync-service.js 与 server/sync-service.ts 的隔离逻辑差异。
