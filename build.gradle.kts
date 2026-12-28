// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.detekt) apply false
}

val isCiEnvironment = providers.environmentVariable("CI")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)

val composeRulesDetektLib = libs.compose.rules.detekt

val compileAllDebugKotlin = tasks.register("compileAllDebugKotlin") {
    group = "build"
    description = "Compile Debug Kotlin sources for all Android modules and main Kotlin sources for JVM modules."
}

val compileAllDebugUnitTestKotlin = tasks.register("compileAllDebugUnitTestKotlin") {
    group = "verification"
    description = "Compile Debug unit test Kotlin sources for all Android modules and test Kotlin sources for JVM modules."
}

val testAllUnit = tasks.register("testAllUnit") {
    group = "verification"
    description = "Run Debug unit tests across all Android modules and JVM unit tests across all Kotlin JVM modules."
}

subprojects {
    val modulePath = path
    val repoRoot = rootProject.projectDir
    val moduleRelPath = projectDir.relativeTo(repoRoot).invariantSeparatorsPath

    pluginManager.withPlugin("com.android.application") {
        compileAllDebugKotlin.configure { dependsOn("$modulePath:compileDebugKotlin") }
        compileAllDebugUnitTestKotlin.configure { dependsOn("$modulePath:compileDebugUnitTestKotlin") }
        testAllUnit.configure { dependsOn("$modulePath:testDebugUnitTest") }
    }

    pluginManager.withPlugin("com.android.library") {
        compileAllDebugKotlin.configure { dependsOn("$modulePath:compileDebugKotlin") }
        compileAllDebugUnitTestKotlin.configure { dependsOn("$modulePath:compileDebugUnitTestKotlin") }
        testAllUnit.configure { dependsOn("$modulePath:testDebugUnitTest") }
    }

    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        compileAllDebugKotlin.configure { dependsOn("$modulePath:compileKotlin") }
        compileAllDebugUnitTestKotlin.configure { dependsOn("$modulePath:compileTestKotlin") }
        testAllUnit.configure { dependsOn("$modulePath:test") }
    }

    tasks.withType<Test>().configureEach {
        if (modulePath in setOf(":core:native", ":core:data", ":app")) {
            dependsOn(":core:native:buildRustHostLib")
            systemProperty("jna.library.path", rootProject.file("core/native/rust/target/debug").absolutePath)
        }
        if (isCiEnvironment.get()) {
            maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
            maxHeapSize = "2048m"
            jvmArgs("-XX:+UseParallelGC")
        }
    }

    pluginManager.withPlugin("dev.detekt") {
        val detektConfig = rootProject.file("config/detekt/detekt.yml")
        val detektBaseline = rootProject.file("config/detekt/detekt-baseline.xml")

        extensions.configure<dev.detekt.gradle.extensions.DetektExtension>("detekt") {
            buildUponDefaultConfig.set(true)
            allRules.set(false)
            config.setFrom(detektConfig)
            baseline.set(detektBaseline)
            parallel.set(true)
        }

        dependencies.add("detektPlugins", composeRulesDetektLib)

        tasks.named<dev.detekt.gradle.Detekt>("detekt").configure {
            val detektTarget = providers.gradleProperty("detektTarget").orNull
            if (!detektTarget.isNullOrBlank()) {
                val modulePrefix = "$moduleRelPath/"
                val targets = detektTarget
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && it.startsWith(modulePrefix) }
                    .map { repoRoot.resolve(it) }
                setSource(files(targets))
            }
        }

        tasks.register<dev.detekt.gradle.Detekt>("detektDiff") {
            group = "verification"
            description = "Run Detekt only on git-modified/untracked Kotlin files under $moduleRelPath/src (optional -PdetektBase=<git-ref>)."
            buildUponDefaultConfig.set(true)
            allRules.set(false)
            config.setFrom(detektConfig)
            baseline.set(detektBaseline)
            parallel.set(true)

            val srcRelPath = "$moduleRelPath/src"
            val detektBase = providers.gradleProperty("detektBase").orNull?.trim().orEmpty()
            val workingTreeKtFiles = providers.exec {
                workingDir = repoRoot
                isIgnoreExitValue = true
                commandLine(
                    "git",
                    "status",
                    "--porcelain=v1",
                    "-z",
                    "--untracked-files=all",
                    "--",
                    srcRelPath
                )
            }.standardOutput.asText.map { raw ->
                val tokens = raw.split('\u0000')
                val paths = linkedSetOf<String>()
                var i = 0
                while (i < tokens.size) {
                    val entry = tokens[i]
                    i++
                    if (entry.length < 4) continue
                    val status = entry.substring(0, 2)
                    val entryPath = entry.substring(3)
                    // Renamed/copied entries emit the original path as the next NUL-separated token
                    if (status[0] == 'R' || status[0] == 'C') {
                        i++
                    }
                    if (status[0] == 'D' || status[1] == 'D') continue
                    if (entryPath.endsWith(".kt")) {
                        paths.add(entryPath)
                    }
                }
                paths
            }

            val modifiedKtFiles = if (detektBase.isNotEmpty()) {
                val committedKtFiles = providers.exec {
                    workingDir = repoRoot
                    isIgnoreExitValue = true
                    commandLine(
                        "git",
                        "diff",
                        "--name-only",
                        "--diff-filter=ACMR",
                        "$detektBase...HEAD",
                        "--",
                        srcRelPath
                    )
                }.standardOutput.asText.map { raw ->
                    raw.lineSequence()
                        .map { it.trim() }
                        .filter { it.endsWith(".kt") }
                        .toCollection(linkedSetOf())
                }
                workingTreeKtFiles.zip(committedKtFiles) { dirty, committed ->
                    (dirty + committed).map { repoRoot.resolve(it) }.filter { it.isFile }
                }
            } else {
                workingTreeKtFiles.map { dirty ->
                    dirty.map { repoRoot.resolve(it) }.filter { it.isFile }
                }
            }
            setSource(files(modifiedKtFiles))
        }
    }
}
