// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/flutter/StudioFlutterHost.kt
// Propósito: Host nativo Add-to-App que embebe el módulo Flutter 3.50 / Dart 3.14 (`/flutter_ui`)
// dentro de la vista Compose de `MainActivity` mediante `FlutterView(FlutterTextureView)` y
// `FlutterEngineCache`, conectando el canal `MethodChannel("com.funkyanvil.mobile/studio")`
// con `StudioViewModel` para Audio, Semanas y Escenas por Canción.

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
import com.funkyanvil.mobile.ImportKind
import com.funkyanvil.mobile.StudioScreen
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.StudioViewModel
import io.flutter.embedding.android.FlutterTextureView
import io.flutter.embedding.android.FlutterView
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.FlutterEngineCache
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.plugin.common.MethodChannel
import org.json.JSONArray
import org.json.JSONObject

private const val FLUTTER_ENGINE_ID = "funkyanvil_studio_engine"
private const val STUDIO_CHANNEL_NAME = "com.funkyanvil.mobile/studio"

private fun getOrCreateStudioFlutterEngine(appContext: Context): FlutterEngine {
    val cache = FlutterEngineCache.getInstance()
    cache.get(FLUTTER_ENGINE_ID)?.let { return it }
    val engine = FlutterEngine(appContext.applicationContext)
    engine.dartExecutor.executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault())
    cache.put(FLUTTER_ENGINE_ID, engine)
    return engine
}

private fun buildStudioEnvelopeJson(state: StudioUiState): String {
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
        put("snapshot", snapshotObj)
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentState by rememberUpdatedState(state)
    val currentViewModel by rememberUpdatedState(viewModel)

    val flutterEngine = remember(context.applicationContext) {
        getOrCreateStudioFlutterEngine(context.applicationContext)
    }
    val channel = remember(flutterEngine) {
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, STUDIO_CHANNEL_NAME)
    }
    val envelopeJson = remember(
        state.snapshot.id,
        state.snapshot.name,
        state.snapshot.weekName,
        state.snapshot.activeSongIndex,
        state.snapshot.activeSceneIndex,
        state.snapshot.audioAdaptEnabled,
        state.snapshot.songs,
        state.snapshot.scenes,
        state.snapshot.audioTracks,
        state.audioPreviewPlaying,
        state.statusBanner
    ) {
        buildStudioEnvelopeJson(state)
    }

    DisposableEffect(flutterEngine, channel) {
        channel.setMethodCallHandler { call, result ->
            val vm = currentViewModel
            val st = currentState
            when (call.method) {
                "getInitialSnapshot" -> {
                    result.success(buildStudioEnvelopeJson(st))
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
        FlutterView(context, FlutterTextureView(context)).apply {
            attachToFlutterEngine(flutterEngine)
        }
    }

    DisposableEffect(flutterView) {
        onDispose {
            flutterView.detachFromFlutterEngine()
        }
    }

    AndroidView(
        factory = { flutterView },
        modifier = modifier.fillMaxSize()
    )
}
