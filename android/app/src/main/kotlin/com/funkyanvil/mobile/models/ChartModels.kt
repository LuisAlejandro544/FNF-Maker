// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/models/ChartModels.kt
// Propósito: Snapshots inmutables relacionados con el chart rítmico: notas visibles,
// eventos por step, secciones, configuración de blackout/HUD inicial y resumen del chart.

package com.funkyanvil.mobile

data class ChartEventSnapshot(
    val timeMs: Double = 0.0,
    val name: String = "",
    val value1: String = "",
    val value2: String = ""
)

data class ChartSectionSnapshot(
    val index: Int = 0,
    val startMs: Double = 0.0,
    val lengthInSteps: Int = 16,
    val mustHitSection: Boolean = true,
    val bpm: Double = 128.0,
    val changeBpm: Boolean = false,
    val altAnim: Boolean = false,
    val gfSection: Boolean = false,
    val cameraSlot: Int? = null
)

data class ChartIntroUiSnapshot(
    val startBlackout: Boolean = false,
    val blackoutAlpha: Float = 1.0f,
    val hideHud: Boolean = false,
    val hideArrows: Boolean = false,
    val revealOnSongStart: Boolean = true,
    val revealDelayMs: Double = 0.0,
    val fadeSec: Float = 0.65f
)

data class VisibleNote(
    val id: Long,
    val timeMs: Double,
    val direction: Int,
    val isPlayer: Boolean,
    val sustainMs: Double,
    val headHit: Boolean = false,
    val noteType: String = "default",
    val noteKindCode: Int = 0
)

data class ChartSnapshot(
    val title: String = "Demo Pulse",
    val bpm: Double = 120.0,
    val speed: Double = 1.8,
    val needsVoices: Boolean = true,
    val player1: String = "player_main",
    val player2: String = "opponent_main",
    val gfVersion: String = "stage_speakers",
    val stage: String = "main_stage",
    val sectionCount: Int = 0,
    val totalNotes: Int = 0,
    val playerNotes: Int = 0,
    val opponentNotes: Int = 0,
    val sustainNotes: Int = 0,
    val durationMs: Double = 0.0,
    val densityBuckets: List<Int> = emptyList(),
    val sourcePath: String? = null,
    val introUi: ChartIntroUiSnapshot = ChartIntroUiSnapshot(),
    val sections: List<ChartSectionSnapshot> = emptyList(),
    val notes: List<VisibleNote> = emptyList(),
    val events: List<ChartEventSnapshot> = emptyList()
)

data class DialogueLineSnapshot(
    val index: Int = 0,
    val speaker: String = "",
    val displayName: String = "",
    val side: String = "left",
    val text: String = "",
    val expression: String = "normal",
    val boxState: String = "normal",
    val speed: Float = 0.045f,
    val sound: String = "",
    val portraitEntityId: String? = null
)

data class DialoguePortraitAnimSnapshot(
    val name: String = "normal",
    val idleName: String = "",
    val loopName: String? = null,
    val idleOffsetX: Float = 0f,
    val idleOffsetY: Float = 0f,
    val loopOffsetX: Float = 0f,
    val loopOffsetY: Float = 0f,
    val fps: Float = 24f,
    val looped: Boolean = false,
    val idleFrames: List<SparrowFrameInfo> = emptyList(),
    val loopFrames: List<SparrowFrameInfo> = emptyList()
)

data class DialoguePortraitSnapshot(
    val id: String = "",
    val displayName: String = "",
    val side: String = "left",
    val imageStem: String? = null,
    val imagePath: String? = null,
    val xmlName: String? = null,
    val configName: String? = null,
    val positionX: Float = 0f,
    val positionY: Float = 0f,
    val scale: Float = 1f,
    val flipX: Boolean = false,
    val noAntialiasing: Boolean = false,
    val sourceFormat: String = "psych_portrait",
    val defaultFrame: SparrowFrameInfo? = null,
    val animations: List<DialoguePortraitAnimSnapshot> = emptyList()
)

data class DialogueBubbleAnimSnapshot(
    val name: String = "normal",
    val idleName: String = "",
    val loopName: String? = null,
    val idleOffsetX: Float = 0f,
    val idleOffsetY: Float = 0f,
    val loopOffsetX: Float = 0f,
    val loopOffsetY: Float = 0f,
    val fps: Float = 24f,
    val looped: Boolean = true,
    val idleFrames: List<SparrowFrameInfo> = emptyList(),
    val loopFrames: List<SparrowFrameInfo> = emptyList()
)

data class DialogueBubbleSnapshot(
    val imageStem: String? = null,
    val imagePath: String? = null,
    val xmlName: String? = null,
    val configName: String? = null,
    val positionX: Float = 0f,
    val positionY: Float = 0f,
    val textOffsetX: Float = 0f,
    val textOffsetY: Float = 0f,
    val scale: Float = 1f,
    val flipX: Boolean = false,
    val noAntialiasing: Boolean = false,
    val sourceFormat: String = "psych",
    val defaultFrame: SparrowFrameInfo? = null,
    val animations: List<DialogueBubbleAnimSnapshot> = emptyList()
)

data class DialogueConfigSnapshot(
    val enabled: Boolean = false,
    val skipAllowed: Boolean = true,
    val boxStyle: String = "normal",
    val sourceFormat: String? = null,
    val sourceName: String? = null,
    val activeAtStart: Boolean = false,
    val lines: List<DialogueLineSnapshot> = emptyList(),
    val portraits: List<DialoguePortraitSnapshot> = emptyList(),
    val bubble: DialogueBubbleSnapshot? = null
)
