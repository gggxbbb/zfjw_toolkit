import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties

plugins {
    kotlin("jvm") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
    id("org.jetbrains.compose") version "1.9.3"
    id("com.google.devtools.ksp") version "2.2.20-2.0.4"
}

val androidApp = file("../android/app")
val versionInfo = Properties().apply {
    file("../android/version.properties").inputStream().use(::load)
}
version = versionInfo.getProperty("versionName")

kotlin {
    jvmToolchain(17)
    sourceSets.main {
        kotlin.srcDir(androidApp.resolve("src/main/kotlin"))
        kotlin.exclude(
            "**/Android*.kt", "**/MainActivity.kt", "**/CalendarServices.kt", "**/CalendarSettings.kt",
            "**/SystemCalendar.kt", "**/CaptureScreen.kt", "**/HeadlessCapture.kt",
            "**/GradeTrendChart.kt",
        )
    }
}

sourceSets.main {
    resources.srcDir(androidApp.resolve("src/main/assets"))
}

ksp {
    arg("room.schemaLocation", androidApp.resolve("schemas").absolutePath)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.sqlite:sqlite-bundled:2.6.2")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("org.json:json:20250517")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("org.apache.commons:commons-csv:1.14.1")
    implementation("net.sf.biweekly:biweekly:0.6.8")
    implementation("com.github.zafarkhaja:java-semver:0.10.2")
    implementation("org.jetbrains.androidx.navigation:navigation-compose:2.9.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.eclipse.platform:org.eclipse.swt.win32.win32.x86_64:3.126.0") { isTransitive = false }
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.9.5")
    testImplementation(kotlin("test-junit"))
}

tasks.processResources {
    from("../android/version.properties")
    from(androidApp.resolve("src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png"))
    val revision = providers.exec { commandLine("git", "rev-parse", "--short=12", "HEAD") }.standardOutput.asText.map(String::trim)
    inputs.property("revision", revision)
    filesMatching("version.properties") { filter { line -> if (line.startsWith("versionCode=")) line + "\ngitCommit=" + revision.get() else line } }
}

compose.desktop {
    application {
        mainClass = "icu.gxb.xzhmu_toolkit.DesktopMainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "XzhmuToolkit"
            packageVersion = project.version.toString()
            modules("java.sql", "java.naming", "jdk.unsupported", "jdk.crypto.ec", "java.net.http", "jdk.charsets")
            windows {
                shortcut = true
                menuGroup = "XzhmuToolkit"
                perUserInstall = true
                upgradeUuid = "62db3e61-a11a-4fdd-a672-a7f207d4154f"
            }
        }
    }
}
