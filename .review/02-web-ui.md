# Web UI 与状态管理审查

> 审查范围：`src/App.tsx`（2699 行）与 `src/components/*.tsx` 全部组件，必要处核对 `src/lib/*` 契约。只读审查，未修改任何源码，未执行构建。

## 结论摘要

- 整体工程质量较高：副作用清理（监听器 / ResizeObserver / AbortController / objectURL）基本齐全，异步竞态普遍有 `alive/cancelled` 守卫，Markdown 渲染链路对 `javascript:` 等危险协议有白名单防护，未发现 XSS 注入点。
- 最突出的两类问题是**键盘交互层**：全局画布快捷键（App.tsx 的 window keydown）没有排除「焦点在按钮/标签上」的场景，导致 Space/Enter/Delete 双重触发、甚至误删节点；以及**输入法（IME）组合态下 Enter 未拦截**，搜索/重命名等输入框在中文输入确认候选词时会被误触发。
- 数据持久化上存在一条真实链路风险：图片上传失败回退为 data URL 内嵌正文，库 JSON 膨胀后可击穿 localStorage 配额，之后所有保存静默失败（仅首次 toast），刷新即丢改动。
- 自动同步回写（subscribeSyncApplied）会用存储态整体替换内存库并 bump editorEpoch，若恰好覆盖正在编辑的文档，编辑中的未提交草稿会被丢弃（需配置服务器同步才会出现，列为疑似）。
- 未发现 StrictMode 双调用导致的功能性 bug；未发现 dangerouslySetInnerHTML / innerHTML 使用。

## 缺陷清单

### U-01 全局画布快捷键与按钮/标签的键盘操作冲突（Space/Enter/Delete 双重动作）

- **位置**：`src/App.tsx:1922-2055`（守卫 1924-1936；Space 1999-2002；Delete/Backspace 1993-1998；Enter 1989-1992）、`src/components/TabBar.tsx:50-59`
- **严重度**：高
- **类型**：交互缺陷（快捷键冲突 / 键盘可达性）
- **置信度**：确认
- **触发条件**：在「笔记」分区、导图视图、无节点编辑态时，用 Tab 键聚焦任一标签（`role="tab"` 的 div，tabIndex=0）或顶栏按钮后按 Space / Enter / Delete。
- **代码证据**：
  ```ts
  // App.tsx 1924-1936：守卫只排除 INPUT/TEXTAREA/contentEditable/.note-pane/.sidebar，未排除 BUTTON 与 .tabbar
  const inDocEditor = Boolean(target?.closest?.('.doc-editor-wrap'))
  if (target && !inDocEditor &&
      (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' ||
       target.isContentEditable || target.closest?.('.note-pane') ||
       target.closest?.('.sidebar'))) return
  ```
  ```tsx
  // TabBar.tsx 50-59：标签自身的键盘处理
  if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); onActivate(id) }
  if (event.key === 'Delete' || event.key === 'Backspace') { event.preventDefault(); onClose(id) }
  ```
- **影响**：① 聚焦标签按 Enter：TabBar 激活标签的同时，App 的全局处理器又执行 `addSibling`，**凭空多出一个同级节点**；按 Delete：**关闭标签的同时删掉当前选中节点**（批量删除时更严重）；② 聚焦任意顶栏按钮（如「新建导图」）按 Space：全局处理器 `preventDefault()` **吞掉按钮的默认激活行为**，按钮按不动，同时还折叠了节点；鼠标点击按钮后焦点留在按钮上，随后的 Delete 也会误删节点。
- **建议修复**：全局处理器在守卫中补充 `target.tagName === 'BUTTON'` 与 `target.closest('.tabbar, .topbar, .node-toolbar, .zoom-bar')` 排除；或改为仅当 `target.closest('.canvas')` 内的键盘事件才走画布快捷键，按钮/Space 场景交还原生行为。

### U-02 输入法（IME）组合态下 Enter 被误判为提交（系统性）

- **位置**：`src/components/DocSidebar.tsx:361-366`（搜索框）、`504-514` 与 `622-632`（重命名输入框）、`src/components/NoteEditor.tsx:950-957`（文档标题）、`src/components/PdfReader.tsx:649-651`（批注）、`src/components/KbSidebar.tsx:104-112`、`src/components/VaultModal.tsx:103-110`、`src/components/CreateKbModal.tsx:125-130`、`src/components/KbPickerModal.tsx:78-81`
- **严重度**：高（中文用户日常触发）
- **类型**：交互缺陷（IME 组合态误触）
- **置信度**：确认
- **触发条件**：中文/日文输入法组词过程中按 Enter 确认候选词。此时 keydown 的 `key === 'Enter'` 且 `isComposing === true`，但各处处理器均未检查组合态。
- **代码证据**：
  ```tsx
  // DocSidebar.tsx 361-366：搜索框回车直接选中结果
  if (event.key === 'Enter') {
    event.preventDefault()
    const target = results[Math.min(Math.max(activeIndex, 0), results.length - 1)]
    if (target) handlePickResult(target)
  }
  // NoteEditor.tsx 756 与 NodeCard.tsx 116 都有 isComposing 守卫，说明作者知道该风险，但上述输入框漏了
  ```
- **影响**：搜索框：候选确认瞬间被当作回车，跳转并清空搜索，组词中断；重命名框：以半成品组合文本提交标题（DocSidebar 的 `finishRename` 直接 `onRename`），产生残缺标题；文档标题/批注同理。
- **建议修复**：所有 Enter 处理器统一加守卫：`if (event.nativeEvent.isComposing || event.keyCode === 229) return`（React 事件用 `nativeEvent.isComposing`，与 NoteEditor/NodeCard 现有写法一致）。

### U-03 图片上传失败回退 data URL，可击穿 localStorage 配额导致保存失败

- **位置**：`src/components/NoteEditor.tsx:461-478`（`readImage` / `persistImage`）、`src/App.tsx:403-448`（自动保存与失败提示）
- **严重度**：中高
- **类型**：数据与持久化缺陷
- **置信度**：确认（模式与影响链路确认；触发频率取决于文件服务可用性）
- **触发条件**：文件服务不可用/超时时粘贴或选择图片插入笔记 → `persistImage` catch 后退回 `readImage`（base64 data URL）直接写入正文。data URL 约为原图体积的 4/3，多张大图即可让整库 JSON 接近/超过 localStorage 典型 5MB 上限。
- **代码证据**：
  ```ts
  // NoteEditor.tsx 470-478
  const persistImage = async (file: File): Promise<string> => {
    try { const remote = await uploadKbFile(file); return fileUrlOf(remote.key) }
    catch (error) { console.warn('图片上传失败，已退回内嵌 data URL', error); return readImage(file) }
  }
  // App.tsx 407-415：保存抛 QuotaExceededError 时仅 toast 一次（storageWarned 抑制重复提示）
  ```
- **影响**：一旦超限，`saveLibrary` 每次抛异常 → 之后所有编辑**都无法持久化**，仅第一次弹「本地存储空间不足，内容可能未保存」，随后静默；刷新页面后超限之后的所有改动丢失，且用户难以察觉失败是「图片内嵌」引起的。
- **建议修复**：上传失败时不要静默内嵌大图——提示用户并降级为「仅本次会话可见」或压缩到很小尺寸再内嵌；同时在设置/状态栏提供「存储占用」指示，保存失败时状态栏文案要同步（另见 U-06）。

### U-04 自动同步回写可能覆盖正在进行的编辑（丢草稿）

- **位置**：`src/App.tsx:489-510`（subscribeSyncApplied 整体替换 lib 并 `setEditorEpoch`+1）、`src/App.tsx:2187`（NoteEditor `key` 含 editorEpoch）
- **严重度**：中
- **类型**：竞态 / 数据丢失
- **置信度**：疑似（逻辑链路明确，需配置服务器同步并恰好在编辑时触发）
- **触发条件**：开启服务器自动同步后，用户在文档视图输入正文（尚未回车提交到 lines 之外的库状态），此时另一端的变更触发 `subscribeSyncApplied` → `setLib(loadLibrary(...))` + `setEditorEpoch(v+1)` → NoteEditor 因 key 变化**重新挂载**，`initialBody` 取自旧存储，未提交的行草稿被重置。
- **代码证据**：
  ```ts
  // App.tsx 496-503
  const loaded = loadLibrary(registry.currentId)
  libRef.current = loaded; setLib(loaded); ... setEditorEpoch((value) => value + 1)
  ```
- **影响**：编辑中的草稿丢失；极端情况下远端旧数据覆盖本地较新内容（本地 240ms 防抖保存与远端回写之间存在窗口）。
- **建议修复**：回写前比较 `lib.updatedAt` 与本地 `libRef.current.updatedAt`，本地更新时跳过覆盖或提示「远端有更新，是否载入」；重挂载编辑器前先把 textarea 当前值 flush 进库。

### U-05 标签持久化无跨标签页同步、写失败静默

- **位置**：`src/App.tsx:2104-2110`（TABS_KEY 写入；全仓 grep 无任何 `storage` 事件监听）
- **严重度**：低中
- **类型**：持久化 / 多标签页一致性
- **置信度**：确认
- **触发条件**：同一浏览器开两个 MindFlow 标签页分别编辑 → 两边标签/文档状态分叉；或在 localStorage 写满时关闭/新建标签不生效。
- **代码证据**：
  ```ts
  // App.tsx 2104-2110
  useEffect(() => {
    try { localStorage.setItem(TABS_KEY, JSON.stringify({ tabs })) }
    catch { /* 存储失败不影响当前会话 */ }
  }, [tabs])
  ```
- **影响**：多标签页场景下互相看不到对方的改动（这是产品级限制，可接受），但**写失败完全无提示**，用户以为标签已记住。
- **建议修复**：写失败时 toast 一次；需要跨标签页一致性的场景监听 `storage` 事件做合并提示。

### U-06 状态栏恒显示「已保存到本地」，与保存失败矛盾

- **位置**：`src/components/StatusBar.tsx:27-31` vs `src/App.tsx:407-415`
- **严重度**：低
- **类型**：错误提示不可见 / 状态不一致
- **置信度**：确认
- **触发条件**：localStorage 配额超限（U-03 场景）或隐私模式下写入失败。
- **代码证据**：
  ```tsx
  // StatusBar.tsx 27-30：纯静态文案，无保存状态入参
  <span className="statusbar-saved"><span className="save-dot" />已保存到本地</span>
  ```
- **影响**：App 已弹「内容可能未保存」，状态栏却仍宣称已保存，误导用户。
- **建议修复**：把保存状态（ok/failed/未保存）作为 prop 传入状态栏，失败时显示「保存失败」并变色。

### U-07 PDF 页码输入逐字符跳转

- **位置**：`src/components/PdfReader.tsx:542-550`
- **严重度**：低
- **类型**：交互缺陷
- **置信度**：确认
- **触发条件**：在页码框输入多位页码（如 42）。
- **代码证据**：
  ```tsx
  <input value={currentPage} onChange={(e) => {
    const value = Number(e.target.value.replace(/\D/g, ''))
    if (value) goToPage(value)   // 每敲一位就跳转一次：4 → 42
  }} />
  ```
- **影响**：输入过程被反复跳转打断；受控 value 回弹造成光标跳动。
- **建议修复**：改为失焦/回车提交，或本地 draft state + 回车确认。

### U-08 Ray「重新生成」与删除消息未串行化

- **位置**：`src/components/RayView.tsx:452-458`
- **严重度**：低
- **类型**：竞态 / 数据一致性
- **置信度**：确认（弱——依赖删除接口失败）
- **触发条件**：点「重新生成」时 `deleteMessage` 网络失败。
- **代码证据**：
  ```ts
  const regenerate = (message: KbMessage) => {
    if (streamingId || !message.question) return
    setMessages((current) => current.filter((item) => item.id !== message.id))
    void deleteMessage(message.id)   // 未 await，失败无提示
    void ask(question)
  }
  ```
- **影响**：UI 已移除旧消息但存储中残留，重新生成后同一问题出现两次；删除失败无任何反馈。
- **建议修复**：`await deleteMessage(...)` 后再 `ask`，失败时 toast 并保留原消息。

### U-09 异步插图在笔记面板关闭后仍写状态（图片静默丢失）

- **位置**：`src/components/NoteEditor.tsx:481-519`（`insertImages`/`replaceImages`）、`src/App.tsx:1450-1475`（closeNote 460ms 后卸载）
- **严重度**：低
- **类型**：竞态 / 状态一致性
- **置信度**：确认（弱）
- **触发条件**：选图后立刻按 Esc 关闭笔记分栏，上传/读图尚未完成。
- **代码证据**：`insertImages` 中 `await Promise.all(...)` 之后直接 `setLines(next)`，无 `closedRef` 检查（`close()` 里设置了 `closedRef`，但插图路径没用它）。
- **影响**：面板已卸载，插入的图片丢失且无提示（React 18 下 setState 对卸载组件为 no-op）。
- **建议修复**：await 后检查 `closedRef.current`，为真则放弃写入并 toast「笔记已关闭，图片未插入」。

### U-10 两处短定时器未纳入清理

- **位置**：`src/components/NoteEditor.tsx:268-272`（150ms 格式条抑制）、`src/components/PdfReader.tsx:415-493`（mouseup 后 10ms 取选区）
- **严重度**：低
- **类型**：清理函数缺失（内存/状态泄漏模式）
- **置信度**：确认
- **代码证据**：
  ```ts
  // NoteEditor.tsx 268-272：effect 无清理
  suppressFormatRef.current = true
  element.setSelectionRange(range[0], range[1])
  window.setTimeout(() => { suppressFormatRef.current = false }, 150)
  ```
- **影响**：组件卸载后定时器仍触发 setState（React 18 为 no-op，无功能错误，但属泄漏模式，且 `suppressFormatRef` 在重挂载后可能残留 true，导致格式条不出现）。
- **建议修复**：effect 内 `return () => window.clearTimeout(timer)`；PdfReader 的 mouseup 定时器改存 ref 并在 effect/卸载时清理。

### U-11 搜索防抖依赖 `sources` 导致结果抖动（低）

- **位置**：`src/components/KbSourcesPanel.tsx:102-116`
- **严重度**：低
- **类型**：性能 / 体验
- **置信度**：确认
- **代码证据**：依赖数组含 `sources`，解析队列每广播一次状态（queued→parsing→done）都重跑检索；160ms 防抖可缓解，但大批量导入时结果列表会反复重排。
- **建议修复**：检索只依赖 `query/typeFilter/tagFilter/kb.id`，`sources` 变化时仅在非搜索态刷新列表。

## 改进建议（非缺陷，按价值排序）

1. **全局快捷键守卫统一收口**：把「焦点在可交互控件内则不处理画布快捷键」抽成单一工具函数（排除 BUTTON/role=tab/.tabbar/.topbar/.sidebar/.note-pane），避免 U-01 这类问题再次出现。
2. **IME 守卫统一收口**：项目已有 `isComposing` 守卫先例（NoteEditor/NodeCard/RayView），建议对全部 Enter/Escape/Delete 处理器做一次普查补全（U-02 清单见上）。
3. **大库保存性能**：`saveLibrary` 每次 commit 后全量 `JSON.stringify` 整库写 localStorage（App.tsx:403-448），大库（数百页 + 图片链接）每次按键批都会序列化 MB 级 JSON，建议增量/分片或降级为 IndexedDB。
4. **setState updater 内副作用**：DocSidebar.tsx:205-214、RayView.tsx:227-242 在 updater 里写 localStorage / `saveRaySessions`，StrictMode 下会双执行（幂等所以未炸），应移到 updater 之外的 effect 或事件回调。
5. **画布键盘可达性**：MindMapCanvas 的平移/缩放只能鼠标（滚轮/中键），键盘用户无法操作画布；建议补方向键平移 + +/- 缩放（焦点在画布时）。TabBar 的 `role=tab` 缺 `aria-controls`/tabpanel 关联。
6. **多标签页策略明确化**：目前两个标签页各自持有内存库、最后保存者覆盖（U-05），至少在 UI 上提示「同一库已在其他标签页打开」。
7. **PdfReader 页码输入本地草稿**（U-07）与 **RayView 发送按钮防双击**（`ask` 依赖 state `streamingId`，快速连点在 re-render 前理论可双发，建议加 ref 锁）。

## 已检查但未发现问题的点

- **XSS/渲染安全**：全仓无 `dangerouslySetInnerHTML`/`innerHTML`；行内 Markdown 链接走 `safeHref` 白名单（`src/lib/inline-markdown.tsx:20-24`，仅 http(s)/mailto/#）；媒体 URL 走 `safeUrl`（`src/lib/note-blocks.ts:109-112`）、图片仅放行 raster data URL（122-127）、iframe 仅 YouTube/Vimeo 白名单（135-144）；答案正文经 `renderInlineMarkdown` 渲染（KbBits AnswerContent）。**未发现 javascript:/data:html 注入路径**。
- **objectURL 生命周期**：导出（App.tsx:1861/1880）、封面（CreateKbModal.tsx:36）、MCP 配置下载（LibraryFileModal.tsx:138）均有 revoke。
- **监听器/观察者清理**：DocSidebar、RayView、Ribbon、SettingsModal、SourcePreview、NoteLinkPicker、VaultModal、SettingsView、PdfReader、MindMapCanvas(wheel)、NoteEditor(selectionchange/pointerdown/escape) 全部成对移除；ResizeObserver 均 disconnect。
- **异步竞态守卫**：PdfReader 加载/渲染全程 `alive` 标志 + task cancel；RayView AbortController 在卸载/切会话/停止时 abort，abort 分支正确落 partial 消息；KbSourcesPanel 检索防抖有 cancelled 旗标。
- **受控/非受控**：搜索、标题、重命名等输入均为受控；文件输入统一在 onChange 后 `value=''` 重置，可重复选择同一文件。
- **撤销栈**：commit/undo/redo 基于 ref 快照 + 范围限制（只撤当前文件或全局），连续输入 700ms 合并且跨文件切分时正确打断。
- **StrictMode**：双执行副作用均幂等（订阅成对、保存幂等），未发现功能性 bug。

## 疑似但未确认（附验证方法）

1. **U-04 自动同步覆盖编辑**：验证——配置同步服务器并在 A 端编辑文档正文不提交，同时在 B 端触发一次变更并等待回写，观察 A 端编辑器是否重挂载、草稿是否丢失。
2. **RayView ask 双提交**：验证——在极低端机/大库下快速双击「发送」按钮（或连发两次 Enter），检查是否出现两条 user 消息与两路流式请求（可加 `console.count('ask')` 观测）。
3. **本地仓库启动恢复与内存态竞态**（App.tsx:803-836）：启动时从磁盘读取成功会 `resetVaultSession(loaded, true)`，若用户在读取完成前已操作界面，可能被回滚。验证——在慢速 U 盘上打开本地仓库仓库，立即在恢复完成前编辑。
4. **docCache 常驻**（PdfReader.tsx:84-96）：模块级缓存最多 3 份 PDF 文档且从不主动 destroy（仅 LRU 淘汰时 destroy），长时间会话内存占用偏高。验证——反复打开 4 份以上大 PDF，观测内存。

## 复核清单

- [ ] 在 DevTools 中聚焦一个标签后按 Enter/Delete，确认是否双重动作（U-01）
- [ ] 中文输入法下在搜索框/重命名框按 Enter 确认候选，验证是否误提交（U-02）
- [ ] 断网后粘贴一张 >1MB 图片，重复多张，触发保存失败并刷新验证数据丢失（U-03）
- [ ] 配置同步服务器后按 U-04 方法验证草稿丢失
- [ ] 检查状态栏在保存失败时的文案（U-06）
- [ ] 确认所有 Enter 处理器补齐 `isComposing` 守卫（U-02 清单 8 处）
