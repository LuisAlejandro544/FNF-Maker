// Archivo: android/settings.gradle.kts
// Propósito: Configura los repositorios Maven (Google y MavenCentral) y declara el módulo `:app`
// de FunkyAnvil Mobile para compilar el APK de Android.

pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://storage.googleapis.com/download.flutter.io")
        }
    }
}

rootProject.name = "FunkyAnvilMobile"
include(":app")
apply(from = file("flutter_settings.gradle"))
