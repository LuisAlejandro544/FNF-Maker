// Archivo: android/settings.gradle.kts
// Propósito: Configura los repositorios Maven (Google, espejo CDN de MavenCentral y respaldo)
// y declara el módulo `:app` + puente Flutter Add-to-App de FunkyAnvil Mobile.

pluginManagement {
    repositories {
        google()
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        maven {
            url = uri("https://storage.googleapis.com/download.flutter.io")
        }
    }
}

rootProject.name = "FunkyAnvilMobile"
include(":app")
apply(from = file("flutter_settings.gradle"))
