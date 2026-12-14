// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/models/GameplayModels.kt
// Propósito: Modelos de scripts, progreso/reporte de Hot Compile (incluyendo rutas compiladas
// de cuenta regresiva e íconos), snapshot completo del proyecto y frame de estado GameplayStep.

package com.funkyanvil.mobile

data class ScriptSnapshot(
    val id: String = "",
    val name: String = "",
    val language: String = "lua",
    val languageLabel: String = "Lua 5.4",
    val sourceCode: String = "",
    val enabled: Boolean = true
)

data class HotCompileProgress(
    val active: Boolean = false,
    val progress: Float = 0f,
    val phase: String = "Preparando el escenario...",
    val detail: String = ""
)

data class EntityLifecycleWindowSnapshot(
    val entityId: String = "",
    val initiallyVisible: Boolean = true,
    val preloadAtMs: Double? = null,
    val firstVisibleMs: Double? = null,
    val lastUsedMs: Double? = null,
    val retireAfterMs: Double? = null,
    val reusedLater: Boolean = false,
    val triggerReason: String = ""
)

data class SceneLifecycleWindowSnapshot(
    val sceneIndex: Int = 0,
    val sceneId: String = "",
    val sceneName: String = "",
    val preloadAtMs: Double? = null,
    val firstActiveMs: Double? = null,
    val triggerReason: String = "",
    val estimatedRamKb: Int = 0
)

data class CompileReportSnapshot(
    val elapsedMs: Long = 0L,
    val keptEntities: Int = 0,
    val discardedInvisibleEntities: List<String> = emptyList(),
    val downscaledTextures: Int = 0,
    val skippedOptimalTextures: Int = 0,
    val cachedTexturesReused: Int = 0,
    val webpEncodedTextures: Int = 0,
    val discardedHeavyLoops: Int = 0,
    val neutralizedUnboundedLoops: Int = 0,
    val estimatedVramSavedKb: Int = 0,
    val deadFramesRemoved: Int = 0,
    val duplicateFramesMerged: Int = 0,
    val trimmedFrames: Int = 0,
    val prunedUnusedAnims: Int = 0,
    val repackedAtlases: Int = 0,
    val repackedEntityIds: List<String> = emptyList(),
    val rgb565Textures: Int = 0,
    val quantizedTextures: Int = 0,
    val splitAtlasPagesTotal: Int = 0,
    val scheduledPreloadEntities: Int = 0,
    val scheduledRetireEntities: Int = 0,
    val preloadedSubscenes: Int = 0,
    val sharedSceneTexturesReused: Int = 0,
    val compiledCountdownCount: Int = 0,
    val compiledIconCount: Int = 0,
    val mergedAudioTracks: Int = 0,
    val compiledAudioPath: String? = null,
    val estimatedAudioRamSavedKb: Int = 0,
    val cachedAudioReused: Boolean = false,
    val precompiledScripts: Int = 0,
    val cachedScriptsReused: Int = 0,
    val scriptPrecompileErrors: List<String> = emptyList(),
    val compiledTexturePaths: Map<String, String> = emptyMap(),
    val compiledTexturePages: Map<String, List<String>> = emptyMap(),
    val texturePixelFormats: Map<String, String> = emptyMap(),
    val compiledCountdownPaths: Map<String, String> = emptyMap(),
    val compiledIconNormalPaths: Map<String, String> = emptyMap(),
    val compiledIconLosingPaths: Map<String, String> = emptyMap(),
    val compiledIconWinningPaths: Map<String, String> = emptyMap(),
    val compiledSplashPath: String? = null,
    val compiledHealthBarPath: String? = null,
    val timelineWindows: List<EntityLifecycleWindowSnapshot> = emptyList(),
    val sceneTimelineWindows: List<SceneLifecycleWindowSnapshot> = emptyList()
)

data class NoteSplashVariantSnapshot(
    val name: String = "",
    val prefix: String = "",
    val fps: Float = 24f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val frames: List<SparrowFrameInfo> = emptyList()
)

data class NoteSplashSnapshot(
    val enabled: Boolean = true,
    val hasCustomAtlas: Boolean = false,
    val skinName: String = "Destello Vectorial FNF",
    val formatLabel: String = "Vectorial SVG",
    val imagePath: String? = null,
    val rawImagePath: String? = null,
    val xmlName: String? = null,
    val configName: String? = null,
    val fps: Float = 24f,
    val scale: Float = 1.0f,
    val alpha: Float = 0.85f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val tintByLane: Boolean = true,
    val antialiasing: Boolean = true,
    val totalVariants: Int = 0,
    val totalFrames: Int = 0,
    val laneVariants: List<List<NoteSplashVariantSnapshot>> = List(4) { emptyList() }
)

data class HealthBarConfigSnapshot(
    val hasCustomFrame: Boolean = false,
    val isRaster: Boolean = false,
    val customFramePath: String? = null,
    val customFrameName: String? = null,
    val fillInsets: List<Float> = listOf(0.014f, 0.22f, 0.014f, 0.22f),
    val opponentColorHex: String = "#E11D48",
    val playerColorHex: String = "#22C55E",
    val opponentOverrideHex: String? = null,
    val playerOverrideHex: String? = null,
    val opponentEntityColorHex: String? = null,
    val playerEntityColorHex: String? = null
)

data class VideoSlotSnapshot(
    val enabled: Boolean = false,
    val filePath: String? = null,
    val fileName: String? = null,
    val skipAllowed: Boolean = true,
    val muteAudio: Boolean = false,
    val volume: Float = 1.0f,
    val fit16_9: Boolean = true
)

data class VideoClipSnapshot(
    val id: String = "",
    val name: String = "",
    val filePath: String? = null,
    val fileName: String? = null,
    val defaultLayer: String = "over_hud",
    val defaultPauseSong: Boolean = false,
    val defaultMuteAudio: Boolean = false,
    val defaultLoop: Boolean = false,
    val skipAllowed: Boolean = false,
    val volume: Float = 1.0f,
    val fit16_9: Boolean = true
)

data class ProjectVideosSnapshot(
    val intro: VideoSlotSnapshot = VideoSlotSnapshot(),
    val outro: VideoSlotSnapshot = VideoSlotSnapshot(skipAllowed = false),
    val clips: List<VideoClipSnapshot> = emptyList()
)

data class SongSceneSummarySnapshot(
    val index: Int = 0,
    val id: String = "scene_1",
    val name: String = "Escena 1",
    val entityCount: Int = 0,
    val isActive: Boolean = false
)

data class WeekSongSummarySnapshot(
    val index: Int = 0,
    val id: String = "song_1",
    val title: String = "Demo",
    val bpm: Double = 120.0,
    val speed: Double = 1.8,
    val noteCount: Int = 0,
    val trackCount: Int = 0,
    val sceneCount: Int = 1,
    val activeSceneIndex: Int = 0,
    val durationMs: Double = 0.0,
    val isActive: Boolean = false
)

data class GameplayActiveSceneSnapshot(
    val activeSceneIndex: Int = 0,
    val activeSceneName: String = "Escena 1",
    val sceneRevision: Int = 0,
    val entities: List<StageEntitySnapshot> = emptyList(),
    val compiledTexturePaths: Map<String, String> = emptyMap(),
    val compiledTexturePages: Map<String, List<String>> = emptyMap(),
    val texturePixelFormats: Map<String, String> = emptyMap(),
    val compiledIconNormalPaths: Map<String, String> = emptyMap(),
    val compiledIconLosingPaths: Map<String, String> = emptyMap(),
    val compiledIconWinningPaths: Map<String, String> = emptyMap()
)

data class ProjectSnapshot(
    val id: String = "",
    val name: String = "Nuevo Mod FunkyAnvil",
    val author: String = "Creador",
    val weekName: String = "Semana 1",
    val activeSongIndex: Int = 0,
    val activeSceneIndex: Int = 0,
    val songs: List<WeekSongSummarySnapshot> = emptyList(),
    val scenes: List<SongSceneSummarySnapshot> = emptyList(),
    val devApiVersion: Int = 3,
    val currentDevApiVersion: Int = 3,
    val devApiLabel: String = "v3 · Semanas, Escenas y Eventos",
    val downscroll: Boolean = false,
    val controlMode: String = "tap_arrows",
    val audioOffsetMs: Double = 0.0,
    val autoAudioOffsetMs: Double = 0.0,
    val chart: ChartSnapshot = ChartSnapshot(),
    val audioTracks: List<AudioTrackSnapshot> = emptyList(),
    val stageCamera: StageCameraSnapshot = StageCameraSnapshot(),
    val stageEntities: List<StageEntitySnapshot> = emptyList(),
    val scripts: List<ScriptSnapshot> = emptyList(),
    val arrowSkinName: String = "Vector Original",
    val customArrowPaths: Map<String, String> = emptyMap(),
    val hasCustomPngArrowSkin: Boolean = false,
    val healthBarSvgPath: String? = null,
    val healthBar: HealthBarConfigSnapshot = HealthBarConfigSnapshot(),
    val noteSplash: NoteSplashSnapshot = NoteSplashSnapshot(),
    val countdownSlots: List<CountdownStepSnapshot> = emptyList(),
    val dialogue: DialogueConfigSnapshot = DialogueConfigSnapshot(),
    val videos: ProjectVideosSnapshot = ProjectVideosSnapshot(),
    val preferredRenderBackend: String = "gles3",
    val audioAdaptEnabled: Boolean = true,
    val lastCompileReport: CompileReportSnapshot? = null,
    val lastAudioAdaptReport: AudioAdaptationReportSnapshot? = null
)

data class GameplayEntityFrame(
    val id: String,
    val displayName: String,
    val role: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val scale: Float,
    val opacity: Float,
    val rotationDeg: Float = 0f,
    val flipX: Boolean,
    val visible: Boolean,
    val preloadRequested: Boolean = false,
    val retired: Boolean = false,
    val texturePath: String?,
    val frame: SparrowFrameInfo?
)

data class StrumOverrideSnapshot(
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val angle: Float = 0f,
    val scale: Float = 1f,
    val alpha: Float = 1f
)

data class DynamicScriptItemSnapshot(
    val id: String = "",
    val kind: String = "graphic",
    val isHud: Boolean = true,
    val visible: Boolean = true,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 100f,
    val height: Float = 100f,
    val opacity: Float = 1f,
    val angle: Float = 0f,
    val colorArgb: Long = 0xFFFFFFFFL,
    val text: String = ""
)

data class GameplayDialogueState(
    val active: Boolean = false,
    val lineIndex: Int = 0,
    val totalLines: Int = 0,
    val skipAllowed: Boolean = true,
    val speaker: String = "",
    val displayName: String = "",
    val side: String = "left",
    val expression: String = "normal",
    val boxState: String = "normal",
    val speed: Float = 0.045f,
    val sound: String = "",
    val text: String = "",
    val portraitEntityId: String? = null
)

data class GameplayVideoState(
    val active: Boolean = false,
    val phase: Int = 0, // 0=none, 1=intro, 2=in_song, 3=outro
    val clipId: String = "",
    val filePath: String = "",
    val layer: Int = 2, // 0=background, 1=above_stage, 2=over_hud
    val pauseSong: Boolean = false,
    val muteAudio: Boolean = false,
    val loopClip: Boolean = false,
    val skipAllowed: Boolean = false,
    val fit16_9: Boolean = true,
    val volume: Float = 1.0f,
    val nonce: Int = 0,
    val preloadClipId: String = "",
    val preloadFilePath: String = "",
    val preloadNonce: Int = 0
)

data class GameplayStep(
    val active: Boolean = false,
    val songPosMs: Double = 0.0,
    val durationMs: Double = 0.0,
    val scrollSpeed: Double = 1.8,
    val activeBpm: Double = 120.0,
    val beatPhase: Float = 0f,
    val downscroll: Boolean = false,
    val controlMode: String = "tap_arrows",
    val holdingLanesMask: Int = 0,
    val opponentHoldingLanesMask: Int = 0,
    val countdownStage: Int = -1,
    val countdownLabel: String = "",
    val countdownProgress: Float = 0f,
    val cameraZoom: Float = 1f,
    val cameraShake: Float = 0f,
    val cameraX: Float = 640f,
    val cameraY: Float = 360f,
    val virtualWidth: Float = 1280f,
    val virtualHeight: Float = 720f,
    val score: Long = 0L,
    val combo: Int = 0,
    val maxCombo: Int = 0,
    val hits: Int = 0,
    val misses: Int = 0,
    val accuracyPct: Float = 100f,
    val health: Float = 0.5f,
    val lastJudgement: String = "",
    val ratingCode: Int = 0,
    val ratingEventId: Int = 0,
    val splashEventId: Int = 0,
    val splashLane: Int = 0,
    val splashLanesMask: Int = 0,
    val hudVisible: Boolean = true,
    val hudOpacity: Float = 1f,
    val hudZoom: Float = 1f,
    val healthBarVisible: Boolean = true,
    val healthBarAlpha: Float = 1f,
    val healthBarOffsetX: Float = 0f,
    val healthBarOffsetY: Float = 0f,
    val opponentHealthBarColorArgb: Long = 0xFFE11D48L,
    val playerHealthBarColorArgb: Long = 0xFF22C55EL,
    val arrowsVisible: Boolean = true,
    val arrowsOpacity: Float = 1f,
    val screenBlackoutAlpha: Float = 0f,
    val flashColorArgb: Long = 0xFFFFFFFFL,
    val flashAlpha: Float = 0f,
    val flashOverHud: Boolean = false,
    val vignetteColorArgb: Long = 0xFFEF4444L,
    val vignetteAlpha: Float = 0f,
    val vignetteWidth: Float = 0.24f,
    val vignettePulse: Float = 0.35f,
    val vignetteOverHud: Boolean = false,
    val activePlayerIdx: Int = -1,
    val activeOpponentIdx: Int = -1,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val gameOver: Boolean = false,
    val gameOverPhase: Int = 0,
    val botplay: Boolean = false,
    val practiceMode: Boolean = false,
    val weekMode: Boolean = false,
    val weekName: String = "",
    val songTitle: String = "",
    val weekSongIndex: Int = 0,
    val weekTotalSongs: Int = 1,
    val hasNextWeekSong: Boolean = false,
    val weekCumulativeScore: Long = 0L,
    val weekCumulativeMisses: Int = 0,
    val activeSceneIndex: Int = 0,
    val activeSceneName: String = "Escena 1",
    val sceneRevision: Int = 0,
    val preloadSceneIndex: Int = -1,
    val dialogue: GameplayDialogueState = GameplayDialogueState(),
    val video: GameplayVideoState = GameplayVideoState(),
    val scriptErrors: List<String> = emptyList(),
    val scriptLogs: List<String> = emptyList(),
    val entities: List<GameplayEntityFrame> = emptyList(),
    val visibleNotes: List<VisibleNote> = emptyList(),
    val strumOverrides: List<StrumOverrideSnapshot> = emptyList(),
    val dynamicItems: List<DynamicScriptItemSnapshot> = emptyList()
)

data class IconSheetSliceItem(
    val index: Int = 0,
    val label: String = "",
    val filePath: String = "",
    val width: Int = 0,
    val height: Int = 0
)

data class IconSheetSliceResult(
    val ok: Boolean = false,
    val message: String = "",
    val detectedCols: Int = 0,
    val detectedRows: Int = 0,
    val usedXml: Boolean = false,
    val sheetWidth: Int = 0,
    val sheetHeight: Int = 0,
    val items: List<IconSheetSliceItem> = emptyList()
)
