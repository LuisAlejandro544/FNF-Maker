// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/flutter/StudioFlutterHost.kt
// Propósito: Host nativo Add-to-App que embebe el módulo Flutter 3.50 / Dart 3.14 (`/flutter_ui`)
// dentro de la vista Compose de `MainActivity` mediante `FlutterView(FlutterTextureView)` y
// `FlutterEngineCache`, conectando el canal `MethodChannel("com.funkyanvil.mobile/studio")`
// con `StudioViewModel` para Inicio (Hub), Editor de Chart (con hilo a 60 Hz y Diálogos),
// Audio/Semanas/Escenas, Proyectos/Lobby y Pantallas de Carga/Compilación.

package com.funkyanvil.mobile.ui.flutter

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.coroutines.isActive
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

private fun buildStudioEnvelopeJson(
    state: StudioUiState,
    activeRoute: String,
    isCheckingUpdate: Boolean
): String {
    val snap = state.snapshot
    val includeAudioPeaks = activeRoute == "audio"
    val includeChartFull = activeRoute == "chart"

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
        if (includeAudioPeaks) {
            t.waveformPeaks.forEach { p -> peaksArray.put(p.toDouble()) }
        }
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
        put("detail", state.gfxCapabilities.detail)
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

    val chartObj = JSONObject().apply {
        put("title", snap.chart.title)
        put("bpm", snap.chart.bpm)
        put("speed", snap.chart.speed)
        put("sectionCount", snap.chart.sectionCount)
        put("totalNotes", snap.chart.totalNotes)
        put("playerNotes", snap.chart.playerNotes)
        put("opponentNotes", snap.chart.opponentNotes)
        put("sustainNotes", snap.chart.sustainNotes)
        put("durationMs", snap.chart.durationMs)
        put("eventCount", snap.chart.events.size)

        if (includeChartFull) {
            put("needsVoices", snap.chart.needsVoices)
            put("player1", snap.chart.player1)
            put("player2", snap.chart.player2)
            put("gfVersion", snap.chart.gfVersion)
            put("stage", snap.chart.stage)
            put(
                "introUi",
                JSONObject().apply {
                    put("startBlackout", snap.chart.introUi.startBlackout)
                    put("blackoutAlpha", snap.chart.introUi.blackoutAlpha.toDouble())
                    put("hideHud", snap.chart.introUi.hideHud)
                    put("hideArrows", snap.chart.introUi.hideArrows)
                    put("revealOnSongStart", snap.chart.introUi.revealOnSongStart)
                    put("revealDelayMs", snap.chart.introUi.revealDelayMs)
                    put("fadeSec", snap.chart.introUi.fadeSec.toDouble())
                }
            )
            val secArray = JSONArray()
            snap.chart.sections.forEach { sec ->
                secArray.put(
                    JSONObject().apply {
                        put("index", sec.index)
                        put("startMs", sec.startMs)
                        put("lengthInSteps", sec.lengthInSteps)
                        put("mustHitSection", sec.mustHitSection)
                        put("bpm", sec.bpm)
                        put("changeBpm", sec.changeBpm)
                        put("altAnim", sec.altAnim)
                        put("gfSection", sec.gfSection)
                        if (sec.cameraSlot != null) {
                            put("cameraSlot", sec.cameraSlot)
                        } else {
                            put("cameraSlot", JSONObject.NULL)
                        }
                    }
                )
            }
            put("sections", secArray)

            val notesArray = JSONArray()
            snap.chart.notes.forEach { n ->
                notesArray.put(
                    JSONObject().apply {
                        put("id", n.id)
                        put("timeMs", n.timeMs)
                        put("direction", n.direction)
                        put("isPlayer", n.isPlayer)
                        put("sustainMs", n.sustainMs)
                        put("noteType", n.noteType)
                        put("noteKindCode", n.noteKindCode)
                    }
                )
            }
            put("notes", notesArray)

            val eventsArray = JSONArray()
            snap.chart.events.forEach { ev ->
                eventsArray.put(
                    JSONObject().apply {
                        put("timeMs", ev.timeMs)
                        put("name", ev.name)
                        put("value1", ev.value1)
                        put("value2", ev.value2)
                    }
                )
            }
            put("events", eventsArray)
        }
    }

    val snapshotObj = JSONObject().apply {
        put("id", snap.id)
        put("name", snap.name)
        put("author", snap.author)
        put("weekName", snap.weekName)
        put("activeSongIndex", snap.activeSongIndex)
        put("activeSceneIndex", snap.activeSceneIndex)
        put("devApiVersion", snap.devApiVersion)
        put("currentDevApiVersion", snap.currentDevApiVersion)
        put("devApiLabel", snap.devApiLabel)
        put("downscroll", snap.downscroll)
        put("controlMode", snap.controlMode)
        put("audioOffsetMs", snap.audioOffsetMs)
        put("preferredRenderBackend", snap.preferredRenderBackend)
        put("audioAdaptEnabled", snap.audioAdaptEnabled)
        put("stageEntityCount", snap.stageEntities.size)
        put("enabledScriptCount", snap.scripts.count { it.enabled })
        put("totalScriptCount", snap.scripts.size)
        put("songs", songsArray)
        put("scenes", scenesArray)
        put("audioTracks", tracksArray)
        put("chart", chartObj)

        if (includeChartFull) {
            val dialogueLinesArray = JSONArray()
            snap.dialogue.lines.forEach { line ->
                dialogueLinesArray.put(
                    JSONObject().apply {
                        put("index", line.index)
                        put("speaker", line.speaker)
                        put("displayName", line.displayName)
                        put("side", line.side)
                        put("text", line.text)
                        put("expression", line.expression)
                        put("boxState", line.boxState)
                        put("speed", line.speed.toDouble())
                        put("sound", line.sound)
                        if (line.portraitEntityId != null) {
                            put("portraitEntityId", line.portraitEntityId)
                        } else {
                            put("portraitEntityId", JSONObject.NULL)
                        }
                    }
                )
            }
            val dialoguePortraitsArray = JSONArray()
            snap.dialogue.portraits.forEach { prt ->
                val frameCount = prt.animations.sumOf { it.idleFrames.size + it.loopFrames.size }
                dialoguePortraitsArray.put(
                    JSONObject().apply {
                        put("id", prt.id)
                        put("displayName", prt.displayName)
                        put("side", prt.side)
                        put("hasImage", !prt.imagePath.isNullOrBlank())
                        put("xmlName", prt.xmlName ?: JSONObject.NULL)
                        put("configName", prt.configName ?: JSONObject.NULL)
                        put("scale", prt.scale.toDouble())
                        put("flipX", prt.flipX)
                        put("noAntialiasing", prt.noAntialiasing)
                        put("sourceFormat", prt.sourceFormat)
                        put("animationCount", prt.animations.size)
                        put("frameCount", frameCount)
                    }
                )
            }
            val bubbleObj: Any = snap.dialogue.bubble?.let { b ->
                val animsArray = JSONArray()
                b.animations.forEach { anim ->
                    animsArray.put(
                        JSONObject().apply {
                            put("name", anim.name)
                            put("idleName", anim.idleName)
                            put("loopName", anim.loopName ?: JSONObject.NULL)
                            put("fps", anim.fps.toDouble())
                            put("looped", anim.looped)
                            put("idleFrames", anim.idleFrames.size)
                            put("loopFrames", anim.loopFrames.size)
                        }
                    )
                }
                val frameCount = b.animations.sumOf { it.idleFrames.size + it.loopFrames.size }
                JSONObject().apply {
                    put("imageStem", b.imageStem ?: JSONObject.NULL)
                    put("hasImage", !b.imagePath.isNullOrBlank())
                    put("xmlName", b.xmlName ?: JSONObject.NULL)
                    put("configName", b.configName ?: JSONObject.NULL)
                    put("positionX", b.positionX.toDouble())
                    put("positionY", b.positionY.toDouble())
                    put("textOffsetX", b.textOffsetX.toDouble())
                    put("textOffsetY", b.textOffsetY.toDouble())
                    put("scale", b.scale.toDouble())
                    put("flipX", b.flipX)
                    put("noAntialiasing", b.noAntialiasing)
                    put("sourceFormat", b.sourceFormat)
                    put("animationCount", b.animations.size)
                    put("frameCount", frameCount)
                    put("animations", animsArray)
                }
            } ?: JSONObject.NULL
            put(
                "dialogue",
                JSONObject().apply {
                    put("enabled", snap.dialogue.enabled)
                    put("skipAllowed", snap.dialogue.skipAllowed)
                    put("boxStyle", snap.dialogue.boxStyle)
                    put("sourceFormat", snap.dialogue.sourceFormat ?: JSONObject.NULL)
                    put("sourceName", snap.dialogue.sourceName ?: JSONObject.NULL)
                    put("activeAtStart", snap.dialogue.activeAtStart)
                    put("lines", dialogueLinesArray)
                    put("portraits", dialoguePortraitsArray)
                    put("bubble", bubbleObj)
                }
            )

            put(
                "videos",
                JSONObject().apply {
                    put("introEnabled", snap.videos.intro.enabled)
                    put("outroEnabled", snap.videos.outro.enabled)
                    put("clipCount", snap.videos.clips.size)
                }
            )

            val camerasArray = JSONArray()
            snap.stageCamera.resolvedCameras().forEach { slot ->
                camerasArray.put(
                    JSONObject().apply {
                        put("index", slot.index)
                        put("name", slot.name)
                        put("targetKind", slot.targetKind)
                    }
                )
            }
            put(
                "stageCamera",
                JSONObject().apply {
                    put("activeCameraIndex", snap.stageCamera.activeCameraIndex)
                    put("cameras", camerasArray)
                }
            )

            val entitiesArray = JSONArray()
            snap.stageEntities.forEach { ent ->
                entitiesArray.put(
                    JSONObject().apply {
                        put("id", ent.id)
                        put("displayName", ent.displayName)
                        put("role", ent.role)
                    }
                )
            }
            put("stageEntities", entitiesArray)
        }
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
        appendActivePopupPayloads(this, state, isCheckingUpdate)
    }.toString()
}

@Composable
fun StudioFlutterHost(
    state: StudioUiState,
    viewModel: StudioViewModel,
    activeRoute: String = "audio",
    isCheckingUpdate: Boolean = false,
    transparentBackground: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentState by rememberUpdatedState(state)
    val currentRoute by rememberUpdatedState(activeRoute)
    val currentIsCheckingUpdate by rememberUpdatedState(isCheckingUpdate)
    val currentViewModel by rememberUpdatedState(viewModel)

    val flutterEngine = remember(context.applicationContext) {
        getOrCreateStudioFlutterEngine(context.applicationContext)
    }
    val channel = remember(flutterEngine) {
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, STUDIO_CHANNEL_NAME)
    }
    val envelopeJson = remember(
        activeRoute,
        isCheckingUpdate,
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
        state.statusBanner,
        state.changelogDialogOpen,
        state.changelogMarkdown,
        state.countdownAssetsDialogOpen,
        state.characterIconsDialogOpen,
        state.arrowSkinDialogOpen,
        state.stagedArrowAtlasPngPath,
        state.stagedArrowAtlasXmlPath,
        state.stagedNoteSplashImagePath,
        state.stagedNoteSplashAtlasPath,
        state.stagedNoteSplashSpritemapPath,
        state.stagedNoteSplashConfigPath,
        state.stagedIconSheetImagePath,
        state.stagedIconSheetXmlPath,
        state.iconSheetSliceResult,
        state.isSlicingIconSheet,
        state.popupPreviews
    ) {
        buildStudioEnvelopeJson(state, activeRoute, isCheckingUpdate)
    }

    DisposableEffect(flutterEngine, channel) {
        channel.setMethodCallHandler { call, result ->
            val vm = currentViewModel
            val st = currentState
            when (call.method) {
                "getInitialSnapshot" -> {
                    result.success(buildStudioEnvelopeJson(st, currentRoute, currentIsCheckingUpdate))
                }
                // --- Hub / Inicio ---
                "updateProjectMeta" -> {
                    val name = call.argument<String>("name") ?: st.snapshot.name
                    val author = call.argument<String>("author") ?: st.snapshot.author
                    val downscroll = call.argument<Boolean>("downscroll") ?: st.snapshot.downscroll
                    val controlMode = call.argument<String>("controlMode") ?: st.snapshot.controlMode
                    val offsetMs = call.argument<Number>("audioOffsetMs")?.toDouble() ?: st.snapshot.audioOffsetMs
                    val scrollSpeed = call.argument<Number>("scrollSpeed")?.toDouble() ?: st.snapshot.chart.speed
                    vm.updateProjectMeta(name, author, downscroll, controlMode, offsetMs, scrollSpeed)
                    result.success(null)
                }
                "setPreferredRenderBackend" -> {
                    val key = call.argument<String>("backendKey") ?: RenderBackendKind.Gles3.key
                    vm.setPreferredRenderBackend(RenderBackendKind.fromKey(key))
                    result.success(null)
                }
                "openDevApiDialog" -> {
                    vm.setDevApiDialogOpen(true)
                    result.success(null)
                }
                "openArrowSkinDialog" -> {
                    vm.setArrowSkinDialogOpen(true)
                    result.success(null)
                }
                // --- Editor de Chart ---
                "importChart" -> {
                    vm.requestImport(ImportKind.Chart)
                    result.success(null)
                }
                "exportChartJson" -> {
                    vm.requestExportChartJson()
                    result.success(null)
                }
                "openChartDetailsDialog" -> {
                    vm.setChartDetailsDialogOpen(true)
                    result.success(null)
                }
                "openChartStepCueDialog" -> {
                    val globalStepIndex = call.argument<Number>("globalStepIndex")?.toInt()
                    vm.setActiveChartCueGlobalStep(globalStepIndex)
                    result.success(null)
                }
                "openVideosDialog" -> {
                    val initialTab = call.argument<Number>("initialTab")?.toInt() ?: 0
                    vm.setVideoCutscenesDialogOpen(true, initialTab)
                    result.success(null)
                }
                "openStageEventsScript" -> {
                    vm.openStageEventsScriptInStudio()
                    result.success(null)
                }
                "restoreDemoChart" -> {
                    vm.restoreDemoChart()
                    result.success(null)
                }
                "setChartBpm" -> {
                    val bpm = call.argument<Number>("bpm")?.toDouble() ?: st.snapshot.chart.bpm
                    vm.setChartBpm(bpm)
                    result.success(null)
                }
                "addChartSection" -> {
                    val mustHit = call.argument<Boolean>("mustHit") ?: true
                    vm.addChartSection(mustHit)
                    result.success(null)
                }
                "toggleSectionMustHit" -> {
                    val secIndex = call.argument<Number>("secIndex")?.toInt() ?: 0
                    vm.toggleSectionMustHit(secIndex)
                    result.success(null)
                }
                "setSectionCameraSlot" -> {
                    val secIndex = call.argument<Number>("secIndex")?.toInt() ?: 0
                    val cameraSlot = call.argument<Number>("cameraSlot")?.toInt()
                    vm.setSectionCameraSlot(secIndex, cameraSlot)
                    result.success(null)
                }
                "toggleChartNote" -> {
                    val secIndex = call.argument<Number>("secIndex")?.toInt() ?: 0
                    val stepInSec = call.argument<Number>("stepInSec")?.toInt() ?: 0
                    val col0To7 = call.argument<Number>("col0To7")?.toInt() ?: 0
                    val sustainSteps = call.argument<Number>("sustainSteps")?.toInt() ?: 0
                    val noteType = call.argument<String>("noteType") ?: "default"
                    vm.toggleChartNote(secIndex, stepInSec, col0To7, sustainSteps, noteType)
                    result.success(null)
                }
                "setAudioPreviewTransport" -> {
                    val play = call.argument<Boolean>("play") ?: false
                    val seekMs = call.argument<Number>("seekMs")?.toDouble() ?: -1.0
                    vm.setAudioPreviewTransport(play, seekMs)
                    result.success(null)
                }
                // --- Diálogos previos ---
                "setDialogueSettings" -> {
                    val enabled = call.argument<Boolean>("enabled") ?: false
                    val skipAllowed = call.argument<Boolean>("skipAllowed") ?: true
                    val boxStyle = call.argument<String>("boxStyle") ?: "normal"
                    vm.setDialogueSettings(enabled, skipAllowed, boxStyle)
                    result.success(null)
                }
                "upsertDialogueLine" -> {
                    val index = call.argument<Number>("index")?.toInt() ?: -1
                    val speaker = call.argument<String>("speaker") ?: ""
                    val displayName = call.argument<String>("displayName") ?: ""
                    val side = call.argument<String>("side") ?: "left"
                    val text = call.argument<String>("text") ?: ""
                    val expression = call.argument<String>("expression") ?: "normal"
                    val boxState = call.argument<String>("boxState") ?: "normal"
                    val speed = call.argument<Number>("speed")?.toFloat() ?: 0.045f
                    val sound = call.argument<String>("sound") ?: ""
                    val portraitEntityId = call.argument<String>("portraitEntityId") ?: ""
                    vm.upsertDialogueLine(
                        index, speaker, displayName, side, text, expression, boxState, speed, sound, portraitEntityId
                    )
                    result.success(null)
                }
                "removeDialogueLine" -> {
                    val index = call.argument<Number>("index")?.toInt() ?: 0
                    vm.removeDialogueLine(index)
                    result.success(null)
                }
                "moveDialogueLine" -> {
                    val fromIndex = call.argument<Number>("fromIndex")?.toInt() ?: 0
                    val toIndex = call.argument<Number>("toIndex")?.toInt() ?: 0
                    vm.moveDialogueLine(fromIndex, toIndex)
                    result.success(null)
                }
                "clearDialogue" -> {
                    vm.clearDialogue()
                    result.success(null)
                }
                "removeDialoguePortrait" -> {
                    val portraitId = call.argument<String>("portraitId") ?: ""
                    vm.removeDialoguePortrait(portraitId)
                    result.success(null)
                }
                "importDialogue" -> {
                    vm.requestImport(ImportKind.Dialogue)
                    result.success(null)
                }
                "exportDialogueJson" -> {
                    vm.requestExportDialogueJson()
                    result.success(null)
                }
                "importDialoguePortraitConfig" -> {
                    val portraitId = call.argument<String>("portraitId") ?: "dad"
                    vm.requestImport(ImportKind.DialoguePortraitConfig(portraitId))
                    result.success(null)
                }
                "importDialoguePortraitPng" -> {
                    val portraitId = call.argument<String>("portraitId") ?: "dad"
                    vm.requestImport(ImportKind.DialoguePortraitPng(portraitId))
                    result.success(null)
                }
                "importDialoguePortraitXml" -> {
                    val portraitId = call.argument<String>("portraitId") ?: "dad"
                    vm.requestImport(ImportKind.DialoguePortraitXml(portraitId))
                    result.success(null)
                }
                "importDialogueBubbleConfig" -> {
                    vm.requestImport(ImportKind.DialogueBubbleConfig)
                    result.success(null)
                }
                "importDialogueBubblePng" -> {
                    vm.requestImport(ImportKind.DialogueBubblePng)
                    result.success(null)
                }
                "importDialogueBubbleXml" -> {
                    vm.requestImport(ImportKind.DialogueBubbleXml)
                    result.success(null)
                }
                "clearDialogueBubble" -> {
                    vm.clearDialogueBubble()
                    result.success(null)
                }
                // --- Audio / Semanas / Escenas ---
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
                    val targetScreen = when (call.argument<String>("targetScreen")) {
                        "chart" -> StudioScreen.Chart
                        "audio" -> StudioScreen.Audio
                        "stage" -> StudioScreen.StageEditor
                        else -> null
                    }
                    vm.addWeekSong(title, copyStage, targetScreen)
                    result.success(null)
                }
                "selectWeekSong" -> {
                    val songIndex = call.argument<Number>("songIndex")?.toInt() ?: 0
                    val targetScreen = when (call.argument<String>("targetScreen")) {
                        "chart" -> StudioScreen.Chart
                        "audio" -> StudioScreen.Audio
                        "stage" -> StudioScreen.StageEditor
                        else -> null
                    }
                    vm.selectWeekSong(songIndex, targetScreen)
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
                    val target = when (screen) {
                        "hub" -> StudioScreen.Hub
                        "projects" -> StudioScreen.Projects
                        "chart" -> StudioScreen.Chart
                        "audio" -> StudioScreen.Audio
                        "sprite_lab" -> StudioScreen.SpriteLab
                        "stage" -> StudioScreen.StageEditor
                        "scripts" -> StudioScreen.ScriptStudio
                        else -> StudioScreen.Chart
                    }
                    vm.navigateTo(target)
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
                "dismissChangelogDialog" -> {
                    vm.dismissChangelogDialog()
                    result.success(null)
                }
                "checkForAppUpdatesNow" -> {
                    vm.checkForAppUpdates(manual = true)
                    result.success(null)
                }
                // --- Cuenta Regresiva (2 · 1 · ¡YA!) ---
                "importCountdownImage" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.requestImport(ImportKind.CountdownImage(slot))
                    result.success(null)
                }
                "importCountdownXml" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.requestImport(ImportKind.CountdownXml(slot))
                    result.success(null)
                }
                "importCountdownAudio" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.requestImport(ImportKind.CountdownAudio(slot))
                    result.success(null)
                }
                "clearCountdownSprite" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.clearCountdownSprite(slot)
                    result.success(null)
                }
                "clearCountdownAudio" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.clearCountdownAudio(slot)
                    result.success(null)
                }
                "previewCountdownAudio" -> {
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.previewCountdownAudio(slot)
                    result.success(null)
                }
                "restoreDefaultCountdownAssets" -> {
                    vm.restoreDefaultCountdownAssets()
                    result.success(null)
                }
                "dismissCountdownAssetsDialog" -> {
                    vm.setCountdownAssetsDialogOpen(false)
                    result.success(null)
                }
                // --- Íconos de Personajes y Barra de Vida ---
                "importHealthBarFile" -> {
                    vm.requestImport(ImportKind.HealthBarFile)
                    result.success(null)
                }
                "restoreDefaultHealthBar" -> {
                    vm.restoreDefaultHealthBarSvg()
                    result.success(null)
                }
                "setHealthBarColorOverrides" -> {
                    val oppHex = call.argument<String>("opponentHex") ?: ""
                    val plrHex = call.argument<String>("playerHex") ?: ""
                    vm.setHealthBarColorOverrides(oppHex, plrHex)
                    result.success(null)
                }
                "setEntityHealthBarColor" -> {
                    val entityId = call.argument<String>("entityId") ?: ""
                    val colorHex = call.argument<String>("colorHex") ?: ""
                    vm.setEntityHealthBarColor(entityId, colorHex)
                    result.success(null)
                }
                "importCharacterIconSlot" -> {
                    val entityId = call.argument<String>("entityId") ?: ""
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    vm.requestImport(ImportKind.CharacterIconSlot(entityId, slot))
                    result.success(null)
                }
                "clearCharacterIcons" -> {
                    val entityId = call.argument<String>("entityId") ?: ""
                    vm.clearCharacterIcons(entityId)
                    result.success(null)
                }
                "importIconSheetPng" -> {
                    vm.requestImport(ImportKind.IconSheetPng)
                    result.success(null)
                }
                "importIconSheetXml" -> {
                    vm.requestImport(ImportKind.IconSheetXml)
                    result.success(null)
                }
                "sliceIconSheet" -> {
                    val cols = call.argument<Number>("cols")?.toInt() ?: 0
                    val rows = call.argument<Number>("rows")?.toInt() ?: 0
                    vm.sliceIconSheet(cols, rows)
                    result.success(null)
                }
                "assignSlicedIcon" -> {
                    val entityId = call.argument<String>("entityId") ?: ""
                    val slot = call.argument<Number>("slot")?.toInt() ?: 0
                    val filePath = call.argument<String>("filePath") ?: ""
                    vm.assignSlicedIconToCharacterSlot(entityId, slot, filePath)
                    result.success(null)
                }
                "clearIconSheetState" -> {
                    vm.clearIconSheetState()
                    result.success(null)
                }
                "dismissCharacterIconsDialog" -> {
                    vm.clearIconSheetState()
                    vm.setCharacterIconsDialogOpen(false)
                    result.success(null)
                }
                // --- Skin de Flechas y Note Splashes ---
                "importArrowSvg" -> {
                    val direction = call.argument<Number>("direction")?.toInt() ?: 0
                    vm.requestImport(ImportKind.ArrowSvg(direction))
                    result.success(null)
                }
                "importArrowAtlasPng" -> {
                    vm.requestImport(ImportKind.ArrowAtlasPng)
                    result.success(null)
                }
                "importArrowAtlasXml" -> {
                    vm.requestImport(ImportKind.ArrowAtlasXml)
                    result.success(null)
                }
                "clearStagedArrowAtlas" -> {
                    vm.clearStagedArrowAtlas()
                    result.success(null)
                }
                "restoreDefaultArrowSvg" -> {
                    vm.restoreDefaultArrowSvg()
                    result.success(null)
                }
                "importNoteSplashImage" -> {
                    vm.requestImport(ImportKind.NoteSplashImage)
                    result.success(null)
                }
                "importNoteSplashAtlas" -> {
                    vm.requestImport(ImportKind.NoteSplashAtlas)
                    result.success(null)
                }
                "importNoteSplashSpritemap" -> {
                    vm.requestImport(ImportKind.NoteSplashSpritemap)
                    result.success(null)
                }
                "importNoteSplashConfig" -> {
                    vm.requestImport(ImportKind.NoteSplashConfig)
                    result.success(null)
                }
                "applyNoteSplashImport" -> {
                    vm.applyNoteSplashImport()
                    result.success(null)
                }
                "clearStagedNoteSplash" -> {
                    vm.clearStagedNoteSplash()
                    result.success(null)
                }
                "updateNoteSplashSettings" -> {
                    val enabled = call.argument<Boolean>("enabled") ?: st.snapshot.noteSplash.enabled
                    val fps = call.argument<Number>("fps")?.toFloat() ?: st.snapshot.noteSplash.fps
                    val scale = call.argument<Number>("scale")?.toFloat() ?: st.snapshot.noteSplash.scale
                    val alpha = call.argument<Number>("alpha")?.toFloat() ?: st.snapshot.noteSplash.alpha
                    val offsetX = call.argument<Number>("offsetX")?.toFloat() ?: st.snapshot.noteSplash.offsetX
                    val offsetY = call.argument<Number>("offsetY")?.toFloat() ?: st.snapshot.noteSplash.offsetY
                    val tintByLane = call.argument<Boolean>("tintByLane") ?: st.snapshot.noteSplash.tintByLane
                    val antialiasing = call.argument<Boolean>("antialiasing") ?: st.snapshot.noteSplash.antialiasing
                    vm.updateNoteSplashSettings(
                        enabled, fps, scale, alpha, offsetX, offsetY, tintByLane, antialiasing
                    )
                    result.success(null)
                }
                "clearNoteSplash" -> {
                    vm.clearNoteSplash()
                    result.success(null)
                }
                "dismissArrowSkinDialog" -> {
                    vm.clearStagedArrowAtlas()
                    vm.clearStagedNoteSplash()
                    vm.setArrowSkinDialogOpen(false)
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

    // Stream lock-free a 60 Hz del hilo reproductor hacia ChartScreen en Flutter cuando está visible
    LaunchedEffect(
        activeRoute,
        state.audioPreviewPlaying,
        state.chartSeekSyncNonce,
        state.snapshot.chart,
        channel
    ) {
        if (activeRoute != "chart") return@LaunchedEffect
        val initial = currentViewModel.readAudioPreviewStateFast()
        channel.invokeMethod(
            "pushChartPlayhead",
            mapOf(
                "posMs" to initial.posMs,
                "durationMs" to initial.durationMs,
                "isPlaying" to initial.isPlaying
            )
        )
        if (!state.audioPreviewPlaying) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { }
            val st = currentViewModel.readAudioPreviewStateFast()
            channel.invokeMethod(
                "pushChartPlayhead",
                mapOf(
                    "posMs" to st.posMs,
                    "durationMs" to st.durationMs,
                    "isPlaying" to st.isPlaying
                )
            )
            if (!st.isPlaying) {
                break
            }
        }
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
        factory = {
            flutterView.also { view ->
                view.setBackgroundColor(
                    if (transparentBackground) AndroidColor.TRANSPARENT else 0xFF0A0B10.toInt()
                )
            }
        },
        update = { view ->
            view.setBackgroundColor(
                if (transparentBackground) AndroidColor.TRANSPARENT else 0xFF0A0B10.toInt()
            )
        },
        modifier = modifier.fillMaxSize()
    )
}
