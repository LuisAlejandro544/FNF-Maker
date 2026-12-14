// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/StudioGameplayCoordinator.kt
// Propósito: Coordinador modular de `StudioViewModel` para el ciclo Compilar y Jugar:
// lanza `nativeHotCompileWithViewport` en `engineIoDispatcher` con el tamaño físico de
// pantalla para pre-escalado Lanczos3, ejecuta la fase independiente de Adaptador Acústico
// (`AndroidAudioDeviceProbe` + EBU R128/FFT/Biquad/Rubato en Rust), aplica exclusión mutua
// de bitmaps en RAM (editor vs gameplay), ejecuta pasos binarios `BFGP` v2 y restaura previews.

package com.funkyanvil.mobile.viewmodel

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import com.funkyanvil.mobile.AudioAdaptProgress
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.HotCompileProgress
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.NativeEngineBridge
import com.funkyanvil.mobile.StudioJsonParser
import com.funkyanvil.mobile.StudioScreen
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.audio.AndroidAudioDeviceProbe
import com.funkyanvil.mobile.gfx.RenderBackendKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections

internal class StudioGameplayCoordinator(
    private val app: Application,
    private val scope: CoroutineScope,
    private val engineIoDispatcher: CoroutineDispatcher,
    private val uiState: MutableStateFlow<StudioUiState>,
    private val gameplayFrameState: GameplayFrameState,
    private val bitmapLoader: StudioBitmapLoader
) {
    private val loadingEntityIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val recycleLock = Any()
    private val pendingRecycleQueue = ArrayDeque<Pair<Long, LoadedEntityBitmap>>()

    @Volatile
    private var sceneSwapInFlight: Boolean = false
    @Volatile
    private var lastAppliedSceneRevision: Int = 0

    fun startCompileAndPlay(wholeWeek: Boolean = false) {
        scope.launch(engineIoDispatcher) {
            clearRecycleState(recycleImmediately = true)
            NativeEngineBridge.nativeFlushSave()
            if (uiState.value.audioPreviewPlaying) {
                NativeEngineBridge.nativeToggleAudioPreview(false, 0.0)
            }
            val prepRaw = if (wholeWeek) {
                NativeEngineBridge.nativeStartWeekGameplay()
            } else {
                NativeEngineBridge.nativePrepareSingleSongGameplay()
            }
            val prepRes = StudioJsonParser.parseActionResult(prepRaw)
            val preppedSnap = prepRes.snapshot
            if (preppedSnap != null) {
                uiState.update { it.copy(snapshot = preppedSnap) }
            }
            compileAndEnterGameplay()
        }
    }

    fun advanceToNextWeekSong() {
        scope.launch(engineIoDispatcher) {
            val bitmapsToFree = uiState.value.compiledBitmaps.values.toList()
            val portraitBitmapsToFree = uiState.value.dialoguePortraitBitmaps.values.toList()
            val bubbleBitmapToFree = uiState.value.dialogueBubbleBitmap
            withContext(Dispatchers.Main) {
                gameplayFrameState.reset()
            }
            uiState.update {
                it.copy(
                    compiledBitmaps = emptyMap(),
                    compiledBitmapsByIndex = emptyList(),
                    dialoguePortraitBitmaps = emptyMap(),
                    dialogueBubbleBitmap = null
                )
            }
            clearRecycleState(recycleImmediately = true)
            for (bmp in bitmapsToFree) {
                recycleLoadedEntityBitmap(bmp)
            }
            for (bmp in portraitBitmapsToFree) {
                recycleLoadedEntityBitmap(bmp)
            }
            bubbleBitmapToFree?.let { recycleLoadedEntityBitmap(it) }

            val advRaw = NativeEngineBridge.nativeAdvanceWeekNextSong()
            val advRes = StudioJsonParser.parseActionResult(advRaw)
            if (!advRes.ok) {
                val fallbackSnap = advRes.snapshot ?: uiState.value.snapshot
                uiState.update {
                    it.copy(
                        currentScreen = StudioScreen.Audio,
                        snapshot = fallbackSnap,
                        statusBanner = advRes.message.ifBlank { "Semana completada" },
                        statusIsError = false
                    )
                }
                return@launch
            }
            advRes.snapshot?.let { nextSnap ->
                uiState.update { it.copy(snapshot = nextSnap) }
            }
            compileAndEnterGameplay()
        }
    }

    private suspend fun compileAndEnterGameplay() {
        lastAppliedSceneRevision = 0
        sceneSwapInFlight = false
        uiState.update {
            it.copy(
                currentScreen = StudioScreen.HotCompile,
                audioPreviewPlaying = false,
                isBusy = true,
                hotCompileProgress = HotCompileProgress(
                    active = true,
                    progress = 0.02f,
                    phase = "Preparando el escenario...",
                    detail = "Revisando personajes y archivos guardados"
                ),
                statusBanner = null,
                // Liberar bitmaps del editor antes de cargar los bitmaps compilados de partida
                entityBitmaps = emptyMap(),
                dialoguePortraitBitmaps = emptyMap(),
                dialogueBubbleBitmap = null,
                compiledBitmaps = emptyMap(),
                compiledBitmapsByIndex = emptyList()
            )
        }

        bitmapLoader.evictRegionCache()
            val tier = uiState.value.selectedTier
            val dm = app.resources.displayMetrics
            val viewportW = maxOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(1280)
            val viewportH = minOf(dm.widthPixels, dm.heightPixels).coerceAtLeast(720)

            // Sondeo real no bloqueante sobre `Dispatchers.IO` (nunca usa `engineIoDispatcher` ni `SESSION`)
            val progressPoller = scope.launch(Dispatchers.IO) {
                while (isActive) {
                    val live = StudioJsonParser.parseHotCompileProgress(
                        NativeEngineBridge.nativeGetHotCompileProgress()
                    )
                    if (live.active || live.progress > 0f) {
                        uiState.update { st ->
                            val clampedPct = maxOf(st.hotCompileProgress.progress, live.progress)
                            st.copy(
                                hotCompileProgress = live.copy(progress = clampedPct)
                            )
                        }
                    }
                    delay(65L)
                }
            }

            val compileRaw = try {
                NativeEngineBridge.nativeHotCompileWithViewport(tier.code, viewportW, viewportH)
            } finally {
                progressPoller.cancel()
            }

            val compileRes = StudioJsonParser.parseActionResult(compileRaw)
            var snap = compileRes.snapshot ?: uiState.value.snapshot

            // Fase independiente: sondeo exacto de salida AAudio + Bluetooth sync + Adaptador Acústico
            val aaudioDeviceId = NativeEngineBridge.nativeGetAAudioDeviceId()
            val deviceProbeJson = AndroidAudioDeviceProbe.probeDeviceJson(app, aaudioDeviceId)

            if (snap.audioAdaptEnabled) {
                uiState.update {
                    it.copy(
                        currentScreen = StudioScreen.AudioAdapt,
                        snapshot = snap,
                        hotCompileProgress = HotCompileProgress(
                            active = false,
                            progress = 1.0f,
                            phase = "Escenario listo",
                            detail = "Pasando a calibrar el sonido"
                        ),
                        audioAdaptProgress = AudioAdaptProgress(
                            active = true,
                            progress = 0.04f,
                            phase = "Detectando salida de audio...",
                            detail = "Comprobando altavoces o audífonos conectados"
                        )
                    )
                }

                val adaptPoller = scope.launch(Dispatchers.IO) {
                    while (isActive) {
                        val live = StudioJsonParser.parseAudioAdaptProgress(
                            NativeEngineBridge.nativeGetAudioAdaptProgress()
                        )
                        if (live.active || live.progress > 0f) {
                            uiState.update { st ->
                                val clampedPct = maxOf(st.audioAdaptProgress.progress, live.progress)
                                st.copy(
                                    audioAdaptProgress = live.copy(progress = clampedPct)
                                )
                            }
                        }
                        delay(55L)
                    }
                }

                val adaptRaw = try {
                    NativeEngineBridge.nativeAdaptAudioForDevice(deviceProbeJson)
                } finally {
                    adaptPoller.cancel()
                }

                val adaptRes = StudioJsonParser.parseActionResult(adaptRaw)
                snap = adaptRes.snapshot ?: snap
                val report = snap.lastAudioAdaptReport
                uiState.update {
                    it.copy(
                        snapshot = snap,
                        audioAdaptProgress = AudioAdaptProgress(
                            active = true,
                            progress = maxOf(it.audioAdaptProgress.progress, 0.90f),
                            phase = if (report?.cacheReused == true) {
                                "Sonido listo al instante"
                            } else {
                                "Audio calibrado para ${report?.device?.routeLabel ?: "tu teléfono"}"
                            },
                            detail = report?.dspPlan?.adaptationSummary
                                ?: "Decodificando personajes y escenario..."
                        )
                    )
                }
            } else {
                // Aunque DSP esté desactivado, conservar sondeo de ruta AAudio para compensación de latencia Bluetooth
                val bypassRaw = NativeEngineBridge.nativeAdaptAudioForDevice(deviceProbeJson)
                snap = StudioJsonParser.parseActionResult(bypassRaw).snapshot ?: snap
                uiState.update {
                    it.copy(
                        snapshot = snap,
                        hotCompileProgress = HotCompileProgress(
                            active = true,
                            progress = maxOf(it.hotCompileProgress.progress, 0.90f),
                            phase = "Cargando personajes en pantalla...",
                            detail = "Decodificando elementos visibles de la escena"
                        )
                    )
                }
            }

            fun updateFinalLoadProgress(targetPct: Float, phase: String, detail: String) {
                uiState.update { st ->
                    if (snap.audioAdaptEnabled) {
                        val clamped = maxOf(st.audioAdaptProgress.progress, targetPct.coerceIn(0.90f, 1.0f))
                        st.copy(
                            audioAdaptProgress = st.audioAdaptProgress.copy(
                                active = clamped < 0.999f,
                                progress = clamped,
                                phase = phase,
                                detail = detail
                            )
                        )
                    } else {
                        val clamped = maxOf(st.hotCompileProgress.progress, targetPct.coerceIn(0.90f, 1.0f))
                        st.copy(
                            hotCompileProgress = HotCompileProgress(
                                active = clamped < 0.999f,
                                progress = clamped,
                                phase = phase,
                                detail = detail
                            )
                        )
                    }
                }
            }

            val repackedIds = snap.lastCompileReport?.repackedEntityIds?.toSet() ?: emptySet()
            val compiledMap = bitmapLoader.loadCompiledEntityBitmaps(
                compiledPaths = snap.lastCompileReport?.compiledTexturePaths ?: emptyMap(),
                entities = snap.stageEntities,
                tier = tier,
                onlyInitiallyVisible = true,
                repackedEntityIds = repackedIds,
                compiledPages = snap.lastCompileReport?.compiledTexturePages ?: emptyMap(),
                texturePixelFormats = snap.lastCompileReport?.texturePixelFormats ?: emptyMap(),
                onEntityDecoded = { done, total, entityName ->
                    val frac = if (total > 0) done.toFloat() / total.toFloat() else 1f
                    val pct = 0.90f + 0.05f * frac
                    updateFinalLoadProgress(
                        targetPct = pct,
                        phase = "Decodificando personajes ($done/$total)...",
                        detail = "Cargando $entityName en memoria"
                    )
                }
            )

            updateFinalLoadProgress(
                targetPct = 0.96f,
                phase = "Preparando flechas y HUD...",
                detail = "Cargando notas, receptores, barra de vida y calificaciones"
            )
            val arrows = bitmapLoader.loadArrowBitmaps()
            val receptors = bitmapLoader.loadReceptorBitmaps()
            val hurtX = bitmapLoader.loadHurtArrowXBitmap()
            val hudAssets = bitmapLoader.loadHudSvgAssets()
            val compiledHealthBarBmp = snap.lastCompileReport?.compiledHealthBarPath
                ?.let { bitmapLoader.loadHealthBarBitmap(it) }
                ?: hudAssets.healthBar
            val customSplashBmp = bitmapLoader.loadCustomSplashBitmap(
                splash = snap.noteSplash,
                tier = tier,
                compiledSplashPath = snap.lastCompileReport?.compiledSplashPath
            )

            updateFinalLoadProgress(
                targetPct = 0.978f,
                phase = "Cargando íconos y cuenta regresiva...",
                detail = "Preparando íconos de personaje y 2 · 1 · ¡YA!"
            )
            val loadedIcons = bitmapLoader.loadEntityIcons(
                entities = snap.stageEntities,
                compiledNormalPaths = snap.lastCompileReport?.compiledIconNormalPaths ?: emptyMap(),
                compiledLosingPaths = snap.lastCompileReport?.compiledIconLosingPaths ?: emptyMap(),
                compiledWinningPaths = snap.lastCompileReport?.compiledIconWinningPaths ?: emptyMap()
            )
            val cdBmps = bitmapLoader.loadCountdownBitmaps(
                slots = snap.countdownSlots,
                tier = tier,
                compiledPaths = snap.lastCompileReport?.compiledCountdownPaths ?: emptyMap()
            )
            val portraitBmps = if (snap.dialogue.activeAtStart && snap.dialogue.portraits.isNotEmpty()) {
                bitmapLoader.loadDialoguePortraitBitmaps(snap.dialogue.portraits, tier)
            } else {
                emptyMap()
            }
            val bubbleBmp = if (snap.dialogue.activeAtStart && snap.dialogue.bubble != null) {
                bitmapLoader.loadDialogueBubbleBitmap(snap.dialogue.bubble, tier)
            } else {
                null
            }

            updateFinalLoadProgress(
                targetPct = 0.99f,
                phase = "Sincronizando música y eventos...",
                detail = "Iniciando simulación y reloj de audio"
            )

            NativeEngineBridge.nativeStartGameplay()
            val stNow = uiState.value
            val gpDebugRaw = NativeEngineBridge.nativeSetGameplayDebug(
                stNow.debugBotplay,
                stNow.debugPracticeMode
            )
            val effectiveStartBackend = stNow.gfxCapabilities.resolveEffectiveBackend(
                RenderBackendKind.fromKey(snap.preferredRenderBackend)
            )
            val useGlesAtStart = effectiveStartBackend != RenderBackendKind.Canvas2d
            val gpRaw = if (useGlesAtStart) {
                NativeEngineBridge.nativeSetGameplayPaused(true)
            } else {
                gpDebugRaw
            }
            val gpStep = StudioJsonParser.parseGameplayStep(gpRaw)
            val compiledByIndex = gpStep.entities.map { compiledMap[it.id] }

            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(gpStep)
            }

            updateFinalLoadProgress(
                targetPct = 1.0f,
                phase = "¡Todo listo!",
                detail = "Entrando al escenario..."
            )
            delay(if (snap.audioAdaptEnabled && snap.lastAudioAdaptReport?.bypassed == false) 220L else 120L)

            uiState.update {
                it.copy(
                    isBusy = false,
                    hotCompileProgress = HotCompileProgress(
                        active = false,
                        progress = 1.0f,
                        phase = "¡Todo listo!",
                        detail = "Entrando al escenario..."
                    ),
                    audioAdaptProgress = it.audioAdaptProgress.copy(
                        active = false,
                        progress = 1.0f
                    ),
                    snapshot = snap,
                    compiledBitmaps = compiledMap,
                    compiledBitmapsByIndex = compiledByIndex,
                    arrowBitmaps = arrows,
                    receptorBitmaps = receptors,
                    hurtArrowXBitmap = hurtX,
                    healthBarBitmap = compiledHealthBarBmp,
                    ratingBitmaps = hudAssets.ratings,
                    noteSplashBitmap = hudAssets.noteSplash,
                    customSplashBitmap = customSplashBmp,
                    countdownBitmaps = cdBmps,
                    defaultPlayerNormalIcon = hudAssets.playerNormal,
                    defaultPlayerLosingIcon = hudAssets.playerLosing,
                    defaultOpponentNormalIcon = hudAssets.opponentNormal,
                    defaultOpponentLosingIcon = hudAssets.opponentLosing,
                    entityNormalIcons = loadedIcons.normal,
                    entityLosingIcons = loadedIcons.losing,
                    entityWinningIcons = loadedIcons.winning,
                    dialoguePortraitBitmaps = portraitBmps,
                    dialogueBubbleBitmap = bubbleBmp,
                    currentScreen = StudioScreen.Gameplay
                )
            }
    }

    suspend fun stepGameplayFrame(dtSec: Float, pressedMask: Int, justPressedMask: Int) {
        val written = withContext(engineIoDispatcher) {
            var res = NativeEngineBridge.nativeStepGameplayBinary(
                dtSec,
                pressedMask,
                justPressedMask,
                gameplayFrameState.directBuffer
            )
            if (res < 0) {
                val needed = -res
                if (needed in 1..(16 * 1024 * 1024)) {
                    gameplayFrameState.ensureDirectCapacity(needed)
                    res = NativeEngineBridge.nativeStepGameplayBinary(
                        dtSec,
                        pressedMask,
                        justPressedMask,
                        gameplayFrameState.directBuffer
                    )
                }
            }
            res
        }
        if (written > 0) {
            val sceneChanged = gameplayFrameState.decodeFromDirectBuffer(written)
            if (sceneChanged) {
                triggerGameplaySceneHotSwap()
            } else if (!sceneSwapInFlight) {
                reconcileLazyBitmaps()
            }
        }
    }

    private fun triggerGameplaySceneHotSwap() {
        if (sceneSwapInFlight) return
        sceneSwapInFlight = true
        scope.launch(engineIoDispatcher) {
            try {
                val rawSceneJson = NativeEngineBridge.nativeGetGameplayActiveSceneJson()
                val sceneSnap = StudioJsonParser.parseGameplayActiveSceneSnapshot(rawSceneJson)
                    ?: return@launch
                if (sceneSnap.sceneRevision == lastAppliedSceneRevision && sceneSnap.sceneRevision != 0) {
                    return@launch
                }
                lastAppliedSceneRevision = sceneSnap.sceneRevision
                val tier = uiState.value.selectedTier

                val nextCompiledMap = withContext(Dispatchers.IO) {
                    bitmapLoader.loadCompiledEntityBitmaps(
                        compiledPaths = sceneSnap.compiledTexturePaths,
                        entities = sceneSnap.entities,
                        tier = tier,
                        onlyInitiallyVisible = true,
                        compiledPages = sceneSnap.compiledTexturePages,
                        texturePixelFormats = sceneSnap.texturePixelFormats
                    )
                }
                val loadedIcons = withContext(Dispatchers.IO) {
                    bitmapLoader.loadEntityIcons(
                        entities = sceneSnap.entities,
                        compiledNormalPaths = sceneSnap.compiledIconNormalPaths,
                        compiledLosingPaths = sceneSnap.compiledIconLosingPaths,
                        compiledWinningPaths = sceneSnap.compiledIconWinningPaths
                    )
                }

                if (!gameplayFrameState.active) {
                    nextCompiledMap.values.forEach { recycleLoadedEntityBitmap(it) }
                    return@launch
                }

                val entityIds = sceneSnap.entities.map { it.id }
                val nextByIndex = entityIds.map { nextCompiledMap[it] }
                val previousCompiled = uiState.value.compiledBitmaps

                withContext(Dispatchers.Main) {
                    gameplayFrameState.updateActiveSceneMetadata(
                        entityIds = entityIds,
                        activeSceneIndex = sceneSnap.activeSceneIndex,
                        activeSceneName = sceneSnap.activeSceneName,
                        sceneRevision = sceneSnap.sceneRevision
                    )
                }

                val dropTick = gameplayFrameState.drawTick
                val nextValueSet = nextCompiledMap.values.toSet()
                synchronized(recycleLock) {
                    for (oldBmp in previousCompiled.values) {
                        if (oldBmp !in nextValueSet) {
                            pendingRecycleQueue.addLast(dropTick to oldBmp)
                        }
                    }
                }

                uiState.update { prev ->
                    val updatedReport = prev.snapshot.lastCompileReport?.copy(
                        compiledTexturePaths = sceneSnap.compiledTexturePaths,
                        compiledTexturePages = sceneSnap.compiledTexturePages,
                        texturePixelFormats = sceneSnap.texturePixelFormats,
                        compiledIconNormalPaths = sceneSnap.compiledIconNormalPaths,
                        compiledIconLosingPaths = sceneSnap.compiledIconLosingPaths,
                        compiledIconWinningPaths = sceneSnap.compiledIconWinningPaths
                    )
                    prev.copy(
                        snapshot = prev.snapshot.copy(
                            activeSceneIndex = sceneSnap.activeSceneIndex,
                            stageEntities = sceneSnap.entities,
                            lastCompileReport = updatedReport
                        ),
                        compiledBitmaps = nextCompiledMap,
                        compiledBitmapsByIndex = nextByIndex,
                        entityNormalIcons = loadedIcons.normal,
                        entityLosingIcons = loadedIcons.losing,
                        entityWinningIcons = loadedIcons.winning
                    )
                }
            } finally {
                sceneSwapInFlight = false
            }
        }
    }

    private fun reconcileLazyBitmaps() {
        val ids = gameplayFrameState.entityIdsByIndex
        if (ids.isEmpty()) return

        val st = uiState.value
        val currentMap = st.compiledBitmaps
        val count = minOf(gameplayFrameState.entityCount, ids.size)
        var retiredMap: LinkedHashMap<String, LoadedEntityBitmap>? = null

        for (i in 0 until count) {
            val entId = ids[i]
            val ent = gameplayFrameState.entitiesPool[i]
            val existing = currentMap[entId]

            if (ent.retired && existing != null) {
                if (retiredMap == null) {
                    retiredMap = LinkedHashMap(currentMap)
                }
                retiredMap.remove(entId)
                synchronized(recycleLock) {
                    pendingRecycleQueue.addLast(gameplayFrameState.drawTick to existing)
                }
            } else if (ent.preloadRequested && !ent.retired && existing == null && loadingEntityIds.add(entId)) {
                val compiledPaths = st.snapshot.lastCompileReport?.compiledTexturePaths ?: emptyMap()
                val compiledPages = st.snapshot.lastCompileReport?.compiledTexturePages ?: emptyMap()
                val pixelFormats = st.snapshot.lastCompileReport?.texturePixelFormats ?: emptyMap()
                val repackedIds = st.snapshot.lastCompileReport?.repackedEntityIds?.toSet() ?: emptySet()
                val stageEntities = st.snapshot.stageEntities
                val tier = st.selectedTier
                scope.launch(Dispatchers.IO) {
                    try {
                        val decoded = bitmapLoader.decodeSingleCompiledEntityBitmap(
                            entityId = entId,
                            compiledPaths = compiledPaths,
                            entities = stageEntities,
                            tier = tier,
                            repackedEntityIds = repackedIds,
                            compiledPages = compiledPages,
                            texturePixelFormats = pixelFormats
                        )
                        if (decoded != null && gameplayFrameState.active) {
                            var droppedEarly = false
                            uiState.update { prev ->
                                val idxNow = gameplayFrameState.entityIdsByIndex.indexOf(entId)
                                val stillRetired = idxNow >= 0 &&
                                    idxNow < gameplayFrameState.entityCount &&
                                    gameplayFrameState.entitiesPool[idxNow].retired
                                if (stillRetired || !gameplayFrameState.active) {
                                    droppedEarly = true
                                    prev
                                } else {
                                    val nextMap = LinkedHashMap(prev.compiledBitmaps).apply {
                                        put(entId, decoded)
                                    }
                                    val nextByIdx = gameplayFrameState.entityIdsByIndex.map { nextMap[it] }
                                    prev.copy(
                                        compiledBitmaps = nextMap,
                                        compiledBitmapsByIndex = nextByIdx
                                    )
                                }
                            }
                            if (droppedEarly) {
                                recycleLoadedEntityBitmap(decoded)
                            }
                        } else if (decoded != null) {
                            recycleLoadedEntityBitmap(decoded)
                        }
                    } finally {
                        loadingEntityIds.remove(entId)
                    }
                }
            }
        }

        if (retiredMap != null) {
            val finalizedMap = retiredMap
            val finalizedByIdx = ids.map { finalizedMap[it] }
            uiState.update { prev ->
                prev.copy(
                    compiledBitmaps = finalizedMap,
                    compiledBitmapsByIndex = finalizedByIdx
                )
            }
        }

        drainSafeRecycles(gameplayFrameState.drawTick)
    }

    private fun drainSafeRecycles(currentTick: Long) {
        synchronized(recycleLock) {
            while (pendingRecycleQueue.isNotEmpty()) {
                val (dropTick, bmp) = pendingRecycleQueue.first()
                if (currentTick - dropTick < 3L) {
                    break
                }
                pendingRecycleQueue.removeFirst()
                recycleLoadedEntityBitmap(bmp)
            }
        }
    }

    private fun clearRecycleState(recycleImmediately: Boolean) {
        loadingEntityIds.clear()
        synchronized(recycleLock) {
            while (pendingRecycleQueue.isNotEmpty()) {
                val (_, bmp) = pendingRecycleQueue.removeFirst()
                if (recycleImmediately) {
                    recycleLoadedEntityBitmap(bmp)
                }
            }
        }
    }

    private fun recycleLoadedEntityBitmap(loaded: LoadedEntityBitmap) {
        val ab = loaded.bitmap.asAndroidBitmap()
        if (!ab.isRecycled) {
            ab.recycle()
        }
        for (extra in loaded.extraPages) {
            recycleLoadedEntityBitmap(extra)
        }
    }

    fun setGameplayPaused(paused: Boolean) {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeSetGameplayPaused(paused)
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun restartGameplay() {
        scope.launch(engineIoDispatcher) {
            clearRecycleState(recycleImmediately = true)
            val st = uiState.value
            val compiledPaths = st.snapshot.lastCompileReport?.compiledTexturePaths ?: emptyMap()
            val compiledPages = st.snapshot.lastCompileReport?.compiledTexturePages ?: emptyMap()
            val pixelFormats = st.snapshot.lastCompileReport?.texturePixelFormats ?: emptyMap()
            val repackedIds = st.snapshot.lastCompileReport?.repackedEntityIds?.toSet() ?: emptySet()
            val tier = st.selectedTier

            // Re-decodificar desde `compiled_cache/*.webp` cualquier sprite inicial que haya sido reciclado en el intento anterior
            val restoredMap = LinkedHashMap(st.compiledBitmaps)
            withContext(Dispatchers.IO) {
                for (ent in st.snapshot.stageEntities) {
                    if (ent.visible && ent.opacity > 0.005f && !restoredMap.containsKey(ent.id)) {
                        bitmapLoader.decodeSingleCompiledEntityBitmap(
                            entityId = ent.id,
                            compiledPaths = compiledPaths,
                            entities = st.snapshot.stageEntities,
                            tier = tier,
                            repackedEntityIds = repackedIds,
                            compiledPages = compiledPages,
                            texturePixelFormats = pixelFormats
                        )?.let { decoded ->
                            restoredMap[ent.id] = decoded
                        }
                    }
                }
            }

            val portraitBmps = if (st.dialoguePortraitBitmaps.isEmpty() && st.snapshot.dialogue.activeAtStart && st.snapshot.dialogue.portraits.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    bitmapLoader.loadDialoguePortraitBitmaps(st.snapshot.dialogue.portraits, tier)
                }
            } else {
                st.dialoguePortraitBitmaps
            }
            val bubbleBmp = if (st.dialogueBubbleBitmap == null && st.snapshot.dialogue.activeAtStart && st.snapshot.dialogue.bubble != null) {
                withContext(Dispatchers.IO) {
                    bitmapLoader.loadDialogueBubbleBitmap(st.snapshot.dialogue.bubble, tier)
                }
            } else {
                st.dialogueBubbleBitmap
            }

            NativeEngineBridge.nativeRestartGameplay()
            val gpRaw = NativeEngineBridge.nativeSetGameplayDebug(
                st.debugBotplay,
                st.debugPracticeMode
            )
            val gpStep = StudioJsonParser.parseGameplayStep(gpRaw)
            val compiledByIndex = gpStep.entities.map { restoredMap[it.id] }
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(gpStep)
            }
            uiState.update {
                it.copy(
                    compiledBitmaps = restoredMap,
                    compiledBitmapsByIndex = compiledByIndex,
                    dialoguePortraitBitmaps = portraitBmps,
                    dialogueBubbleBitmap = bubbleBmp
                )
            }
        }
    }

    fun triggerGameOver() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeTriggerGameOver()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun confirmGameOverRetry() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeConfirmGameOverRetry()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun advanceDialogue() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeAdvanceDialogue()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun skipDialogue() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeSkipDialogue()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun finishActiveVideo() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeFinishActiveVideo()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun skipActiveVideo() {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeSkipActiveVideo()
            val step = StudioJsonParser.parseGameplayStep(raw)
            withContext(Dispatchers.Main) {
                gameplayFrameState.seedFromJsonStep(step)
            }
        }
    }

    fun setGameplayDebugOptions(
        showRam: Boolean,
        showTelemetry: Boolean,
        botplay: Boolean,
        practiceMode: Boolean,
        hideHud: Boolean
    ) {
        val engineChanged = uiState.value.debugBotplay != botplay ||
            uiState.value.debugPracticeMode != practiceMode
        uiState.update {
            it.copy(
                debugShowRam = showRam,
                debugShowTelemetry = showTelemetry,
                debugBotplay = botplay,
                debugPracticeMode = practiceMode,
                debugHideHud = hideHud
            )
        }
        if (engineChanged && uiState.value.currentScreen == StudioScreen.Gameplay) {
            scope.launch(engineIoDispatcher) {
                val raw = NativeEngineBridge.nativeSetGameplayDebug(botplay, practiceMode)
                val step = StudioJsonParser.parseGameplayStep(raw)
                withContext(Dispatchers.Main) {
                    gameplayFrameState.seedFromJsonStep(step)
                }
            }
        }
    }

    fun stopGameplayAndNavigate(target: StudioScreen) {
        scope.launch(engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeStopGameplay()
            val res = StudioJsonParser.parseActionResult(raw)
            val nextSnap = res.snapshot ?: uiState.value.snapshot
            val bitmapsToFree = uiState.value.compiledBitmaps.values.toList()
            val portraitBitmapsToFree = uiState.value.dialoguePortraitBitmaps.values.toList()
            val bubbleBitmapToFree = uiState.value.dialogueBubbleBitmap
            withContext(Dispatchers.Main) {
                gameplayFrameState.reset()
            }
            // Liberar primero referencias en Compose UI antes de reciclar los bitmaps
            uiState.update {
                it.copy(
                    compiledBitmaps = emptyMap(),
                    compiledBitmapsByIndex = emptyList(),
                    dialoguePortraitBitmaps = emptyMap(),
                    dialogueBubbleBitmap = null
                )
            }
            clearRecycleState(recycleImmediately = true)
            for (bmp in bitmapsToFree) {
                recycleLoadedEntityBitmap(bmp)
            }
            for (bmp in portraitBitmapsToFree) {
                recycleLoadedEntityBitmap(bmp)
            }
            bubbleBitmapToFree?.let { recycleLoadedEntityBitmap(it) }
            val restoredEditorBitmaps = bitmapLoader.loadEditorEntityBitmaps(
                nextSnap.stageEntities,
                uiState.value.selectedTier
            )
            val restoredCountdownBitmaps = bitmapLoader.loadCountdownBitmaps(
                nextSnap.countdownSlots,
                uiState.value.selectedTier
            )
            val restoredSplashBitmap = bitmapLoader.loadCustomSplashBitmap(
                nextSnap.noteSplash,
                uiState.value.selectedTier
            )
            val restoredHealthBarBitmap = bitmapLoader.loadHealthBarBitmap()
            uiState.update {
                it.copy(
                    currentScreen = target,
                    snapshot = nextSnap,
                    entityBitmaps = restoredEditorBitmaps,
                    countdownBitmaps = restoredCountdownBitmaps,
                    customSplashBitmap = restoredSplashBitmap,
                    healthBarBitmap = restoredHealthBarBitmap
                )
            }
        }
    }
}
