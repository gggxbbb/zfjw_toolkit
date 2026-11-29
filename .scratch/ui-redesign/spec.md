# 徐医工具箱 Android UI 全面升级规范

## 1. 背景与目标

当前原生 Jetpack Compose 界面已经跑通教务采集、课表、考表、成绩统计、目标分析、数据管理与备份等全部功能，但视觉和交互处于“能用但缺乏设计感”的阶段。

### 1.1 现状诊断

1. **品牌与色彩割裂**：`MainActivity.kt` 在 Android 12+ 强制使用系统动态取色，低版本回退为 Compose 默认紫色，未关联应用图标中的徐医蓝 `#0B319C`（`res/values/colors.xml`）；全局缺少语义状态色，课表全部课次采用同一底色，扫读效率低。
2. **版式与层级单调**：几乎所有页面共用 `Section(surfaceContainerLow)` + `Metric(label, value)` 堆叠；成绩概览单卡堆叠 14 行纯文本；缺少等宽数字（tabular numerals）排版。
3. **导航与路径冗长**：5 个底部入口中最高频的「日程」排第 4，「目标分析」四字在窄屏偏挤；查单科分数必须进入「数据管理」；课表顶部堆叠 8 个操作按钮且手机端必须横向滚动。
4. **图表与视觉弱**：Vico 学期曲线缺少 X 轴学期标签、面积渐变、数据节点与参考线；成绩分布仅使用默认 `LinearProgressIndicator`；考表缺乏倒计时视觉强调。
5. **图标、弹窗与动效缺失**：仅依赖 `material-icons-core`，正文几乎没有图标；详情、选择与长表单全部使用 `AlertDialog`（400dp 限高滚动局促）；缺少界面过渡与数值微动效。

### 1.2 核心设计决策（已对齐）

- **整体气质**：**Material 3 Expressive（医疗/学术洁净感）**——柔和冷白画布底色 + 清晰 Tonal Surface 分层 + 16–24dp 圆角 + 等宽数字 + 克制语义色点缀 + 弹簧微动效。
- **配色策略**：**品牌色与动态色兼顾**——以徐医蓝 `#0B319C` 派生定制明暗 M3 色板作为品牌主题；在设置中新增「跟随系统动态配色（Material You）」开关（默认开启以兼容 `docs/adr/0002-material-you.md`，关闭或 Android <12 时回退徐医蓝品牌色）。
- **导航重组**：从 5 Tab 重组为 **4 Tab**（`首页` → `日程` → `学业` → `设置`），保留 `NavigationSuiteScaffold` 窄屏底栏 / 宽屏侧边栏自适应。
- **图标与交互**：引入 `androidx.compose.material:material-icons-extended`，建立双态导航图标与业务语义图标；详情、选择器、轻量编辑表单全面升级为 `ModalBottomSheet`，破坏性操作确认保留 `AlertDialog`。
- **数据层约束**：不修改 Room 数据库表结构与 `ToolkitDatabase` 版本；新增开关复用现有 `settings` 表并纳入 `preferenceLabels` 与 JSON 备份/恢复。

---

## 2. 设计系统规范（Design System）

建议拆分独立主题文件 `android/app/src/main/kotlin/icu/gxb/xzhmu_toolkit/Theme.kt`，并升级 `Components.kt` 为可复用设计组件库。

### 2.1 徐医品牌 M3 色板（Seed `#0B319C`）

| Token 角色 | Light Mode（洁净学术白） | Dark Mode（沉静深海暗） | 主要用途 |
| :--- | :--- | :--- | :--- |
| `primary` | `#1A45B5` | `#B5C4FF` | 主按钮、选中态、GPA 曲线、当前时间线 |
| `onPrimary` | `#FFFFFF` | `#00267D` | 主按钮文字与图标 |
| `primaryContainer` | `#DCE1FF` | `#0038AC` | 首页 Hero 强调容器、今日表头高亮 |
| `onPrimaryContainer` | `#00174D` | `#DCE1FF` | Hero 容器内主要文字 |
| `secondary` | `#4E5B78` | `#BDC7E4` | 次级胶囊、Tonal 按钮、筛选选中态 |
| `onSecondary` | `#FFFFFF` | `#25314B` | 次级实心文字 |
| `secondaryContainer` | `#D7E1FB` | `#3A4661` | Tonal 按钮底色、胶囊选中容器 |
| `onSecondaryContainer` | `#121E37` | `#D7E1FB` | Tonal 容器文字 |
| `tertiary` | `#006B5E` | `#7AD7C7` | 医学青辅助点缀、平台调课语义参考 |
| `onTertiary` | `#FFFFFF` | `#003730` | 辅助容器反色文字 |
| `tertiaryContainer` | `#9DF2E3` | `#005046` | 调课强调容器参考 |
| `onTertiaryContainer` | `#00201B` | `#9DF2E3` | 调课强调容器文字 |
| `background` / `surface` | `#F7F9FC` | `#10131A` | 页面底层画布，让卡片自然浮现 |
| `onBackground` / `onSurface` | `#181C24` | `#E3E6F0` | 主正文与主标题 |
| `onSurfaceVariant` | `#4A5263` | `#C3C9D8` | 次要说明、元信息、副标题 |
| `surfaceContainerLowest` | `#FFFFFF` | `#0B0E14` | 一级核心内容卡片底色 |
| `surfaceContainerLow` | `#F1F4FA` | `#181C24` | 次级分组卡片、筛选区容器 |
| `surfaceContainer` | `#E9EEF6` | `#1E232D` | 芯片默认底色、表格表头底色 |
| `surfaceContainerHigh` | `#E1E7F0` | `#282E3B` | BottomSheet 与菜单底色 |
| `outlineVariant` | `#DCE2EE` | `#2F3645` | 1dp 细网格线、卡片微弱描边 |

### 2.2 动态配色开关

- 在 `ToolkitStore.kt` 新增常量：
  - `internal const val dynamicColorFlag = "ui.dynamic_color"`
  - 将 `dynamicColorFlag to "系统动态配色"` 加入 `preferenceLabels`（确保 `setSetting`、`exportBackup`、`restoreBackup` 全部合法通过）。
- 在 `ToolkitData` 新增字段：`val dynamicColorEnabled: Boolean = true`（`store.load()` 中通过 `settings.optBoolean(dynamicColorFlag, true)` 读取）。
- `ToolkitTheme(dynamicColor: Boolean = true, content: @Composable () -> Unit)`：
  - 当 `Build.VERSION.SDK_INT >= 31 && dynamicColor` 时使用 `dynamicDarkColorScheme(context)` / `dynamicLightColorScheme(context)`；
  - 否则使用 `XzhmuDarkColorScheme` / `XzhmuLightColorScheme`。
- 同步更新 `docs/adr/0002-material-you.md`，说明应用在 Android 12+ 默认跟随系统动态配色，同时允许在设置中切换为徐医蓝品牌色板。

### 2.3 扩展语义色（`LocalExtendedColors`）

通过 `CompositionLocalProvider(LocalExtendedColors provides ...)` 提供独立于系统动态色的功能语义色：

| 语义 | Light Container / OnContainer / Accent | Dark Container / OnContainer / Accent | 使用场景 |
| :--- | :--- | :--- | :--- |
| **Success** | `#DCF5EA` / `#0B6B46` / `#108A5B` | `#113B2B` / `#84DFB9` / `#52C899` | 达标 GPA、课表「新增」、90–100 成绩 |
| **Warning** | `#FFF0D6` / `#8A5200` / `#D98200` | `#3F2A08` / `#FFCB7D` / `#FFB74D` | 课表「调整」、72h 内考试、冲刺目标、60–69 |
| **Info** | `#E0EEFF` / `#12509E` / `#2563EB` | `#142F52` / `#9CC8FF` / `#60A5FA` | 稳步可达、免修/学位微标、80–89 |
| **Danger** | 复用 `MaterialTheme.colorScheme.errorContainer` / `onErrorContainer` / `error` | 同左 | 课表「取消」、时间冲突、当天考试、不及格 |

### 2.4 课表柔和 10 色板（Timetable Pastel Palette）

用于按 `session.name` 稳定哈希分配课程块底色（`abs(name.hashCode()) % palette.size`），明暗双套独立配对，避免刺眼荧光色并确保文字对比度：

1. **矢车菊蓝**：Light `#E3ECFF` / `#173B7A`；Dark `#1E2E4D` / `#C4D7FF`
2. **鼠尾草绿**：Light `#E1F3EA` / `#134E34`；Dark `#1A382B` / `#B5E5CD`
3. **暖杏琥珀**：Light `#FFF0DC` / `#6E4008`；Dark `#412D14` / `#FAD09D`
4. **薰衣草紫**：Light `#EFE5FF` / `#47277A`；Dark `#31224D` / `#DEC7FF`
5. **珊瑚粉**：Light `#FFE4E8` / `#7A2233`；Dark `#492029` / `#FFBDC8`
6. **湖水青**：Light `#DCF4F6` / `#0E4D56`；Dark `#16383E` / `#ADE4EA`
7. **靛蓝紫**：Light `#E5E7FF` / `#29327A`；Dark `#22274F` / `#C7CCFF`
8. **橄榄绿**：Light `#ECF3DC` / `#3B4D12`；Dark `#2B3719` / `#CDE0A3`
9. **玫瑰莓**：Light `#F9E3F3` / `#6A2156`；Dark `#421E39` / `#F2BFE5`
10. **雾蓝灰**：Light `#E6ECF2` / `#2D3B49`；Dark `#222A33` / `#C5D2DF`

**异常覆盖规则**：
- **时间冲突（`lanes > 1`）**：保留或弱化色块底色，叠加左侧 `3.dp` `error` 强调条 + 右上角 `error` 冲突徽标，不牺牲原课程名辨识；
- **平台调课标记（`session.adjusted`）**：保留课程色板底色，叠加右上角「调」微胶囊（Warning 语义色）+ `1.dp` 强调描边。

### 2.5 排版、形状、图标与动效

- **等宽数字（Tabular Numerals）**：定制 `XzhmuTypography`，对 `displaySmall`、`headlineLarge`、`headlineMedium`、`titleLarge` 及专属数字样式设置 `fontFeatureSettings = "tnum"`，确保 GPA、时间段、倒计时、学分列严格对齐且动画不抖动。
- **形状圆角阶梯**：
  - Hero 焦点卡：`24.dp`
  - 标准内容卡 / 设置分组容器：`16.dp`
  - 课表课程块 / 内嵌子项 / 输入框：`10–12.dp`
  - 状态胶囊 / 徽章：`CircleShape` 或 `8.dp`
- **层次与栅格**：用 `surface` 画布 + `surfaceContainerLowest` 卡片 + `1.dp` `outlineVariant.copy(alpha = 0.5f)` 细描边取代厚重投影；普通页内容最大宽度 `840.dp`，课表页宽屏放宽至 `1120.dp`。
- **图标依赖与双态规则**：
  - 在 `android/app/build.gradle.kts` 新增 `implementation("androidx.compose.material:material-icons-extended")`；
  - 顶层 4 Tab 双态图标（未选中 `Icons.Outlined.*` / 选中 `Icons.Rounded.*`）：
    - `Home`: `Icons.Outlined.Home` / `Icons.Rounded.Home`
    - `Schedule`: `Icons.Outlined.CalendarMonth` / `Icons.Rounded.DateRange`
    - `Academic`: `Icons.Outlined.School` / `Icons.Rounded.School`（或 `AutoGraph`）
    - `Settings`: `Icons.Outlined.Settings` / `Icons.Rounded.Settings`
- **弹窗分级**：
  - `ModalBottomSheet`（带拖拽手柄 + `imePadding()`）：课次详情、学期/周次/模拟课程/历史快照选择器、单科成绩只读详情、GPA 设置编辑、成绩与计划课程编辑、学期起始日期设置。
  - `AlertDialog`：仅保留给破坏性确认（替换本机数据、删除手动新增记录、隐藏记录），确认按钮使用 `ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)`。
- **克制微动效**：
  - Tab 切换：`fadeIn(180ms)` / `fadeOut(150ms)`；
  - 二级页面路由：`fadeIn(200ms) + slideInHorizontally { it / 10 }` 与对称退出；
  - 进度条与分布条：`animateFloatAsState`；
  - 范围切换与 GPA 模拟结果：`AnimatedContent`；
  - 触觉反馈：翻周、模拟分数滑块跨档、同步保存成功触发轻量 `LocalHapticFeedback`。

---

## 3. 导航架构重组（`MainActivity.kt`）

- 顶层 `Destination`（带图标的一级 Tab）调整为 4 个：
  1. `Home("首页", ...)`
  2. `Schedule("日程", ...)` — 内部维护 `ScheduleTab`（课表 / 考表）
  3. `Academic("学业", ...)` — 内部维护 `AcademicTab`（成绩 / 目标分析）
  4. `Settings("设置", ...)`
- 保留 `NavigationSuiteScaffold` 根据 `currentWindowAdaptiveInfo()` 在窄屏底部导航栏与宽屏侧边导航栏间自动切换。
- 在 `ToolkitModel` 中记录当前子标签状态（如 `scheduleExamTab: Boolean`、`academicTargetTab: Boolean`），支持首页点击「查看课表 / 查看考表 / 查看成绩」直接切至对应顶层 Tab 及子分段，避免重复压栈产生冗余二级页面。
- 二级路由保留并适配新导航：`Timetable`（独立返回模式备用）、`Exams`（独立返回模式备用）、`ManageGrades`、`ManagePlan`、`Backup`、`CaptureGrades`、`CapturePlan`、`CaptureTimetable`、`CaptureExams`、`Sync`。

---

## 4. 公共组件库规划（`Components.kt`）

| 组件 | 职责 |
| :--- | :--- |
| `ToolkitTheme` | 读取 `dynamicColorEnabled`，提供定制 M3 `colorScheme`、`XzhmuTypography`、`XzhmuShapes` 与 `LocalExtendedColors` |
| `ToolkitScreen` | 封装 `Scaffold`（含 `MediumTopAppBar` 或标准 `TopAppBar`、滚动联动、`LinearProgressIndicator`、`SnackbarHost`、`floatingActionButton`、安全系统栏内边距） |
| `HeroCard` | `24.dp` 圆角强调容器卡片，用于首页下节课、成绩页双 GPA 主卡 |
| `BentoStatTile` | 紧凑指标磁贴：小图标 + 标签 + 等宽大数值 + 副说明/状态胶囊 |
| `StatusPill` | 统一微胶囊（支持 `Success / Warning / Danger / Info / Neutral` 五态），用于课表变动标签、考试倒计时、学位/免修标记 |
| `SettingsGroup` / `SettingsRow` | `16.dp` 圆角分组卡片与带左侧图标槽、主副标题、右侧控件、内缩分隔线的统一设置项行 |
| `ToolkitBottomSheet` | 统一封装 `ModalBottomSheet`（拖拽手柄、标题行、关闭按钮、`imePadding()` 与可滚动内容区） |
| `ToolkitPickerSheet` | 取代旧 `PickerDialog`，支持顶部圆角搜索框与单项高亮勾选 |
| `EmptyStateCard` | 居中带柔和圆形图标底托、标题、引导说明和主操作按钮的空状态卡片 |
| `AnimatedNumericText` | 基于 `AnimatedContent` 的轻量数字过渡文本 |

---

## 5. 逐页重设计规范

### 5.1 首页（`HomeScreens.kt`）— 今日校园驾驶舱

- **顶栏**：标题「徐医工具箱」+ 副标题行（教学周胶囊 `[第 X 周]` + 今日日期星期，如 `11月29日 · 周日`）；顶栏右侧放置紧凑「同步」图标按钮（`Icons.Rounded.Sync` + 文字或清晰 `contentDescription = "同步教务数据"`）。
- **空状态（`!hasSchoolData`）**：保留清晰按钮文案 `"同步教务数据"`（兼容 `ToolkitNavigationTest`），升级为品牌欢迎卡片（圆形图标底托 + 核心能力预览条「离线课表 · 考表倒计时 · 绩点分析」+ 大号主按钮）。
- **焦点 Hero 卡（`nextClass != null`）**：
  - 顶部状态行：脉冲圆点/图标 + `正在上课 · 剩余 XX 分钟`（或 `下一节课 · XX 分钟后开始`）+ 右侧教学类型 `StatusPill`；
  - 课程名称（`headlineSmall` 加粗）；
  - 上课中显示实时线性进度条（按 `starts..ends` 计算比例）与时间段；
  - 底部图标元信息行：地点（`LocationOn`）、教师（`Person`）；整卡可点击唤起 `SessionDetailsSheet`。
- **今日剩余安排时间轴（新增）**：展示今日尚未结束的其余课次，左侧为时间轴圆点与课程色标竖线，显示起止时间、课程名与教室，点击任意行唤起详情抽屉；右上角「查看课表 >」直切日程 Tab。
- **最近一场考试卡**：距离开考 ≤48 小时自动置顶且切换 Warning/Danger 强调样式，展示倒计时胶囊、科目名称、时间与考场，点击跳转考表。
- **未来 7 天课表变动**：每条变动展示独立彩色 `StatusPill`（**新增**=Success 绿，**取消**=Danger 红，**调整**=Warning 琥珀），严守 `AGENTS.md` 规范。
- **GPA 双格 Bento 摘要**：并排展示「总 GPA」与「学位 GPA」大号等宽数值、距目标差值胶囊及达成进度条；若有不及格课程则附带红色警示条；整卡点击直切学业 Tab。
- **宽屏适配（≥840dp）**：首页内容切换为双栏排布（左栏：Hero 卡 + 今日时间轴；右栏：最近考试 + 课表变动 + GPA Bento）。

### 5.2 日程 — 课表页（`TimetableScreen.kt` & `Timetable.kt`）

- **顶栏精简**：顶部分段切换「课表 | 考表」；右侧操作图标按钮：`[5/7天视图切换]`、`[↻ 同步]`、`[⋮ 更多]`（将「切换学期」「学期设置」「历史快照」收入 `DropdownMenu`）。
- **周次控制条**：紧凑单行展示 `第 X 周 ▾`（附当前学期名与「本周」微标，点击弹出 `ModalBottomSheet` 周次网格选择器）+ 偏离本周时浮现 `回本周` 胶囊。
- **手势翻周**：使用 `HorizontalPager` 实现左右丝滑切周，同步更新 `model.selectedWeek` 并触发轻量触觉反馈。
- **自适应 5/7 列全屏周网格**：
  - 默认智能模式：当前周无周六/周日课次时展示 **5 列铺满屏宽**；有周末课或用户手动切换时展示 **7 列自适应屏宽**，手机竖屏无需横向滚动即可一屏总览。
  - 在 `Timetable.kt` 将 `periodTime` 设为 `internal`，供左侧 `38.dp` 时间轨复用（显示节次号 + `08:00` 开始时间）。
  - **早/午/晚分隔**：第 5 节后、第 10 节后插入 `8–12.dp` 轻量分隔带（标注极淡 `午休` / `晚间`）。
  - **今日高亮**：今日表头圆形 `primary` 背景高亮；上课时段内在今日列对应时间位置绘制 `2.dp` 当前时间指示线。
  - **课程块与冲突处理**：使用 10 色柔和色板；`maxLines` 随连堂节数动态放开；调课角标「调」；若发生时间冲突（`lanes > 1`），并排拆分或在窄列宽时展示主卡 + 右上角「冲突 +N」红色角标，点击弹出冲突课程列表 `ModalBottomSheet`。
- **课次详情 `ModalBottomSheet`**：带课程色条、教学类型胶囊、调课提示横幅及图标化的时间/地点/教师/教学班/原始安排行。
- **历史快照与对比**：快照列表改用时间轴卡片（当前课表带绿色 `当前课表` 胶囊 + 一键对比按钮）；对比页顶部展示「新增 X · 取消 Y · 调整 Z」独立彩色统计胶囊条，下方卡片以清晰前后对比呈现差异。

### 5.3 日程 — 考表页（`HomeScreens.kt` 中的 `ExamsScreen`）

- **学期摘要条**：单行展示学期名（可点击切换学期）、最近同步时间、即将考试/已结束场次统计，顶栏提供「同步考表」操作。
- **倒计时考试卡片**：右侧醒目圆角倒计时块（`今天` / `明天` / `X 天`，3 天内 Warning 琥珀、当天 Error 红）；左侧展示课程名 + 考试方式胶囊（`闭卷/机考`）、时钟图标 + 考试时间、定位图标 + 地点、备注信息条。
- **分组视觉区分**：「即将考试」高对比呈现；「时间待定」配中性徽章；「已结束」默认支持折叠收起且降低视觉对比度（`alpha = 0.72f`）。

### 5.4 学业 — 成绩页（`AcademicScreens.kt`）

- **顶栏**：分段切换「成绩 | 目标分析」，顶栏右侧提供 `[↻ 采集]` 与 `[✎ 数据管理]` 快捷图标按钮。
- **Hero 双 GPA 卡**：对称展示「总 GPA」与「学位 GPA」大号等宽字、距目标差值状态胶囊与达成进度条。
- **2×2 核心指标 Bento 磁贴 + 可折叠更多统计**：
  - 4 个磁贴：`加权平均分`（附算术均分）、`已获学分`（附已修与学位学分）、`有效课程`（附学位课数与修读记录数）、`学业状态`（全通过绿标或不及格警示 + 免修门数）；
  - 「展开更多统计 ▾」收纳最高分课程、最低分课程、非百分制门数、最近采集时间。
- **范围切换（全部课程 / 学位课程）**：
  - **Vico 学期 GPA 趋势图**：补全 X 轴紧凑学期标签（如 `24秋`、`25春`）、平滑折线 + 渐变面积填充 + 数据节点 + 目标 GPA 水平参考线 + 触摸指示器（Marker），下方使用紧凑横向学期芯片条替代多行 `Metric`。
  - **可视化成绩分布**：5 档分段（`90–100` / `80–89` / `70–79` / `60–69` / `低于 60`）改为独立语义彩色圆角条形图，带百分比与动画展开。
  - **新增：按学期折叠展开的「单科成绩明细」**：自带轻量搜索框与筛选胶囊（`全部 / 学位课 / 不及格`）；学期折叠头显示学期名、本学期 GPA、门数与学分（默认展开最新学期）；每门课程单行展示课程名 + `[学位]`/`[免修]` 微标 + 右侧分色分数与绩点，点击弹出只读详情 `ModalBottomSheet`（附「去数据管理编辑」快捷跳转）。
  - **警示区**：不及格、疑似异常、免修课程升级为带语义图标和边框的折叠警示卡片。

### 5.5 学业 — 目标分析页（`AcademicScreens.kt`）

- **培养方案状态条**：展示培养方案名称、学分进度条（已修 / 毕业学分基准）与「采集计划」「管理」快捷入口。
- **目标达成可行性诊断卡**：
  - 根据 `analyzeTarget` 计算出的 `required` 呈现 4 档语义横幅：**已达成（Success）** / **稳步可达（Info，≤3.5）** / **需要冲刺（Warning，3.5–5.0）** / **超出 5.00 上限（Danger）**；
  - 醒目展示剩余学分与所需平均 GPA，下方双列对比目标与最低要求；
  - 未来假设滑块搭配快捷档位胶囊（`2.5` / `3.0` / `3.5` / `4.0`），实时动效显示 `预计最终 GPA`。
- **交互式成绩模拟器**：
  - 激活后顶部展示 **实时对比卡**（`GPA 前 → 后`、变化差值、加权均分对比、达标状态）；
  - 每门模拟课程为独立子卡，滑块下方新增快捷分数胶囊（`60` / `75` / `85` / `95`）；
  - 「添加模拟课程」唤起带实时搜索与「已修 / 未修」分类的 `ModalBottomSheet`。

### 5.6 同步采集、设置、数据管理与备份

- **同步采集（`CaptureScreen.kt`）**：
  - 后台同步展示 **4 步进度清单**（成绩 / 教学计划 / 考表 / 课表 逐项状态图标），取代单一裸转圈；
  - 交互登录阶段顶部呈现柔和引导栏；
  - 核对总览使用图标化成果卡片与彩色课表变动摘要；
  - 失败恢复页提供清晰错误信息 + 明确可采取操作（重试 / 重新登录数字徐医 / 成绩采集提供从 HTML 文件导入）。
- **设置页（`SettingsScreens.kt`）**：
  - 重构为 4 组 `SettingsGroup` 卡片，包括 **外观与显示**（Android 12+ 显示「跟随系统动态配色」开关，提供主题色预览点）、**学业目标**（点击弹出 `ModalBottomSheet` 编辑 4 项 GPA 阈值）、**数据与备份**（跳转行）、**关于**（应用徽章、版本与提交信息、外链）。课表始终显示在「日程」，并随教务数据同步。
- **数据管理页（`ManagementScreen.kt`）**：
  - 分段切换 + 圆角搜索栏 + 状态筛选胶囊（`全部 / 学位课 / 已修改 / 手动新增 / 已隐藏`）+ 右下角 `ExtendedFloatingActionButton`/`FAB` 承载新增操作；列表项带彩色状态微标，全部编辑器迁至 `ModalBottomSheet`（含 `imePadding()`），删除/隐藏确认保留带 `error` 按钮的 `AlertDialog`。
- **数据与备份页（`SettingsScreens.kt`）**：
  - 「完整备份（JSON）」与「成绩表格（CSV）」分卡展示；导入预览高亮冲突数量与明细，「替换本机数据」使用 `error` 轮廓样式并在 `AlertDialog` 中强化危险提示。

---

## 6. 分阶段工单拆分

1. [01 — 设计系统与 4-Tab 导航底座](issues/01-design-system-and-navigation.md)（无前置依赖）
2. [02 — 首页驾驶舱与课表全面重构](issues/02-home-and-timetable.md)（依赖 `01`）
3. [03 — 学业中心升级：成绩仪表盘、单科明细与目标分析](issues/03-academic-grades-and-target.md)（依赖 `01`）
4. [04 — 考表、同步采集与次级页面统一及全量验收](issues/04-exams-capture-and-secondary.md)（依赖 `01, 02, 03`）

---

## 7. 关键兼容性与验收红线

1. **现有 UI 测试契约**：`android/app/src/androidTest/kotlin/icu/gxb/xzhmu_toolkit/ToolkitNavigationTest.kt` 依赖以下可见交互文案：
   - 首页无数据时可见 `"同步教务数据"`；
   - 点击底部/侧边导航 `"日程"` 后，可找到并点击 `"考表"`，且考表无数据时可见 `"同步考表"`；
   - 点击 `"设置"` 后，可找到并点击 `"数据与备份"`，进入后可见 `"导出完整备份"`。
   重构时须保持这些核心路径与文案不变，并补充覆盖新导航与新功能的测试。
2. **领域术语一致性**：严守 `CONTEXT.md` 词汇（成绩记录、成绩快照、课次、课表快照、当前课表、课表差异、平台调课标记、考表等）。
3. **无障碍与系统栏**：所有图标按钮、课表课程块、进度条、滑块均须提供准确中文 `contentDescription`；Edge-to-edge 下状态栏、底部栏及软键盘安全内边距无遮挡。
4. **真机/模拟器多形态验收**：全部改动须在 Android 模拟器或设备上验证窄屏、宽屏、浅色、深色、动态配色与徐医蓝品牌主题及受影响路径，并检查数据库写入、导出与恢复。
