// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.google.ksp) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.versions) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
}

apply(plugin = "jacoco")

fun aggregateReport(name: String) = tasks.register<JacocoReport>(name) {
    group = "verification"
    reports {
        xml.required.set(true)
        html.required.set(true)
    }
}

val standardCoverage = aggregateReport("jacocoAggregatedReport")
val legacyCoverage = aggregateReport("jacocoLegacyAggregatedReport")

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "jacoco")

    // 检查和生成基线使用相同的规则与源码范围，包含平台变体和集成测试。
    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        source.setFrom("src")
        config.setFrom(rootProject.files("config/detekt.yml"))
        buildUponDefaultConfig = true
        baseline = file("config/detekt/baseline.xml")
    }

    // 模块报告与聚合报告沿用同一组平台实现和生成代码排除项。
    val jacocoExcludes = listOf(
        "**/http/entity/**",      // HTTP 响应实体类（纯数据持有，无业务逻辑）
        "**/http/Bili*HttpApi*.class", // HTTP API 客户端单例（需集成测试）
        "**/http/BiliHttpApiKt*.class", // HTTP API 顶层函数（需集成测试）
        "**/ApiSignKt\$encApiSign*.class", // Ktor 插件 lambda（需集成测试）
        "**/ApiSignKt\$injectCookies*.class", // Ktor 插件 lambda（需集成测试）
        "**/db/entity/**",         // Room 实体类
        "**/di/**",                // Hilt DI 模块
        "**/theme/**",             // 主题定义
        "**/navigation/**",        // 路由定义
        "**/impl/exo/**",         // ExoPlayer 实现（需 Android 环境）
        "**/BvVideoPlayer*.class", // Composable 播放器组件（需插桩测试）
        "**/OkHttpUtil*.class",   // SSL 工具（需 Android 环境）
        "**/ui/screen/**",        // Composable 屏幕（需插桩测试）
        "**/ui/component/**",      // Composable 组件（需插桩测试）
        "**/BVApplication*.class", // Application 类（需 Android 环境）
        "**/MainActivity*.class", // Activity 类（需插桩测试）
        "**/ComposableSingletons*.class", // Compose 编译器生成
        "**/BuildConfig*.class",  // Gradle 生成
        "**/CodecUtil*.class",    // Android MediaCodec 工具（需 Android 环境）
        "**/CodecInfoData*.class", // CodecUtil 内部数据类
        "**/CodecType*.class",    // CodecUtil 内部枚举
        "**/CodecMedia*.class",   // CodecUtil 内部枚举
        "**/CodecMode*.class",    // CodecUtil 内部枚举
        "**/SupportedFrameRate*.class", // CodecUtil 内部数据类
        "**/VideoShotExtends*.class", // Android Bitmap 工具（需 Android 环境）
        "**/VideoShotImageCache*.class", // Android LruCache（需 Android 环境）
        "**/SpriteFrame*.class",  // VideoShotExtends 内部数据类
        "**/network/GithubApi*.class", // GitHub API 客户端单例（需集成测试）
        "**/http/plugins/**",     // Ktor 插件（需集成测试）
        "**/com/tfowl/**",        // 第三方 Ktor 插件（需集成测试）
        "**/*_Hilt*.class",
        "**/Hilt_*.class",
        "**/Dagger*.class",
        "**/*_Factory.class",
        "**/*_MembersInjector.class",
        "**/*_Generated*.class",
        "**/dagger/**",
        "**/hilt_aggregated_deps/**",
        "**/bilibili/**",          // protobuf 生成代码
    )

    // JaCoCo：所有模块统一生成覆盖率报告
    tasks.withType<JacocoReport>().configureEach {
        reports {
            xml.required.set(true)
            html.required.set(true)
            csv.required.set(false)
        }
    }

    val module = this
    fun bindCoverage(
        reports: List<TaskProvider<JacocoReport>>,
        testTask: String,
        executionFile: String,
        sources: List<String>,
        classRoots: List<String>,
    ) {
        val classes = classRoots.map { root ->
            module.fileTree(module.layout.buildDirectory.dir(root)) {
                include("**/*.class")
                exclude(jacocoExcludes)
            }
        }
        val sourceRoots = sources.flatMap { source ->
            listOf(module.file("src/$source/kotlin"), module.file("src/$source/java"))
        }
        val execution = module.layout.buildDirectory.file(executionFile)
        reports.forEach { report ->
            report.configure {
                dependsOn("${module.path}:$testTask")
                sourceDirectories.from(sourceRoots)
                classDirectories.from(classes)
                executionData.from(execution)
            }
        }
    }

    plugins.withId("org.jetbrains.kotlin.jvm") {
        if (module.name != "bili-api-grpc") {
            val report = tasks.named<JacocoReport>("jacocoTestReport")
            report.configure {
                classDirectories.setFrom(emptyList<Any>())
                sourceDirectories.setFrom(emptyList<Any>())
                executionData.setFrom(emptyList<Any>())
            }
            bindCoverage(
                listOf(report, standardCoverage, legacyCoverage),
                "test",
                "jacoco/test.exec",
                listOf("main"),
                listOf("classes/kotlin/main", "classes/java/main"),
            )
        }
    }

    fun androidCoverage(flavor: String, vararg aggregates: TaskProvider<JacocoReport>) {
        val variant = if (flavor.isEmpty()) "debug" else "${flavor}Debug"
        val capitalized = variant.replaceFirstChar { it.uppercase() }
        val test = "test${capitalized}UnitTest"
        val taskName = if (flavor == "legacy") "createLegacyDebugJacocoReport" else "createDebugJacocoReport"
        val report = module.tasks.register<JacocoReport>(taskName) { group = "verification" }
        bindCoverage(
            listOf(report, *aggregates),
            test,
            "outputs/unit_test_code_coverage/${variant}UnitTest/$test.exec",
            listOf("main", "debug", flavor, variant).filter(String::isNotEmpty).distinct(),
            listOf("intermediates/built_in_kotlinc/$variant", "intermediates/javac/$variant"),
        )
    }

    fun registerAndroidReports() {
        if (module.name in setOf("app", "player")) {
            androidCoverage("standard", standardCoverage)
            androidCoverage("legacy", legacyCoverage)
        } else {
            androidCoverage("", standardCoverage, legacyCoverage)
        }
    }

    plugins.withId("com.android.library") { registerAndroidReports() }
    plugins.withId("com.android.application") { registerAndroidReports() }
}
