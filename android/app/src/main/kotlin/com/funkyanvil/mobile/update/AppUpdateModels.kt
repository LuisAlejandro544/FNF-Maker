// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/update/AppUpdateModels.kt
// Propósito: Define los modelos inmutables del sistema de novedades (`CHANGELOG.md`) y
// actualización automática por GitHub Releases (solo activo en compilaciones Release).

package com.funkyanvil.mobile.update

data class GitHubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long
)

data class AppUpdateReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val selectedAsset: GitHubReleaseAsset
)

data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val dialogOpen: Boolean = false,
    val availableRelease: AppUpdateReleaseInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedApkPath: String? = null,
    val needsInstallPermission: Boolean = false,
    val errorMessage: String? = null
)

data class ChangelogSection(
    val title: String,
    val items: List<String>
)
