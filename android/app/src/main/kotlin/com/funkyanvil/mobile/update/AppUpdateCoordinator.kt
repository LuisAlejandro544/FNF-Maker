// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/update/AppUpdateCoordinator.kt
// Propósito: Orquesta en `Dispatchers.IO` la carga del `CHANGELOG.md` en el primer inicio y la
// comprobación/descarga/instalación automática de nuevas versiones Release desde GitHub Releases.
// El buscador automático se ejecuta únicamente cuando `!BuildConfig.DEBUG` (APK Release).

package com.funkyanvil.mobile.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.funkyanvil.mobile.BuildConfig
import com.funkyanvil.mobile.StudioUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppUpdateCoordinator(
    private val app: Application,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<StudioUiState>
) {
    private val prefsStore = AppUpdatePrefsStore(app)

    private val _updateState = MutableStateFlow(AppUpdateUiState())
    val updateState: StateFlow<AppUpdateUiState> = _updateState.asStateFlow()

    private var initialized = false

    fun initialize() {
        if (initialized) return
        initialized = true

        scope.launch(Dispatchers.IO) {
            val changelogRaw = prefsStore.loadChangelogMarkdown()
            val shouldShow = prefsStore.shouldShowChangelogForVersion(BuildConfig.VERSION_NAME)
            uiState.update {
                it.copy(
                    changelogMarkdown = changelogRaw,
                    changelogDialogOpen = shouldShow && changelogRaw.isNotBlank()
                )
            }

            // Limpia APKs descargados previamente si ya se actualizó a otra versión
            cleanupStaleUpdateFiles()

            // La búsqueda automática solo corre en APK Release oficial
            if (!BuildConfig.DEBUG) {
                checkForUpdatesInternal(manual = false)
            }
        }
    }

    fun openChangelogDialog() {
        scope.launch(Dispatchers.IO) {
            val md = uiState.value.changelogMarkdown.ifBlank { prefsStore.loadChangelogMarkdown() }
            uiState.update {
                it.copy(
                    changelogMarkdown = md,
                    changelogDialogOpen = true
                )
            }
        }
    }

    fun dismissChangelogDialog() {
        scope.launch(Dispatchers.IO) {
            prefsStore.markChangelogSeen(BuildConfig.VERSION_NAME)
        }
        uiState.update { it.copy(changelogDialogOpen = false) }
    }

    fun checkForUpdates(manual: Boolean = false) {
        if (BuildConfig.DEBUG && !manual) return
        if (_updateState.value.isChecking || _updateState.value.isDownloading) return

        scope.launch(Dispatchers.IO) {
            checkForUpdatesInternal(manual = manual)
        }
    }

    fun dismissUpdateDialog() {
        if (_updateState.value.isDownloading) return
        _updateState.update {
            it.copy(
                dialogOpen = false,
                needsInstallPermission = false,
                errorMessage = null
            )
        }
    }

    fun downloadAndInstallUpdate(context: Context) {
        val release = _updateState.value.availableRelease ?: return
        if (_updateState.value.isDownloading) return

        val existingPath = _updateState.value.downloadedApkPath
        if (existingPath != null && File(existingPath).exists()) {
            launchPackageInstaller(context, File(existingPath))
            return
        }

        _updateState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = 0f,
                needsInstallPermission = false,
                errorMessage = null
            )
        }

        scope.launch(Dispatchers.IO) {
            val safeName = release.selectedAsset.name
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "FunkyAnvilMobile-${release.tagName}.apk" }
            val destFile = File(File(app.cacheDir, "updates"), safeName)

            val result = GitHubReleaseUpdateChecker.downloadApkToFile(
                downloadUrl = release.selectedAsset.downloadUrl,
                destFile = destFile,
                onProgress = { progress ->
                    _updateState.update { it.copy(downloadProgress = progress) }
                }
            )

            result.fold(
                onSuccess = { downloaded ->
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = 1f,
                            downloadedApkPath = downloaded.absolutePath,
                            errorMessage = null
                        )
                    }
                    withContext(Dispatchers.Main) {
                        launchPackageInstaller(context, downloaded)
                    }
                },
                onFailure = { err ->
                    _updateState.update {
                        it.copy(
                            isDownloading = false,
                            errorMessage = err.message ?: "No se pudo descargar la actualización."
                        )
                    }
                }
            )
        }
    }

    fun openInstallUnknownAppsSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun openReleaseInBrowser(context: Context) {
        val url = _updateState.value.availableRelease?.htmlUrl
            ?: GitHubReleaseUpdateChecker.GITHUB_RELEASES_WEB_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    private fun checkForUpdatesInternal(manual: Boolean) {
        _updateState.update { it.copy(isChecking = true, errorMessage = null) }

        val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val result = GitHubReleaseUpdateChecker.fetchLatestStableUpdate(
            currentVersion = BuildConfig.VERSION_NAME,
            supportedAbis = supportedAbis
        )

        result.fold(
            onSuccess = { release ->
                if (release != null) {
                    _updateState.update {
                        it.copy(
                            isChecking = false,
                            availableRelease = release,
                            dialogOpen = true,
                            errorMessage = null
                        )
                    }
                } else {
                    _updateState.update { it.copy(isChecking = false) }
                    if (manual) {
                        uiState.update {
                            it.copy(
                                statusBanner = "Ya tienes la última versión estable (v${BuildConfig.VERSION_NAME}).",
                                statusIsError = false
                            )
                        }
                    }
                }
            },
            onFailure = { err ->
                _updateState.update { it.copy(isChecking = false) }
                if (manual) {
                    uiState.update {
                        it.copy(
                            statusBanner = "No se pudo comprobar actualizaciones: ${err.message ?: "sin conexión"}",
                            statusIsError = true
                        )
                    }
                }
            }
        )
    }

    private fun launchPackageInstaller(context: Context, apkFile: File) {
        // minSdk = 26 (Android 8.0+): verifica permiso para instalar paquetes desde la app
        if (!context.packageManager.canRequestPackageInstalls()) {
            _updateState.update {
                it.copy(
                    needsInstallPermission = true,
                    errorMessage = "Activa 'Instalar apps desconocidas' para FunkyAnvil Mobile y vuelve a pulsar Instalar."
                )
            }
            openInstallUnknownAppsSettings(context)
            return
        }

        try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            _updateState.update { it.copy(needsInstallPermission = false, errorMessage = null) }
        } catch (t: Throwable) {
            _updateState.update {
                it.copy(
                    errorMessage = "No se pudo abrir el instalador Android: ${t.message ?: "error desconocido"}"
                )
            }
        }
    }

    private fun cleanupStaleUpdateFiles() {
        try {
            val dir = File(app.cacheDir, "updates")
            if (dir.exists()) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(".part") || file.name.contains(BuildConfig.VERSION_NAME))) {
                        file.delete()
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
}
