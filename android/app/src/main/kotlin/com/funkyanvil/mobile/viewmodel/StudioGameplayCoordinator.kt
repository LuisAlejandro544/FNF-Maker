// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/StudioGameplayCoordinator.kt
// Propósito: Coordinador modular de `StudioViewModel` para el ciclo Compilar y Jugar:
// lanza `nativeHotCompileWithViewport` en `engineIoDispatcher` con el tamaño físico de
// pantalla para pre-escalado Lanczos3, ejecuta la fase independiente de Adaptador Acústico
// (`AndroidAudioDeviceProbe` + EBU R128/FFT/Biquad/Rubato en Rust), aplica exclusión mutua
// de bitmaps en RAM (editor vs gameplay), ejecuta pasos binarios `BFGP` v2, precarga sub-escenas
// (`SongStageScene`) en `Dispatchers.IO` con caché LRU acotado por RAM y restaura previews.

package com.funkyanvil.mobile.viewmodel

import android.app.Application
import androidx.compose.ui.graphics.asAndroidBitmap
import com.funkyanvil.mobile.AudioAdaptProgress
import com.funkyanvil.mobile.DeviceTier
import com.funkyanvil.mobile.GameplayActiveSceneSnapshot
import com.funkyanvil.mobile.GameplayFrameState
import com.funkyanvil.mobile.HotCompileProgress
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.NativeEngineBridge
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.StudioJsonParser
import com.funkyanvil.mobile.StudioScreen
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.audio.AndroidAudioDeviceProbe
import com.funkyanvil.mobile.gfx.RenderBackendKind
import kotlinx.coroutines.CompletableDeferred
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
import java.util.IdentityHashMap

internal class StudioGameplayCoordinator(
    private val app: Application,
    private val scope: CoroutineScope,
    private val engineIoDispatcher: CoroutineDispatcher,
    private val uiState: MutableStateFlow<StudioUiState>,
    private val gameplayFrameState: GameplayFrameState,
    private val bitmapLoader: StudioBitmapLoader
) {
    private data class PreloadedSceneBundle(
        val sceneSnap: GameplayActiveSceneSnapshot,
        val entityBitmaps: Map<String, LoadedEntityBitmap>,
        val icons: LoadedEntityIcons,
        val estimatedBytes: Long
    )

    private val loadingEntityIds: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val recycleLock = Any()
    private val pendingRecycleQueue = ArrayDeque<Pair<Long, LoadedEntityBitmap>>()

    private val preloadCacheLock = Any()
    private val preloadedScenes = LinkedHashMap<Int, PreloadedSceneBundle>(4, 0.75f, true)
    private val inFlightPreloads = HashMap<Int, CompletableDeferred<PreloadedSceneBundle?>>()
    private val bitmapAssetKeys = IdentityHashMap<LoadedEntityBitmap, String>()

    @Volatile
    private var gameplaySessionEpoch: Long = 0L
    @Volatile
    private var sceneSwapInFlight: Boolean = false
    @Volatile
    private var lastAppliedSceneRevision: Int = 0

    fun startCompileAndPlay(wholeWeek: Boolean = false) {
        scope.launch(engineIoDispatcher) {
            gameplaySessionEpoch += 1L
            clearPreloadedScenes(recycleUnused = true)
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
            gameplaySessionEpoch += 1L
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
            clearPreloadedScenes(recycleUnused = true)
            clearRecycleState(recycleImmediately = true)
            for (bmp in bitmapsToFree) {
                if (!isBitmapReferencedAnywhere(bmp)) {
                    recycleLoadedEntityBitmap(bmp)
                }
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
        gameplaySessionEpoch += 1L
        lastAppliedSceneRevision = 0
        sceneSwapInFlight = false
        clearPreloadedScenes(recycleUnused = false)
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
            val compiledPathsInit = snap.lastCompileReport?.compiledTexturePaths ?: emptyMap()
            val compiledPagesInit = snap.lastCompileReport?.compiledTexturePages ?: emptyMap()
            val pixelFormatsInit = snap.lastCompileReport?.texturePixelFormats ?: emptyMap()
            val compiledMap = bitmapLoader.loadCompiledEntityBitmaps(
                compiledPaths = compiledPathsInit,
                entities = snap.stageEntities,
                tier = tier,
                onlyInitiallyVisible = true,
                repackedEntityIds = repackedIds,
                compiledPages = compiledPagesInit,
                texturePixelFormats = pixelFormatsInit,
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
            registerEntityBitmapKeys(
                entities = snap.stageEntities,
                bitmaps = compiledMap,
                compiledPaths = compiledPathsInit,
                compiledPages = compiledPagesInit,
                texturePixelFormats = pixelFormatsInit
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
            val preloadSceneIdx = gameplayFrameState.pendingPreloadSceneIndex
            if (preloadSceneIdx >= 0) {
                gameplayFrameState.pendingPreloadSceneIndex = -1
                preloadSceneInBackground(preloadSceneIdx)
            }
            if (sceneChanged) {
                triggerGameplaySceneHotSwap()
            } else if (!sceneSwapInFlight) {
                reconcileLazyBitmaps()
            }
        }
    }

    private fun preloadBudgetForTier(tier: DeviceTier): Pair<Int, Long> {
        return when (tier) {
            DeviceTier.LowRam32Bit -> 2 to (48L * 1024L * 1024L)
            DeviceTier.Balanced -> 3 to (96L * 1024L * 1024L)
            DeviceTier.HighQuality -> 5 to (192L * 1024L * 1024L)
        }
    }

    private fun buildEntityAssetKey(
        ent: StageEntitySnapshot,
        compiledPaths: Map<String, String>,
        compiledPages: Map<String, List<String>>,
        texturePixelFormats: Map<String, String>
    ): String? {
        val pages = compiledPages[ent.id]?.takeIf { it.isNotEmpty() }
        val primary = pages?.firstOrNull() ?: compiledPaths[ent.id] ?: ent.imagePath ?: return null
        val pagesKey = pages?.joinToString(",") ?: primary
        val fmtKey = texturePixelFormats[ent.id] ?: "argb8888"
        return "$primary|$pagesKey|$fmtKey"
    }

    private fun estimateLoadedBitmapBytes(loaded: LoadedEntityBitmap): Long {
        val ab = loaded.bitmap.asAndroidBitmap()
        var total = if (ab.isRecycled) 0L else ab.allocationByteCount.toLong().coerceAtLeast(1024L)
        for (extra in loaded.extraPages) {
            total += estimateLoadedBitmapBytes(extra)
        }
        return total
    }

    private fun registerEntityBitmapKeys(
        entities: List<StageEntitySnapshot>,
        bitmaps: Map<String, LoadedEntityBitmap>,
        compiledPaths: Map<String, String>,
        compiledPages: Map<String, List<String>>,
        texturePixelFormats: Map<String, String>
    ) {
        if (bitmaps.isEmpty()) return
        val entById = entities.associateBy { it.id }
        synchronized(preloadCacheLock) {
            for ((id, bmp) in bitmaps) {
                val ent = entById[id] ?: continue
                val key = buildEntityAssetKey(ent, compiledPaths, compiledPages, texturePixelFormats) ?: continue
                bitmapAssetKeys[bmp] = key
            }
        }
    }

    private fun collectLiveBitmapsByAssetKey(): Map<String, LoadedEntityBitmap> {
        val live = HashMap<String, LoadedEntityBitmap>()
        val activeBitmaps = uiState.value.compiledBitmaps.values
        synchronized(preloadCacheLock) {
            for (bmp in activeBitmaps) {
                if (bmp.bitmap.asAndroidBitmap().isRecycled) continue
                val key = bitmapAssetKeys[bmp] ?: continue
                live[key] = bmp
            }
            for (bundle in preloadedScenes.values) {
                for (bmp in bundle.entityBitmaps.values) {
                    if (bmp.bitmap.asAndroidBitmap().isRecycled) continue
                    val key = bitmapAssetKeys[bmp] ?: continue
                    live.putIfAbsent(key, bmp)
                }
            }
        }
        return live
    }

    private fun loadSceneBitmapsWithReuse(
        sceneSnap: GameplayActiveSceneSnapshot,
        tier: DeviceTier,
        repackedIds: Set<String>
    ): Map<String, LoadedEntityBitmap> {
        val out = linkedMapOf<String, LoadedEntityBitmap>()
        val reusable = collectLiveBitmapsByAssetKey()
        val newlyDecodedKeys = ArrayList<Pair<LoadedEntityBitmap, String>>()
        for (ent in sceneSnap.entities) {
            if (!ent.visible || ent.opacity <= 0.005f) continue
            val assetKey = buildEntityAssetKey(
                ent = ent,
                compiledPaths = sceneSnap.compiledTexturePaths,
                compiledPages = sceneSnap.compiledTexturePages,
                texturePixelFormats = sceneSnap.texturePixelFormats
            )
            val cached = if (assetKey != null) reusable[assetKey] else null
            if (cached != null && !cached.bitmap.asAndroidBitmap().isRecycled) {
                out[ent.id] = cached
                continue
            }
            val decoded = bitmapLoader.decodeSingleCompiledEntityBitmap(
                entityId = ent.id,
                compiledPaths = sceneSnap.compiledTexturePaths,
                entities = sceneSnap.entities,
                tier = tier,
                repackedEntityIds = repackedIds,
                compiledPages = sceneSnap.compiledTexturePages,
                texturePixelFormats = sceneSnap.texturePixelFormats
            )
            if (decoded != null) {
                out[ent.id] = decoded
                if (assetKey != null) {
                    newlyDecodedKeys.add(decoded to assetKey)
                }
            }
        }
        if (newlyDecodedKeys.isNotEmpty()) {
            synchronized(preloadCacheLock) {
                for ((bmp, key) in newlyDecodedKeys) {
                    bitmapAssetKeys[bmp] = key
                }
            }
        }
        return out
    }

    private fun preloadSceneInBackground(sceneIndex: Int) {
        if (sceneIndex < 0 || !gameplayFrameState.active) return
        val epoch = gameplaySessionEpoch
        val stSnapshot = uiState.value
        if (stSnapshot.snapshot.activeSceneIndex == sceneIndex) return

        val deferred = CompletableDeferred<PreloadedSceneBundle?>()
        synchronized(preloadCacheLock) {
            if (preloadedScenes.containsKey(sceneIndex) || inFlightPreloads.containsKey(sceneIndex)) {
                return
            }
            inFlightPreloads[sceneIndex] = deferred
        }

        scope.launch(Dispatchers.IO) {
            var completedBundle: PreloadedSceneBundle? = null
            try {
                if (!gameplayFrameState.active || epoch != gameplaySessionEpoch) {
                    return@launch
                }
                val rawSceneJson = withContext(engineIoDispatcher) {
                    NativeEngineBridge.nativeGetGameplaySceneByIndexJson(sceneIndex)
                }
                val sceneSnap = StudioJsonParser.parseGameplayActiveSceneSnapshot(rawSceneJson)
                    ?: return@launch
                if (!gameplayFrameState.active || epoch != gameplaySessionEpoch) {
                    return@launch
                }

                val tier = uiState.value.selectedTier
                val repackedIds = uiState.value.snapshot.lastCompileReport?.repackedEntityIds?.toSet()
                    ?: emptySet()
                val nextBitmaps = loadSceneBitmapsWithReuse(sceneSnap, tier, repackedIds)
                val loadedIcons = bitmapLoader.loadEntityIcons(
                    entities = sceneSnap.entities,
                    compiledNormalPaths = sceneSnap.compiledIconNormalPaths,
                    compiledLosingPaths = sceneSnap.compiledIconLosingPaths,
                    compiledWinningPaths = sceneSnap.compiledIconWinningPaths
                )

                if (!gameplayFrameState.active || epoch != gameplaySessionEpoch) {
                    for (bmp in nextBitmaps.values) {
                        if (!isBitmapReferencedAnywhere(bmp)) {
                            recycleLoadedEntityBitmap(bmp)
                        }
                    }
                    return@launch
                }

                val estimatedBytes = nextBitmaps.values.sumOf { estimateLoadedBitmapBytes(it) }
                val bundle = PreloadedSceneBundle(
                    sceneSnap = sceneSnap,
                    entityBitmaps = nextBitmaps,
                    icons = loadedIcons,
                    estimatedBytes = estimatedBytes
                )

                val evictedBitmaps = ArrayList<LoadedEntityBitmap>()
                val (maxScenes, maxBytes) = preloadBudgetForTier(tier)
                synchronized(preloadCacheLock) {
                    if (epoch == gameplaySessionEpoch && gameplayFrameState.active) {
                        preloadedScenes[sceneIndex] = bundle
                        completedBundle = bundle
                        var totalBytes = preloadedScenes.values.sumOf { it.estimatedBytes }
                        while ((preloadedScenes.size > maxScenes || totalBytes > maxBytes) && preloadedScenes.size > 1) {
                            val oldestKey = preloadedScenes.entries.firstOrNull { it.key != sceneIndex }?.key ?: break
                            val evicted = preloadedScenes.remove(oldestKey) ?: break
                            totalBytes -= evicted.estimatedBytes
                            evictedBitmaps.addAll(evicted.entityBitmaps.values)
                        }
                    } else {
                        evictedBitmaps.addAll(nextBitmaps.values)
                    }
                }

                if (evictedBitmaps.isNotEmpty()) {
                    val dropTick = gameplayFrameState.drawTick
                    for (bmp in evictedBitmaps) {
                        if (!isBitmapReferencedAnywhere(bmp)) {
                            if (gameplayFrameState.active) {
                                synchronized(recycleLock) {
                                    pendingRecycleQueue.addLast(dropTick to bmp)
                                }
                            } else {
                                recycleLoadedEntityBitmap(bmp)
                            }
                        }
                    }
                }
            } finally {
                synchronized(preloadCacheLock) {
                    inFlightPreloads.remove(sceneIndex)
                }
                deferred.complete(completedBundle)
            }
        }
    }

    private fun triggerGameplaySceneHotSwap() {
        if (sceneSwapInFlight) return
        sceneSwapInFlight = true
        val epoch = gameplaySessionEpoch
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
                val repackedIds = uiState.value.snapshot.lastCompileReport?.repackedEntityIds?.toSet()
                    ?: emptySet()

                val inFlight = synchronized(preloadCacheLock) {
                    inFlightPreloads[sceneSnap.activeSceneIndex]
                }
                var preloaded = synchronized(preloadCacheLock) {
                    preloadedScenes[sceneSnap.activeSceneIndex]
                }
                if (preloaded == null && inFlight != null) {
                    inFlight.await()
                    preloaded = synchronized(preloadCacheLock) {
                        preloadedScenes[sceneSnap.activeSceneIndex]
                    }
                }

                val nextCompiledMap: Map<String, LoadedEntityBitmap>
                val loadedIcons: LoadedEntityIcons
                if (preloaded != null) {
                    nextCompiledMap = preloaded.entityBitmaps
                    loadedIcons = preloaded.icons
                } else {
                    nextCompiledMap = withContext(Dispatchers.IO) {
                        loadSceneBitmapsWithReuse(sceneSnap, tier, repackedIds)
                    }
                    loadedIcons = withContext(Dispatchers.IO) {
                        bitmapLoader.loadEntityIcons(
                            entities = sceneSnap.entities,
                            compiledNormalPaths = sceneSnap.compiledIconNormalPaths,
                            compiledLosingPaths = sceneSnap.compiledIconLosingPaths,
                            compiledWinningPaths = sceneSnap.compiledIconWinningPaths
                        )
                    }
                }

                if (!gameplayFrameState.active || epoch != gameplaySessionEpoch) {
                    for (bmp in nextCompiledMap.values) {
                        if (!isBitmapReferencedAnywhere(bmp)) {
                            recycleLoadedEntityBitmap(bmp)
                        }
                    }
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

                synchronized(preloadCacheLock) {
                    preloadedScenes.remove(sceneSnap.activeSceneIndex)
                }

                synchronized(recycleLock) {
                    for (oldBmp in previousCompiled.values) {
                        if (!isBitmapReferencedAnywhere(oldBmp)) {
                            pendingRecycleQueue.addLast(dropTick to oldBmp)
                        }
                    }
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
        val retiredCandidates = ArrayList<LoadedEntityBitmap>()

        for (i in 0 until count) {
            val entId = ids[i]
            val ent = gameplayFrameState.entitiesPool[i]
            val existing = currentMap[entId]

            if (ent.retired && existing != null) {
                if (retiredMap == null) {
                    retiredMap = LinkedHashMap(currentMap)
                }
                retiredMap.remove(entId)
                retiredCandidates.add(existing)
            } else if (ent.preloadRequested && !ent.retired && existing == null && loadingEntityIds.add(entId)) {
                val compiledPaths = st.snapshot.lastCompileReport?.compiledTexturePaths ?: emptyMap()
                val compiledPages = st.snapshot.lastCompileReport?.compiledTexturePages ?: emptyMap()
                val pixelFormats = st.snapshot.lastCompileReport?.texturePixelFormats ?: emptyMap()
                val repackedIds = st.snapshot.lastCompileReport?.repackedEntityIds?.toSet() ?: emptySet()
                val stageEntities = st.snapshot.stageEntities
                val tier = st.selectedTier
                scope.launch(Dispatchers.IO) {
                    try {
                        val entSnap = stageEntities.firstOrNull { it.id == entId }
                        val assetKey = if (entSnap != null) {
                            buildEntityAssetKey(entSnap, compiledPaths, compiledPages, pixelFormats)
                        } else {
                            null
                        }
                        val reusable = if (assetKey != null) collectLiveBitmapsByAssetKey()[assetKey] else null
                        val decoded = if (reusable != null && !reusable.bitmap.asAndroidBitmap().isRecycled) {
                            reusable
                        } else {
                            bitmapLoader.decodeSingleCompiledEntityBitmap(
                                entityId = entId,
                                compiledPaths = compiledPaths,
                                entities = stageEntities,
                                tier = tier,
                                repackedEntityIds = repackedIds,
                                compiledPages = compiledPages,
                                texturePixelFormats = pixelFormats
                            )?.also { loaded ->
                                if (assetKey != null) {
                                    synchronized(preloadCacheLock) {
                                        bitmapAssetKeys[loaded] = assetKey
                                    }
                                }
                            }
                        }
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
                            if (droppedEarly && !isBitmapReferencedAnywhere(decoded)) {
                                recycleLoadedEntityBitmap(decoded)
                            }
                        } else if (decoded != null && !isBitmapReferencedAnywhere(decoded)) {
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
            val dropTick = gameplayFrameState.drawTick
            uiState.update { prev ->
                prev.copy(
                    compiledBitmaps = finalizedMap,
                    compiledBitmapsByIndex = finalizedByIdx
                )
            }
            synchronized(recycleLock) {
                for (bmp in retiredCandidates) {
                    if (!isBitmapReferencedAnywhere(bmp)) {
                        pendingRecycleQueue.addLast(dropTick to bmp)
                    }
                }
            }
        }

        drainSafeRecycles(gameplayFrameState.drawTick)
    }

    private fun containsBitmapIdentity(
        target: LoadedEntityBitmap,
        candidates: Iterable<LoadedEntityBitmap>
    ): Boolean {
        val targetNative = target.bitmap.asAndroidBitmap()
        for (c in candidates) {
            if (c === target || c.bitmap.asAndroidBitmap() === targetNative) {
                return true
            }
            for (extra in c.extraPages) {
                if (extra === target || extra.bitmap.asAndroidBitmap() === targetNative) {
                    return true
                }
            }
        }
        return false
    }

    private fun isBitmapReferencedAnywhere(target: LoadedEntityBitmap): Boolean {
        if (containsBitmapIdentity(target, uiState.value.compiledBitmaps.values)) {
            return true
        }
        synchronized(preloadCacheLock) {
            for (bundle in preloadedScenes.values) {
                if (containsBitmapIdentity(target, bundle.entityBitmaps.values)) {
                    return true
                }
            }
        }
        return false
    }

    private fun clearPreloadedScenes(recycleUnused: Boolean) {
        val detached = ArrayList<LoadedEntityBitmap>()
        synchronized(preloadCacheLock) {
            for (bundle in preloadedScenes.values) {
                detached.addAll(bundle.entityBitmaps.values)
            }
            preloadedScenes.clear()
        }
        if (recycleUnused) {
            for (bmp in detached) {
                if (!isBitmapReferencedAnywhere(bmp)) {
                    recycleLoadedEntityBitmap(bmp)
                }
            }
        }
    }

    private fun drainSafeRecycles(currentTick: Long) {
        synchronized(recycleLock) {
            while (pendingRecycleQueue.isNotEmpty()) {
                val (dropTick, bmp) = pendingRecycleQueue.first()
                if (currentTick - dropTick < 3L) {
                    break
                }
                pendingRecycleQueue.removeFirst()
                if (!isBitmapReferencedAnywhere(bmp)) {
                    recycleLoadedEntityBitmap(bmp)
                }
            }
        }
    }

    private fun clearRecycleState(recycleImmediately: Boolean) {
        loadingEntityIds.clear()
        synchronized(recycleLock) {
            while (pendingRecycleQueue.isNotEmpty()) {
                val (_, bmp) = pendingRecycleQueue.removeFirst()
                if (recycleImmediately && !isBitmapReferencedAnywhere(bmp)) {
                    recycleLoadedEntityBitmap(bmp)
                }
            }
        }
    }

    private fun recycleLoadedEntityBitmap(loaded: LoadedEntityBitmap) {
        synchronized(preloadCacheLock) {
            bitmapAssetKeys.remove(loaded)
        }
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
            val reusable = collectLiveBitmapsByAssetKey()
            withContext(Dispatchers.IO) {
                for (ent in st.snapshot.stageEntities) {
                    if (ent.visible && ent.opacity > 0.005f && !restoredMap.containsKey(ent.id)) {
                        val assetKey = buildEntityAssetKey(ent, compiledPaths, compiledPages, pixelFormats)
                        val cached = if (assetKey != null) reusable[assetKey] else null
                        if (cached != null && !cached.bitmap.asAndroidBitmap().isRecycled) {
                            restoredMap[ent.id] = cached
                        } else {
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
                                if (assetKey != null) {
                                    synchronized(preloadCacheLock) {
                                        bitmapAssetKeys[decoded] = assetKey
                                    }
                                }
                            }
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
            gameplaySessionEpoch += 1L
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
            clearPreloadedScenes(recycleUnused = true)
            clearRecycleState(recycleImmediately = true)
            for (bmp in bitmapsToFree) {
                if (!isBitmapReferencedAnywhere(bmp)) {
                    recycleLoadedEntityBitmap(bmp)
                }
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
