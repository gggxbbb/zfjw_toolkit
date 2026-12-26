import java.util.Properties
import java.time.Instant

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.room")
}

val versionProperties = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}
val appVersionName = checkNotNull(versionProperties.getProperty("versionName")?.takeIf(String::isNotBlank)) {
    "android/version.properties must define versionName"
}
val appVersionCode = checkNotNull(versionProperties.getProperty("versionCode")?.toIntOrNull()?.takeIf { it > 0 }) {
    "android/version.properties must define a positive integer versionCode"
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.inputStream().use(keystoreProperties::load)
}
val signingProperties = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
val releaseSigningIsConfigured = signingProperties.all {
    !keystoreProperties.getProperty(it).isNullOrBlank()
}

android {
    namespace = "icu.gxb.xzhmu_toolkit"
    compileSdk = 36

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        resValues = true
        compose = true
        buildConfig = true
    }

    defaultConfig {
        resValue("string", "calendar_account_type", "icu.gxb.xzhmu_toolkit.calendar")
        applicationId = "icu.gxb.xzhmu_toolkit"
        minSdk = 24
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GIT_COMMIT", "\"\"")
        buildConfigField("String", "BUILD_TIME_UTC", "\"\"")
    }

    signingConfigs {
        create("release") {
            if (releaseSigningIsConfigured) {
                val storeFilePath = checkNotNull(keystoreProperties.getProperty("storeFile"))
                storeFile = rootProject.file(storeFilePath)
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            resValue("string", "calendar_account_type", "icu.gxb.xzhmu_toolkit.dev.calendar")
            applicationIdSuffix = ".dev"
        }
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val commit = providers.exec {
                commandLine("git", "rev-parse", "HEAD")
            }.standardOutput.asText.get().trim()
            buildConfigField("String", "GIT_COMMIT", "\"$commit\"")
            buildConfigField("String", "BUILD_TIME_UTC", "\"${Instant.now()}\"")
        }
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    // Commons CSV 使用 Base64。语音编码词典仅供 Commons Codec 的语音算法读取。
    variant.packaging.resources.excludes.add("org/apache/commons/codec/language/**")
}

gradle.taskGraph.whenReady {
    if (allTasks.any { it.name in setOf("assembleRelease", "bundleRelease", "packageRelease") }) {
        check(releaseSigningIsConfigured) {
            "Release signing is not configured. Copy android/key.properties.example to android/key.properties and supply all four values."
        }
    }
}

kotlin {
    jvmToolchain(17)
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.navigation:navigation-compose:2.9.5")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.webkit:webkit:1.14.0")
    implementation("androidx.core:core:1.17.0")
    implementation("androidx.work:work-runtime:2.11.1")
    implementation("com.patrykandpatrick.vico:compose-m3:2.3.6")
    implementation("androidx.room:room-runtime:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("net.sf.biweekly:biweekly:0.6.8")
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("com.github.zafarkhaja:java-semver:0.10.2")
    implementation("org.apache.commons:commons-csv:1.14.1")
    implementation("commons-io:commons-io:2.20.0")
    releaseCompileOnly("com.github.spotbugs:spotbugs-annotations:4.9.3")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
