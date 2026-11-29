# 徐医工具箱

仅供徐州医科大学学生使用的 Android 学业工具箱。界面采用 Jetpack Compose 和 Material You，随系统切换明暗主题，Android 12 及以上支持系统动态配色。

## 使用方法

1. 在首页选择“同步教务数据”，在数字徐医页面完成学校的登录验证。
2. 应用读取成绩、教学计划、课表和考表。登录会话有效时，之后直接选择同步即可重新读取。
3. 应用自动保存成功读取的数据。获取新学期课表后，在首页设置第一教学周的周一和教学周数。有多份教学计划时，按提示选择自己的计划。

- **首页**优先展示宿舍电量耗尽和临近考试。当天课程结束后，可以按上午、下午和晚上查看明日安排。课程、考场和成绩变化会随对应卡片显示，打开变化详情后收起提醒。
- **成绩**提供总 GPA、学位 GPA、学分、学期趋势及成绩分布。可以新增成绩、对采集记录应用手动修改，或从成绩页面导入 HTML 文件。
- **目标分析**根据成绩和教学计划计算目标绩点，并可按未来课程平均 GPA 预测毕业绩点。
- **课表**提供每周课表、课表历史与差异。完整考表可从首页或课表的教学周菜单打开。
- **设置**可调整 GPA 目标和最低要求，并在「关于」中检查 GitHub 上的稳定版更新。数据与备份提供完整 JSON 备份、合并导入、替换恢复及成绩 CSV 导出。详见 [数据与备份](docs/data-backup.md)。

已保存的数据可以离线查看。登录验证由学校页面处理，应用将学业数据保存在设备本地。

## 构建与测试

使用 Android Studio 打开 `android` 目录。构建需要 JDK 17 和 Android SDK Platform 36，应用支持 Android 7.0 及以上。

在 `android` 目录执行以下命令。Windows 使用 `gradlew.bat` 执行相同任务。

```sh
bash ./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
bash ./gradlew :app:connectedDebugAndroidTest
```

运行设备测试前，请连接 Android 设备或启动模拟器。Debug APK 位于 `android/app/build/outputs/apk/debug/app-debug.apk`。

将 [签名配置示例](android/key.properties.example) 复制为 `android/key.properties` 并填写签名信息，再执行 `bash ./gradlew :app:assembleRelease` 构建发布包。发布包显示 Git 提交和 UTC 构建时间，输出到 `android/app/build/outputs/apk/release/`。

GitHub Actions 构建 Debug 和设备测试 APK，运行单元测试、Lint 和采集脚本测试，并检查 Room 数据库定义。[Android CI 工作流](.github/workflows/ci.yml)

## 版本与发布

在 `android/version.properties` 中统一设置 Android 版本。`versionName` 使用语义化版本号。修复增加修订号，向后兼容的新功能增加次版本号，不兼容的变更增加主版本号。每次发布递增 Android 的安装版本号 `versionCode`。[语义化版本规范](https://semver.org/spec/v2.0.0.html)

推送与 `versionName` 一致的 `v` 标签会构建、校验并发布签名 APK，例如 `v2.1.0` 或 `v2.1.0-rc.1`。GitHub Release 同时提供 SHA-256 校验文件。带预发布标识的版本会发布为预览版。签名使用 `ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS` 和 `ANDROID_KEY_PASSWORD`。

领域术语见 [CONTEXT.md](CONTEXT.md)，应用结构决策见 [docs/adr](docs/adr)，版本记录见 [更新日志](CHANGELOG.md)。

## 许可证

[MIT 许可证](LICENSE)。
