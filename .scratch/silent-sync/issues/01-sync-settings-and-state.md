# 01 — 静默同步设置与启动调度

**What to build:** 保存静默同步与会话偏好，定义后台状态，并根据学校 Cookie、当前网络、同步间隔和探活冷却时间选择启动任务。

**Blocked by:** 无

**Status:** ready-for-agent

**Spec:** `../spec.md` §2、§3.1–3.3

## 验收清单

- [x] 五项设置复用 Room `settings` 表，完整备份涵盖并校验当前版本的所有设置键。
- [x] `ToolkitModel` 持有独立后台状态，启动调度判断无 Cookie、离线、仅 Wi-Fi、0/6/12/24 小时间隔及 45 分钟探活冷却。
- [x] 单元测试覆盖调度规则，设备测试覆盖真实设置写入、导出和恢复。构建通过且 Room 定义保持原样。

## Comments

- 新增 `BackgroundSync.kt` 和 `StartupSyncSchedulerTest.kt`，更新 `MainActivity.kt`、`ToolkitStore.kt`、`Backup.kt`、`CaptureScreen.kt`、`AndroidManifest.xml` 与 `ToolkitDatabaseTest.kt`。
- `gradlew.bat testDebugUnitTest assembleDebug assembleDebugAndroidTest` 通过。`emulator-5554` 上的 `ToolkitDatabaseTest` 通过。Room 定义无差异。
