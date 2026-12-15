plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    // 插件 manifest/注册表用 kotlinx.serialization(依赖已经在 libs 里,core 也在用)
    alias(libs.plugins.kotlin.serialization)
}

// 关于页上的构建编号:当前提交的短哈希;没有 git(如从源码包编译)时写 dev
val mikaVersionName = providers.gradleProperty("mikaVersionName").orNull ?: "0.1.58"
val mikaVersionCode = providers.gradleProperty("mikaVersionCode").orNull?.toIntOrNull() ?: 1058
val mikaBeta = providers.gradleProperty("mikaBeta").orNull?.toBooleanStrictOrNull() ?: true
val mikaReleaseSmoke = providers.gradleProperty("mikaReleaseSmoke").isPresent

val gitHash: String = runCatching {
    providers.exec { commandLine("git", "rev-parse", "--short=7", "HEAD") }.standardOutput.asText.get().trim()
}.getOrNull()?.takeIf { it.isNotEmpty() } ?: "dev"

android {
    namespace = "com.wangzan101.mika"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.wangzan101.mika"
        minSdk = 30
        targetSdk = 35
        versionCode = mikaVersionCode
        versionName = mikaVersionName
        // 与 AppLanguage 和 values-* 一致；英文为默认值，印尼语资源目录仍用旧代码 in。
        resourceConfigurations += listOf(
            "en", "zh", "b+zh+Hant", "ar", "fa", "ja", "ko", "es", "pt", "ru", "in", "id", "tr",
        )
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (mikaReleaseSmoke) testApplicationId = "com.wangzan101.mika.fork.test"
        buildConfigField("String", "GIT_HASH", "\"$gitHash\"")
        // 关于页版本号后的 Beta 标记;出正式版时改成 false
        buildConfigField("boolean", "BETA", mikaBeta.toString())
        buildConfigField("boolean", "ADB_LOGS", "false")
    }

    if (mikaReleaseSmoke) testBuildType = "forkRelease"

    signingConfigs {
        create("forkRelease") {
            val storePath = providers.environmentVariable("MIKA_FORK_KEYSTORE").orNull
            if (!storePath.isNullOrBlank()) {
                storeFile = file(storePath)
                storeType = "PKCS12"
                storePassword = providers.environmentVariable("MIKA_FORK_STORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("MIKA_FORK_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("MIKA_FORK_KEY_PASSWORD").orNull
            }
        }
    }

    // 沙箱程序只有 arm64 版本(jniLibs/arm64-v8a);APK 不限 ABI,别的设备照常安装、显示「此设备不支持沙箱」。
    // 沙箱程序要从 nativeLibraryDir 直接执行,安装时必须解到磁盘
    packaging { jniLibs { useLegacyPackaging = true } }

    // 发布用的包(perf、release)按架构再出一份:除了全架构包,另出只带 arm64-v8a 原生库的小包。
    // 两个包代码、资源、版本号、签名都一样,只差 lib/ 下的其他架构;各自是完整 APK,不是一起安装的拆分包。
    // 产物:app-universal-<类型>.apk、app-arm64-v8a-<类型>.apk。拆分对所有构建类型生效,
    // 所以只在这次构建要出 perf/release 包时打开,单独构建调试包时产物仍是 app-debug.apk。
    splits {
        abi {
            isEnable = gradle.startParameter.taskNames.any { Regex("(?i)(perf|release)").containsMatchIn(it) }
            reset()
            include("arm64-v8a")
            isUniversalApk = true
        }
    }
    // 自带的运行环境(assets/runtime/rootfs.tar.xz,tools/sandbox/build-runtime.py 生成)已是 xz,不再压一遍
    androidResources { noCompress += "xz" }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // 评测任务集(仓库根目录 eval/tasks)打进测试包的 assets,真机评测跑器从那里读题
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("eval/tasks"))

    buildTypes {
        // 真机验收时并排安装,保留发行版和用户数据;默认构建标识不变。
        if (providers.gradleProperty("devInstall").isPresent) getByName("debug") {
            applicationIdSuffix = ".dev"
            resValue("string", "app_name", "Mika Dev")
        }
        // 看流畅度用的包:和发布版一样不可调试(调试包不做预先编译,界面慢好几倍,手感不作数),
        // 用本机调试签名,能直接覆盖调试包、保留数据;可被性能工具采样。./gradlew :app:assemblePerf
        create("perf") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            isProfileable = true
            matchingFallbacks += "release"
        }
        // 本地日志检查包：并排安装，允许 adb run-as，首次启动即记录详细 Trace。
        create("logs") {
            initWith(getByName("perf"))
            applicationIdSuffix = ".logs"
            versionNameSuffix = "-logs"
            isDebuggable = true
            isProfileable = false
            resValue("string", "app_name", "Mika Logs")
            buildConfigField("boolean", "ADB_LOGS", "true")
            matchingFallbacks += "release"
        }

        // perf/logs 在此之前复制未裁剪的配置，保留原有调试与性能分析行为。
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // 用户 Fork 的正式发布包:独立包名,可与原版并装;更新使用稳定的 Fork 签名密钥。
        create("forkRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".fork"
            resValue("string", "app_name", "Mika Fork")
            // 无密钥时只生成未签名 APK；绝不回退到 debug 签名。
            val forkSigning = signingConfigs.getByName("forkRelease")
            if (forkSigning.storeFile != null) signingConfig = forkSigning
            // 测试包与正式包分开编译；无论是否同时打测试包，应用本身都使用同一组规则。
            proguardFile("proguard-fork-api.pro")
            testProguardFile("proguard-instrumentation.pro")
            matchingFallbacks += "release"
        }
    }

    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(17)
}

// 默认交给编译器选择；CI 用 -PmikaBackendThreads=2 实际覆盖并行后端。
providers.gradleProperty("mikaBackendThreads").orNull?.let { raw ->
    val threads = raw.toInt()
    require(threads >= 0) { "mikaBackendThreads must be non-negative" }
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xbackend-threads=$threads")
    }
}

// Instrumentation uses the shared sandbox contract, but the SQLite JDBC driver is JVM-only.
configurations.named("androidTestImplementation") {
    exclude(mapOf("group" to "org.xerial", "module" to "sqlite-jdbc"))
}

dependencies {
    implementation(project(":core"))
    implementation(libs.protobuf.lite)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.webkit)
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.xz)
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    // 两种识别模型都随 APK 安装；首次使用不依赖 Play 服务下载。
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.chinese)
    // 微信绑定二维码只在本机编码，不调用在线图片服务。
    implementation(libs.zxing.core)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    // 静态链接版 sherpa-onnx AAR（仅按需下载外部模型文件运行本机离线 ASR/VAD）
    implementation(libs.sherpa.onnx) {
        artifact {
            type = "aar"
        }
    }

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    // 沙箱路径契约(core 的 testFixtures):AndroidSandbox 在 JVM 与真机上都跑同一套
    testImplementation(testFixtures(project(":core")))
    androidTestImplementation(testFixtures(project(":core")))

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.junit)
}

// LicensesTest 读仓库的 licenses/THIRD_PARTY_NOTICES.md:让它参与测试的增量判断
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("licenses/THIRD_PARTY_NOTICES.md")).withPropertyName("thirdPartyNotices")
}
