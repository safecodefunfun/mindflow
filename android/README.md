# MindFlow for Android · 阶段一

Kotlin + Jetpack Compose 的 Android 客户端。当前阶段交付的是**可运行工程骨架**：应用外壳、导图 / 文档双视图入口、设置入口、空状态、浅色 / 深色主题与品牌资源接入。

> 状态说明：页面、块、检索与同步尚未接入真实存储；示例内容只存在内存里，退出应用后回到空状态。未做的部分在文中逐项标注，不把骨架当作可用版本。

---

## 1. 技术选型

| 项目 | 选择 | 理由 |
| --- | --- | --- |
| 语言 / UI | Kotlin 2.0.21 + Jetpack Compose（BOM 2024.12.01） | PC 端是 React 19 + 自研 SVG 布局，DOM/CSS 无法直接搬到 Android；Compose 的声明式模型与 React 最接近，树形布局、主题 token、状态切换可以按同样的思路实现。 |
| 构建 | Gradle 8.9 + Kotlin DSL + AGP 8.7.3 | 与 Android Studio 当前稳定工具链匹配；版本目录 `gradle/libs.versions.toml` 统一依赖，后续升级只改一处。 |
| SDK | minSdk 26 / compileSdk 35 / targetSdk 35 | Android 8.0 起可用自适应图标；API 26+ 覆盖足够广，避免为旧系统维护两套主题与图标。 |
| JDK | 17 | AGP 8.x 要求；`core:model` 也固定 JVM 17，便于后续抽成 KMP 共享模块。 |
| 依赖 | 仅 Compose / Material3 / Lifecycle / Activity | 不引入第三方图库或 UI 库，延续 PC 端「自研布局 + 设计令牌」的路线；品牌图标全部来自仓库内品牌物料。 |
| 存储 / 网络 | 阶段一未接入 | 主题与字号用 `SharedPreferences`；页面数据只在内存。阶段二再接本地库与 `/sync-api`。 |

### 为什么不是 WebView / React Native / KMP UI

- **WebView 套壳**：能最快复用 PC 页面，但触摸手势、输入法、性能、离线存储边界都要另做一套适配，而且 PC 的鼠标/键盘快捷键体系无法直接映射，最终会变成「移动端另起交互」。
- **React Native**：仍需重写 SVG 画布与块编辑器，收益主要是 JS 复用；团队当前 Android 侧以 Kotlin 为主，维护成本更高。
- **KMP UI（Compose Multiplatform）**：可以作为后续选项；阶段一先把数据契约抽成纯 Kotlin 的 `core:model`，它已经是 JVM 模块，未来可以被 KMP / 服务端工具复用。UI 仍用 Android Compose，避免为 iOS / 桌面额外承担适配成本。

---

## 2. 模块划分与包结构

```
android/
├── settings.gradle.kts              # :app / :core:model / :core:designsystem
├── build.gradle.kts                 # 插件版本统一声明
├── gradle/libs.versions.toml        # 版本目录
├── gradle/wrapper/                  # Gradle 8.9 wrapper
├── scripts/sync-brand-assets.mjs    # 品牌 SVG -> Android vector 派生脚本
├── brand-assets.lock.json           # 生成物清单（脚本自动维护）
├── app/                             # 应用外壳与页面（com.mindflow.app）
│   └── src/main/java/com/mindflow/app/
│       ├── MainActivity.kt          # 入口、主题状态、系统栏明暗
│       ├── shell/                   # 外壳：Rail / TopBar / TabBar / StatusBar / ViewModel
│       ├── pages/                   # 双视图：MapPreview / DocumentPreview / 空状态
│       ├── settings/                # 全页设置、主题与字号持久化
│       ├── screens/                 # Ray / 知识库的阶段一空状态
│       └── content/                 # 示例页面与字数统计（阶段二移除）
├── core/model/                      # 纯 Kotlin JVM（com.mindflow.core.model）
│   └── Page.kt                      # Block / Page / Folder / Library / PageView / SyncContract
└── core/designsystem/               # Android Library（com.mindflow.designsystem）
    ├── theme/                       # Colors / Dimens / Typography / MindFlowTheme
    ├── brand/                       # 品牌资源清单与 Compose 封装
    ├── component/                   # 分段切换、按钮
    └── src/main/res/drawable/       # 由脚本生成的品牌 vector
```

### 模块职责

- **`:core:model`**：数据契约，不依赖 Android。字段与 PC 端 `src/types.ts` 对齐，后续导入 / 导出、同步合并、单元测试都可以直接复用。
- **`:core:designsystem`**：设计令牌、主题、品牌资源、跨页面基础组件。视觉工程师只需要改这一层，页面不硬编码颜色与字号。
- **`:app`**：应用外壳与导航状态。阶段一用 `MindFlowViewModel` + 内存列表；阶段二替换为 repository 时，页面层只改成订阅 Flow。

---

## 3. 与 PC 端的对齐

### 3.1 交互映射

| PC 端 | Android 端 | 说明 |
| --- | --- | --- |
| 左侧深色 `Ribbon`（Ray / 知识库 / 笔记） | `MindFlowRail` | 同样的三个一级入口；选中态用双色 active 矢量 + 容器底片（浅色 `mf_accent_soft` / 深色 `railInk`），未选中图标保持中性。 |
| 底部更多菜单里的「设置」 | 图标栏底部「设置」 | Android 少一次点击；设置页仍是全页层级。 |
| 顶栏「导图 / 文档」分段切换 | `MindFlowTopBar` 内的 `MindFlowSegmentedControl` | 中性容器 + `mf_accent_soft` 选中底片 + `mf_accent_deep` 文字。 |
| 顶栏新建导图 / 新建文档 | `+` 菜单 | 窄屏收纳，功能与入口语义不变。 |
| 标签栏 | `MindFlowTabBar` | 阶段一单标签；多标签 / 分屏在阶段二。 |
| 空状态（Ray 插画 + 三个创建入口） | `EmptyPagesScreen` | 改用竖排两个按钮，适配手机宽度。 |
| 底部状态栏（节点数 / 词数 / 字符数） | `MindFlowStatusBar` | 沿用 PC 的展示口径；词数为近似统计（CJK 单字 + 拉丁串），右侧显示「内存数据 · 未持久化」。 |
| 文档视图窄列 + 大标题 + 页面结构 | `DocumentPreview` | 只读预览；格式工具条与编辑在阶段二。 |
| 导图纯白画布 + 根节点 + 子节点 | `MapPreview` | 只读预览；拖拽、缩放、框选、编辑在阶段二。 |

### 3.2 数据契约

| PC 端（`src/types.ts`） | Android（`core:model`） | 备注 |
| --- | --- | --- |
| `Block { id, text, collapsed, children, body?, noteId? }` | `Block(...)` 同名字段 | `image` 仅用于旧数据迁移，阶段一未建模。 |
| `Page { id, title, view, root, folderId?, lastOpenedAt?, updatedAt }` | `Page(...)` 同名字段 | `view` 为 `PageView.Map / Document`。 |
| `PageView = 'map' \| 'document'` | `enum class PageView { Map, Document }` | 序列化时映射回 `map` / `document`。 |
| `Folder { id, name, parentId, createdAt }` | `Folder(...)` | `parentId = null` 表示根级。 |
| `Library { version: 4, docs, folders, currentDocId, updatedAt }` | `Library(...)` + `LIBRARY_VERSION = 4` | 增加 `format = "mindflow-library"` 常量，导出时写入。 |
| `/sync-api` + `SYNC_TOKEN` | `SyncContract.BASE_PATH / TOKEN_HEADER` | 阶段一只记录契约，不发请求。 |

阶段一没有实现 JSON 序列化；字段名保持一致，阶段二接入 `kotlinx.serialization` 时不需要改模型。

### 3.3 设计令牌

中性色逐项取自 PC 端 `src/index.css` 文件末尾的「设计系统收敛层」；强调色按 Android 设计令牌 1.1.0 改为品牌绿。深色档的中性色按同一层级推导，绿色按深底规则提亮。

| Kotlin token | 浅色 | 深色 | 用途 |
| --- | --- | --- | --- |
| `background` | `#F7F7F8` | `#121413` | 应用底色 |
| `surface` | `#FFFFFF` | `#191C1A` | 顶栏、标签栏、状态栏、内容区 |
| `surface2` | `#F7F7F8` | `#1E211F` | 分段控件底、次级按钮 |
| `surface3` | `#F1F1F2` | `#242825` | 标签选中、禁用底 |
| `surfaceHover` | `#EFEFF0` | `#2A2E2B` | 按压 / 悬停 |
| `raised` | `#FFFFFF` | `#2A2E2B` | 节点卡片等浮起表面 |
| `ink` / `ink2` / `ink3` | `#18181B` / `#3F3F46` / `#52525B` | `#F4F6F2` / `#C9CEC8` / `#A8AFA8` | 标题 / 次级文字 / 正文 |
| `muted` / `faint` | `#71717A` / `#A1A1AA` | `#8F978F` / `#6F776F` | 说明文字 / 极弱信息 |
| `border` / `borderStrong` / `divider` | `#ECECEE` / `#DEDEE1` / `#F1F1F2` | `#2B302C` / `#3A403B` / `#232724` | 描边与分隔线 |
| `accent`（`mf_accent`） | `#2E9E60` | `#4CBA7F` | 选中态、品牌细节 |
| `accentDeep`（`mf_accent_deep`） | `#1E7A46` | `#35A46C` | 主按钮、焦点环、选中态文字 |
| `accentSoft`（`mf_accent_soft`） | `#E6F2E9` | `#1D2A22` | 选中态底片，由容器绘制 |
| `onAccent`（`mf_on_accent`） | `#FFFFFF` | `#0F1512` | 主按钮文字 / 图标 |
| `focusRing`（`mf_focus_ring`） | `#1E7A46` | `#35A46C` | 焦点环，直接取 accent_deep |
| `rail` / `railInk` | `#171A18` / `#F4F6F2` | `#0E100F` / `#F4F6F2` | 深色图标栏 |
| `spacing` | `2 / 4 / 6 / 8 / 12 / 16 / 22dp` | 同左 | 对应 `--sp-*` |
| `radii` | `4 / 6 / 8 / 10 / 12 / 16 / 999dp` | 同左 | 对应 `--r-*` |
| `typography` | `9.5 / 10 / 11 / 12 / 12.5 / 13 / 15 / 26sp` | 同左 | 对应 `--fs-*` 与文档大标题 |
| `strokes` | `1dp` 描边 / 图标 1.5 / 焦点环 3dp | 同左 | 对应 1px 边框与品牌描边规范 |

**绿色使用规则**：只用于选中态、主按钮（每屏最多一个）、焦点环和品牌细节；正文、边框、未选中图标继续用中性色；不使用亮绿做正文或大面积背景。主按钮与焦点环取 `accentDeep`，不取 `accent`。

**已知偏差**：PC 端控件高度多为 22–28px，Android 为了触控把主要按钮提高到 34–36dp、顶栏图标按钮热区 40dp；标签关闭与「最近打开」chip 仍接近 PC 尺寸（24–32dp），阶段二统一提升到 48dp。视觉比例保持，数值不等同。

---

## 4. 品牌资源接入

### 4.1 来源与命名

| 生成资源 | 源文件 | 说明 |
| --- | --- | --- |
| `brand_ic_<name>.xml`（28 个） | `assets/ray-brand-kit/icons/svg/line/*.svg` | 24 网格线性图标，描边 1.5，写为墨色，运行期 tint，用于未选中态。 |
| `brand_ic_<name>_active.xml`（28 个） | `assets/ray-brand-kit/icons/svg/active/*.svg` | 双色 active：`#1E7A46` 描边 + `#2E9E60` 点缀；生成时剥离 `#E6F2E9` 底片，运行期不加 tint，底片由容器绘制。 |
| `brand_logo_mark.xml` | `logo/svg/mark.svg` | 墨底板 + 白字形 + 绿右半。 |
| `brand_logo_mark_inverse.xml` | `logo/svg/mark-inverse.svg` | 深色图标栏顶部。 |
| `brand_logo_mark_glyph.xml` | `logo/svg/mark-glyph.svg` | 顶栏 16dp 字形。 |
| `brand_logo_mark_glyph_white.xml` | `logo/svg/mark-glyph-white.svg` | 深底字形，也是启动图标前景的来源。 |
| `brand_ray_avatar.xml` / `_dark` / `_24` | `ray/svg/ray-avatar*.svg` | Ray 三种尺寸 / 底色。 |
| `brand_ray_empty.xml` | `ray/svg/ray-empty.svg` | 空状态插画；卡片与线条颜色引用 `@color/brand_illu_*`，浅色 / 深色各一套。 |
| `ic_launcher_foreground.xml` / `ic_launcher_background.xml` / `ic_launcher_monochrome.xml` | `logo/svg/mark-glyph-white.svg` + `app-icon.svg` 的墨色底板 | 自适应图标与 Android 13 主题图标；`mipmap-anydpi-v26` / `mipmap-anydpi-v33` 分别提供基础版与含 monochrome 的版本。 |

命名规则与设计物料一致：小写连字符的图标名 + 状态目录；Android 资源把连字符换成下划线，并加 `brand_` 前缀，避免与系统或其他库冲突。

**源文件选择**：`public/brand` 是 PC / Electron 运行期镜像（保持 `/brand/...` 绝对路径），`assets/ray-brand-kit` 是设计交付源。已核对两者的 `icons/svg/line`、`icons/svg/active`、`logo/svg`、`ray/svg` 内容一致（`assets` 额外包含 `inverse` 目录）。脚本以 `assets/ray-brand-kit` 为唯一输入，避免双源漂移；`public/brand` 不参与 Android 构建。

**图标状态**：`line/` 用于未选中态，运行时用 `railInk` / `ink2` tint；`active/` 用于选中态，双色值写死在 vector 中，不做 tint，容器绘制底片（浅色界面 `mf_accent_soft`，深色图标栏用 `railInk` 浅底，保证固定双色 active 的对比度）。`inverse/` 不单独导入，用 tint 即可。这样 28 个图标各有一套单色与一套双色源，不会把底片烘焙进图标。

**为什么没有多密度位图**：本阶段用到的 56 个图标状态、logo、Ray 与空状态插画都是形状简单的 SVG，全部派生为 vector drawable；`minSdk 26` 对 vector 支持完整，不需要 mdpi～xxxhdpi 的 PNG。后续若加入复杂插画（渐变、纹理、大量路径），再按密度导出位图，并在 lockfile 中登记。

### 4.2 更新流程

1. 设计侧更新 `assets/ray-brand-kit/`（SVG 为唯一源，位图由 PC 的 `npm run brand:icons` 重新导出）。
2. 在仓库根目录运行：

   ```bash
   node android/scripts/sync-brand-assets.mjs
   ```

3. 检查生成文件头部的来源注释、`android/brand-assets.lock.json` 与 `git diff`。
4. 构建验证：`cd android && ./gradlew :app:assembleDebug`。

脚本会校验：line / active 图标各必须是 28 个、必须是 24 网格、遇到 `transform` 会直接报错（避免静默生成错误资源）。**不要手改 `core/designsystem/src/main/res/drawable/brand_*` 与 `app/src/main/res/drawable/ic_launcher_*`**，下次同步会覆盖。

### 4.3 已知差异

- VectorDrawable 不支持 `stroke-dasharray`，`ray-empty` 的两条虚线连接线在 Android 上退化为实线；脚本在文件头注释与 lockfile 中记录。
- 启动图标使用「墨色底 + 白 / 绿字形」的自适应图标；PC 的 `app-icon.svg` 是全出血 1024 图，Android 需要给系统留出安全区，所以前景按 108 视口重新缩放。

---

## 5. 本地构建与运行

### 前置条件

- Android Studio Ladybug 或更新版本（自带 JDK 17）
- Android SDK Platform 35、Build-Tools 35.0.0
- 或命令行：JDK 17 + `ANDROID_HOME` 指向 SDK

### 命令行

```bash
cd android

# 只编译 debug APK
./gradlew :app:assembleDebug

# 安装到已连接的设备 / 模拟器
./gradlew :app:installDebug
```

产物：`android/app/build/outputs/apk/debug/app-debug.apk`。

### Android Studio

1. `File → Open` 选择 `android/`（不要选仓库根目录）。
2. 等待 Gradle Sync；`local.properties` 由 IDE 自动生成，已被根 `.gitignore` 忽略。
3. 选择 `app` 运行配置，启动模拟器或真机。

### 更新品牌资源

```bash
# 仓库根目录
node android/scripts/sync-brand-assets.mjs
```

---

## 6. 本阶段验证结论

已在沙箱内完成的验证：

- Gradle 配置、版本目录、三个模块的依赖关系可由 Gradle 解析；
- `:app:assembleDebug` 编译通过并产出 debug APK（详见本任务交付说明）；
- 设计令牌已切到 Android 1.1.0：`mf_accent` / `mf_accent_deep` / `mf_accent_soft` / `mf_on_accent` / `mf_focus_ring` 在浅色 / 深色都有对应值，旧 `brandGreen*` 与中性 accent 引用已清除；
- 28 个双色 active 图标已生成，脚本验证底片 `#E6F2E9` 未出现在生成物中；选中态使用无 tint 的 active 矢量，底片由容器绘制；
- 所有生成资源均为合法 XML，`aapt2` 资源链接通过；
- 品牌脚本可重复执行，生成 73 个资源文件与 lockfile（含 28 个 line、28 个 active 与启动图标 / 插画 / 色值）；
- `:app:lintDebug` 0 error；保留 1 条 `ObsoleteSdkInt` 警告：自适应图标必须显式放在 `mipmap-anydpi-v26` 才会被 AAPT2 打包，不能合并到无版本限定的 `mipmap-anydpi`；
- Kotlin 源码通过编译（Compose 编译器、资源引用、R 类均正常）。

**未验证 / 未实现**：

- 未在真机或模拟器上启动过：沙箱没有可用的 Android Emulator / KVM，界面视觉效果、系统栏明暗、输入法、旋转与进程回收未做运行验证；
- 页面数据不持久化，退出应用回到空状态；
- 导图与文档都是只读预览，没有编辑、拖拽、缩放、框选；
- 没有 BM25 检索、模型调用与 `/sync-api` 同步；
- 多标签、分屏、文件夹、知识库导入均未实现；
- 深色档已按令牌 1.1.0 取值（`#4CBA7F` / `#35A46C` / `#1D2A22` / `#0F1512`），但仍需视觉工程师在真机上校准对比度；

---

## 7. 对 PC 端 / Electron 的影响

- 新增 `android/` 独立 Gradle 工程；Vite、Electron、`server/` 不引用它，PC 构建与桌面打包不受影响。
- 根 `.gitignore` 只增加 Android 构建产物与 `local.properties` 忽略项。
- 品牌脚本**只读** `assets/ray-brand-kit`，不会修改 `public/brand` 或设计物料；PC 的 `npm run brand:icons` 保持不变。
- 数据契约与设计令牌以 PC 端为准；Android 侧只做映射，不反向修改 PC 端 token。

---

## 8. 阶段二建议

1. 用 Room / SQLite 落地页面与块，字段对齐 `LIBRARY_VERSION = 4`，实现导入 / 导出与迁移测试。
2. 把 `MapPreview` 换成可编辑画布：触摸拖拽、双指缩放、长按菜单、节点编辑；布局算法从 `src/lib/layout.ts` 移植。
3. 文档编辑器接入块正文与 Markdown 渲染，复用 PC 的块菜单语义。
4. 接入 `/sync-api`：SYNC_TOKEN 鉴权、三方合并、冲突提示；与服务端同步工程师确认请求 / 响应字段后再写 DTO。
5. 模型设置与 Ray 问答：流式输出、引用定位、知识库检索；API key 只存本机。
6. 视觉校准：在真机上核对深色档、触控热区、字号缩放与横屏布局。
