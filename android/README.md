# MindFlow 安卓客户端 · 阶段 0 骨架 Demo

原生 Kotlin + Jetpack Compose 的最小可运行工程，用来验证「手机 / 平板 / 大屏 / 折叠屏」四档断点下的导航与内容布局。
业务逻辑全部为占位数据，未接入 mindflow 的真实存储与检索。

## 1. 工程结构

```
android/
├── build.gradle.kts                 # AGP 8.7.3 / Kotlin 2.0.21
├── settings.gradle.kts
├── gradlew / gradle/wrapper/        # Gradle 8.11.1 wrapper
└── app/
    ├── build.gradle.kts             # compileSdk 35, minSdk 26, Compose BOM 2024.12.01
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml  # resizeableActivity=true，未锁定方向
        │   ├── res/                 # 主题、品牌色、自适应图标
        │   └── java/com/mindflow/app/
        │       ├── MainActivity.kt          # 边到边绘制 + FoldingFeature 监听
        │       ├── data/DemoData.kt         # 页面 / 块占位数据（字段对齐 Web 端 types.ts）
        │       └── ui/
        │           ├── MindFlowApp.kt       # 自适应外壳：四档断点 + 折叠屏分栏
        │           ├── MindFlowState.kt     # 导航 / 选中页面 / 视图模式
        │           ├── adaptive/Adaptive.kt # Breakpoint、FoldState 映射
        │           ├── components/Navigation.kt  # Rail / 底部导航 / 顶栏 / 断点调试菜单
        │           ├── map/MindMapBoard.kt  # 导图占位画布（缩放 / 平移 / 长按菜单）
        │           └── panes/               # 页面列表、内容、属性栏、Ray、知识库
        └── test/java/com/mindflow/app/AdaptiveScreenshotTest.kt
```

## 2. 环境要求

- JDK 17
- Android SDK Platform 35、Build-Tools 35.0.0
- 无需单独安装 Gradle（仓库自带 wrapper 8.11.1）

用 Android Studio 打开 `android/` 目录，或在命令行：

```bash
cd android

# 指向本机 SDK（也可用 ANDROID_HOME 环境变量，Android Studio 会自动写 local.properties）
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`（约 16.6 MB）

安装与启动：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.mindflow.app/.MainActivity
```

安装到平板 / 折叠屏后，可通过内容区标题行的「Tune」按钮手动模拟四档断点，或直接拖动分屏窗口改变宽度。

> 受限网络下如果 Maven Central 返回 429，可临时在 `settings.gradle.kts` 的两个 `repositories` 块前追加镜像
> （如 `maven { url = uri("https://maven.aliyun.com/repository/public") }`），仓库本身不内置镜像。

## 3. 断点与布局

| 断点 | 窗口宽度 | 导航 | 内容结构 | 实现位置 |
| --- | --- | --- | --- | --- |
| Compact | < 600dp | 底部导航（Ray / 知识库 / 页面）+ 顶栏抽屉入口 | 单栏，页面列表在 `ModalNavigationDrawer`；不绘制应用状态栏，仅保留系统状态栏 | `CompactLayout` |
| Medium | 600–839dp | 左侧 NavigationRail | 页面列表（280dp）+ 内容双栏 | `MediumLayout` |
| Expanded·双栏 | 840–999dp | 左侧 NavigationRail | 列表（272dp）+ 内容；属性栏默认收起，内容区标题行「属性面板」按钮可展开（展开后 248dp） | `ExpandedLayout` |
| Expanded·三栏 | 1000–1199dp | 左侧 NavigationRail | 列表（272dp）+ 内容 + 块详情/关系栏（240/288dp） | `ExpandedLayout` |
| Large | ≥ 1200dp | 展开式 Rail（带文字标签） | 列表（312dp）+ 导图与文档并排 | `LargeLayout` |
| 折叠屏（竖直铰链） | 任意 | Rail | 列表 / 铰链 / 内容，宽度按铰链位置分配 | `FoldColumnsLayout` |
| 折叠屏（水平铰链） | 任意 | Rail | 上半内容 + 铰链 + 下半占位 | `FoldRowsLayout` |

> 三栏阈值取 1000dp（而不是 Material 默认的 840dp）：840–999dp 下若强行三栏，内容区只剩 250–390dp，
> 导图与后续编辑器都会被压得过窄。因此该区间降级为双栏，把属性/关系栏做成可折叠面板；≥1000dp 才固定三栏。

宽度来源：`LocalConfiguration.screenWidthDp`（多窗口下即窗口宽度），断点换算在
`ui/adaptive/Adaptive.kt` 的 `Breakpoint.of(widthDp)`。折叠信息由
`WindowInfoTracker.windowLayoutInfo` 收集，`FoldingFeature.isSeparating` 时优先于断点判断。

## 4. 占位交互

- 导图：打开时按视口自动「适应画布」，之后双指缩放（`detectTransformGestures`，0.3x–2.2x）、单指平移、右下角缩放条、「适应画布」复位、轻点选中块、长按块弹出菜单（添加子块 / 重命名 / 转为引用 / 复制 / 折叠 / 删除）。
  执行菜单项后在画布左下角显示「已执行：xxx（占位）」，方便确认事件通路。
- 文档：格式工具条（加粗 / 斜体 / 删除线 / 代码 / 列表 / 引用 / 链接 / 块菜单）、窄列正文、字数。
- 页面列表：搜索过滤、文件夹展开收起、新建页面（真实新增占位页面并选中）、选中态与内容联动。
- 导航：Rail / 底部导航切换 Ray、知识库、页面三个入口；手机端抽屉选择页面后自动关闭。
- 状态栏：手机端只保留系统状态栏，应用不绘制底部信息条（入链 / 块数见标题行胶囊，字数在文档视图底部）；
  平板与大屏保留底部状态栏，显示入链数、块数、字数与保存状态。

## 5. 验证方式

### 构建

```bash
cd android && ./gradlew :app:assembleDebug
```

### 截图与交互回归（无需模拟器）

容器内没有 `/dev/kvm`，无法启动 AVD；真机也不在环境里。
因此用 Robolectric 原生图形（`@GraphicsMode(NATIVE)`）在 JVM 上渲染 Compose，
按 qualifier 模拟不同屏幕尺寸并输出 PNG：

```bash
./gradlew :app:testDebugUnitTest
# 截图输出到 android/screenshots/
```

测试用例覆盖：

- `compact_phone`：411×891dp，校验底部导航与抽屉
- `compact_long_press_menu`：长按节点弹出菜单并点击「添加子块」
- `compact_pinch_zoom`：双指外扩后缩放比例变化，缩放按钮可用
- `medium_tablet`：800×1280dp，校验 Rail + 双栏
- `expanded_840_two_panes_inspector_collapsed`：840×900dp，校验双栏且无属性栏
- `expanded_900_inspector_expand`：900×900dp，校验点击「属性面板」后展开属性栏
- `expanded_999_two_panes_inspector_collapsed`：999×900dp，校验仍为双栏
- `expanded_1000_three_panes`：1000×700dp，校验自动三栏且无切换按钮
- `large_desktop`：1280×860dp，校验导图 + 文档并排
- `fold_vertical_split`：注入 28dp 铰链，校验左右分栏

> 说明：折叠屏用例通过 `MindFlowApp(foldState = ...)` 注入 `FoldingFeature` 等价状态，
> 不是真实折叠硬件；真机需再跑一次 `WindowInfoTracker` 路径。

### 验证结果

| 用例 | 窗口尺寸（qualifier） | 结果 | 截图 |
| --- | --- | --- | --- |
| 手机 Compact | 411×891dp / xxhdpi | 通过：底部导航三项、抽屉打开、导图自适应 58% | [compact-phone](screenshots/compact-phone.png)、[抽屉](screenshots/compact-drawer.png) |
| 手机长按菜单 | 411×891dp / xxhdpi | 通过：长按弹出菜单，点击后提示条显示执行结果 | [compact-node-action](screenshots/compact-node-action.png) |
| 手机双指缩放 | 411×891dp / xxhdpi | 通过：双指外扩后缩放从 58% 变为 220% | [compact-pinched](screenshots/compact-pinched.png) |
| 平板 Medium | 800×1280dp / xhdpi | 通过：Rail + 列表 + 内容双栏，导图 62% | [medium-tablet](screenshots/medium-tablet.png) |
| 平板 840dp | 840×900dp / xhdpi | 通过：双栏，属性栏默认收起，标题行出现「属性面板」按钮 | [expanded-840-collapsed](screenshots/expanded-840-collapsed.png) |
| 平板 900dp | 900×900dp / xhdpi | 通过：点击「属性面板」展开块详情栏，再次点击可收起 | [expanded-900-inspector-open](screenshots/expanded-900-inspector-open.png) |
| 平板 999dp | 999×900dp / xhdpi | 通过：仍为双栏，未自动显示三栏 | [expanded-999-collapsed](screenshots/expanded-999-collapsed.png) |
| 平板 1000dp | 1000×700dp / xhdpi | 通过：自动三栏，无「属性面板」切换按钮 | [expanded-1000-three-panes](screenshots/expanded-1000-three-panes.png) |
| 大屏 Large | 1280×860dp / xhdpi | 通过：展开式 Rail + 列表 + 导图与文档并排 | [large-desktop](screenshots/large-desktop.png) |
| 折叠屏分栏 | 900×1000dp / xhdpi，注入 28dp 竖直铰链 | 通过：列表 / 铰链带 / 内容三段式 | [fold-vertical](screenshots/fold-vertical.png) |

构建：`assembleDebug` 通过，APK 约 16.6 MB；单元测试 10/10 通过。

## 6. 已知限制与问题（阶段 0 结论）

1. **已按双栏 + 可折叠属性栏调整**：840–999dp 默认只显示列表 + 内容，属性/关系栏由标题行「属性面板」按钮展开（248dp）。
   该区间展开属性栏后内容区约 237dp（840dp 时），属于用户主动操作，仍偏窄；若后续接入块编辑器，建议在窄区间用底部抽屉或全屏属性页替代。
2. **大屏并排双视图**：Large 断点下导图与文档各占一半，导图缩放约 60%，节点正文字号偏小；后续需要「语义缩放」（缩放时隐藏块正文行）。
3. **折叠屏仅注入验证**：没有真机/模拟器（容器无 `/dev/kvm`），`isSeparating` 与铰链宽度是构造数据；
   水平铰链只做了上下分区的占位提示，下半屏内容策略未定义。
4. **长按菜单截图缺失**：菜单是 Popup 独立窗口，Robolectric 只能截到 Activity 窗口，因此截图以「执行结果提示条」代替菜单本身。
5. **触控与布局细节**：双指缩放与单指平移共用 `detectTransformGestures`，长按与点击在节点上用 `combinedClickable`；
   尚未实现节点拖拽、框选、双指旋转、惯性滑动。导图为简化算法（深度定 X、先序定 Y），与 Web 端 `lib/tree.ts` 不完全一致。
6. **文档工具条与正文为只读占位**，未接 Markdown 渲染、块级编辑与输入法顶起处理。
7. **页面数据仅内存占位**：新建页面重启即丢失，搜索只过滤标题；未接网络层、本地存储、权限。
8. **手机端状态栏已精简**：Compact 下不再绘制应用底部状态栏，只保留系统状态栏，腾出约 27dp 给内容区；
   入链 / 块数改由标题行胶囊承担，文档视图底部仍显示字数。平板与大屏保留底部信息条。
9. **深色主题 / 动态取色 / 平板横屏键盘适配**均未实现。

