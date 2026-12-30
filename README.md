# 徐医工具箱

[![Release](https://img.shields.io/github/v/release/gggxbbb/zfjw_toolkit?label=Release)](https://github.com/gggxbbb/zfjw_toolkit/releases/latest)
[![Android CI](https://github.com/gggxbbb/zfjw_toolkit/actions/workflows/ci.yml/badge.svg)](https://github.com/gggxbbb/zfjw_toolkit/actions/workflows/ci.yml)
![Platform](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84)
[![License](https://img.shields.io/github/license/gggxbbb/zfjw_toolkit)](LICENSE)

专为徐州医科大学（XZHMU）学生打造的 Android 原生学业与校园生活工具箱，采用 Jetpack Compose 与 Material You 设计，本地优先、支持离线查阅。

## 核心功能

- **首页日程与动态提醒** 按校园时区展示今日课次与当前教学周。当天课程结束后，可按上午、下午、晚上预览明日安排。明天无课时，首页会提示本学期下次上课的时间。本学期最后一节课结束后，首页自动隐藏「明天无课」卡片。首页优先显示电量耗尽的宿舍电表与 48 小时内的考试。下拉可刷新教务数据和已绑定的宿舍电表。登录过期或部分同步失败时，可从首页重新登录或查看原因。
- **墨水屏待机** 点按首页右上角的待机图标，进入全屏常亮页面。时钟按分钟更新，当前或下一项安排会显示地点和倒计时。月历从今天起显示一个月，圆形表示今天，深红底表示考试日，蓝色下划线表示有课。点按右上角的关闭按钮或使用系统返回键退出。
  - 右上角显示电量和充电状态。系统提供充满时间时，页面会一并显示。使用电池连续展示至少 30 分钟，且电量下降至少 2 个百分点后，页面会根据近期实际耗电速度估算剩余续航。接入电源或离开待机页后重新计时。
  - 长时间展示时可关闭设备前光，保持待机页在前台。Leaf3C 的透明屏保会保留休眠时的画面，唤醒设备后时钟和日程恢复更新。
- **教务更新** 在详情中选择「前往查看」可打开对应页面。课次调整后会定位到新周次，取消后会定位到原周次。可在课次、考试或更新详情中单独标为已读，也可在首页批量确认。同步面板的「查看历史更新记录」可按模块筛选最近 100 条更新，包括已读记录。
- **每周课表与考表** 左右滑动可翻周，课表同时显示本周考试。5 天视图遇到周末安排时会显示提醒，点按即可切换到 7 天视图。可查看节次冲突、显示其他周的课程，从首页或课表打开完整考表。
- **见习与两周对比** 在课表的「更多」中打开「见习日程」，按医院、教师或课程查找见习，记录集合时间、地点并勾选随身物品。「两周对比」按新增、取消和调整列出相邻两周的差异。
- **考试周与分享卡片** 在考表的「考试周」查看每天的场次、两场考试间隔及 08:00 至 22:00 的空闲时段。点按单场考试旁的分享按钮可直接预览卡片。选择「分享考表」可勾选多场考试，保存或分享 PNG。从考试周进入会预选该周场次。座位号默认隐藏，按需填写。
- **课程进度与历史课表** 「课程进度」支持按状态筛选，按开课时间或结课倒计时排序。点按课程可跳到下次课所在周，已结课的课程会跳到最后一次课。课表右上角的「更多」可打开历史快照，按课程名、教师、地点和周次查找课次，或对比新增、取消和调整的安排。
- **成绩分析与目标预测** 按徐州医科大学的规则分别计算总 GPA 和学位 GPA。多次修读同一课程时，取有效记录中的最高分。免修学分单独显示。可查看学期趋势、成绩分布和异常提醒，搜索或筛选不及格课程时自动展开匹配的学期。在目标预测中修改 GPA 目标后，可立即查看剩余课程所需的平均 GPA。支持新增、修正、隐藏成绩及导入本地成绩 HTML 文件。
- **详情复制** 点按课次中的地点或教师、考试中的时间或地点、成绩中的课程代码，即可复制相应内容。
- **成绩工具** 在成绩页选择「学分核对」，按本专业培养方案填写毕业总学分及分类要求，查看已获学分、缺口和待核对课程。「待出分」结合本学期课表、考表及成绩列出已考和已结课的课程。「成绩反推」按平时分、占比与目标总评计算期末最低整数分。40% 和 50% 的快捷选项参考[徐医教学大纲修订通知](https://jwc.xzhmu.edu.cn/info/1093/5164.htm)，实际占比以各科教学大纲为准。
- **教务同步** 在学校登录页完成验证后，应用会保存成绩、教学计划、课表和考表，并记住所选培养方案。登录时可后退或刷新网页。前台同步多项数据时，当前项等待满 10 秒且还有后续项目，就能跳过当前项。设置中可调整自动同步间隔、登录状态刷新和 Wi-Fi 限制。关闭自动同步后仍可下拉更新教务数据，刷新时遵循 Wi-Fi 设置。
- **定时同步** 在「设置 → 按模块定时同步」分别设置成绩、课表、考表和教学计划的同步间隔。可开启变化通知。Android 根据联网及省电状态安排执行时间。
- **常驻课程通知** 在「设置 → 课程提醒」开启，可选择在上课时或提前 5、10、15 分钟显示地点、倒计时和下一节课。展开见习通知可查看集合安排与尚未勾选的物品。支持的 Android 16 及以上设备可突出显示[实时更新](https://developer.android.com/develop/ui/views/notifications/live-update)。精确闹钟权限会影响切换时间。
- **宿舍电量与低电量预警** 从剪贴板粘贴企业微信水电查询链接即可绑定电表，支持联网电、IC 卡电与自动重绑。打开详情可查看余额、预计可用天数和近 7 日用电趋势，点按右上角可刷新。还可查看逐日和月度用电、昨日用电异常提醒，设置低余额和低可用天数预警。
- **数据备份与导出** JSON 备份（`xzhmu-toolkit-backup`）包含历史快照、手动修改、全部教务变更及其已读状态和应用设置。导入前可预览新增、重复及冲突记录，再选择合并或替换恢复。当前和历史成绩可导出为使用中文列名、带 UTF-8 BOM 的 CSV 表格。详见[数据与备份说明](docs/data-backup.md)。
- **界面与屏幕适配** 应用随系统切换明暗主题，Android 12 及以上默认采用系统动态配色，可在设置中切换为徐医蓝。手机竖屏使用底部悬浮导航。窗口宽度达到 840 dp，或宽度达到 600 dp 且高度小于 480 dp 时，主导航移至侧边，页面按可用空间安排内容。

## 下载与安装

1. 前往 [GitHub Releases](https://github.com/gggxbbb/zfjw_toolkit/releases/latest) 下载最新签名安装包 `xzhmu-toolkit-<version>.apk`（可结合同页附带的 `SHA256SUMS` 校验文件完整性）。
2. 系统要求：Android 7.0（API 24）及以上；Android 12（API 31）及以上支持系统动态配色。
3. 应用内更新检查：可在「设置 → 关于 → 检查更新」检查 GitHub 上的最新稳定版。

## 快速上手

1. **同步教务数据** 在首页选择「同步教务数据」，登录数字徐医。如有多份培养方案，按提示选择对应方案，后续同步会自动匹配。
2. **查看课表** 同步课表时，应用会根据学校校历或周课表自动确定第一教学周的周一，并补齐本机待设置的学期。若学校暂未提供可核实的日期，可在首页设置开学日期，或等下次同步。点按课表顶部的周次，选择「学期设置」即可修改日期和总周数。各节课时间采用[学校作息时间表](https://jwc.xzhmu.edu.cn/index/zxsj.htm)。
3. **绑定宿舍电表（可选）** 在企业微信的水电查询页面复制链接，前往「设置 → 宿舍电量与预警」，点按粘贴图标，再选择「提取并查询」。
4. **个性化配置（可选）** 在「设置」中调整自动同步、课程通知和主题配色。GPA 目标与最低要求可在「设置」或成绩页的「修改目标」中调整。

## 隐私与数据安全

- **本地存储** 教务数据和同步记录保存在设备上的 Room 数据库中，宿舍电量历史和版本检查设置保存在本地偏好设置中。断网时仍可查阅已保存的数据。
- **学校登录** 首次登录时，在应用内打开的学校官方页面完成验证。教务系统登录过期后，数字徐医可能仍保持登录。自动同步、首页下拉刷新或保持登录时，应用会尝试通过办事大厅的「教学管理平台」重新连接教务系统，继续当前查询。只有数字徐医要求你再次验证身份时，应用才会提示登录已过期。
- **联网功能** 应用联网用于教务同步、登录状态刷新、宿舍水电查询和 GitHub 版本检查。可在「设置 → 关于」关闭自动检查更新。

## 开发与构建

### 环境要求

- Android Studio
- JDK 17
- Android SDK Platform 36（`minSdk 24` / `targetSdk 36`）
- Node.js 24（仅运行教务采集脚本测试时需要）

### 常用命令

Android 工程位于 `android/` 目录，Debug 构建带有 `.dev` 应用 ID 后缀，可与正式发布版共存安装。以下命令均在 `android/` 目录下执行（Windows PowerShell / CMD 请将 `bash ./gradlew` 替换为 `.\gradlew.bat`）：

```sh
# 构建 Debug APK、运行单元测试并执行 Lint 检查
bash ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug

# 运行设备/模拟器仪器化测试（需先连接设备或启动模拟器）
bash ./gradlew :app:connectedDebugAndroidTest
```

Debug APK 输出路径为 `android/app/build/outputs/apk/debug/app-debug.apk`。

运行教务采集脚本单元测试：

```sh
cd android/app/src/test/javascript
npm ci --ignore-scripts
npm test
```

### 构建正式签名包

1. 将 [签名配置示例](android/key.properties.example) 复制为 `android/key.properties`，并填写 `storeFile`、`storePassword`、`keyAlias`、`keyPassword`。
2. 在 `android/` 目录执行：

```sh
bash ./gradlew :app:assembleRelease
```

Release 构建默认开启代码与资源裁剪，并自动注入当前 Git 提交哈希与 UTC 构建时间，产物输出至 `android/app/build/outputs/apk/release/`。

## 版本管理与 CI/CD

- **版本配置**：版本号统一维护于 [android/version.properties](android/version.properties)。`versionName` 遵循 [语义化版本 2.0.0](https://semver.org/spec/v2.0.0.html)，每次发布需同步递增 `versionCode`。
- **持续集成**：[Android CI 工作流](.github/workflows/ci.yml) 在 PR 与推送至 `main` 时自动构建 Debug 与测试 APK、运行单元测试、Lint、Room Schema 校验及 Node.js 采集脚本测试。
- **自动发布**：推送与 `versionName` 一致的 `v*` 标签（例如 `v2.1.0` 或 `v2.1.0-rc.1`）时，CI 会构建并签名 Release APK、使用 `apksigner` 与 `apkanalyzer` 校验签名及版本号，随后自动发布包含 `xzhmu-toolkit-<version>.apk` 与 `SHA256SUMS` 的 GitHub Release（包含预发布标识的标签自动标记为 Pre-release）。
- **发布签名 Secrets**：GitHub Actions 发布签名需配置 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`。

## 技术栈与文档索引

- **核心技术栈**：Kotlin 2.2 · Jetpack Compose & Material 3 · Room · AndroidX WebKit · Vico · Jsoup · Gson · Apache Commons CSV
- **项目文档**：
  - [领域术语（CONTEXT.md）](CONTEXT.md)
  - [架构决策记录（docs/adr）](docs/adr)：[教务同步](docs/adr/0001-campus-sync.md) · [Material You 界面](docs/adr/0002-material-you.md) · [Room 本地数据](docs/adr/0003-room.md)
  - [数据与备份说明（docs/data-backup.md）](docs/data-backup.md)
  - [更新日志（CHANGELOG.md）](CHANGELOG.md)

## 免责声明与许可证

本项目为徐州医科大学学生开源自研的非官方工具，成绩与绩点统计及预测结果仅供参考，一切学业信息请以学校教务系统官方公布为准。

本项目基于 [MIT 许可证](LICENSE) 开源。
