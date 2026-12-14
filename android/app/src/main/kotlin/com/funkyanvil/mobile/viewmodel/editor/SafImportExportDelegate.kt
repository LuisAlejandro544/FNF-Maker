// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/editor/SafImportExportDelegate.kt
// Propósito: Subdelegado encargado de importaciones y exportaciones vía Android SAF
// sobre `cacheDir/import_staging/`: exportación de `chart.json` y `.mod` Vanilla,
// importación multi-formato (`ImportKind`) y flujo en dos pasos para `NOTE_assets.png + .xml`.

package com.funkyanvil.mobile.viewmodel.editor

import android.net.Uri
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.NativeEngineBridge
import com.funkyanvil.mobile.SafFileBridge
import com.funkyanvil.mobile.StudioJsonParser
import com.funkyanvil.mobile.ui.flutter.encodeStringBitmapMapPngBase64
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal class SafImportExportDelegate(
    private val helper: EditorStateHelper
) {
    fun exportChartToUri(uri: Uri) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            try {
                val jsonText = NativeEngineBridge.nativeExportChartJson()
                val os = helper.app.contentResolver.openOutputStream(uri)
                if (os == null) {
                    helper.postBanner("No se pudo abrir destino para exportar chart.json", isError = true)
                } else {
                    os.use { stream ->
                        stream.write(jsonText.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    helper.postBanner("chart.json completo exportado correctamente", isError = false)
                }
            } catch (e: Exception) {
                helper.postBanner("Error exportando chart.json: ${e.message}", isError = true)
            }
            helper.setBusy(false)
        }
    }

    fun exportDialogueToUri(uri: Uri) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            try {
                val jsonText = NativeEngineBridge.nativeExportDialogueJson()
                val os = helper.app.contentResolver.openOutputStream(uri)
                if (os == null) {
                    helper.postBanner("No se pudo abrir destino para exportar dialogue.json", isError = true)
                } else {
                    os.use { stream ->
                        stream.write(jsonText.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    helper.postBanner("dialogue.json exportado correctamente", isError = false)
                }
            } catch (e: Exception) {
                helper.postBanner("Error exportando dialogue.json: ${e.message}", isError = true)
            }
            helper.setBusy(false)
        }
    }

    fun exportModPackageToUri(projectId: String, uri: Uri) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val stagedOut = SafFileBridge.createExportStagingFile(helper.app, "vanilla_export.mod")
            val stagedBase = stagedOut.nameWithoutExtension
            try {
                val rawJson = NativeEngineBridge.nativeExportModPackage(
                    projectId = projectId,
                    outPath = stagedOut.absolutePath,
                    optimizeImages = true
                )
                val res = StudioJsonParser.parseActionResult(rawJson)
                if (!res.ok || !stagedOut.isFile) {
                    helper.postBanner(
                        res.message.ifBlank { "No se pudo empaquetar el mod en Vanilla .mod" },
                        isError = true
                    )
                } else {
                    val os = helper.app.contentResolver.openOutputStream(uri)
                    if (os == null) {
                        helper.postBanner("No se pudo abrir el destino para guardar el archivo .mod", isError = true)
                    } else {
                        os.use { output ->
                            stagedOut.inputStream().use { input ->
                                input.copyTo(output, bufferSize = 64 * 1024)
                            }
                            output.flush()
                        }
                        helper.postBanner(res.message, isError = false)
                    }
                }
            } catch (e: Exception) {
                helper.postBanner("Error exportando Vanilla .mod: ${e.message}", isError = true)
            } finally {
                SafFileBridge.deleteStagedFile(helper.app, stagedOut.absolutePath)
                stagedOut.parent?.let { dir ->
                    SafFileBridge.deleteStagedFile(helper.app, "$dir/$stagedBase.mod.blobs.tmp")
                    SafFileBridge.deleteStagedFile(helper.app, "$dir/$stagedBase.mod.tmp")
                }
                helper.setBusy(false)
            }
        }
    }

    fun importUri(kind: ImportKind, uri: Uri) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val localPath = SafFileBridge.copyUriToStagingCache(helper.app, uri, kind.tag)
            if (localPath == null) {
                helper.postBanner("No se pudo copiar el archivo seleccionado", isError = true)
                helper.setBusy(false)
                return@launch
            }

            var deleteLocalInFinally = true
            try {
                when (kind) {
                    is ImportKind.ModPackage -> {
                        if (helper.uiState.value.audioPreviewPlaying) {
                            NativeEngineBridge.nativeToggleAudioPreview(false, 0.0)
                        }
                        helper.beginLoadingOverlay("Importando paquete .mod...", 0.25f, "Extrayendo archivos del mod...")
                        val rawJson = NativeEngineBridge.nativeImportModPackage(localPath)
                        helper.applyProjectSwitchResult(rawJson, navigateToHub = true)
                    }

                    is ImportKind.ArrowAtlasPng -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedArrowAtlasPngPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedArrowAtlasPngPath = localPath) }
                        maybeApplyStagedArrowAtlas()
                    }

                    is ImportKind.ArrowAtlasXml -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedArrowAtlasXmlPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedArrowAtlasXmlPath = localPath) }
                        maybeApplyStagedArrowAtlas()
                    }

                    is ImportKind.NoteSplashImage -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedNoteSplashImagePath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedNoteSplashImagePath = localPath) }
                        helper.postBanner("Imagen de Note Splashes cargada. Selecciona también su archivo Atlas (.xml / .json).", isError = false)
                    }

                    is ImportKind.NoteSplashAtlas -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedNoteSplashAtlasPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedNoteSplashAtlasPath = localPath) }
                        helper.postBanner("Atlas de Note Splashes cargado. Añade config opcional o pulsa Aplicar Splash.", isError = false)
                    }

                    is ImportKind.NoteSplashSpritemap -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedNoteSplashSpritemapPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedNoteSplashSpritemapPath = localPath) }
                        helper.postBanner("Spritemap1.json de Adobe Animate adjuntado.", isError = false)
                    }

                    is ImportKind.NoteSplashConfig -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedNoteSplashConfigPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        helper.uiState.update { it.copy(stagedNoteSplashConfigPath = localPath) }
                        helper.postBanner("Config de Note Splashes adjuntada.", isError = false)
                    }

                    is ImportKind.IconSheetPng -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedIconSheetImagePath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        val displayName = File(localPath).name.substringAfter('_', File(localPath).name)
                        helper.uiState.update {
                            it.copy(
                                stagedIconSheetImagePath = localPath,
                                stagedIconSheetImageName = displayName,
                                iconSheetSliceResult = null,
                                iconSheetPreviewBitmaps = emptyMap(),
                                popupPreviews = it.popupPreviews.copy(iconSheetPreviewsBase64 = emptyMap())
                            )
                        }
                        sliceIconSheetInternal(cols = 0, rows = 0)
                    }

                    is ImportKind.IconSheetXml -> {
                        deleteLocalInFinally = false
                        helper.uiState.value.stagedIconSheetXmlPath?.let { old ->
                            SafFileBridge.deleteStagedFile(helper.app, old)
                        }
                        val displayName = File(localPath).name.substringAfter('_', File(localPath).name)
                        helper.uiState.update {
                            it.copy(
                                stagedIconSheetXmlPath = localPath,
                                stagedIconSheetXmlName = displayName
                            )
                        }
                        if (!helper.uiState.value.stagedIconSheetImagePath.isNullOrBlank()) {
                            sliceIconSheetInternal(cols = 0, rows = 0)
                        } else {
                            helper.postBanner("Atlas .XML cargado. Ahora selecciona la hoja .PNG de íconos.", isError = false)
                        }
                    }

                    else -> {
                        val rawJson = when (kind) {
                            is ImportKind.Chart -> NativeEngineBridge.nativeImportChart(localPath)
                            is ImportKind.AudioTrack -> NativeEngineBridge.nativeImportAudioTrack(kind.slot, localPath)
                            is ImportKind.SpritePng -> NativeEngineBridge.nativeImportSpriteSheetPng(kind.entityId, localPath)
                            is ImportKind.SparrowXml -> NativeEngineBridge.nativeImportSparrowXml(kind.entityId, localPath)
                            is ImportKind.CharacterConfig -> NativeEngineBridge.nativeImportCharacterConfig(kind.entityId, localPath)
                            is ImportKind.StageConfig -> NativeEngineBridge.nativeImportStageConfig(localPath)
                            is ImportKind.Script -> NativeEngineBridge.nativeImportScript(localPath)
                            is ImportKind.ArrowSvg -> NativeEngineBridge.nativeImportArrowSvg(kind.direction, localPath)
                            is ImportKind.CharacterIcon -> NativeEngineBridge.nativeImportCharacterIcon(kind.entityId, kind.isLosing, localPath)
                            is ImportKind.CharacterIconSlot -> NativeEngineBridge.nativeImportCharacterIconSlot(kind.entityId, kind.slot, localPath)
                            is ImportKind.HealthBarSvg -> NativeEngineBridge.nativeImportHealthBarSvg(localPath)
                            is ImportKind.HealthBarFile -> NativeEngineBridge.nativeImportHealthBarFile(localPath)
                            is ImportKind.CountdownImage -> NativeEngineBridge.nativeImportCountdownSpriteImage(kind.slot, localPath)
                            is ImportKind.CountdownXml -> NativeEngineBridge.nativeImportCountdownSpriteXml(kind.slot, localPath)
                            is ImportKind.CountdownAudio -> NativeEngineBridge.nativeImportCountdownAudio(kind.slot, localPath)
                            is ImportKind.Dialogue -> NativeEngineBridge.nativeImportDialogue(localPath)
                            is ImportKind.DialoguePortraitConfig -> NativeEngineBridge.nativeImportDialoguePortraitConfig(kind.portraitId, localPath)
                            is ImportKind.DialoguePortraitPng -> NativeEngineBridge.nativeImportDialoguePortraitPng(kind.portraitId, localPath)
                            is ImportKind.DialoguePortraitXml -> NativeEngineBridge.nativeImportDialoguePortraitXml(kind.portraitId, localPath)
                            is ImportKind.DialogueBubbleConfig -> NativeEngineBridge.nativeImportDialogueBubbleConfig(localPath)
                            is ImportKind.DialogueBubblePng -> NativeEngineBridge.nativeImportDialogueBubblePng(localPath)
                            is ImportKind.DialogueBubbleXml -> NativeEngineBridge.nativeImportDialogueBubbleXml(localPath)
                            is ImportKind.VideoIntro -> {
                                val displayName = File(localPath).name.substringAfter('_', File(localPath).name)
                                NativeEngineBridge.nativeImportIntroVideo(localPath, displayName)
                            }
                            is ImportKind.VideoOutro -> {
                                val displayName = File(localPath).name.substringAfter('_', File(localPath).name)
                                NativeEngineBridge.nativeImportOutroVideo(localPath, displayName)
                            }
                            is ImportKind.VideoClip -> {
                                val displayName = File(localPath).name.substringAfter('_', File(localPath).name)
                                NativeEngineBridge.nativeImportVideoClip(
                                    clipId = kind.clipId,
                                    name = kind.clipName,
                                    srcPath = localPath,
                                    displayName = displayName,
                                    defaultLayer = kind.defaultLayer,
                                    defaultPauseSong = kind.defaultPauseSong,
                                    defaultMuteAudio = kind.defaultMuteAudio,
                                    defaultLoop = kind.defaultLoop,
                                    skipAllowed = kind.skipAllowed,
                                    volume = kind.volume,
                                    fit16_9 = kind.fit16_9
                                )
                            }
                            is ImportKind.ModPackage,
                            is ImportKind.ArrowAtlasPng,
                            is ImportKind.ArrowAtlasXml,
                            is ImportKind.NoteSplashImage,
                            is ImportKind.NoteSplashAtlas,
                            is ImportKind.NoteSplashSpritemap,
                            is ImportKind.NoteSplashConfig,
                            is ImportKind.IconSheetPng,
                            is ImportKind.IconSheetXml -> error("handled above")
                        }

                        helper.applyActionJson(rawJson)
                        when (kind) {
                            is ImportKind.ArrowSvg -> helper.reloadArrowBitmaps()
                            is ImportKind.HealthBarSvg, is ImportKind.HealthBarFile -> helper.reloadHealthBarBitmap()
                            is ImportKind.CharacterIcon, is ImportKind.CharacterIconSlot -> {
                                helper.reloadCustomIcons(helper.uiState.value.snapshot.stageEntities)
                            }
                            is ImportKind.CountdownImage, is ImportKind.CountdownXml -> {
                                helper.reloadCountdownBitmaps(helper.uiState.value.snapshot.countdownSlots)
                            }
                            is ImportKind.SpritePng, is ImportKind.SparrowXml, is ImportKind.CharacterConfig, is ImportKind.StageConfig -> {
                                helper.bitmapLoader.evictRegionCache()
                                helper.reloadEntityBitmaps(helper.uiState.value.snapshot.stageEntities)
                            }
                            else -> Unit
                        }
                        helper.refreshProjectsInternal()
                    }
                }
            } finally {
                if (deleteLocalInFinally) {
                    SafFileBridge.deleteStagedFile(helper.app, localPath)
                }
                helper.endLoadingOverlay()
                helper.setBusy(false)
            }
        }
    }

    private fun maybeApplyStagedArrowAtlas() {
        val st = helper.uiState.value
        val pngPath = st.stagedArrowAtlasPngPath
        val xmlPath = st.stagedArrowAtlasXmlPath
        if (pngPath != null && xmlPath != null && File(pngPath).isFile && File(xmlPath).isFile) {
            val rawJson = NativeEngineBridge.nativeImportArrowAtlas(pngPath, xmlPath)
            helper.applyActionJson(rawJson)
            helper.reloadArrowBitmaps()
            SafFileBridge.deleteStagedFile(helper.app, pngPath)
            SafFileBridge.deleteStagedFile(helper.app, xmlPath)
            helper.uiState.update {
                it.copy(stagedArrowAtlasPngPath = null, stagedArrowAtlasXmlPath = null)
            }
            helper.refreshProjectsInternal()
        } else if (pngPath != null && xmlPath == null) {
            helper.postBanner("PNG de flechas listo. Ahora selecciona el archivo .xml (NOTE_assets.xml).", isError = false)
        } else if (xmlPath != null && pngPath == null) {
            helper.postBanner("XML de flechas listo. Ahora selecciona la hoja .png (NOTE_assets.png).", isError = false)
        }
    }

    fun applyNoteSplashImport() {
        helper.scope.launch(helper.engineIoDispatcher) {
            val st = helper.uiState.value
            val imgPath = st.stagedNoteSplashImagePath
            val atlasPath = st.stagedNoteSplashAtlasPath
            if (imgPath.isNullOrBlank() || atlasPath.isNullOrBlank() || !File(imgPath).isFile || !File(atlasPath).isFile) {
                helper.postBanner("Selecciona primero la imagen y el archivo atlas (.xml/.json) de splashes.", isError = true)
                return@launch
            }
            helper.setBusy(true)
            try {
                val spritemapPath = st.stagedNoteSplashSpritemapPath?.takeIf { File(it).isFile }.orEmpty()
                val configPath = st.stagedNoteSplashConfigPath?.takeIf { File(it).isFile }.orEmpty()
                val rawJson = NativeEngineBridge.nativeImportNoteSplash(imgPath, atlasPath, spritemapPath, configPath)
                helper.applyActionJson(rawJson)
                helper.reloadNoteSplashBitmap()
                helper.refreshProjectsInternal()
            } finally {
                clearStagedNoteSplash()
                helper.setBusy(false)
            }
        }
    }

    fun clearStagedArrowAtlas() {
        val st = helper.uiState.value
        st.stagedArrowAtlasPngPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        st.stagedArrowAtlasXmlPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        helper.uiState.update { it.copy(stagedArrowAtlasPngPath = null, stagedArrowAtlasXmlPath = null) }
    }

    fun clearStagedNoteSplash() {
        val st = helper.uiState.value
        st.stagedNoteSplashImagePath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        st.stagedNoteSplashAtlasPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        st.stagedNoteSplashSpritemapPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        st.stagedNoteSplashConfigPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        helper.uiState.update {
            it.copy(
                stagedNoteSplashImagePath = null,
                stagedNoteSplashAtlasPath = null,
                stagedNoteSplashSpritemapPath = null,
                stagedNoteSplashConfigPath = null
            )
        }
    }

    fun sliceIconSheet(cols: Int, rows: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            sliceIconSheetInternal(cols = cols, rows = rows)
        }
    }

    private fun sliceIconSheetInternal(cols: Int, rows: Int) {
        val imgPath = helper.uiState.value.stagedIconSheetImagePath
        if (imgPath.isNullOrBlank() || !File(imgPath).isFile) {
            helper.postBanner("Selecciona primero la hoja .PNG de íconos.", isError = true)
            return
        }
        val xmlPath = helper.uiState.value.stagedIconSheetXmlPath?.takeIf { File(it).isFile }.orEmpty()
        helper.uiState.update { it.copy(isSlicingIconSheet = true) }
        try {
            val raw = NativeEngineBridge.nativeSliceIconSheet(imgPath, xmlPath, cols.coerceAtLeast(0), rows.coerceAtLeast(0))
            val res = StudioJsonParser.parseIconSheetSliceResult(raw)
            val thumbs = if (res.ok && res.items.isNotEmpty()) {
                helper.bitmapLoader.loadSlicedIconThumbnails(res.items)
            } else {
                emptyMap()
            }
            val thumbsB64 = encodeStringBitmapMapPngBase64(thumbs)
            helper.uiState.update {
                it.copy(
                    isSlicingIconSheet = false,
                    iconSheetSliceResult = res,
                    iconSheetPreviewBitmaps = thumbs,
                    popupPreviews = it.popupPreviews.copy(iconSheetPreviewsBase64 = thumbsB64)
                )
            }
            if (res.message.isNotBlank()) {
                helper.postBanner(res.message, isError = !res.ok)
            }
        } catch (e: Exception) {
            helper.uiState.update { it.copy(isSlicingIconSheet = false) }
            helper.postBanner("Error recortando hoja de íconos: ${e.message}", isError = true)
        }
    }

    fun assignSlicedIconToCharacterSlot(entityId: String, slot: Int, filePath: String) {
        helper.scope.launch(helper.engineIoDispatcher) {
            if (!File(filePath).isFile) {
                helper.postBanner("El ícono recortado ya no está disponible; vuelve a cortar la hoja.", isError = true)
                return@launch
            }
            helper.setBusy(true)
            try {
                val raw = NativeEngineBridge.nativeImportCharacterIconSlot(entityId, slot, filePath)
                helper.applyActionJson(raw)
                helper.reloadCustomIcons(helper.uiState.value.snapshot.stageEntities)
                helper.refreshProjectsInternal()
            } finally {
                helper.setBusy(false)
            }
        }
    }

    fun clearIconSheetState() {
        val st = helper.uiState.value
        st.stagedIconSheetImagePath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        st.stagedIconSheetXmlPath?.let { SafFileBridge.deleteStagedFile(helper.app, it) }
        val slicesRoot = File(helper.app.cacheDir, "icon_sheet_slices")
        if (slicesRoot.exists()) {
            try {
                slicesRoot.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
        helper.uiState.update {
            it.copy(
                stagedIconSheetImagePath = null,
                stagedIconSheetXmlPath = null,
                stagedIconSheetImageName = null,
                stagedIconSheetXmlName = null,
                iconSheetSliceResult = null,
                iconSheetPreviewBitmaps = emptyMap(),
                popupPreviews = it.popupPreviews.copy(iconSheetPreviewsBase64 = emptyMap()),
                isSlicingIconSheet = false
            )
        }
    }
}
