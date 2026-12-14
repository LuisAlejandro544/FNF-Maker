// Archivo: android/build.gradle.kts
// Propósito: Define las versiones raíz de Android Gradle Plugin 9.3.1 (con Kotlin integrado
// alineado a 2.4.20 para compatibilidad con Flutter 3.50.3 / Gradle 9.5.0) y Compose Compiler.

buildscript {
    repositories {
        google()
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
    dependencies {
        // Alinea el compilador Kotlin integrado de AGP 9.3.1 con Compose Compiler 2.4.20
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
    }
}

plugins {
    id("com.android.application") version "9.3.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20" apply false
}
