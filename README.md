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

### 页面/块引用与入口

- `Alt + U` 把选中块变成引用块，引用其他页面或块，显示目标实时内容与虚线样式，点击跳转
- `Alt + I` 以块名创建文档页面，块变成绿色入口节点（入口即指向子页面的链接）
- 顶栏「关系」查看当前页面的入链 / 出链，块工具栏查看单个块的链接，弹层可直接跳转
- 目标被删除后进入「失效引用」面板，可定位来源、重新指定目标或删除引用
- 循环引用检测：不能引用自身，也不能通过页面 / 块引用形成环路

### 库文件导入导出

- 导出单个 `.mindflow.json`（格式 `mindflow-library` v4）：包含页面、块、正文、文件夹、图片与链接关系
- 导入时校验格式与版本（兼容 v3，自动迁移为 v4），可选「合并」或「覆盖」，导入前写入备份并保留撤销记录
- 每次保存会把上一版库写入备份键，主数据损坏时可自动恢复

### 关系图谱

- 力导向布局的浅色画布，导图页面为圆角方块、文档页面为圆点、块为小圆点
- 引用为实线、入口为虚线；无链接块以虚线圆环标记并单独分组
- 滚轮缩放、拖动空白平移、拖动节点调整、点击跳转；可按类型 / 连接状态筛选

### 知识库与 Ray

- 知识库三个页签：资料库、AI 问答、关联内容
- 资料导入：本地文件（PDF / Word `.docx` / Markdown / 纯文本 / 图片）、网页链接、粘贴文本；导入后切分片段并建立本地索引
- 本地检索：BM25（中文按二元词组、英文按单词），命中片段连同来源一起送入模型
- AI 问答：流式输出、回答里带 `[n]` 引用编号，点击可定位原文片段并高亮；支持停止、重新生成、保存为笔记
- Ray 页面（点图标栏 Ray 头像进入）：独立检索首页（知识库范围选择、模型选择、四个快捷提问）、回答头像 / 思考与生成状态、会话历史按今天 / 过去 30 天 / 更早分组；会话单独保存，不混入各知识库自己的问答记录

### 多标签、分屏与状态栏

- 顶部标签页：切换、关闭、溢出滚动，刷新后恢复
- 左右分屏同时看两份内容；前进 / 后退导航
- 底部状态栏：入链数、词数 / 字符数、页面块数、保存状态

## 技术栈与运行

- React 19 + TypeScript + Vite 8
- 自研树形布局、力导向图谱与 SVG 连线，无第三方图库 / UI 组件库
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
│                          KnowledgeBaseView、KbChatPanel、RayView、RaySidebar、
│                          GraphView、SettingsModal、各类弹层与图标
├── lib/                   纯逻辑：library、tree、layout、graph、kb-store、
│                          kb-parse、kb-search、kb-ingest、model-client、model-providers
├── index.css              主题 token 与全部样式
├── types.ts               库 / 页面 / 块类型
└── main.tsx               入口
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
- **知识库数据不随库文件导出**：`.mindflow.json` / Markdown 库 `.zip` 只包含页面 / 块 / 正文 / 文件夹 / 引用关系，知识库资料、片段与问答记录存在 IndexedDB，需要单独备份（目前未提供导出）
- **模型依赖外网与 key**：没有配置模型时，问答会明确提示去设置，不会伪造回答；服务商限流、欠费、模型下线都会按错误分类提示
- **移动端未适配**：界面按 900px 以上桌面宽度设计，窄屏只做元素收敛，没做触摸手势与移动端布局优化
- **大图性能**：关系图谱为本地力导向计算，几百个节点可用，节点再多首次布局会明显变慢
- **单机单人**：没有账号、协作、版本历史与云同步

## 打包与部署

- 源码包不含 `node_modules`、`dist` 与测试脚本，`npm install` 后即可运行
- 构建产物 `dist/` 为纯静态文件，可直接托管；`public/brand` 会原样复制到 `dist/brand`，品牌资源以 `/brand/...` 绝对路径引用，部署时不要改路径
- 生产环境必须自行配置 `/model-proxy/<provider>` 的同源反向代理（仅白名单），否则浏览器直连服务商会遇到跨域
- 上传文件依赖文件服务：`npm run storage` 启动独立进程（默认 `127.0.0.1:8790`，文件存 `storage/files`），线上用反向代理把 `/file-api` 指到它；前端可用 `VITE_FILE_API_BASE` 指定完整前缀（例如 `http://<服务器 IP>/file-api`）
- 应用是单页应用、无前端路由路径，静态托管按根路径即可，无需额外的 history fallback 规则
- `assets/ray-brand-kit` 只是设计交付物料，不参与构建与运行，可按需删除
- 备份提醒：清除浏览器站点数据会同时清掉 localStorage 与 IndexedDB，升级或换机前先用「库文件」导出 Markdown 库（.zip）或 JSON 库
