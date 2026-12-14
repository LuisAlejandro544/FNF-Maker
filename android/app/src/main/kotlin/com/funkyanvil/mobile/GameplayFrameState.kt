// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/GameplayFrameState.kt
// Propósito: Estado de gameplay de cero asignaciones por frame decodificado desde un
// `DirectByteBuffer` Little-Endian llenado por Rust (`nativeStepGameplayBinary`).
// Decodifica entidades con rotación, strums modchart (0..7), gráficos/textos dinámicos,
// eventos de calificación (`SICK!`, `GOOD!`, `BAD`, `MISS`), destello perfecto y precisión.

package com.funkyanvil.mobile

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val BINARY_FRAME_MAGIC = 0x42464750 // "BFGP"
private const val BINARY_HEADER_SIZE = 168

@Immutable
data class GameplayHudState(
    val active: Boolean = false,
    val downscroll: Boolean = false,
    val paused: Boolean = false,
    val finished: Boolean = false,
    val gameOver: Boolean = false,
    val gameOverPhase: Int = 0,
    val botplay: Boolean = false,
    val practiceMode: Boolean = false,
    val controlMode: String = MobileControlMode.TapArrows.key,
    val activeBpm: Double = 120.0,
    val countdownStage: Int = -1,
    val countdownLabel: String = "",
    val countdownProgress: Float = 0f,
    val score: Long = 0L,
    val combo: Int = 0,
    val maxCombo: Int = 0,
    val hits: Int = 0,
    val misses: Int = 0,
    val accuracyPct: Float = 100f,
    val health: Float = 0.5f,
    val lastJudgement: String = "",
    val hudVisible: Boolean = true,
    val hudOpacity: Float = 1f,
    val hudZoom: Float = 1f,
    val healthBarVisible: Boolean = true,
    val healthBarAlpha: Float = 1f,
    val healthBarOffsetX: Float = 0f,
    val healthBarOffsetY: Float = 0f,
    val opponentHealthBarColorArgb: Int = 0xFFE11D48.toInt(),
    val playerHealthBarColorArgb: Int = 0xFF22C55E.toInt(),
    val arrowsVisible: Boolean = true,
    val arrowsOpacity: Float = 1f,
    val activePlayerIdx: Int = -1,
    val activeOpponentIdx: Int = -1,
    val dialogueActive: Boolean = false,
    val dialogue: GameplayDialogueState = GameplayDialogueState(),
    val video: GameplayVideoState = GameplayVideoState(),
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
    val scriptError: String = "",
    val scriptLog: String = ""
)

class MutableGameplayEntity {
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 200f
    var height: Float = 200f
    var scale: Float = 1f
    var opacity: Float = 1f
    var rotationDeg: Float = 0f
    var visible: Boolean = true
    var flipX: Boolean = false
    var preloadRequested: Boolean = false
    var retired: Boolean = false
    var roleCode: Int = 3 // 0=bg, 1=opponent, 2=player, 3=decoration
    var hasFrame: Boolean = false
    var frameRotated: Boolean = false
    var atlasX: Int = 0
    var atlasY: Int = 0
    var atlasW: Int = 0
    var atlasH: Int = 0
    var offX: Int = 0
    var offY: Int = 0
    var logicalW: Int = 0
    var logicalH: Int = 0
    var pageIndex: Int = 0
}

class MutableVisibleNote {
    var id: Long = 0L
    var timeMs: Double = 0.0
    var sustainMs: Double = 0.0
    var direction: Int = 0
    var isPlayer: Boolean = true
    var headHit: Boolean = false
    var noteKindCode: Int = 0
}

class MutableStrumOverride {
    var offsetX: Float = 0f
    var offsetY: Float = 0f
    var angle: Float = 0f
    var scale: Float = 1f
    var alpha: Float = 1f

    fun reset() {
        offsetX = 0f
        offsetY = 0f
        angle = 0f
        scale = 1f
        alpha = 1f
    }
}

class MutableDynamicDrawable {
    var isText: Boolean = false
    var isHud: Boolean = true
    var visible: Boolean = true
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 100f
    var height: Float = 100f
    var opacity: Float = 1f
    var angle: Float = 0f
    var colorArgb: Int = -1
    var text: String = ""
}

class GameplayFrameState {
    // Bloqueo ligero para sincronizar mutaciones desde Dispatchers.Main con lecturas en GLThread
    val renderLock = Any()

    var directBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(128 * 1024)
        .order(ByteOrder.LITTLE_ENDIAN)
        private set

    private var strScratch = ByteArray(1024)

    // Callback opcional de notificación inmediata hacia GLThread (`RENDERMODE_WHEN_DIRTY`)
    @Volatile
    var onDrawTickCommitted: (() -> Unit)? = null

    // Tick leído exclusivamente dentro de `Canvas` y la capa visual para redibujar a 60 FPS sin recomponer el HUD
    var drawTick by mutableLongStateOf(0L)
        private set

    // Estado ligero del HUD: solo se reasigna cuando cambian métricas, vida, pausa, fin o textos
    var hudState by mutableStateOf(GameplayHudState())
        private set

    // Datos de frame leídos únicamente en fase Draw / PointerInput
    var active: Boolean = false
    var downscroll: Boolean = false
    var paused: Boolean = false
    var finished: Boolean = false
    var gameOver: Boolean = false
    var gameOverPhase: Int = 0
    var botplay: Boolean = false
    var practiceMode: Boolean = false
    var controlMode: String = MobileControlMode.TapArrows.key
    var holdingLanesMask: Int = 0
    var opponentHoldingLanesMask: Int = 0
    var songPosMs: Double = 0.0
    var durationMs: Double = 0.0
    var scrollSpeed: Double = 1.8
    var activeBpm: Double = 120.0
    var beatPhase: Float = 0f
    var cameraZoom: Float = 1f
    var cameraShake: Float = 0f
    var cameraX: Float = 640f
    var cameraY: Float = 360f
    var virtualWidth: Float = 1280f
    var virtualHeight: Float = 720f
    var health: Float = 0.5f
    var hudVisible: Boolean = true
    var hudOpacity: Float = 1f
    var hudZoom: Float = 1f
    var healthBarVisible: Boolean = true
    var healthBarAlpha: Float = 1f
    var healthBarOffsetX: Float = 0f
    var healthBarOffsetY: Float = 0f
    var opponentHealthBarColorArgb: Int = 0xFFE11D48.toInt()
    var playerHealthBarColorArgb: Int = 0xFF22C55E.toInt()
    var arrowsVisible: Boolean = true
    var arrowsOpacity: Float = 1f
    var screenBlackoutAlpha: Float = 0f
    var flashColorArgb: Int = -1
    var flashAlpha: Float = 0f
    var flashOverHud: Boolean = false
    var vignetteColorArgb: Int = 0xFFEF4444.toInt()
    var vignetteAlpha: Float = 0f
    var vignetteWidth: Float = 0.24f
    var vignettePulse: Float = 0.35f
    var vignetteOverHud: Boolean = false
    var activePlayerIdx: Int = -1
    var activeOpponentIdx: Int = -1
    var lastRatingCode: Int = 0
    var ratingEventId: Int = 0
    var splashEventId: Int = 0
    var splashLane: Int = 0
    var splashLanesMask: Int = 0
    @Volatile
    var pendingPreloadSceneIndex: Int = -1

    // Estado de video .mp4 activo y precarga lookahead
    var videoActive: Boolean = false
    var videoPhase: Int = 0
    var videoLayer: Int = 2
    var videoPauseSong: Boolean = false
    var videoSkipAllowed: Boolean = false
    var videoMuteAudio: Boolean = false
    var videoLoop: Boolean = false
    var videoFit16_9: Boolean = true
    var videoVolume: Float = 1f
    var videoNonce: Int = 0
    var videoClipId: String = ""
    var videoFilePath: String = ""
    var preloadVideoNonce: Int = 0
    var preloadVideoId: String = ""
    var preloadVideoPath: String = ""

    var entityCount: Int = 0
    var entityIdsByIndex: List<String> = emptyList()
    val entitiesPool = ArrayList<MutableGameplayEntity>(16)

    var visibleNoteCount: Int = 0
    val notesPool = ArrayList<MutableVisibleNote>(256)

    val strumOverrides = Array(8) { MutableStrumOverride() }

    var dynamicCount: Int = 0
    val dynamicPool = ArrayList<MutableDynamicDrawable>(16)

    private var cachedJudgement: String = ""
    private var cachedCountdownLabel: String = ""
    private var cachedScriptError: String = ""
    private var cachedScriptLog: String = ""
    private var cachedDialogue: GameplayDialogueState = GameplayDialogueState()
    private var cachedVideoState: GameplayVideoState = GameplayVideoState()

    fun ensureDirectCapacity(requiredBytes: Int) {
        if (requiredBytes <= directBuffer.capacity()) return
        val newCap = maxOf(requiredBytes, directBuffer.capacity() * 2)
        directBuffer = ByteBuffer.allocateDirect(newCap).order(ByteOrder.LITTLE_ENDIAN)
    }

    fun reset() {
        synchronized(renderLock) {
            active = false
            paused = false
            finished = false
            gameOver = false
            gameOverPhase = 0
            botplay = false
            practiceMode = false
            entityCount = 0
            entityIdsByIndex = emptyList()
            visibleNoteCount = 0
            dynamicCount = 0
            holdingLanesMask = 0
            opponentHoldingLanesMask = 0
            health = 0.5f
            beatPhase = 0f
            hudVisible = true
            hudOpacity = 1f
            hudZoom = 1f
            healthBarVisible = true
            healthBarAlpha = 1f
            healthBarOffsetX = 0f
            healthBarOffsetY = 0f
            opponentHealthBarColorArgb = 0xFFE11D48.toInt()
            playerHealthBarColorArgb = 0xFF22C55E.toInt()
            arrowsVisible = true
            arrowsOpacity = 1f
            screenBlackoutAlpha = 0f
            flashColorArgb = -1
            flashAlpha = 0f
            flashOverHud = false
            vignetteColorArgb = 0xFFEF4444.toInt()
            vignetteAlpha = 0f
            vignetteWidth = 0.24f
            vignettePulse = 0.35f
            vignetteOverHud = false
            activePlayerIdx = -1
            activeOpponentIdx = -1
            lastRatingCode = 0
            ratingEventId = 0
            splashEventId = 0
            splashLane = 0
            splashLanesMask = 0
            pendingPreloadSceneIndex = -1
            videoActive = false
            videoPhase = 0
            videoLayer = 2
            videoPauseSong = false
            videoSkipAllowed = false
            videoMuteAudio = false
            videoLoop = false
            videoFit16_9 = true
            videoVolume = 1f
            videoNonce = 0
            videoClipId = ""
            videoFilePath = ""
            preloadVideoNonce = 0
            preloadVideoId = ""
            preloadVideoPath = ""
            for (s in strumOverrides) s.reset()
            cachedJudgement = ""
            cachedCountdownLabel = ""
            cachedScriptError = ""
            cachedScriptLog = ""
            cachedDialogue = GameplayDialogueState()
            cachedVideoState = GameplayVideoState()
            hudState = GameplayHudState()
            drawTick += 1L
        }
        onDrawTickCommitted?.invoke()
    }

    fun seedFromJsonStep(step: GameplayStep) {
        synchronized(renderLock) {
        active = step.active
        downscroll = step.downscroll
        paused = step.paused
        finished = step.finished
        gameOver = step.gameOver
        gameOverPhase = step.gameOverPhase
        botplay = step.botplay
        practiceMode = step.practiceMode
        controlMode = step.controlMode
        holdingLanesMask = step.holdingLanesMask
        opponentHoldingLanesMask = step.opponentHoldingLanesMask
        songPosMs = step.songPosMs
        durationMs = step.durationMs
        scrollSpeed = step.scrollSpeed
        activeBpm = step.activeBpm
        beatPhase = step.beatPhase
        cameraZoom = step.cameraZoom
        cameraShake = step.cameraShake
        cameraX = step.cameraX
        cameraY = step.cameraY
        virtualWidth = step.virtualWidth
        virtualHeight = step.virtualHeight
        health = step.health
        hudVisible = step.hudVisible
        hudOpacity = step.hudOpacity
        hudZoom = step.hudZoom
        healthBarVisible = step.healthBarVisible
        healthBarAlpha = step.healthBarAlpha
        healthBarOffsetX = step.healthBarOffsetX
        healthBarOffsetY = step.healthBarOffsetY
        opponentHealthBarColorArgb = step.opponentHealthBarColorArgb.toInt()
        playerHealthBarColorArgb = step.playerHealthBarColorArgb.toInt()
        arrowsVisible = step.arrowsVisible
        arrowsOpacity = step.arrowsOpacity
        screenBlackoutAlpha = step.screenBlackoutAlpha
        flashColorArgb = step.flashColorArgb.toInt()
        flashAlpha = step.flashAlpha
        flashOverHud = step.flashOverHud
        vignetteColorArgb = step.vignetteColorArgb.toInt()
        vignetteAlpha = step.vignetteAlpha
        vignetteWidth = step.vignetteWidth
        vignettePulse = step.vignettePulse
        vignetteOverHud = step.vignetteOverHud
        activePlayerIdx = step.activePlayerIdx
        activeOpponentIdx = step.activeOpponentIdx
        lastRatingCode = step.ratingCode
        ratingEventId = step.ratingEventId
        splashEventId = step.splashEventId
        splashLane = step.splashLane
        splashLanesMask = step.splashLanesMask
        pendingPreloadSceneIndex = step.preloadSceneIndex

        entityCount = step.entities.size
        entityIdsByIndex = step.entities.map { it.id }
        ensureEntityPool(entityCount)
        for (i in 0 until entityCount) {
            val src = step.entities[i]
            val dst = entitiesPool[i]
            dst.x = src.x
            dst.y = src.y
            dst.width = src.width
            dst.height = src.height
            dst.scale = src.scale
            dst.opacity = src.opacity
            dst.rotationDeg = src.rotationDeg
            dst.visible = src.visible
            dst.flipX = src.flipX
            dst.preloadRequested = src.preloadRequested
            dst.retired = src.retired
            dst.roleCode = when (src.role) {
                "background" -> 0
                "opponent" -> 1
                "player" -> 2
                else -> 3
            }
            val f = src.frame
            if (f != null && f.found && f.width > 0 && f.height > 0) {
                dst.hasFrame = true
                dst.frameRotated = f.rotated
                dst.atlasX = f.x
                dst.atlasY = f.y
                dst.atlasW = f.width
                dst.atlasH = f.height
                dst.offX = f.frameX
                dst.offY = f.frameY
                dst.logicalW = f.frameWidth
                dst.logicalH = f.frameHeight
                dst.pageIndex = f.pageIndex.coerceAtLeast(0)
            } else {
                dst.hasFrame = false
                dst.pageIndex = 0
            }
        }

        visibleNoteCount = step.visibleNotes.size
        ensureNotePool(visibleNoteCount)
        for (i in 0 until visibleNoteCount) {
            val src = step.visibleNotes[i]
            val dst = notesPool[i]
            dst.id = src.id
            dst.timeMs = src.timeMs
            dst.sustainMs = src.sustainMs
            dst.direction = src.direction
            dst.isPlayer = src.isPlayer
            dst.headHit = src.headHit
            dst.noteKindCode = src.noteKindCode
        }

        for (i in 0 until 8) {
            val src = step.strumOverrides.getOrNull(i)
            val dst = strumOverrides[i]
            if (src != null) {
                dst.offsetX = src.offsetX
                dst.offsetY = src.offsetY
                dst.angle = src.angle
                dst.scale = src.scale
                dst.alpha = src.alpha
            } else {
                dst.reset()
            }
        }

        dynamicCount = step.dynamicItems.size
        ensureDynamicPool(dynamicCount)
        for (i in 0 until dynamicCount) {
            val src = step.dynamicItems[i]
            val dst = dynamicPool[i]
            dst.isText = src.kind == "text"
            dst.isHud = src.isHud
            dst.visible = src.visible
            dst.x = src.x
            dst.y = src.y
            dst.width = src.width
            dst.height = src.height
            dst.opacity = src.opacity
            dst.angle = src.angle
            dst.colorArgb = src.colorArgb.toInt()
            dst.text = src.text
        }

        cachedJudgement = step.lastJudgement
        cachedCountdownLabel = step.countdownLabel
        cachedScriptError = step.scriptErrors.firstOrNull().orEmpty()
        cachedScriptLog = step.scriptLogs.lastOrNull().orEmpty()
        cachedDialogue = step.dialogue

        val v = step.video
        videoActive = v.active
        videoPhase = v.phase
        videoLayer = v.layer
        videoPauseSong = v.pauseSong
        videoSkipAllowed = v.skipAllowed
        videoMuteAudio = v.muteAudio
        videoLoop = v.loopClip
        videoFit16_9 = v.fit16_9
        videoVolume = v.volume
        videoNonce = v.nonce
        videoClipId = v.clipId
        videoFilePath = v.filePath
        preloadVideoNonce = v.preloadNonce
        preloadVideoId = v.preloadClipId
        preloadVideoPath = v.preloadFilePath
        cachedVideoState = v

        hudState = GameplayHudState(
            active = step.active,
            downscroll = step.downscroll,
            paused = step.paused,
            finished = step.finished,
            gameOver = step.gameOver,
            gameOverPhase = step.gameOverPhase,
            botplay = step.botplay,
            practiceMode = step.practiceMode,
            controlMode = step.controlMode,
            activeBpm = step.activeBpm,
            countdownStage = step.countdownStage,
            countdownLabel = cachedCountdownLabel,
            countdownProgress = step.countdownProgress,
            score = step.score,
            combo = step.combo,
            maxCombo = step.maxCombo,
            hits = step.hits,
            misses = step.misses,
            accuracyPct = step.accuracyPct,
            health = step.health,
            lastJudgement = cachedJudgement,
            hudVisible = step.hudVisible,
            hudOpacity = step.hudOpacity,
            hudZoom = step.hudZoom,
            healthBarVisible = step.healthBarVisible,
            healthBarAlpha = step.healthBarAlpha,
            healthBarOffsetX = step.healthBarOffsetX,
            healthBarOffsetY = step.healthBarOffsetY,
            opponentHealthBarColorArgb = step.opponentHealthBarColorArgb.toInt(),
            playerHealthBarColorArgb = step.playerHealthBarColorArgb.toInt(),
            arrowsVisible = step.arrowsVisible,
            arrowsOpacity = step.arrowsOpacity,
            activePlayerIdx = step.activePlayerIdx,
            activeOpponentIdx = step.activeOpponentIdx,
            dialogueActive = step.dialogue.active,
            dialogue = cachedDialogue,
            video = cachedVideoState,
            weekMode = step.weekMode,
            weekName = step.weekName,
            songTitle = step.songTitle,
            weekSongIndex = step.weekSongIndex,
            weekTotalSongs = step.weekTotalSongs,
            hasNextWeekSong = step.hasNextWeekSong,
            weekCumulativeScore = step.weekCumulativeScore,
            weekCumulativeMisses = step.weekCumulativeMisses,
            activeSceneIndex = step.activeSceneIndex,
            activeSceneName = step.activeSceneName,
            sceneRevision = step.sceneRevision,
            scriptError = cachedScriptError,
            scriptLog = cachedScriptLog
        )
            drawTick += 1L
        }
        onDrawTickCommitted?.invoke()
    }

    fun updateActiveSceneMetadata(
        entityIds: List<String>,
        activeSceneIndex: Int,
        activeSceneName: String,
        sceneRevision: Int
    ) {
        synchronized(renderLock) {
            entityIdsByIndex = entityIds
            hudState = hudState.copy(
                activeSceneIndex = activeSceneIndex,
                activeSceneName = activeSceneName,
                sceneRevision = sceneRevision
            )
            drawTick += 1L
        }
        onDrawTickCommitted?.invoke()
    }

    /**
     * Decodifica el paquete binario `BFGP` v2 escrito por Rust en `directBuffer`
     * reutilizando los pools sin crear objetos por frame.
     * Devuelve `true` cuando Rust señaló un cambio de escena en vivo (bit 14 de `masks`).
     */
    fun decodeFromDirectBuffer(byteCount: Int): Boolean {
        var committed = false
        var sceneChanged = false
        synchronized(renderLock) {
            if (byteCount < BINARY_HEADER_SIZE) return false
            val buf = directBuffer
            buf.position(0)
            buf.limit(byteCount)

            val magic = buf.int
            if (magic != BINARY_FRAME_MAGIC) return false

        val flags = buf.int
        /* val hudRev = */ buf.int
        val masks = buf.int
        val cdStage = buf.int
        val cdProgress = buf.float
        songPosMs = buf.double
        durationMs = buf.double
        scrollSpeed = buf.double
        activeBpm = buf.double
        cameraZoom = buf.float
        cameraShake = buf.float
        cameraX = buf.float
        cameraY = buf.float
        virtualWidth = buf.float
        virtualHeight = buf.float
        val healthVal = buf.float
        val hitsVal = buf.int
        val scoreVal = buf.long
        val comboVal = buf.int
        val maxComboVal = buf.int
        val missesVal = buf.int
        val accuracyVal = buf.float
        val hudOpVal = buf.float
        val hudZoomVal = buf.float
        ratingEventId = buf.int
        splashEventId = buf.int
        beatPhase = buf.float
        flashColorArgb = buf.int
        flashAlpha = buf.float
        activePlayerIdx = buf.short.toInt()
        activeOpponentIdx = buf.short.toInt()
        val entCount = buf.short.toInt() and 0xFFFF
        val noteCount = buf.short.toInt() and 0xFFFF
        val strumCount = buf.short.toInt() and 0xFFFF
        val dynCount = buf.short.toInt() and 0xFFFF
        vignetteColorArgb = buf.int
        vignetteAlpha = buf.float
        vignetteWidth = buf.float
        vignettePulse = buf.float

        active = (flags and 1) != 0
        downscroll = (flags and (1 shl 1)) != 0
        paused = (flags and (1 shl 2)) != 0
        finished = (flags and (1 shl 3)) != 0
        val classicMode = (flags and (1 shl 4)) != 0
        val hasHudStrings = (flags and (1 shl 5)) != 0
        hudVisible = (flags and (1 shl 6)) != 0
        flashOverHud = (flags and (1 shl 7)) != 0
        arrowsVisible = (flags and (1 shl 8)) == 0
        gameOver = (flags and (1 shl 9)) != 0
        gameOverPhase = (flags ushr 10) and 0x3
        botplay = (flags and (1 shl 12)) != 0
        practiceMode = (flags and (1 shl 13)) != 0
        vignetteOverHud = (flags and (1 shl 14)) != 0
        val dialogueActive = (flags and (1 shl 15)) != 0
        screenBlackoutAlpha = ((flags ushr 16) and 0xFF) / 255f
        arrowsOpacity = 1f - (((flags ushr 24) and 0xFF) / 255f)
        hudOpacity = hudOpVal
        hudZoom = hudZoomVal
        health = healthVal

        controlMode = if (classicMode) {
            MobileControlMode.ClassicHitbox.key
        } else {
            MobileControlMode.TapArrows.key
        }

        holdingLanesMask = masks and 0xFF
        opponentHoldingLanesMask = (masks ushr 8) and 0x0F
        lastRatingCode = (masks ushr 16) and 0xF
        splashLanesMask = (masks ushr 20) and 0xF
        splashLane = if (splashLanesMask != 0) {
            Integer.numberOfTrailingZeros(splashLanesMask).coerceIn(0, 3)
        } else {
            0
        }
        val hasScenePreload = (masks and (1 shl 13)) != 0
        sceneChanged = (masks and (1 shl 14)) != 0
        val hasHbPacket = (masks and (1 shl 15)) != 0
        val hasVideoPacket = (masks and (1 shl 24)) != 0
        videoActive = (masks and (1 shl 25)) != 0
        videoPhase = (masks ushr 26) and 0x3
        videoLayer = (masks ushr 28) and 0x3
        videoPauseSong = (masks and (1 shl 30)) != 0
        videoSkipAllowed = (masks and (1 shl 31)) != 0

        entityCount = entCount
        ensureEntityPool(entCount)
        for (i in 0 until entCount) {
            val dst = entitiesPool[i]
            dst.x = buf.float
            dst.y = buf.float
            dst.width = buf.float
            dst.height = buf.float
            dst.scale = buf.float
            dst.opacity = buf.float
            dst.rotationDeg = buf.float
            val ef = buf.int
            dst.visible = (ef and 1) != 0
            dst.flipX = (ef and (1 shl 1)) != 0
            dst.hasFrame = (ef and (1 shl 2)) != 0
            dst.frameRotated = (ef and (1 shl 3)) != 0
            dst.roleCode = (ef ushr 4) and 0x3
            dst.preloadRequested = (ef and (1 shl 6)) != 0
            dst.retired = (ef and (1 shl 7)) != 0
            dst.pageIndex = (ef ushr 8) and 0xFF
            dst.atlasX = buf.int
            dst.atlasY = buf.int
            dst.atlasW = buf.int
            dst.atlasH = buf.int
            dst.offX = buf.int
            dst.offY = buf.int
            dst.logicalW = buf.int
            dst.logicalH = buf.int
        }

        visibleNoteCount = noteCount
        ensureNotePool(noteCount)
        for (i in 0 until noteCount) {
            val dst = notesPool[i]
            dst.id = buf.long
            dst.timeMs = buf.double
            dst.sustainMs = buf.double
            val nf = buf.int
            dst.direction = nf and 0x3
            dst.isPlayer = (nf and (1 shl 2)) != 0
            dst.headHit = (nf and (1 shl 3)) != 0
            dst.noteKindCode = (nf ushr 4) and 0xF
        }

        for (i in 0 until 8) {
            if (i < strumCount && buf.remaining() >= 20) {
                val dst = strumOverrides[i]
                dst.offsetX = buf.float
                dst.offsetY = buf.float
                dst.angle = buf.float
                dst.scale = buf.float
                dst.alpha = buf.float
            } else {
                strumOverrides[i].reset()
            }
        }

        dynamicCount = dynCount
        ensureDynamicPool(dynCount)
        for (i in 0 until dynCount) {
            if (buf.remaining() < 34) {
                dynamicCount = i
                break
            }
            val dst = dynamicPool[i]
            dst.isText = buf.get().toInt() != 0
            dst.isHud = buf.get().toInt() != 0
            dst.visible = buf.get().toInt() != 0
            buf.get() // reserved
            dst.x = buf.float
            dst.y = buf.float
            dst.width = buf.float
            dst.height = buf.float
            dst.opacity = buf.float
            dst.angle = buf.float
            dst.colorArgb = buf.int
            dst.text = readUtf16LenStr(buf)
        }

        if (hasHudStrings && buf.remaining() >= 8) {
            cachedJudgement = readUtf16LenStr(buf)
            cachedCountdownLabel = readUtf16LenStr(buf)
            cachedScriptError = readUtf16LenStr(buf)
            cachedScriptLog = readUtf16LenStr(buf)
            if (dialogueActive && buf.remaining() >= 29) {
                val dLineIdx = buf.int
                val dTotalLines = buf.int
                val dSkipAllowed = buf.get().toInt() != 0
                val dSpeed = buf.float
                val dSpeaker = readUtf16LenStr(buf)
                val dDisplayName = readUtf16LenStr(buf)
                val dSide = readUtf16LenStr(buf)
                val dExpression = readUtf16LenStr(buf)
                val dBoxState = readUtf16LenStr(buf)
                val dSound = readUtf16LenStr(buf)
                val dText = readUtf16LenStr(buf)
                val dPortraitEntityId = readUtf16LenStr(buf).ifEmpty { null }
                cachedDialogue = GameplayDialogueState(
                    active = true,
                    lineIndex = dLineIdx,
                    totalLines = dTotalLines,
                    skipAllowed = dSkipAllowed,
                    speaker = dSpeaker,
                    displayName = dDisplayName,
                    side = dSide,
                    expression = dExpression,
                    boxState = dBoxState,
                    speed = dSpeed,
                    sound = dSound,
                    text = dText,
                    portraitEntityId = dPortraitEntityId
                )
            } else if (!dialogueActive) {
                cachedDialogue = GameplayDialogueState()
            }
        } else if (!dialogueActive) {
            cachedDialogue = GameplayDialogueState()
        }

        if (hasVideoPacket && buf.remaining() >= 18) {
            videoNonce = buf.int
            val vExt = buf.get().toInt() and 0xFF
            videoMuteAudio = (vExt and 1) != 0
            videoLoop = (vExt and (1 shl 1)) != 0
            videoFit16_9 = (vExt and (1 shl 2)) != 0
            videoVolume = (buf.get().toInt() and 0xFF) / 255f
            preloadVideoNonce = buf.int
            videoFilePath = readUtf16LenStr(buf)
            videoClipId = readUtf16LenStr(buf)
            preloadVideoPath = readUtf16LenStr(buf)
            preloadVideoId = readUtf16LenStr(buf)
        }

        if (hasHbPacket && buf.remaining() >= 21) {
            val hbFlags = buf.get().toInt() and 0xFF
            healthBarVisible = (hbFlags and 1) != 0
            healthBarAlpha = buf.float.coerceIn(0f, 1f)
            healthBarOffsetX = buf.float
            healthBarOffsetY = buf.float
            opponentHealthBarColorArgb = buf.int
            playerHealthBarColorArgb = buf.int
        }

        pendingPreloadSceneIndex = if (hasScenePreload && buf.remaining() >= 2) {
            buf.short.toInt()
        } else {
            -1
        }

        val prev = hudState
        val quantizedHealth = (healthVal * 200f).toInt()
        val prevHealth = (prev.health * 200f).toInt()
        val quantizedAcc = (accuracyVal * 10f).toInt()
        val prevAcc = (prev.accuracyPct * 10f).toInt()
        val quantizedHudOp = (hudOpVal * 50f).toInt()
        val prevHudOp = (prev.hudOpacity * 50f).toInt()
        val quantizedHudZoom = (hudZoomVal * 100f).toInt()
        val prevHudZoom = (prev.hudZoom * 100f).toInt()
        val quantizedArrowsOp = (arrowsOpacity * 50f).toInt()
        val prevArrowsOp = (prev.arrowsOpacity * 50f).toInt()
        val quantizedHbAlpha = (healthBarAlpha * 50f).toInt()
        val prevHbAlpha = (prev.healthBarAlpha * 50f).toInt()
        val quantizedHbOffX = (healthBarOffsetX * 4f).toInt()
        val prevHbOffX = (prev.healthBarOffsetX * 4f).toInt()
        val quantizedHbOffY = (healthBarOffsetY * 4f).toInt()
        val prevHbOffY = (prev.healthBarOffsetY * 4f).toInt()
        val countdownAnimating = cdStage in 0..2 && !paused && !finished && !gameOver

        val prevVid = prev.video
        val videoHudChanged = hasVideoPacket ||
            prevVid.active != videoActive ||
            prevVid.phase != videoPhase ||
            prevVid.layer != videoLayer ||
            prevVid.pauseSong != videoPauseSong ||
            prevVid.skipAllowed != videoSkipAllowed ||
            prevVid.muteAudio != videoMuteAudio ||
            prevVid.loopClip != videoLoop ||
            prevVid.fit16_9 != videoFit16_9 ||
            prevVid.nonce != videoNonce ||
            prevVid.preloadNonce != preloadVideoNonce

        val hudNeedsUpdate = hasHudStrings ||
            hasHbPacket ||
            videoHudChanged ||
            prev.active != active ||
            prev.downscroll != downscroll ||
            prev.paused != paused ||
            prev.finished != finished ||
            prev.gameOver != gameOver ||
            prev.gameOverPhase != gameOverPhase ||
            prev.botplay != botplay ||
            prev.practiceMode != practiceMode ||
            prev.controlMode != controlMode ||
            prev.countdownStage != cdStage ||
            prev.score != scoreVal ||
            prev.combo != comboVal ||
            prev.misses != missesVal ||
            prev.hits != hitsVal ||
            prev.hudVisible != hudVisible ||
            prev.healthBarVisible != healthBarVisible ||
            prevHbAlpha != quantizedHbAlpha ||
            prevHbOffX != quantizedHbOffX ||
            prevHbOffY != quantizedHbOffY ||
            prev.opponentHealthBarColorArgb != opponentHealthBarColorArgb ||
            prev.playerHealthBarColorArgb != playerHealthBarColorArgb ||
            prev.arrowsVisible != arrowsVisible ||
            prev.activePlayerIdx != activePlayerIdx ||
            prev.activeOpponentIdx != activeOpponentIdx ||
            prev.dialogueActive != dialogueActive ||
            prev.dialogue != cachedDialogue ||
            prevHealth != quantizedHealth ||
            prevAcc != quantizedAcc ||
            prevHudOp != quantizedHudOp ||
            prevHudZoom != quantizedHudZoom ||
            prevArrowsOp != quantizedArrowsOp ||
            countdownAnimating

        if (hudNeedsUpdate) {
            cachedDialogue = if (dialogueActive) {
                cachedDialogue.copy(active = true)
            } else {
                GameplayDialogueState()
            }
            cachedVideoState = GameplayVideoState(
                active = videoActive,
                phase = videoPhase,
                clipId = videoClipId,
                filePath = videoFilePath,
                layer = videoLayer,
                pauseSong = videoPauseSong,
                muteAudio = videoMuteAudio,
                loopClip = videoLoop,
                skipAllowed = videoSkipAllowed,
                fit16_9 = videoFit16_9,
                volume = videoVolume,
                nonce = videoNonce,
                preloadClipId = preloadVideoId,
                preloadFilePath = preloadVideoPath,
                preloadNonce = preloadVideoNonce
            )
            hudState = GameplayHudState(
                active = active,
                downscroll = downscroll,
                paused = paused,
                finished = finished,
                gameOver = gameOver,
                gameOverPhase = gameOverPhase,
                botplay = botplay,
                practiceMode = practiceMode,
                controlMode = controlMode,
                activeBpm = activeBpm,
                countdownStage = cdStage,
                countdownLabel = cachedCountdownLabel,
                countdownProgress = if (cdStage in 0..2) cdProgress else 0f,
                score = scoreVal,
                combo = comboVal,
                maxCombo = maxComboVal,
                hits = hitsVal,
                misses = missesVal,
                accuracyPct = accuracyVal,
                health = healthVal,
                lastJudgement = cachedJudgement,
                hudVisible = hudVisible,
                hudOpacity = hudOpVal,
                hudZoom = hudZoomVal,
                healthBarVisible = healthBarVisible,
                healthBarAlpha = healthBarAlpha,
                healthBarOffsetX = healthBarOffsetX,
                healthBarOffsetY = healthBarOffsetY,
                opponentHealthBarColorArgb = opponentHealthBarColorArgb,
                playerHealthBarColorArgb = playerHealthBarColorArgb,
                arrowsVisible = arrowsVisible,
                arrowsOpacity = arrowsOpacity,
                activePlayerIdx = activePlayerIdx,
                activeOpponentIdx = activeOpponentIdx,
                dialogueActive = dialogueActive,
                dialogue = cachedDialogue,
                video = cachedVideoState,
                weekMode = prev.weekMode,
                weekName = prev.weekName,
                songTitle = prev.songTitle,
                weekSongIndex = prev.weekSongIndex,
                weekTotalSongs = prev.weekTotalSongs,
                hasNextWeekSong = prev.hasNextWeekSong,
                weekCumulativeScore = prev.weekCumulativeScore,
                weekCumulativeMisses = prev.weekCumulativeMisses,
                activeSceneIndex = prev.activeSceneIndex,
                activeSceneName = prev.activeSceneName,
                sceneRevision = prev.sceneRevision,
                scriptError = cachedScriptError,
                scriptLog = cachedScriptLog
            )
        }

            drawTick += 1L
            committed = true
        }
        if (committed) {
            onDrawTickCommitted?.invoke()
        }
        return sceneChanged
    }

    private fun readUtf16LenStr(buf: ByteBuffer): String {
        if (buf.remaining() < 2) return ""
        val len = buf.short.toInt() and 0xFFFF
        if (len == 0) return ""
        if (buf.remaining() < len) return ""
        if (strScratch.size < len) {
            strScratch = ByteArray(maxOf(len, strScratch.size * 2))
        }
        buf.get(strScratch, 0, len)
        return String(strScratch, 0, len, Charsets.UTF_8)
    }

    private fun ensureEntityPool(count: Int) {
        while (entitiesPool.size < count) {
            entitiesPool.add(MutableGameplayEntity())
        }
    }

    private fun ensureNotePool(count: Int) {
        while (notesPool.size < count) {
            notesPool.add(MutableVisibleNote())
        }
    }

    private fun ensureDynamicPool(count: Int) {
        while (dynamicPool.size < count) {
            dynamicPool.add(MutableDynamicDrawable())
        }
    }
}
