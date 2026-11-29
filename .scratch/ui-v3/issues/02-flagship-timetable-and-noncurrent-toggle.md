# 02 — 旗舰级课表重做与「显示非本周课程」开关

**What to build:** 对周课表进行像素级视觉与排版重做（彻底去网格化、12 色去撞色高质感白字色板、块内高密度自适应排布、克制冲突角标、一屏看全 1–12 节、极简顶栏与周次抽屉），新增「显示非本周课程」开关（持久化与完整备份兼容，零 Room Schema 变更），并将考试周内的考试时间槽直接嵌入课表网格。

**Blocked by:** 01

**Status:** ready-for-agent

**Spec:** `../spec.md` §3

## 实施要点

- **「显示非本周课程」设置与备份兼容（`ToolkitStore.kt` & `Backup.kt`）**：
  - 新增 `internal const val showNonCurrentWeekCoursesFlag = "timetable.show_non_current_week"`，注册到 `preferenceLabels`（`"显示非本周课程"`），在 `ToolkitData` 新增 `val showNonCurrentWeekCourses: Boolean = false`（默认 `false`）。
  - 在 `Backup.kt` 的 `validatePreferences` 中将其标记为 `optional` 并校验布尔类型，保证兼容旧备份。
  - 在 `ToolkitDatabaseTest` 补充真实 Room 读写、备份导出与恢复验证。
- **12 色去撞色高质感白字色板（`Theme.kt`）**：
  - 升级 `TimetablePalette` 为 12 组明暗独立调校的中饱和色（均配高对比纯白/浅白字）。
  - 提供按当前学期所有去重排序课程名列表顺序分配颜色的映射（`index % 12`），保证 12 门以内课程 0 撞色且跨周稳定。
- **周课表视觉与布局重做（`TimetableScreen.kt`）**：
  - **去网格化与一屏 1–12 节**：移除所有单元格横竖灰分割线、灰底表头及占高度的 `午休` 文字条；左时间轨收窄至 `34.dp`，顶部显示当前月份（如 `11月`），每节垂直呈现节次号及起止时间（复用 `Timetable.kt` 的 `periodTime(period, false/true)`）；第 5/10 节后仅留 `4.dp` 轻间距，行高压缩至 ~`46–50.dp` 让 1–12 节一屏完整可见；今日列仅绘制极细 `1.5.dp` 主色当前时间指示线（配左侧小圆点）。
  - **高密度块内排布与调课/冲突样式**：圆角 `8.dp`、间隙 `2.dp`、取消 `maxLines = 2` 硬截断；根据连堂高度流式呈现 `[调]` 内联微标 + 课程名 + 教学符号（`★/○/※/◆/●/△`）+ `@完整地点` + 教师名，去掉厚重调课外框；窄列合并冲突块弃用左红竖条与占位首行 `冲突2`，改在右下角绘制微型白色折角/紧凑 `×N` 小角标（点击弹出冲突列表抽屉；宽屏并排块点击直开对应课次详情）。
  - **极简顶栏与周次抽屉**：左栏主标题 `第 13 周 ▾` + 副标题 `11月29日 周日 · 2026秋`（短学期标签防截断）+ 非本周 `回本周` 胶囊；右侧仅留 `[5/7天]`、`[SyncStatusButton(compact = true)]`、`[⚙ 设置]`（完全移除顶栏 `⋮` 溢出菜单）；单字星期表头（`一..日` + `11/23..11/29`）。点击 `第 13 周 ▾` 弹出的周次抽屉内包含周次网格、`显示非本周课程` 开关，以及「切换学期」「学期设置」「历史快照与对比」「查看完整考表」快捷入口。
- **非本周课程与周内考试嵌块**：
  - 开启 `showNonCurrentWeekCourses` 后，在当前周空闲不冲突的节次格以极淡中性灰底展示 `[非本周]` 课程，点击弹出含实际开课周次范围的详情抽屉。
  - 当翻阅周存在可解析时间（`start` / `end`）的考试时，映射至对应星期与节次槽位渲染高辨识度 `考` 卡片块，点击弹出考试详情抽屉并可跳转完整考表。
- **测试同步**：更新 `HomeAndTimetableTest.kt`，覆盖 1–12 节去网格布局、非本周课程开关、冲突角标与周内考试嵌块交互。

## 验收清单

- [x] `showNonCurrentWeekCoursesFlag` 已注册进 `preferenceLabels`，Room Schema 无变化（`git diff --exit-code -- android/app/schemas` 通过），`ToolkitDatabaseTest` 验证通过。
- [x] 12 门以内不同课程在周课表内 0 撞色，块内文字无硬框线且 2 节及以上完整展示地点与教师名，调课使用轻量化 `[调]` 内联微标。
- [x] 1080×2400 手机竖屏下无需上下/左右滚动即可完整看到周一至周日第 1–12 节与底部悬浮胶囊无重叠遮挡，顶栏长学期名称不再被截断。
- [x] 开启「显示非本周课程」后空闲槽位正确呈现 `[非本周]` 课程且不覆盖本周正常课次；考试周内对应槽位正确显示嵌入考试块。
- [x] `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest` 与 `HomeAndTimetableTest` 在模拟器通过。

## Comments

- 修改周课表、配色、考试时间映射与周次抽屉。非本周课次按实际开课周次归并，考试与课次共用冲突位置计算。底部胶囊采用透明覆盖，页面延伸至系统手势区，列表末尾保留操作空间。
- `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过，新增 2 项周课表单元测试。`emulator-5554` 的课表与真实数据库测试通过，成绩筛选复验通过。窄屏检查确认第 1–12 节完整可见，开关支持旧版备份导入及当前备份往返。Room 定义无差异。
