# 02 — 首页驾驶舱与课表全面重构

**What to build:** 将首页重塑为“今日校园驾驶舱”，并彻底重构课表页面为自适应 5/7 列全屏周视图，支持手势滑屏翻周、10 色课程色板、节次时间轨与午晚分隔、今日时间线、`ModalBottomSheet` 课次详情及新版历史快照对比视图。

**Blocked by:** 01

**Status:** ready-for-agent

**Spec:** `../spec.md` §5.1、§5.2

## 实施要点

- **首页驾驶舱（`HomeScreens.kt`）**：
  - 顶栏集成教学周徽章 + 日期副标题与右上角快捷同步图标按钮；无数据时展示品牌欢迎空状态卡片，保留 `"同步教务数据"` 按钮文案。
  - 焦点 Hero 卡（`HeroCard`）：区分「正在上课（实时进度条 + 剩余分钟）」与「下一节课（开课倒计时）」，配地点/教师图标行，整卡点击直出课次详情 `ModalBottomSheet`。
  - 新增「今日剩余课次时间轴」：左侧时间轴节点 + 课程色标条，点击直出详情，「查看课表 >」直切日程 Tab。
  - 考表倒计时卡（48 小时内自动置顶并高亮 Warning/Danger）；未来 7 天课表变动卡使用独立分色的「新增 / 取消 / 调整」`StatusPill`；底部 2 列 GPA Bento 摘要（点击直切学业 Tab）。
  - 宽屏（≥840dp）自动切换双栏排布。
- **课表重构（`Timetable.kt` & `TimetableScreen.kt`）**：
  - 在 `Timetable.kt` 将 `periodTime` 设为 `internal` 供时间轨复用。
  - 极简课表顶栏与周次控制条：将「切换学期」「学期设置」「历史快照」收入 `[⋮ 更多]` 菜单；周次芯片支持弹出 `ModalBottomSheet` 网格选周，偏离本周时出现「回本周」胶囊。
  - 使用 `HorizontalPager` 实现左右手势翻周，同步更新 `model.selectedWeek` 并提供触觉反馈。
  - 实现智能 5/7 列全屏周网格（默认无周末课 5 列铺满，有周末课或点击顶栏切换按钮展开 7 列一屏全览），左侧显示节次号与开始时间，第 5/10 节后增加午休/晚间分隔，今日表头高亮并绘制当前时间指示线。
  - 课程块使用 10 色柔和色板；冲突时叠加左侧红色强调条与冲突角标（点击弹出冲突列表 `ModalBottomSheet`）；调课显示「调」微标与强调边框；点击课程弹出结构化 `ModalBottomSheet` 详情。
  - 升级历史快照列表（时间轴 + `当前课表` 绿标）与课表差异对比页（顶部 `新增 X · 取消 Y · 调整 Z` 独立色标统计条 + Before/After 卡片）。

## 验收清单

- [x] 首页无数据时仍可通过 `"同步教务数据"` 进入同步页（`ToolkitNavigationTest` 保持兼容）；有数据时 Hero 卡实时进度、今日剩余课次、考表紧迫卡、分色调课变动与 GPA Bento 正常渲染。
- [x] 首页在宽屏（≥840dp）自动呈现双栏布局，窄屏单栏滚动无挤压、无系统栏遮挡。
- [x] 课表支持 `HorizontalPager` 左右滑屏切周、智能 5/7 列自动切换与手动锁定切换，手机竖屏（360–412dp）下无需横滑即可完整浏览一周课表。
- [x] 左侧节次时间轨时间准确、第 5/10 节午晚分隔清晰、今日列与当前时间线高亮准确；课程块按 10 色板着色，冲突与调课标识在明暗主题下清晰可辨。
- [x] 课次详情、冲突选择、周次选择、学期设置（含 `DatePicker`）均通过 `ModalBottomSheet` 顺滑交互；历史快照对比页使用独立的新增/取消/调整标签。
- [x] `./gradlew testDebugUnitTest assembleDebug` 通过，所有新增交互控件提供中文 `contentDescription`。

## Comments

- 更新 `HomeScreens.kt`、`TimetableScreen.kt`、`Timetable.kt` 和 `Components.kt`，加入首页动态摘要、周课表、课次与学期设置抽屉、快照对比及共享语义组件。
- 新增 `HomeAndTimetableTest.kt`，通过真实 Room 数据库验证紧迫考试、课次详情、课表时间轨、5/7 列切换、滑动翻周、冲突选择、日期选择和历史快照差异。
- `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过。Android 16 模拟器约 411dp 浅色通过 2 项设备测试，约 960dp 深色通过首页及课表复验。
- 界面打磨调整七列冲突角标和午休、晚间间距。并排课次点击直达详情，合并课次可打开冲突列表。首页 GPA 胶囊使用语义色。
