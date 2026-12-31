import org.gradle.internal.os.OperatingSystem
import java.io.File
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.detekt)
}

val coreRustDir = layout.projectDirectory.dir("rust").asFile
val generatedUniffiDir = layout.buildDirectory.dir("generated/uniffi")

val hostOs = OperatingSystem.current()
val hostLibFileName = when {
    hostOs.isMacOsX -> "libaperire_core.dylib"
    hostOs.isWindows -> "aperire_core.dll"
    else -> "libaperire_core.so"
}
val hostDebugLib = coreRustDir.resolve("target/debug/$hostLibFileName")

val userHome = System.getProperty("user.home")
val cargoBinDir = File(userHome, ".cargo/bin")
val cargoExecutable = providers.environmentVariable("CARGO").orNull
    ?.takeIf { it.isNotBlank() }
    ?: File(cargoBinDir, if (hostOs.isWindows) "cargo.exe" else "cargo")
        .takeIf { it.isFile }?.absolutePath
    ?: "cargo"

val augmentedPath = buildString {
    if (cargoBinDir.isDirectory) {
        append(cargoBinDir.absolutePath)
        append(File.pathSeparator)
    }
    append(System.getenv("PATH").orEmpty())
}

val isCi = providers.environmentVariable("CI")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)

val rustAbis = providers.gradleProperty("aperireRustAbis")
    .orElse(providers.environmentVariable("APERIRE_RUST_ABIS"))
    .orElse(isCi.map { if (it) "arm64-v8a,armeabi-v7a,x86_64" else "arm64-v8a" })

val rustProfileOverride = providers.gradleProperty("aperireRustProfile")
    .orElse(providers.environmentVariable("APERIRE_RUST_PROFILE"))

val extraCargoArgs = providers.gradleProperty("aperireCargoArgs")
    .orElse(providers.environmentVariable("APERIRE_CARGO_ARGS"))
    .orElse("")
    .map { raw -> raw.split(" ").map { it.trim() }.filter { it.isNotEmpty() } }

fun resolveAndroidNdkHome(): String? {
    val envNdk = listOf(
        "ANDROID_NDK_HOME",
        "ANDROID_NDK_ROOT",
        "ANDROID_NDK_LATEST_HOME",
        "ANDROID_NDK",
        "NDK_HOME",
    ).firstNotNullOfOrNull { key ->
        System.getenv(key)?.takeIf { it.isNotBlank() && File(it).isDirectory }
    }
    if (envNdk != null) return envNdk

    val localPropsFile = rootProject.file("local.properties")
    val props = Properties()
    if (localPropsFile.isFile) {
        FileInputStream(localPropsFile).use { props.load(it) }
    }
    val ndkDirProp = props.getProperty("ndk.dir")?.takeIf { File(it).isDirectory }
    if (ndkDirProp != null) return ndkDirProp

    val sdkDir = props.getProperty("sdk.dir")
        ?: System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
    if (!sdkDir.isNullOrBlank()) {
        val ndkRoot = File(sdkDir, "ndk")
        val latest = ndkRoot.listFiles()
            ?.filter { it.isDirectory && File(it, "source.properties").isFile }
            ?.maxByOrNull { it.name }
        if (latest != null) return latest.absolutePath
        val ndkBundle = File(sdkDir, "ndk-bundle")
        if (ndkBundle.isDirectory && File(ndkBundle, "source.properties").isFile) {
            return ndkBundle.absolutePath
        }
    }
    return null
}

fun hasLibclangBinary(dir: File): Boolean {
    if (!dir.isDirectory) return false
    val files = dir.listFiles() ?: return false
    return files.any { file ->
        val name = file.name
        when {
            hostOs.isMacOsX -> name == "libclang.dylib" || (name.startsWith("libclang") && name.endsWith(".dylib"))
            hostOs.isWindows -> name == "libclang.dll" || (name.startsWith("libclang") && name.endsWith(".dll"))
            else -> name == "libclang.so" || name.startsWith("libclang.so.") || (name.startsWith("libclang-") && name.contains(".so"))
        }
    }
}

fun resolveLibclangPath(ndkHome: String?): String? {
    val existing = System.getenv("LIBCLANG_PATH")
    if (!existing.isNullOrBlank() && hasLibclangBinary(File(existing))) return existing
    if (!ndkHome.isNullOrBlank()) {
        val prebuilt = when {
            hostOs.isMacOsX -> "darwin-x86_64"
            hostOs.isWindows -> "windows-x86_64"
            else -> "linux-x86_64"
        }
        val candidates = listOf(
            File(ndkHome, "toolchains/llvm/prebuilt/$prebuilt/lib"),
            File(ndkHome, "toolchains/llvm/prebuilt/$prebuilt/lib64"),
        )
        candidates.firstOrNull(::hasLibclangBinary)?.let { return it.absolutePath }
    }
    if (hostOs.isLinux) {
        val systemLlvm = File("/usr/lib")
            .listFiles { f -> f.isDirectory && f.name.startsWith("llvm-") }
            ?.sortedByDescending { it.name }
            ?.flatMap { listOf(File(it, "lib"), File(it, "lib64")) }
            ?.firstOrNull(::hasLibclangBinary)
        if (systemLlvm != null) return systemLlvm.absolutePath
        val usrLib64 = listOf(File("/usr/lib/x86_64-linux-gnu"), File("/usr/lib64"), File("/usr/lib"))
            .firstOrNull(::hasLibclangBinary)
        if (usrLib64 != null) return usrLib64.absolutePath
    }
    return null
}

val rustSourceInputs = files(
    coreRustDir.resolve("Cargo.toml"),
    coreRustDir.resolve("Cargo.lock"),
    coreRustDir.resolve(".cargo/config.toml"),
    fileTree(coreRustDir.resolve("crates")) {
        include("**/Cargo.toml", "**/*.rs", "**/*.udl")
        exclude("**/target/**")
    },
)

val buildRustHostLib = tasks.register<Exec>("buildRustHostLib") {
    group = "build"
    description = "Compile core/native/rust host dynamic library for UniFFI bindgen and JVM unit tests."
    workingDir = coreRustDir
    inputs.files(rustSourceInputs).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(hostDebugLib)
    environment("PATH", augmentedPath)
    resolveLibclangPath(resolveAndroidNdkHome())?.let { environment("LIBCLANG_PATH", it) }
    commandLine(buildList {
        add(cargoExecutable)
        addAll(extraCargoArgs.get())
        addAll(listOf("build", "-p", "aperire-core"))
        if (isCi.get()) {
            add("--locked")
        }
    })
}

val generateUniffiBindings = tasks.register<Exec>("generateUniffiBindings") {
    group = "build"
    description = "Generate UniFFI Kotlin bindings from host libaperire_core into build/generated/uniffi."
    dependsOn(buildRustHostLib)
    workingDir = coreRustDir
    inputs.file(hostDebugLib)
    inputs.files(rustSourceInputs).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(generatedUniffiDir)
    environment("PATH", augmentedPath)
    val outDir = generatedUniffiDir.get().asFile
    doFirst {
        outDir.mkdirs()
    }
    commandLine(buildList {
        add(cargoExecutable)
        addAll(extraCargoArgs.get())
        addAll(
            listOf(
                "run",
                "-p",
                "uniffi-bindgen",
            )
        )
        if (isCi.get()) {
            add("--locked")
        }
        addAll(
            listOf(
                "--",
                "generate",
                "--library",
                hostDebugLib.absolutePath,
                "--language",
                "kotlin",
                "--no-format",
                "--out-dir",
                outDir.absolutePath,
            )
        )
    })
}

fun registerBuildRustAndroidLibs(variantName: String, defaultProfile: String) {
    val profile = rustProfileOverride.orElse(defaultProfile)
    val variantCap = variantName.replaceFirstChar { it.uppercaseChar() }
    val outDirProvider = layout.buildDirectory.dir("generated/rustJniLibs/$variantName")
    val outDir = outDirProvider.get().asFile

    val task = tasks.register<Exec>("buildRustAndroid${variantCap}Libs") {
        group = "build"
        description = "Cross-compile libaperire_core.so ($profile) for Android $variantName via cargo-ndk."
        mustRunAfter(buildRustHostLib)
        workingDir = coreRustDir
        inputs.files(rustSourceInputs).withPathSensitivity(PathSensitivity.RELATIVE)
        inputs.property("rustAbis", rustAbis)
        inputs.property("rustProfile", profile)
        outputs.dir(outDirProvider)
        environment("PATH", augmentedPath)
        val ndkHome = resolveAndroidNdkHome()
        if (ndkHome != null) {
            environment("ANDROID_NDK_HOME", ndkHome)
        }
        resolveLibclangPath(ndkHome)?.let { environment("LIBCLANG_PATH", it) }
        val abiList = rustAbis.get()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val releaseMode = profile.get().equals("release", ignoreCase = true)
        val ndkArgs = buildList {
            add(cargoExecutable)
            addAll(extraCargoArgs.get())
            add("ndk")
            abiList.forEach { abi ->
                add("-t")
                add(abi)
            }
            add("-P")
            add("28")
            add("-o")
            add(outDir.absolutePath)
            add("build")
            if (isCi.get()) {
                add("--locked")
            }
            if (releaseMode) {
                add("--release")
            }
            add("-p")
            add("aperire-core")
        }
        doFirst {
            outDir.deleteRecursively()
            outDir.mkdirs()
        }
        commandLine(ndkArgs)
    }

    tasks.matching { it.name == "merge${variantCap}JniLibFolders" }.configureEach {
        dependsOn(task)
    }
}

android {
    namespace = "com.dollchestra.aperire.core.nativecore"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    sourceSets {
        named("debug") {
            jniLibs.directories.add(layout.buildDirectory.dir("generated/rustJniLibs/debug").get().asFile.absolutePath)
        }
        named("release") {
            jniLibs.directories.add(layout.buildDirectory.dir("generated/rustJniLibs/release").get().asFile.absolutePath)
        }
    }
}

val uniffiBindingsDirProperty = objects.directoryProperty().apply {
    fileProvider(generateUniffiBindings.map { generatedUniffiDir.get().asFile })
}
androidComponents.onVariants { variant ->
    variant.sources.kotlin?.addGeneratedSourceDirectory(generateUniffiBindings) {
        uniffiBindingsDirProperty
    }
}

registerBuildRustAndroidLibs("debug", "debug")
registerBuildRustAndroidLibs("release", "release")

tasks.matching {
    (it.name.startsWith("compile") && it.name.endsWith("Kotlin")) ||
        (it.name.startsWith("generate") && it.name.contains("Lint")) ||
        (it.name.startsWith("lint") && (it.name.contains("Analyze") || it.name.contains("Report")))
}.configureEach {
    dependsOn(generateUniffiBindings)
}

dependencies {
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")

    testImplementation(libs.junit)
    testImplementation(libs.jna)
}
