# MindFlow · 页面与块知识库（Ray 问答）

一个完全跑在浏览器里的本地知识工作台：每个页面由块树组成，同一页面可以在「导图」与「文档」两种视图之间切换；把资料收进知识库后，用 Ray 带着引用回答问题。页面、块与检索索引保存在本机浏览器；上传的原始文件（PDF / 图片 / Word 等）存到你自己的文件服务，按 URL 预览。

## 核心功能

### 页面与双视图

- 只有一种内容实体「页面」：页面包含块树，标题是唯一来源，块有标题（text）与正文（body）
- 顶栏「导图 / 文档」切换同一页面的两种视图：导图视图编辑块结构，文档视图编辑页面正文
- 文档视图下方的「页面结构」列出页面里的块，点按切回导图并选中对应块
- 导图视图：纯白画布、自动树形布局，节点宽度随内容变化，拖拽可自由摆放，`整理` 恢复自动布局并居中
- `Tab` 加子块、`Enter` 加同级、`Delete` 删除、`F2` / 双击重命名、`Space` 折叠分支（折叠后显示子块数）
- 中键 / 空白处拖拽平移，`⌘/Ctrl + 滚轮` 缩放，右下角缩放条与「适应画布」
- 框选多个块后整体拖动或批量删除；`⌘/Ctrl + Z` 撤销、`⇧ + ⌘/Ctrl + Z` 重做
- 撤销栈按页面隔离：切换页面不会误撤其他页面的内容

### 节点与笔记

- 新建导图即创建一个 Markdown 页面：根节点就是页面标题，文档视图编辑正文
- 添加子节点时可以把节点链接到笔记库里已有的 Markdown 页面，或直接新建一篇笔记
- 节点模式（侧栏切换）：
  - 创造：每次添加子节点都直接新建笔记，不提供链接选项
  - 流动：优先展示已有笔记列表，也可以改为新建笔记（默认）
  - 自由：每次添加节点都先选择「新建笔记」还是「链接已有笔记」
- 关联节点显示笔记图标，标题跟随笔记标题；点击节点打开对应笔记，`Ctrl / Cmd + 点击` 查看节点笔记
- 节点与笔记的关联以 `[标题](页面.md)` 写入 Markdown，删除笔记页面时关联节点自动退化为普通节点

### 文档视图与块正文

- 文档视图：大标题输入、正文实时保存、顶部格式工具条（加粗 / 斜体 / 删除线 / 行内代码 / H1 / H2 / 列表 / 引用 / 链接）、右下角实时字数
- 阅读模式：窄列排版、顶部模式条与字数，可在编辑 / 阅读间切换
- 块正文：`Ctrl`（macOS 也可 `Cmd`）点击导图块，画布收窄、正文从右侧推开
- `/` 块菜单：标题、列表、待办、折叠列表、标注、引用、表格、分隔线、代码、图片、视频 / 音频 / 文件 / 书签 / 页面；支持关键字过滤、上下键选择、回车插入、Esc 关闭
- 插入文本类块后保留源码编辑态并选中示例文字，回车后按块样式渲染；点回该行可继续改源码
- 选中文字可设置文字色与背景色（以安全行内标记保存）

### 页面、文件夹与检索

- 列表只列页面：导图视图与文档视图都是页面，另有知识库；可新建、重命名、删除、移动
- 多级文件夹：新建、重命名、移动、删除（内容上移到上一级，不丢数据），展开状态持久化
- 标题搜索（`⌘/Ctrl + K`）、按视图筛选、最近打开；`↑` `↓` 选择、`Enter` 打开
- 库内页面标题唯一，重名自动追加序号

### 库文件导入导出

- 导出单个 `.mindflow.json`（格式 `mindflow-library` v4）：包含页面、块、正文、文件夹与图片
- 导入时校验格式与版本（兼容 v3，自动迁移为 v4），可选「合并」或「覆盖」，导入前写入备份并保留撤销记录
- 每次保存会把上一版库写入备份键，主数据损坏时可自动恢复

### 知识库与 Ray

- 知识库三个页签：资料库、AI 问答、关联内容
- 资料导入：本地文件（PDF / Word `.docx` / Markdown / 纯文本 / 图片）、网页链接、粘贴文本；导入后切分片段并建立本地索引
- 本地检索：BM25（中文按二元词组、英文按单词），命中片段连同来源一起送入模型
- AI 问答：流式输出、回答里带 `[n]` 引用编号，点击可定位原文片段并高亮；支持停止、重新生成、保存为笔记
- Ray 页面（点图标栏 Ray 头像进入）：独立检索首页（知识库范围选择、模型选择、四个快捷提问）、回答头像 / 思考与生成状态；会话单独保存，不混入各知识库自己的问答记录

### 多标签、分屏与状态栏

- 顶部标签页：切换、关闭、溢出滚动，刷新后恢复
- 左右分屏同时看两份内容；前进 / 后退导航
- 底部状态栏：词数 / 字符数、页面块数、保存状态

## 技术栈与运行

- React 19 + TypeScript + Vite 8
- 自研树形布局与 SVG 连线，无第三方图库 / UI 组件库
- `mammoth` 解析 `.docx`，`pdfjs-dist` 提取 PDF 文本层
- `oxlint` 做静态检查

```bash
npm install
npm run dev        # http://localhost:5173/
npm run build      # 类型检查 + 生产构建，产物在 dist/
npm run preview    # http://localhost:4173/ 预览构建产物
npm run lint       # oxlint
npm run mock:model # 本地 OpenAI 兼容 mock，http://localhost:8787/v1
```

`mock:model` 只用于无 key 联调：它按收到的检索资料生成带 `[n]` 引用的流式回答，便于验证问答链路。

## 模型接入

模型设置面板为三步：选择服务商 → 选择或输入模型名 → 填入 API key，保存前可测试连通性。

| 服务商 | 预设地址 | 默认模型 | 开发代理前缀 |
| --- | --- | --- | --- |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` | `/model-proxy/deepseek` |
| 智谱 GLM | `https://open.bigmodel.cn/api/paas/v4` | `glm-4.6` | `/model-proxy/zhipu` |
| 月之暗面 Kimi | `https://api.moonshot.cn/v1` | `kimi-k2-0905-preview` | `/model-proxy/moonshot` |
| 阿里云百炼 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus` | `/model-proxy/dashscope` |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` | `/model-proxy/openai` |
| TeleAI | 预设地址 | `Xing4.1-Preview` | `/model-proxy/teleai` |
| 自定义 | 自行填写（支持 Base URL 或完整 `…/chat/completions`） | 自行填写 | 无（浏览器直连） |

- **key 只存本机**：模型名与地址存在 `localStorage`，key 按服务商分别存在 `localStorage`（`mindflow.model.keys.v1`），不写进源码、不上传、不回显
- **开发代理**：`vite.config.ts` 按预设生成 `/model-proxy/<id>` 白名单转发，并拦掉未登记的 `/model-proxy` 路径，避免变成开放代理
- **生产代理**：必须在自己的反向代理上按同样规则配置白名单前缀并转发到对应服务商；前端只认这些同源前缀，不提供任意地址转发
- 兼容不同服务商的响应字段差异，处理 SSE 流式、中止，并对鉴权、限流、模型不存在、跨域、超时给出分类提示

## 目录结构

```
src/
├── App.tsx                应用外壳：库状态、标签页、路由式视图切换、快捷键
├── components/            Ribbon、DocSidebar、MindMapCanvas、NoteEditor、
│                          KnowledgeBaseView、KbChatPanel、RayView、
│                          SettingsModal、各类弹层与图标
├── lib/                   纯逻辑：library、tree、layout、kb-store、
│                          kb-parse、kb-search、kb-ingest、model-client、model-providers、
│                          auth（账户会话）、sync（服务器同步）
├── index.css              主题 token 与全部样式
├── types.ts               库 / 页面 / 块类型
└── main.tsx               入口
server/
├── auth-service.ts        账户服务：注册 / 登录 / 会话 / 修改密码（scrypt 加盐）
├── sync-service.ts        按用户隔离的同步快照（旧 SYNC_TOKEN 模式兼容）
├── file-service.ts        文件服务：账户用户目录隔离 + 旧版根目录兼容
└── start.ts               独立服务入口（file + sync + auth）
 android/app/src/main/java/com/mindflow/app/
├── auth/                  AuthStore（会话存储）+ AuthClient（认证请求）
├── sync/                  VaultCodec（Markdown 仓库编解码）+ SyncClient + SyncEngine（三方合并）
├── kb/                    KbStore / KbIngest / KbSearch / KbUpload（资料库核心）
├── pages/KbScreen.kt      资料库界面
└── settings/AuthScreen.kt 登录 / 注册页
public/
├── brand/                 运行期引用的品牌资源（logo / icons / ray，svg + png）
├── cursors/               画布鼠标样式
└── favicon.svg            站点图标
assets/ray-brand-kit/      设计原始物料（SVG/PNG、USAGE.md、展示页），运行不依赖
mock/model-server.mjs      本地 OpenAI 兼容 mock 服务
index.html                 页面入口
vite.config.ts             开发服务器、模型代理白名单、代理护栏
package.json               依赖与脚本
```

## 数据模型与存储位置

**localStorage**

| 键 | 内容 |
| --- | --- |
| `mindflow.vault.v1` | Markdown 库：`files`（`路径.md` → Markdown 内容）、空文件夹、当前页面；每页一个文件，目录即文件夹 |
| `mindflow.vault.v1.backup` | 上一版 Markdown 库快照，用于自动恢复 |
| `mindflow.library.v3` | 旧版 JSON 库，首次启动时迁移成 Markdown 库，保留作备份 |
| `mindflow.tabs.v1` | 打开中的标签页 id |
| `mindflow.sidebar.v1` | 文件树文件夹展开状态 |
| `mindflow.kb.v1` | 知识库元信息（名称、描述、创建 / 更新时间、资料数） |
| `mindflow.model.v1` | 当前服务商、各服务商选中的模型、自定义接口地址 |
| `mindflow.model.keys.v1` | 按服务商保存的 API key（本机明文） |
| `mindflow.auth.v1` | 账户会话：token + userId + username（本机明文） |
| `mindflow.library.v2` / `mindflow.doc.v1` | 旧版数据，只读用于迁移，不自动删除 |

**IndexedDB**（库名 `mindflow.kb.v1`）

| 表 | 内容 |
| --- | --- |
| `sources` | 知识库资料：标题、来源、类型、正文、解析状态、时间 |
| `chunks` | 切分后的片段，带 `kbId` / `sourceId` 索引，用于 BM25 检索 |
| `messages` | 问答消息（含引用、失败标记、检索范围）；Ray 会话以 `kbId = "ray"` 单独存一条线程 |

限制：localStorage 约 5MB，思维导图 / 文档与内联图片都算在内，写满会提示「本地存储空间不足」；IndexedDB 配额更大但同样受浏览器策略与「清除站点数据」影响。数据不跨设备同步，换浏览器、隐私模式结束或清理站点数据都会丢失。

## 已知限制

- **图片**：新插入的图片会上传到文件服务，正文只保留链接；旧笔记里的 `data:` 内嵌图片仍按原样渲染，暂不自动迁移
- **PDF 不做 OCR**：只取 PDF 的文本层，扫描件 / 图片型 PDF 拿不到正文；知识库里的图片也只保存原图，不做文字识别
- **网页抓取受 CORS**：添加网页链接是浏览器直连抓取，目标站点不允许跨域时抓不到正文，会保留标题与链接并给出提示
- **知识库数据不随库文件导出**：`.mindflow.json` / Markdown 库 `.zip` 只包含页面 / 块 / 正文 / 文件夹等页面数据，知识库资料、片段与问答记录存在 IndexedDB，需要单独备份（目前未提供导出）
- **模型依赖外网与 key**：没有配置模型时，问答会明确提示去设置，不会伪造回答；服务商限流、欠费、模型下线都会按错误分类提示
- **移动端未适配**：界面按 900px 以上桌面宽度设计，窄屏只做元素收敛，没做触摸手势与移动端布局优化
- **Android 客户端**：`android/` 是独立的 Kotlin + Jetpack Compose 客户端，已实现与 PC 同构的 Markdown 仓库同步（`/sync-api` 三方合并）与资料库（PDF / Word / 文本 / 图片 / 网页导入、BM25 检索、文件服务上传），详见 `android/README.md`；上面这条「移动端未适配」指的是 Web 构建本身
- **无协作与版本历史**：账户体系已提供注册 / 登录 / 修改密码与按用户隔离的同步，但仍是单人单库，没有多人协作与历史版本

## 打包与部署

- 源码包不含 `node_modules`、`dist` 与测试脚本，`npm install` 后即可运行
- 构建产物 `dist/` 为纯静态文件，可直接托管；`public/brand` 会原样复制到 `dist/brand`，品牌资源以 `/brand/...` 绝对路径引用，部署时不要改路径
- 生产环境必须自行配置 `/model-proxy/<provider>` 的同源反向代理（仅白名单），否则浏览器直连服务商会遇到跨域
- 上传文件依赖文件服务：`npm run storage` 启动独立进程（默认 `127.0.0.1:8790`，文件存 `storage/files`），线上用反向代理把 `/file-api` 指到它；前端可用 `VITE_FILE_API_BASE` 指定完整前缀（例如 `http://<服务器 IP>/file-api`）
- 应用是单页应用、无前端路由路径，静态托管按根路径即可，无需额外的 history fallback 规则
- `assets/ray-brand-kit` 只是设计交付物料，不参与构建与运行，可按需删除
- 备份提醒：清除浏览器站点数据会同时清掉 localStorage 与 IndexedDB，升级或换机前先用「库文件」导出 Markdown 库（.zip）或 JSON 库

## 账户体系

MindFlow 的账户体系由同一台服务器上的 `/auth-api` 提供，三端（Web / Electron 桌面、Android）共用：

- **注册 / 登录 / 修改密码 / 退出**：用户名 2-32 位（字母、数字、下划线、中文），密码至少 6 位；密码用 scrypt 加盐哈希，会话令牌是随机 UUID，有效期 30 天，登录时顺带清理过期会话
- **按用户隔离**：登录后同步快照存到 `SYNC_DIR/users/<userId>/snapshot.json`，文件存到 `FILE_STORAGE_DIR/users/<userId>/`，不同账户互不可见；旧版 `SYNC_TOKEN` 共享快照继续可用（`SYNC_DIR/snapshot.json`），老客户端不会失效
- **令牌只存本机**：Web / Electron 存 `localStorage` 的 `mindflow.auth.v1`，Android 存 SharedPreferences 的 `mindflow.android.auth.v1`；不写进源码、不进库文件、不随同步上传
- **接口**：`POST /auth-api/register`、`POST /auth-api/login`、`GET /auth-api/verify`、`POST /auth-api/logout`、`POST /auth-api/password`（后三个需 `Authorization: Bearer <token>`）
- **文件预览**：`<img>` / `<video>` 标签无法带请求头，渲染时由前端在 `/file-api/files/<key>` 后附加 `?token=`；存进笔记的链接不含令牌
- **未登录也能用**：账户只影响同步与文件上传；纯本地编辑不需要登录

## 服务器同步部署

同步需要一台你自己能登录的 Linux 服务器。`deploy/install.sh` 是自包含的一键脚本：装 Node、部署 `/file-api`、`/sync-api` 与 `/auth-api`、随机生成访问令牌、注册 systemd 开机自启、自测接口，最后打印一行 `MFSYNC:` 连接码。脚本可重复执行，已存在的 `SYNC_TOKEN` 会沿用，不会让已配好的客户端失效。

### 方式一：交给 AI Agent 执行

把下面整段复制给 Trae / Cursor / Claude Code 等能执行命令的 Agent，替换三处占位符即可：

```text
你是一名运维助手，请帮我在我的云服务器上部署 MindFlow 的同步服务。

服务器信息：
- 公网 IP：{{服务器IP}}
- SSH 用户：{{SSH用户，通常是 root 或 ubuntu}}
- SSH 私钥：{{私钥在本机的路径，例如 ~/.ssh/id_ed25519}}

按顺序执行，任一步失败就停下来告诉我原因，不要跳过或猜测：

1. 验证 SSH 能登录：
   ssh -i {{SSH私钥}} -o BatchMode=yes -o ConnectTimeout=8 {{SSH用户}}@{{服务器IP}} 'uname -m; id -u'

2. 执行一键部署（会自动安装 Node、部署 file-api 与 sync-api、生成专用访问令牌、注册开机自启并自测）。
   国内服务器访问 GitHub 可能超时，所以先用 GitHub 源、失败再用镜像，最后执行：
   ssh -i {{SSH私钥}} {{SSH用户}}@{{服务器IP}} 'curl -fsSL --max-time 20 https://raw.githubusercontent.com/safecodefunfun/mindflow/main/deploy/install.sh -o /tmp/mf-install.sh || curl -fsSL --max-time 20 https://gh-proxy.com/https://raw.githubusercontent.com/safecodefunfun/mindflow/main/deploy/install.sh -o /tmp/mf-install.sh; sudo sh /tmp/mf-install.sh'

3. 从脚本输出里原样提取以 MFSYNC: 开头的整行连接码，完整发给我。

4. 如果脚本提示端口不是 80，明确告诉我需要在云控制台放行哪个 TCP 端口。

约束：
- SSH 默认端口 22，如果服务器改过端口请在命令里加 -p
- 如果 SSH 报 Permission denied，只告诉我密钥路径或用户名可能不对，不要尝试其他用户名
- 不要修改服务器上现有的 Nginx、防火墙或安全组规则；需要放行端口时只提示我自己去操作
- 不要重复部署第二次
- 不要把访问令牌写进任何文件，也不要提交到仓库
- 两个下载地址都失败时，停下来告诉我，不要尝试其他镜像

结束后给我三行：服务器地址、需要放行的端口、MFSYNC 连接码。
```

### 方式二：自己执行

```bash
ssh -i <私钥> <用户>@<服务器IP>
curl -fsSL --max-time 20 https://raw.githubusercontent.com/safecodefunfun/mindflow/main/deploy/install.sh -o /tmp/mf-install.sh \
  || curl -fsSL --max-time 20 https://gh-proxy.com/https://raw.githubusercontent.com/safecodefunfun/mindflow/main/deploy/install.sh -o /tmp/mf-install.sh
sudo sh /tmp/mf-install.sh
```

### 拿到连接码之后

打开 MindFlow →「设置」→「AI 与同步」→ 在「连接码」里粘贴整行 `MFSYNC:...` → 点「测试连接」→ 连通后保存并勾选自动同步。连接码已经包含服务器地址和令牌，不需要再手动填两个输入框。

### 说明

- 只有 IP 没有域名时无法申请免费证书，同步会走 HTTP 明文；令牌是 24 字节随机值，不要复用其他服务密码，长期公网使用建议自行加 HTTPS 反向代理
- 80 端口被其他服务占用时脚本会自动改用 8790，并在输出里给出 Nginx 反代片段
- 同步服务是整个进程只存一份快照，适合「一个人多台设备」或小团队共用；不同用户请各自部署一台，否则会互相覆盖数据
