// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/StudioEditorDelegate.kt
// Propósito: Fachada modular de `StudioViewModel` que coordina los subdelegados de edición
// en `viewmodel/editor/` (`ProjectLifecycleDelegate`, `SafImportExportDelegate`,
// `ChartAudioEditorDelegate` y `StageAssetsEditorDelegate`) sobre `engineIoDispatcher`.

package com.funkyanvil.mobile.viewmodel

import android.app.Application
import android.net.Uri
import com.funkyanvil.mobile.AudioPreviewTransportState
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.SparrowFrameInfo
import com.funkyanvil.mobile.StudioScreen
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.gfx.RenderBackendKind
import com.funkyanvil.mobile.viewmodel.editor.ChartAudioEditorDelegate
import com.funkyanvil.mobile.viewmodel.editor.EditorStateHelper
import com.funkyanvil.mobile.viewmodel.editor.ProjectLifecycleDelegate
import com.funkyanvil.mobile.viewmodel.editor.SafImportExportDelegate
import com.funkyanvil.mobile.viewmodel.editor.StageAssetsEditorDelegate
import com.funkyanvil.mobile.viewmodel.editor.VideoEditorDelegate
import com.funkyanvil.mobile.viewmodel.editor.WeekScenesEditorDelegate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

internal class StudioEditorDelegate(
    app: Application,
    scope: CoroutineScope,
    engineIoDispatcher: CoroutineDispatcher,
    uiState: MutableStateFlow<StudioUiState>,
    gameplayFrameState: GameplayFrameState,
    bitmapLoader: StudioBitmapLoader
) {
    private val helper = EditorStateHelper(
        app = app,
        scope = scope,
        engineIoDispatcher = engineIoDispatcher,
        uiState = uiState,
        gameplayFrameState = gameplayFrameState,
        bitmapLoader = bitmapLoader
    )
    private val projectLifecycle = ProjectLifecycleDelegate(helper)
    private val safImportExport = SafImportExportDelegate(helper)
    private val chartAudio = ChartAudioEditorDelegate(helper)
    private val stageAssets = StageAssetsEditorDelegate(helper)
    private val videoEditor = VideoEditorDelegate(helper)
    private val weekScenes = WeekScenesEditorDelegate(helper)

    fun initializeEngine() = projectLifecycle.initializeEngine()

    fun exportChartToUri(uri: Uri) = safImportExport.exportChartToUri(uri)

    fun exportDialogueToUri(uri: Uri) = safImportExport.exportDialogueToUri(uri)

    fun exportModPackageToUri(projectId: String, uri: Uri) =
        safImportExport.exportModPackageToUri(projectId, uri)

    fun importUri(kind: ImportKind, uri: Uri) = safImportExport.importUri(kind, uri)

    fun clearStagedArrowAtlas() = safImportExport.clearStagedArrowAtlas()

    fun applyNoteSplashImport() = safImportExport.applyNoteSplashImport()

    fun clearStagedNoteSplash() = safImportExport.clearStagedNoteSplash()

    fun sliceIconSheet(cols: Int, rows: Int) = safImportExport.sliceIconSheet(cols, rows)

    fun assignSlicedIconToCharacterSlot(entityId: String, slot: Int, filePath: String) =
        safImportExport.assignSlicedIconToCharacterSlot(entityId, slot, filePath)

    fun clearIconSheetState() = safImportExport.clearIconSheetState()

    fun flushSave() = projectLifecycle.flushSave()

    fun refreshProjects() = projectLifecycle.refreshProjects()

    fun createProject(name: String, author: String) = projectLifecycle.createProject(name, author)

    fun openProject(projectId: String) = projectLifecycle.openProject(projectId)

    fun returnToProjectMenu() = projectLifecycle.returnToProjectMenu()

    fun setPreferredRenderBackend(kind: RenderBackendKind) =
        projectLifecycle.setPreferredRenderBackend(kind)

    fun upgradeProjectDevApi() = projectLifecycle.upgradeProjectDevApi()

    fun duplicateProject(projectId: String) = projectLifecycle.duplicateProject(projectId)

    fun deleteProject(projectId: String) = projectLifecycle.deleteProject(projectId)

    fun flushAndMaybeRefreshProjects(screen: StudioScreen) =
        projectLifecycle.flushAndMaybeRefreshProjects(screen)

    fun flushSaveAsync() = projectLifecycle.flushSaveAsync()

    fun updateProjectMeta(
        name: String,
        author: String,
        downscroll: Boolean,
        controlMode: String,
        audioOffsetMs: Double,
        scrollSpeed: Double
    ) = projectLifecycle.updateProjectMeta(
        name, author, downscroll, controlMode, audioOffsetMs, scrollSpeed
    )

    fun clearCharacterIcons(entityId: String) = stageAssets.clearCharacterIcons(entityId)

    fun restoreDefaultHealthBarSvg() = stageAssets.restoreDefaultHealthBarSvg()

    fun setHealthBarColorOverrides(opponentHex: String, playerHex: String) =
        stageAssets.setHealthBarColorOverrides(opponentHex, playerHex)

    fun setEntityHealthBarColor(entityId: String, colorHex: String) =
        stageAssets.setEntityHealthBarColor(entityId, colorHex)

    fun updateNoteSplashSettings(
        enabled: Boolean,
        fps: Float,
        scale: Float,
        alpha: Float,
        offsetX: Float,
        offsetY: Float,
        tintByLane: Boolean,
        antialiasing: Boolean
    ) = stageAssets.updateNoteSplashSettings(
        enabled, fps, scale, alpha, offsetX, offsetY, tintByLane, antialiasing
    )

    fun clearNoteSplash() = stageAssets.clearNoteSplash()

    fun restoreDefaultArrowSvg() = stageAssets.restoreDefaultArrowSvg()

    fun restoreDemoChart() = chartAudio.restoreDemoChart()

    fun setChartBpm(bpm: Double) = chartAudio.setChartBpm(bpm)

    fun updateChartDetails(
        title: String,
        speed: Double,
        player1: String,
        player2: String,
        gfVersion: String,
        stage: String,
        needsVoices: Boolean
    ) = chartAudio.updateChartDetails(title, speed, player1, player2, gfVersion, stage, needsVoices)

    fun updateChartIntroUi(
        startBlackout: Boolean,
        blackoutAlpha: Float,
        hideHud: Boolean,
        hideArrows: Boolean,
        revealOnSongStart: Boolean,
        revealDelayMs: Double,
        fadeSec: Float
    ) = chartAudio.updateChartIntroUi(
        startBlackout, blackoutAlpha, hideHud, hideArrows, revealOnSongStart, revealDelayMs, fadeSec
    )

    fun setSectionBpm(secIndex: Int, bpm: Double, changeBpm: Boolean) =
        chartAudio.setSectionBpm(secIndex, bpm, changeBpm)

    fun addChartEvent(timeMs: Double, name: String, value1: String, value2: String) =
        chartAudio.addChartEvent(timeMs, name, value1, value2)

    fun removeChartEvent(index: Int) = chartAudio.removeChartEvent(index)

    fun addChartSection(mustHit: Boolean) = chartAudio.addChartSection(mustHit)

    fun toggleSectionMustHit(secIndex: Int) = chartAudio.toggleSectionMustHit(secIndex)

    fun setSectionCameraSlot(secIndex: Int, cameraSlot: Int?) =
        chartAudio.setSectionCameraSlot(secIndex, cameraSlot)

    fun toggleChartNote(
        secIndex: Int,
        stepInSec: Int,
        col0To7: Int,
        sustainSteps: Int,
        noteType: String = "default"
    ) = chartAudio.toggleChartNote(secIndex, stepInSec, col0To7, sustainSteps, noteType)

    fun setDialogueSettings(enabled: Boolean, skipAllowed: Boolean, boxStyle: String) =
        chartAudio.setDialogueSettings(enabled, skipAllowed, boxStyle)

    fun upsertDialogueLine(
        index: Int,
        speaker: String,
        displayName: String,
        side: String,
        text: String,
        expression: String,
        boxState: String,
        speed: Float,
        sound: String,
        portraitEntityId: String
    ) = chartAudio.upsertDialogueLine(
        index, speaker, displayName, side, text, expression, boxState, speed, sound, portraitEntityId
    )

    fun removeDialogueLine(index: Int) = chartAudio.removeDialogueLine(index)

    fun moveDialogueLine(fromIndex: Int, toIndex: Int) = chartAudio.moveDialogueLine(fromIndex, toIndex)

    fun clearDialogue() = chartAudio.clearDialogue()

    fun removeDialoguePortrait(portraitId: String) = chartAudio.removeDialoguePortrait(portraitId)

    fun clearDialogueBubble() = chartAudio.clearDialogueBubble()

    fun removeAudioTrack(slot: Int) = chartAudio.removeAudioTrack(slot)

    fun updateAudioTrackConfig(slot: Int, gain: Float, muted: Boolean, duckOnMiss: Boolean) =
        chartAudio.updateAudioTrackConfig(slot, gain, muted, duckOnMiss)

    fun setAudioAdaptEnabled(enabled: Boolean) = chartAudio.setAudioAdaptEnabled(enabled)

    fun toggleAudioPreview(startMs: Double) = chartAudio.toggleAudioPreview(startMs)

    fun setAudioPreviewTransport(play: Boolean, seekMs: Double = -1.0) =
        chartAudio.setAudioPreviewTransport(play, seekMs)

    suspend fun readAudioPreviewState(): AudioPreviewTransportState =
        chartAudio.readAudioPreviewState()

    fun readAudioPreviewStateFast(): AudioPreviewTransportState =
        chartAudio.readAudioPreviewStateFast()

    fun setSparrowBinding(entityId: String, animKind: String, prefix: String) =
        stageAssets.setSparrowBinding(entityId, animKind, prefix)

    fun setEntityAnimOffset(entityId: String, animKind: String, offsetX: Float, offsetY: Float) =
        stageAssets.setEntityAnimOffset(entityId, animKind, offsetX, offsetY)

    suspend fun querySparrowFrame(entityId: String, animKind: String, elapsedSec: Float): SparrowFrameInfo =
        stageAssets.querySparrowFrame(entityId, animKind, elapsedSec)

    fun addStageEntity(name: String, role: String) = stageAssets.addStageEntity(name, role)

    fun updateStageEntity(
        entityId: String,
        name: String,
        role: String,
        dx: Float,
        dy: Float,
        absX: Float,
        absY: Float,
        useAbsPos: Boolean,
        scale: Float,
        opacity: Float,
        visible: Boolean,
        flipX: Boolean,
        commitSave: Boolean
    ) = stageAssets.updateStageEntity(
        entityId, name, role, dx, dy, absX, absY, useAbsPos, scale, opacity, visible, flipX, commitSave
    )

    fun reorderStageEntity(entityId: String, action: String) =
        stageAssets.reorderStageEntity(entityId, action)

    fun removeStageEntity(entityId: String) = stageAssets.removeStageEntity(entityId)

    fun clearStageScene() = stageAssets.clearStageScene()

    fun clearCountdownSprite(slot: Int) = stageAssets.clearCountdownSprite(slot)

    fun clearCountdownAudio(slot: Int) = stageAssets.clearCountdownAudio(slot)

    fun previewCountdownAudio(slot: Int) = stageAssets.previewCountdownAudio(slot)

    fun restoreDefaultCountdownAssets() = stageAssets.restoreDefaultCountdownAssets()

    fun updateStageCamera(
        enabled: Boolean,
        baseX: Float,
        baseY: Float,
        baseZoom: Float,
        followMode: String,
        followIntervalBeats: Int,
        smoothSpeed: Float,
        panStrength: Float,
        clampToBackground: Boolean,
        commitSave: Boolean
    ) = stageAssets.updateStageCamera(
        enabled, baseX, baseY, baseZoom, followMode, followIntervalBeats, smoothSpeed, panStrength, clampToBackground, commitSave
    )

    fun updateStageCameraVignette(
        enabled: Boolean,
        colorHex: String,
        alpha: Float,
        width: Float,
        pulse: Float,
        overHud: Boolean,
        commitSave: Boolean
    ) = stageAssets.updateStageCameraVignette(
        enabled, colorHex, alpha, width, pulse, overHud, commitSave
    )

    fun selectStageCamera(slotIndex: Int) = stageAssets.selectStageCamera(slotIndex)

    fun updateCameraSlot(
        slotIndex: Int,
        name: String,
        targetKind: String,
        targetEntityId: String?,
        x: Float,
        y: Float,
        zoom: Float,
        smoothSpeed: Float,
        panStrength: Float,
        commitSave: Boolean
    ) = stageAssets.updateCameraSlot(
        slotIndex, name, targetKind, targetEntityId, x, y, zoom, smoothSpeed, panStrength, commitSave
    )

    fun addCustomCamera(
        name: String,
        targetKind: String,
        targetEntityId: String?,
        x: Float,
        y: Float,
        zoom: Float,
        smoothSpeed: Float,
        panStrength: Float
    ) = stageAssets.addCustomCamera(
        name, targetKind, targetEntityId, x, y, zoom, smoothSpeed, panStrength
    )

    fun removeCustomCamera(slotIndex: Int) = stageAssets.removeCustomCamera(slotIndex)

    fun addScript(language: String) = stageAssets.addScript(language)

    fun updateScript(scriptId: String, enabled: Boolean, sourceCode: String, silent: Boolean) =
        stageAssets.updateScript(scriptId, enabled, sourceCode, silent)

    fun validateScript(scriptId: String, currentEnabled: Boolean, currentSource: String) =
        stageAssets.validateScript(scriptId, currentEnabled, currentSource)

    fun clearIntroVideo() = videoEditor.clearIntroVideo()

    fun updateIntroVideoSettings(
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) = videoEditor.updateIntroVideoSettings(enabled, skipAllowed, muteAudio, volume, fit16_9)

    fun clearOutroVideo() = videoEditor.clearOutroVideo()

    fun updateOutroVideoSettings(
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) = videoEditor.updateOutroVideoSettings(enabled, skipAllowed, muteAudio, volume, fit16_9)

    fun updateVideoClipSettings(
        clipId: String,
        name: String,
        defaultLayer: String,
        defaultPauseSong: Boolean,
        defaultMuteAudio: Boolean,
        defaultLoop: Boolean,
        skipAllowed: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) = videoEditor.updateVideoClipSettings(
        clipId, name, defaultLayer, defaultPauseSong, defaultMuteAudio, defaultLoop, skipAllowed, volume, fit16_9
    )

    fun removeVideoClip(clipId: String) = videoEditor.removeVideoClip(clipId)

    fun renameWeek(weekName: String) = weekScenes.renameWeek(weekName)

    fun addWeekSong(
        title: String,
        copyStageFromActive: Boolean,
        targetScreen: com.funkyanvil.mobile.StudioScreen? = null
    ) = weekScenes.addWeekSong(title, copyStageFromActive, targetScreen)

    fun selectWeekSong(
        songIndex: Int,
        targetScreen: com.funkyanvil.mobile.StudioScreen? = null
    ) = weekScenes.selectWeekSong(songIndex, targetScreen)

    fun renameWeekSong(songIndex: Int, newTitle: String) = weekScenes.renameWeekSong(songIndex, newTitle)

    fun moveWeekSong(fromIndex: Int, toIndex: Int) = weekScenes.moveWeekSong(fromIndex, toIndex)

    fun deleteWeekSong(songIndex: Int) = weekScenes.deleteWeekSong(songIndex)

    fun addSongScene(name: String, copyFromIndex: Int) = weekScenes.addSongScene(name, copyFromIndex)

    fun selectSongScene(sceneIndex: Int) = weekScenes.selectSongScene(sceneIndex)

    fun selectSongSceneAndOpenStage(sceneIndex: Int) = weekScenes.selectSongSceneAndOpenStage(sceneIndex)

    fun renameSongScene(sceneIndex: Int, newName: String) = weekScenes.renameSongScene(sceneIndex, newName)

    fun deleteSongScene(sceneIndex: Int) = weekScenes.deleteSongScene(sceneIndex)
}
