// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/update/GitHubReleaseUpdateChecker.kt
// Propósito: Cliente HTTP (OkHttp Apache-2.0) y reglas puras de comparación SemVer para detectar
// exclusivamente lanzamientos estables más recientes (nunca pre-releases, borradores ni tags iguales)
// en `https://github.com/LuisAlejandro544/FNF-Maker/releases` y descargar el APK acorde a la ABI.

package com.funkyanvil.mobile.update

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.util.concurrent.TimeUnit

object GitHubReleaseUpdateChecker {

    const val GITHUB_RELEASES_API_URL =
        "https://api.github.com/repos/LuisAlejandro544/FNF-Maker/releases?per_page=20"
    const val GITHUB_RELEASES_WEB_URL =
        "https://github.com/LuisAlejandro544/FNF-Maker/releases"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun normalizeReleaseTag(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("v", ignoreCase = true)) {
            trimmed.substring(1).trim()
        } else {
            trimmed
        }
    }

    fun isPreReleaseTagSuffix(tag: String): Boolean {
        val noBuild = normalizeReleaseTag(tag).substringBefore('+')
        return noBuild.contains('-')
    }

    fun parseSemverTriple(tag: String): Triple<Int, Int, Int>? {
        val noBuild = normalizeReleaseTag(tag).substringBefore('+')
        if (noBuild.isEmpty() || noBuild.contains('-')) return null
        val parts = noBuild.split('.')
        if (parts.size !in 2..3) return null
        val major = parts[0].toIntOrNull() ?: return null
        val minor = parts[1].toIntOrNull() ?: return null
        val patch = if (parts.size >= 3) parts[2].toIntOrNull() ?: return null else 0
        if (major < 0 || minor < 0 || patch < 0) return null
        return Triple(major, minor, patch)
    }

    fun compareSemver(a: Triple<Int, Int, Int>, b: Triple<Int, Int, Int>): Int {
        if (a.first != b.first) return a.first.compareTo(b.first)
        if (a.second != b.second) return a.second.compareTo(b.second)
        return a.third.compareTo(b.third)
    }

    /**
     * Evalúa si un release remoto debe descargarse:
     * - Rechaza drafts y pre-releases (tanto por bandera GitHub como por sufijo SemVer `-alpha/-beta/-rc`).
     * - Rechaza si el tag normalizado coincide con la versión instalada.
     * - Exige que la versión SemVer remota sea estrictamente mayor a la instalada.
     */
    fun isRemoteReleaseNewer(
        remoteTag: String,
        currentVersion: String,
        isDraft: Boolean,
        isPrerelease: Boolean
    ): Boolean {
        if (isDraft || isPrerelease) return false
        if (isPreReleaseTagSuffix(remoteTag)) return false

        val normalizedRemote = normalizeReleaseTag(remoteTag)
        val normalizedCurrent = normalizeReleaseTag(currentVersion)
        if (normalizedRemote.isEmpty() || normalizedRemote.equals(normalizedCurrent, ignoreCase = true)) {
            return false
        }

        val remoteVer = parseSemverTriple(normalizedRemote) ?: return false
        val currentVer = parseSemverTriple(normalizedCurrent) ?: return false
        return compareSemver(remoteVer, currentVer) > 0
    }

    /**
     * Elige el mejor APK entre los assets del Release según `Build.SUPPORTED_ABIS`:
     * prioriza ABI nativa (`arm64-v8a` o `armeabi-v7a`), después `universal`, y evita APKs debug.
     */
    fun selectBestApkAsset(
        assets: List<GitHubReleaseAsset>,
        supportedAbis: List<String>
    ): GitHubReleaseAsset? {
        val apkAssets = assets.filter {
            it.name.lowercase().endsWith(".apk") && isAllowedGitHubDownloadUrl(it.downloadUrl)
        }
        if (apkAssets.isEmpty()) return null

        val releaseApks = apkAssets.filterNot { it.name.lowercase().contains("-debug") }
        val pool = if (releaseApks.isNotEmpty()) releaseApks else apkAssets

        for (abi in supportedAbis) {
            val abiLower = abi.lowercase()
            val match = when {
                abiLower.contains("arm64") -> pool.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("arm64-v8a") || n.contains("arm64")
                }
                abiLower.contains("armeabi-v7a") -> pool.firstOrNull {
                    val n = it.name.lowercase()
                    n.contains("armeabi-v7a") || n.contains("armeabi") || n.contains("32bit")
                }
                else -> null
            }
            if (match != null) return match
        }

        return pool.firstOrNull { it.name.lowercase().contains("universal") }
            ?: pool.firstOrNull()
    }

    fun isAllowedGitHubDownloadUrl(rawUrl: String): Boolean {
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && (
                host == "github.com" ||
                    host == "api.github.com" ||
                    host == "githubusercontent.com" ||
                    host.endsWith(".githubusercontent.com")
                )
        } catch (_: Exception) {
            false
        }
    }

    fun fetchLatestStableUpdate(
        currentVersion: String,
        supportedAbis: List<String>
    ): Result<AppUpdateReleaseInfo?> {
        return try {
            val request = Request.Builder()
                .url(GITHUB_RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "FunkyAnvilMobile/$currentVersion")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("GitHub API respondió HTTP ${response.code}"))
                }
                val rawBody = response.body?.string().orEmpty()
                if (rawBody.isBlank()) {
                    return Result.success(null)
                }

                val releasesJson = JSONArray(rawBody)
                var bestCandidate: AppUpdateReleaseInfo? = null
                var bestVersion: Triple<Int, Int, Int>? = null

                for (i in 0 until releasesJson.length()) {
                    val obj = releasesJson.optJSONObject(i) ?: continue
                    val tagName = obj.optString("tag_name", "").trim()
                    val isDraft = obj.optBoolean("draft", false)
                    val isPrerelease = obj.optBoolean("prerelease", false)

                    if (!isRemoteReleaseNewer(tagName, currentVersion, isDraft, isPrerelease)) {
                        continue
                    }

                    val assetsJson = obj.optJSONArray("assets") ?: continue
                    val parsedAssets = buildList {
                        for (j in 0 until assetsJson.length()) {
                            val assetObj = assetsJson.optJSONObject(j) ?: continue
                            val name = assetObj.optString("name", "").trim()
                            val url = assetObj.optString("browser_download_url", "").trim()
                            val size = assetObj.optLong("size", 0L)
                            if (name.isNotEmpty() && url.isNotEmpty()) {
                                add(GitHubReleaseAsset(name = name, downloadUrl = url, sizeBytes = size))
                            }
                        }
                    }

                    val chosenAsset = selectBestApkAsset(parsedAssets, supportedAbis) ?: continue
                    val parsedVer = parseSemverTriple(tagName) ?: continue

                    if (bestVersion == null || compareSemver(parsedVer, bestVersion) > 0) {
                        bestVersion = parsedVer
                        bestCandidate = AppUpdateReleaseInfo(
                            tagName = tagName,
                            releaseName = obj.optString("name", tagName).ifBlank { tagName },
                            body = obj.optString("body", "").trim(),
                            htmlUrl = obj.optString("html_url", GITHUB_RELEASES_WEB_URL)
                                .ifBlank { GITHUB_RELEASES_WEB_URL },
                            publishedAt = obj.optString("published_at", ""),
                            selectedAsset = chosenAsset
                        )
                    }
                }

                Result.success(bestCandidate)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun downloadApkToFile(
        downloadUrl: String,
        destFile: File,
        onProgress: (Float) -> Unit
    ): Result<File> {
        if (!isAllowedGitHubDownloadUrl(downloadUrl)) {
            return Result.failure(IllegalArgumentException("URL de descarga fuera de GitHub Releases."))
        }
        return try {
            destFile.parentFile?.mkdirs()
            val tempFile = File(destFile.parentFile, "${destFile.name}.part")
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "FunkyAnvilMobile-Updater")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return Result.failure(IllegalStateException("Error al descargar APK (HTTP ${response.code})"))
                }
                val body = response.body
                    ?: return Result.failure(IllegalStateException("Respuesta vacía al descargar APK"))
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                onProgress((downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(1f)
            Result.success(destFile)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
