// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/flutter/StudioFlutterHost.kt
// Propósito: Host nativo Add-to-App que embebe el módulo Flutter 3.50 / Dart 3.14 (`/flutter_ui`)
// dentro de la vista Compose de `MainActivity` mediante `FlutterView(FlutterTextureView)` y
// `FlutterEngineCache`, conectando el canal `MethodChannel("com.funkyanvil.mobile/studio")`
// con `StudioViewModel` para Audio, Semanas, Escenas, Proyectos/Lobby y Pantallas de Carga/Compilación.

package com.funkyanvil.mobile.ui.flutter

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.funkyanvil.mobile.BuildConfig
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.StudioScreen
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.StudioViewModel
import com.funkyanvil.mobile.gfx.RenderBackendKind
import io.flutter.embedding.android.FlutterTextureView
import io.flutter.embedding.android.FlutterView
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineCache
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject
import java.lang.ref.WeakReference

private const val FLUTTER_ENGINE_ID = "funkyanvil_studio_engine"
private const val STUDIO_CHANNEL_NAME = "com.funkyanvil.mobile/studio"

private object StudioFlutterAttachmentTracker {
    var currentViewRef: WeakReference<FlutterView>? = null
}

private fun getOrCreateStudioFlutterEngine(appContext: Context): FlutterEngine {
    val cache = FlutterEngineCache.getInstance()
    cache.get(FLUTTER_ENGINE_ID)?.let { return it }
    val engine = FlutterEngine(appContext.applicationContext)
    engine.dartExecutor.executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault())
    cache.put(FLUTTER_ENGINE_ID, engine)
    return engine
}

private fun attachExclusiveFlutterView(engine: FlutterEngine, view: FlutterView) {
    val previous = StudioFlutterAttachmentTracker.currentViewRef?.get()
    if (previous != null && previous !== view) {
        previous.detachFromFlutterEngine()
    }
    if (previous !== view) {
        view.attachToFlutterEngine(engine)
        StudioFlutterAttachmentTracker.currentViewRef = WeakReference(view)
    }
}

private fun detachFlutterViewIfOwned(view: FlutterView) {
    val current = StudioFlutterAttachmentTracker.currentViewRef?.get()
    if (current === view) {
        view.detachFromFlutterEngine()
        StudioFlutterAttachmentTracker.currentViewRef = null
    }
}

private fun buildStudioEnvelopeJson(state: StudioUiState, activeRoute: String): String {
    val snap = state.snapshot

    val songsArray = JSONArray()
    snap.songs.forEach { s ->
        songsArray.put(
            JSONObject().apply {
                put("index", s.index)
                put("id", s.id)
                put("title", s.title)
                put("bpm", s.bpm)
                put("speed", s.speed)
                put("noteCount", s.noteCount)
                put("trackCount", s.trackCount)
                put("sceneCount", s.sceneCount)
                put("activeSceneIndex", s.activeSceneIndex)
                put("durationMs", s.durationMs)
                put("isActive", s.isActive)
            }
        )
    }

    val scenesArray = JSONArray()
    snap.scenes.forEach { sc ->
        scenesArray.put(
            JSONObject().apply {
                put("index", sc.index)
                put("id", sc.id)
                put("name", sc.name)
                put("entityCount", sc.entityCount)
                put("isActive", sc.isActive)
            }
        )
    }

    val tracksArray = JSONArray()
    snap.audioTracks.forEach { t ->
        val peaksArray = JSONArray()
        t.waveformPeaks.forEach { p -> peaksArray.put(p.toDouble()) }
        tracksArray.put(
            JSONObject().apply {
                put("slotIndex", t.slotIndex)
                put("roleLabel", t.roleLabel)
                if (t.fileName != null) {
                    put("fileName", t.fileName)
                } else {
                    put("fileName", JSONObject.NULL)
                }
                put("gain", t.gain.toDouble())
                put("muted", t.muted)
                put("duckOnPlayerMiss", t.duckOnPlayerMiss)
                put("durationMs", t.durationMs)
                put("waveformPeaks", peaksArray)
            }
        )
    }

    val projectsArray = JSONArray()
    state.projects.forEach { p ->
        projectsArray.put(
            JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("author", p.author)
                put("chartTitle", p.chartTitle)
                put("bpm", p.bpm)
                put("noteCount", p.noteCount)
                put("trackCount", p.trackCount)
                put("songCount", p.songCount)
                put("entityCount", p.entityCount)
                put("scriptCount", p.scriptCount)
                put("devApiVersion", p.devApiVersion)
                put("currentDevApiVersion", p.currentDevApiVersion)
                put("updatedAtMs", p.updatedAtMs)
                put("isActive", p.isActive)
            }
        )
    }

    val requestedBackend = RenderBackendKind.fromKey(snap.preferredRenderBackend)
    val effectiveBackend = state.gfxCapabilities.resolveEffectiveBackend(requestedBackend)
    val gfxObj = JSONObject().apply {
        put("glesVersionLabel", state.gfxCapabilities.glesVersionLabel)
        put("vulkanSupported", state.gfxCapabilities.vulkanSupported)
        put("vulkanVersionLabel", state.gfxCapabilities.vulkanVersionLabel)
        put("vulkanApiVersion", state.gfxCapabilities.vulkanApiVersion)
        put("activeBackend", effectiveBackend.key)
        put("activeBackendBadge", effectiveBackend.shortBadge)
        put("gles3Supported", state.gfxCapabilities.gles3Supported)
        put("gles2Supported", state.gfxCapabilities.gles2Supported)
    }

    val projectLoadingObj = JSONObject().apply {
        put("projectName", state.loadingProjectName)
        put("phase", state.loadingPhase)
        put("progress", state.loadingProgress.toDouble())
    }

    val hotCompileObj = JSONObject().apply {
        put("tierLabel", state.selectedTier.label)
        put("active", state.hotCompileProgress.active)
        put("progress", state.hotCompileProgress.progress.toDouble())
        put("phase", state.hotCompileProgress.phase)
        put("detail", state.hotCompileProgress.detail)
    }

    val adaptReport = snap.lastAudioAdaptReport
    val audioAdaptObj = JSONObject().apply {
        put("active", state.audioAdaptProgress.active)
        put("progress", state.audioAdaptProgress.progress.toDouble())
        put("phase", state.audioAdaptProgress.phase)
        put("detail", state.audioAdaptProgress.detail)
        if (adaptReport != null) {
            put(
                "report",
                JSONObject().apply {
                    put("bypassed", adaptReport.bypassed)
                    put("cacheReused", adaptReport.cacheReused)
                    put(
                        "device",
                        JSONObject().apply {
                            put("route", adaptReport.device.route)
                            put("routeLabel", adaptReport.device.routeLabel)
                            put("manufacturer", adaptReport.device.manufacturer)
                            put("model", adaptReport.device.model)
                            put("effectiveSampleRate", adaptReport.device.effectiveSampleRate)
                            put("effectiveChannelCount", adaptReport.device.effectiveChannelCount)
                            put("isMonoSpeaker", adaptReport.device.isMonoSpeaker)
                            put("lowLatencyActive", adaptReport.device.lowLatencyActive)
                            put("aaudioMatched", adaptReport.device.aaudioMatched)
                            put("aaudioDeviceId", adaptReport.device.aaudioDeviceId)
                            put("recommendedAudioOffsetMs", adaptReport.device.recommendedAudioOffsetMs)
                        }
                    )
                    val songAnalysis = adaptReport.songAnalysis
                    if (songAnalysis != null) {
                        put(
                            "songAnalysis",
                            JSONObject().apply {
                                put("integratedLufs", songAnalysis.integratedLufs.toDouble())
                                put("loudnessRangeLu", songAnalysis.loudnessRangeLu.toDouble())
                                put(
                                    "bands",
                                    JSONObject().apply {
                                        put("subBass", songAnalysis.bands.subBass2090Hz.toDouble())
                                        put("bass", songAnalysis.bands.bass90220Hz.toDouble())
                                        put("lowMid", songAnalysis.bands.lowMid220600Hz.toDouble())
                                        put("presence", songAnalysis.bands.presence2k4kHz.toDouble())
                                        put("air", songAnalysis.bands.air6k14kHz.toDouble())
                                    }
                                )
                            }
                        )
                    }
                    val dspPlan = adaptReport.dspPlan
                    if (dspPlan != null) {
                        val eqArray = JSONArray()
                        dspPlan.eqBands.forEach { eq ->
                            eqArray.put(
                                JSONObject().apply {
                                    put("freqHz", eq.freqHz.toDouble())
                                    put("gainDb", eq.gainDb.toDouble())
                                }
                            )
                        }
                        put(
                            "dspPlan",
                            JSONObject().apply {
                                put("profileName", dspPlan.profileName)
                                put("highpassHz", dspPlan.highpassHz.toDouble())
                                put("resampleNeeded", dspPlan.resampleNeeded)
                                put("targetSampleRate", dspPlan.targetSampleRate)
                                put("monoFoldEnabled", dspPlan.monoFoldEnabled)
                                put("stereoWidth", dspPlan.stereoWidth.toDouble())
                                put("crossfeedStrength", dspPlan.crossfeedStrength.toDouble())
                                put("limiterLookaheadMs", dspPlan.limiterLookaheadMs.toDouble())
                                put("ceilingDbtp", dspPlan.ceilingDbtp.toDouble())
                                put("highPrecisionF32Path", dspPlan.highPrecisionF32Path)
                                put("eqBands", eqArray)
                            }
                        )
                    }
                }
            )
        }
    }

    val snapshotObj = JSONObject().apply {
        put("id", snap.id)
        put("name", snap.name)
        put("weekName", snap.weekName)
        put("activeSongIndex", snap.activeSongIndex)
        put("activeSceneIndex", snap.activeSceneIndex)
        put("audioAdaptEnabled", snap.audioAdaptEnabled)
        put("songs", songsArray)
        put("scenes", scenesArray)
        put("audioTracks", tracksArray)
    }

    return JSONObject().apply {
        put("activeRoute", activeRoute)
        put("appVersion", BuildConfig.VERSION_NAME)
        put("isLobbyMode", !state.hasSelectedProject)
        put("snapshot", snapshotObj)
        put("projects", projectsArray)
        put("gfxCapabilities", gfxObj)
        put("projectLoading", projectLoadingObj)
        put("hotCompile", hotCompileObj)
        put("audioAdapt", audioAdaptObj)
        put("isPreviewPlaying", state.audioPreviewPlaying)
        if (state.statusBanner != null) {
            put("statusMessage", state.statusBanner)
        } else {
            put("statusMessage", JSONObject.NULL)
        }
    }.toString()
}

@Composable
fun StudioFlutterHost(
    state: StudioUiState,
    viewModel: StudioViewModel,
    activeRoute: String = "audio",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentState by rememberUpdatedState(state)
    val currentRoute by rememberUpdatedState(activeRoute)
    val currentViewModel by rememberUpdatedState(viewModel)

    val flutterEngine = remember(context.applicationContext) {
        getOrCreateStudioFlutterEngine(context.applicationContext)
    }
    val channel = remember(flutterEngine) {
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, STUDIO_CHANNEL_NAME)
    }
    val envelopeJson = remember(
        activeRoute,
        state.initialized,
        state.hasSelectedProject,
        state.isLoadingProject,
        state.loadingProjectName,
        state.loadingPhase,
        state.loadingProgress,
        state.projects,
        state.selectedTier,
        state.gfxCapabilities,
        state.hotCompileProgress,
        state.audioAdaptProgress,
        state.snapshot,
        state.audioPreviewPlaying,
        state.statusBanner
    ) {
        buildStudioEnvelopeJson(state, activeRoute)
    }

    DisposableEffect(flutterEngine, channel) {
        channel.setMethodCallHandler { call, result ->
            val vm = currentViewModel
            val st = currentState
            when (call.method) {
                "getInitialSnapshot" -> {
                    result.success(buildStudioEnvelopeJson(st, currentRoute))
                }
                "pickAudioForTrack" -> {
                    val slot = call.argument<Number>("slotIndex")?.toInt() ?: 0
                    vm.requestImport(ImportKind.AudioTrack(slot))
                    result.success(null)
                }
                "setTrackConfig" -> {
                    val slot = call.argument<Number>("slotIndex")?.toInt() ?: 0
                    val gain = call.argument<Number>("gain")?.toFloat() ?: 1f
                    val muted = call.argument<Boolean>("muted") ?: false
                    val duckOnMiss = call.argument<Boolean>("duckOnMiss") ?: false
                    vm.updateAudioTrackConfig(slot, gain, muted, duckOnMiss)
                    result.success(null)
                }
                "clearTrack" -> {
                    val slot = call.argument<Number>("slotIndex")?.toInt() ?: 0
                    vm.removeAudioTrack(slot)
                    result.success(null)
                }
                "setAudioAdaptEnabled" -> {
                    val enabled = call.argument<Boolean>("enabled") ?: true
                    vm.setAudioAdaptEnabled(enabled)
                    result.success(null)
                }
                "togglePreviewMix" -> {
                    vm.toggleAudioPreview(0.0)
                    result.success(null)
                }
                "applyVocesPreset" -> {
                    vm.setCountdownAssetsDialogOpen(true)
                    result.success(null)
                }
                "renameWeek" -> {
                    val weekName = call.argument<String>("weekName") ?: ""
                    vm.renameWeek(weekName)
                    result.success(null)
                }
                "addWeekSong" -> {
                    val title = call.argument<String>("title") ?: ""
                    val copyStage = call.argument<Boolean>("copyStageFromActive") ?: true
                    vm.addWeekSong(title, copyStage)
                    result.success(null)
                }
                "selectWeekSong" -> {
                    val songIndex = call.argument<Number>("songIndex")?.toInt() ?: 0
                    vm.selectWeekSong(songIndex)
                    result.success(null)
                }
                "renameWeekSong" -> {
                    val songIndex = call.argument<Number>("songIndex")?.toInt() ?: 0
                    val newTitle = call.argument<String>("newTitle") ?: ""
                    vm.renameWeekSong(songIndex, newTitle)
                    result.success(null)
                }
                "moveWeekSong" -> {
                    val fromIndex = call.argument<Number>("fromIndex")?.toInt() ?: 0
                    val toIndex = call.argument<Number>("toIndex")?.toInt() ?: 0
                    vm.moveWeekSong(fromIndex, toIndex)
                    result.success(null)
                }
                "deleteWeekSong" -> {
                    val songIndex = call.argument<Number>("songIndex")?.toInt() ?: 0
                    vm.deleteWeekSong(songIndex)
                    result.success(null)
                }
                "addSongScene" -> {
                    val name = call.argument<String>("name") ?: ""
                    val copyFromIndex = call.argument<Number>("copyFromIndex")?.toInt() ?: -1
                    vm.addSongScene(name, copyFromIndex)
                    result.success(null)
                }
                "selectSongScene" -> {
                    val sceneIndex = call.argument<Number>("sceneIndex")?.toInt() ?: 0
                    vm.selectSongScene(sceneIndex)
                    result.success(null)
                }
                "renameSongScene" -> {
                    val sceneIndex = call.argument<Number>("sceneIndex")?.toInt() ?: 0
                    val newName = call.argument<String>("newName") ?: ""
                    vm.renameSongScene(sceneIndex, newName)
                    result.success(null)
                }
                "deleteSongScene" -> {
                    val sceneIndex = call.argument<Number>("sceneIndex")?.toInt() ?: 0
                    vm.deleteSongScene(sceneIndex)
                    result.success(null)
                }
                "navigateToScreen" -> {
                    val screen = call.argument<String>("screen") ?: "chart"
                    if (screen == "chart") {
                        vm.navigateTo(StudioScreen.Chart)
                    } else if (screen == "stage") {
                        vm.navigateTo(StudioScreen.StageEditor)
                    }
                    result.success(null)
                }
                "openStageForScene" -> {
                    val sceneIndex = call.argument<Number>("sceneIndex")?.toInt() ?: 0
                    vm.selectSongSceneAndOpenStage(sceneIndex)
                    result.success(null)
                }
                "playActiveSong" -> {
                    vm.playSingleSong()
                    result.success(null)
                }
                "playWholeWeek" -> {
                    vm.playWholeWeek()
                    result.success(null)
                }
                "createProject" -> {
                    val name = call.argument<String>("name") ?: "Nuevo Mod FunkyAnvil"
                    val author = call.argument<String>("author") ?: "Creador"
                    vm.createProject(name, author)
                    result.success(null)
                }
                "openProject" -> {
                    val projectId = call.argument<String>("projectId") ?: ""
                    vm.openProject(projectId)
                    result.success(null)
                }
                "exportProjectMod" -> {
                    val projectId = call.argument<String>("projectId") ?: ""
                    val projectName = call.argument<String>("projectName") ?: "mod"
                    vm.requestExportModPackage(projectId, projectName)
                    result.success(null)
                }
                "duplicateProject" -> {
                    val projectId = call.argument<String>("projectId") ?: ""
                    vm.duplicateProject(projectId)
                    result.success(null)
                }
                "deleteProject" -> {
                    val projectId = call.argument<String>("projectId") ?: ""
                    vm.deleteProject(projectId)
                    result.success(null)
                }
                "importModPackage" -> {
                    vm.requestImport(ImportKind.ModPackage)
                    result.success(null)
                }
                "returnToLobby" -> {
                    vm.returnToProjectMenu()
                    result.success(null)
                }
                "openChangelog" -> {
                    vm.openChangelogDialog()
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
        flutterEngine.lifecycleChannel.appIsResumed()
        onDispose {
            channel.setMethodCallHandler(null)
            flutterEngine.lifecycleChannel.appIsInactive()
        }
    }

    LaunchedEffect(envelopeJson, channel) {
        channel.invokeMethod("pushSnapshot", envelopeJson)
    }

    val flutterView = remember(context, flutterEngine) {
        FlutterView(context, FlutterTextureView(context)).also { view ->
            attachExclusiveFlutterView(flutterEngine, view)
        }
    }

    DisposableEffect(flutterView, flutterEngine) {
        attachExclusiveFlutterView(flutterEngine, flutterView)
        onDispose {
            detachFlutterViewIfOwned(flutterView)
        }
    }

    AndroidView(
        factory = { flutterView },
        modifier = modifier.fillMaxSize()
    )
}
