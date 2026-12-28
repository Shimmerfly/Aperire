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
val generatedJniLibsDir = layout.buildDirectory.dir("generated/jniLibs")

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

val rustProfile = providers.gradleProperty("aperireRustProfile")
    .orElse(providers.environmentVariable("APERIRE_RUST_PROFILE"))
    .orElse("release")

val extraCargoArgs = providers.gradleProperty("aperireCargoArgs")
    .orElse(providers.environmentVariable("APERIRE_CARGO_ARGS"))
    .orElse("")
    .map { raw -> raw.split(" ").map { it.trim() }.filter { it.isNotEmpty() } }

fun resolveAndroidNdkHome(): String? {
    val envNdk = System.getenv("ANDROID_NDK_HOME") ?: System.getenv("ANDROID_NDK_ROOT")
    if (!envNdk.isNullOrBlank() && File(envNdk).isDirectory) return envNdk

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
    }
    return null
}

fun resolveLibclangPath(ndkHome: String?): String? {
    val existing = System.getenv("LIBCLANG_PATH")
    if (!existing.isNullOrBlank() && File(existing).isDirectory) return existing
    if (ndkHome.isNullOrBlank()) return null
    val prebuilt = when {
        hostOs.isMacOsX -> "darwin-x86_64"
        hostOs.isWindows -> "windows-x86_64"
        else -> "linux-x86_64"
    }
    val dir = File(ndkHome, "toolchains/llvm/prebuilt/$prebuilt/lib")
    return dir.takeIf { it.isDirectory }?.absolutePath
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

val buildRustAndroidLibs = tasks.register<Exec>("buildRustAndroidLibs") {
    group = "build"
    description = "Cross-compile libaperire_core.so for Android via cargo-ndk."
    workingDir = coreRustDir
    inputs.files(rustSourceInputs).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("rustAbis", rustAbis)
    inputs.property("rustProfile", rustProfile)
    outputs.dir(generatedJniLibsDir)
    environment("PATH", augmentedPath)
    val ndkHome = resolveAndroidNdkHome()
    if (ndkHome != null) {
        environment("ANDROID_NDK_HOME", ndkHome)
    }
    resolveLibclangPath(ndkHome)?.let { environment("LIBCLANG_PATH", it) }
    val outDir = generatedJniLibsDir.get().asFile
    val abiList = rustAbis.get()
        .split(",")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val releaseMode = rustProfile.get().equals("release", ignoreCase = true)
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
        if (releaseMode) {
            add("--release")
        }
        add("-p")
        add("aperire-core")
    }
    doFirst {
        outDir.mkdirs()
    }
    commandLine(ndkArgs)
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
        named("main") {
            kotlin.directories.add(generatedUniffiDir.get().asFile.absolutePath)
            jniLibs.directories.add(generatedJniLibsDir.get().asFile.absolutePath)
        }
    }
}

tasks.matching {
    (it.name.startsWith("compile") && it.name.endsWith("Kotlin")) ||
        (it.name.startsWith("generate") && it.name.contains("Lint")) ||
        (it.name.startsWith("lint") && (it.name.contains("Analyze") || it.name.contains("Report")))
}.configureEach {
    dependsOn(generateUniffiBindings)
}

tasks.matching {
    it.name.startsWith("merge") && it.name.endsWith("JniLibFolders")
}.configureEach {
    dependsOn(buildRustAndroidLibs)
}

dependencies {
    implementation("net.java.dev.jna:jna:${libs.versions.jna.get()}@aar")

    testImplementation(libs.junit)
    testImplementation(libs.jna)
}
