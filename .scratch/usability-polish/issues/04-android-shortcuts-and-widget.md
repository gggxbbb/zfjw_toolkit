# 04 — Android 静态快捷方式与桌面微件

**What to build:** 为 Android 端增加长按应用图标直达「课表 / 考表 / 宿舍电量」的静态 App Shortcuts，以及原生 `AppWidgetProvider` + `RemoteViews` 桌面微件（展示今日/明日课程、48 小时内临近考试与宿舍剩余电量/可用天数）。本工单为 Android 专属，不影响 Windows Desktop 端编译。

**Blocked by:** None — 可独立评估排期（建议与 `v2.4.0` 合并或作为 `v2.5.0` 单独迭代）。

**Status:** needs-triage

**Spec:** `../spec.md` §1、§6

## 实施要点

### 1. 静态 App Shortcuts（`AndroidManifest.xml`, `res/xml/shortcuts.xml`, `MainActivity.kt`, `ToolkitApp.kt`）
- 定义 3 个静态快捷方式：`课表`（`Timetable`）、`考表`（`Exams`）、`宿舍电量`（`DormElectricity`）。
- 在 `MainActivity` 中处理 `onCreate` 与 `onNewIntent`（保留 `launchMode="singleTop"`）读取目标路由参数。
- 待 `ToolkitApp` 数据加载完成后消费并导航至目标页面，消费一次即清空以避免旋转或重建重复跳转。

### 2. 原生桌面微件（`Android*Widget*.kt`, `AndroidManifest.xml`, `res/layout/`, `res/xml/`）
- 采用原生 `AppWidgetProvider` + `RemoteViews`（零新增第三方依赖，兼容 `minSdk 24`–Android 16），提供 Material 3 动态配色 XML 资源。
- 尺寸 `4×2`（最小 `3×2`），支持缩放：
  - 主区复用 `homeAgenda()` 展示当前/下一节课（课程名、时间、地点、倒计时），无课时展示明日首节课或假期中；
  - 副区优先展示 48 小时内临近考试，否则展示已绑定宿舍的余额与预计可用天数（低电量/耗尽高亮）。
- 刷新机制：系统周期 `updatePeriodMillis`（30 分钟）+ 应用内教务同步保存/宿舍电量刷新后主动触发 `ToolkitWidgetUpdater.refresh(context)`。
- 点击分区直达对应页面（`Timetable` / `Exams` / `DormElectricity`）。

## 验收清单

- [ ] 长按桌面图标可看到「课表」「考表」「宿舍电量」，冷启动与热启动（`singleTop`）均能准确直达且旋转屏幕不重复跳转。
- [ ] 桌面微件在窄/标准缩放、明暗主题与 Android 12+ 动态配色下排版清晰无截断。
- [ ] 应用内同步课表或刷新电量后，桌面微件内容及时更新。
- [ ] `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` 与 `.\android\gradlew.bat -p desktop test` 通过（确认未影响桌面端编译）。

## Comments
