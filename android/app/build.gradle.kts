// Archivo: android/app/build.gradle.kts
// Propósito: Script de compilación del módulo `:app`.
// Puntos clave:
// 1. Invoca obligatoriamente `cargo ndk` dentro de `preBuild` para compilar todo el motor Rust
//    (audio AAudio en Rust puro sin C++, Lua 5.4, QuickJS-NG, oxc TypeScript, resvg, Sparrow XML)
//    en 32-bit (`armeabi-v7a`) y 64-bit (`arm64-v8a`).
// 2. Configura Jetpack Compose + Material 3 + Material Icons Extended + ViewModel + Corrutinas Kotlin.
// 3. Prepara salida APK lista para distribuirse en Uptodown o tiendas APK de terceros.

import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val isReleaseRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true)
}

val releaseStoreFilePath = System.getenv("RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }
val releaseStorePassword = System.getenv("RELEASE_STORE_PASSWORD")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val hasReleaseSigning =
    releaseStoreFilePath != null &&
    file(releaseStoreFilePath).exists() &&
    releaseStorePassword != null &&
    releaseKeyAlias != null &&
    releaseKeyPassword != null

fun computeVersionCodeFromSemver(versionName: String): Int {
    val clean = versionName.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
    val parts = clean.split('.')
    val major = parts.getOrNull(0)?.toIntOrNull() ?: 1
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
    return (major * 10000 + minor * 100 + patch).coerceAtLeast(1)
}

val resolvedVersionName = System.getenv("RELEASE_VERSION_NAME")
    ?.trim()
    ?.removePrefix("v")
    ?.removePrefix("V")
    ?.takeIf { it.isNotBlank() }
    ?: (findProperty("releaseVersionName") as? String)
        ?.trim()
        ?.removePrefix("v")
        ?.removePrefix("V")
        ?.takeIf { it.isNotBlank() }
    ?: "1.1.0"

val resolvedVersionCode = System.getenv("RELEASE_VERSION_CODE")
    ?.trim()
    ?.toIntOrNull()
    ?: (findProperty("releaseVersionCode") as? String)?.trim()?.toIntOrNull()
    ?: computeVersionCodeFromSemver(resolvedVersionName)

android {
    namespace = "com.funkyanvil.mobile"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.funkyanvil.mobile"
        // minSdk 26 (Android 8.0+) habilita AAudio nativo y WebP lossless completo en 32 y 64 bits
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName
    }

    // En Debug genera 2 APKs (arm64-v8a y armeabi-v7a); en Release genera 3 APKs (+ universal)
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = isReleaseRequested
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFilePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Usa el keystore configurado en GitHub Secrets si está disponible; si no, firma Debug temporal instalable
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    packaging {
        jniLibs {
            // Comprime libpulse_android.so dentro del APK para reducir peso de descarga (~40-50%)
            useLegacyPackaging = true
        }
    }

    sourceSets {
        getByName("main") {
            // Empaqueta los SKILL.md del asistente IA desde el directorio raíz usando la API mutable de AGP 9
            assets.directories.add("src/main/assets")
            assets.directories.add("../../skills/beatforge_ai")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Cliente HTTP y SSE streaming para OpenRouter y GitHub Releases (licencia permisiva Apache-2.0)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-sse:4.12.0")

    // Parser HTML (MIT), extractor Readability4J (Apache-2.0) y puente SLF4J silencioso (MIT)
    // para búsqueda web DuckDuckGo HTML y limpieza de artículos sin anuncios/scripts.
    implementation("org.jsoup:jsoup:1.14.3")
    implementation("net.dankito.readability4j:readability4j:1.0.8") {
        exclude(group = "org.jsoup", module = "jsoup")
    }
    implementation("org.slf4j:slf4j-nop:1.7.36")

    // Módulo Flutter 3.50 / Dart 3.14 embebido (migración incremental de UI desde Audio/Semanas/Escenas)
    if (rootProject.findProject(":flutter") != null) {
        implementation(project(":flutter"))
    }

    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Tarea compatible con AGP 9 Variant API que copia `/CHANGELOG.md` de la raíz a assets generados
abstract class SyncChangelogAssetsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sourceFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copyChangelog() {
        val destDir = outputDir.get().asFile
        destDir.mkdirs()
        sourceFile.get().asFile.copyTo(File(destDir, "CHANGELOG.md"), overwrite = true)
    }
}

val changelogRootFile = layout.projectDirectory.file("../../CHANGELOG.md")

extensions.configure(ApplicationAndroidComponentsExtension::class.java) {
    onVariants { variant ->
        val capName = variant.name.replaceFirstChar { it.uppercase() }
        val syncTask = tasks.register(
            "sync${capName}ChangelogAssets",
            SyncChangelogAssetsTask::class.java
        ) {
            sourceFile.set(changelogRootFile)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncTask,
            SyncChangelogAssetsTask::outputDir
        )
    }
}

// Tarea obligatoria: compila las librerías nativas Rust (.so) en modo Debug para 32-bit y 64-bit
val buildRustDebug by tasks.registering(Exec::class) {
    group = "rust"
    description = "Compila pulse_android en Debug con cargo-ndk para 32 bits (armeabi-v7a) y 64 bits (arm64-v8a)"
    workingDir = file("../../engine")
    val jniOut = file("src/main/jniLibs").absolutePath
    commandLine(
        "cargo", "ndk",
        "-t", "armeabi-v7a",
        "-t", "arm64-v8a",
        "--platform", "26",
        "-o", jniOut,
        "build", "--keep-going", "-p", "pulse_android"
    )
}

// Tarea equivalente en Release cuando se solicite assembleRelease (optimización LTO + strip de Cargo.toml)
val buildRustRelease by tasks.registering(Exec::class) {
    group = "rust"
    description = "Compila pulse_android en Release con cargo-ndk para 32 bits (armeabi-v7a) y 64 bits (arm64-v8a)"
    workingDir = file("../../engine")
    val jniOut = file("src/main/jniLibs").absolutePath
    commandLine(
        "cargo", "ndk",
        "-t", "armeabi-v7a",
        "-t", "arm64-v8a",
        "--platform", "26",
        "-o", jniOut,
        "build", "--release", "--keep-going", "-p", "pulse_android"
    )
}

tasks.named("preBuild") {
    dependsOn(if (isReleaseRequested) buildRustRelease else buildRustDebug)
}
