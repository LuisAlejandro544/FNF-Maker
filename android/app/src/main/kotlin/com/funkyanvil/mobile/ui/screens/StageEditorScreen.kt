// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/StageEditorScreen.kt
// Propósito: Coordinador del editor visual de escenario en 3 columnas modulares:
// capas Z-order virtualizadas (`StageLayersPanel`), lienzo interactivo 16:9 con barras rápidas
// (`StageCanvasPreview`) e inspector con pestañas (`StageEntityInspector` / `StageCameraInspector`)
// sincronizados con `StageLiveTransformState` para fluidez de 60 FPS en pantalla horizontal.

package com.funkyanvil.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.funkyanvil.mobile.CAMERA_SELECTION_ID
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.ProjectSnapshot
import com.funkyanvil.mobile.StageEntitySnapshot
import com.funkyanvil.mobile.ui.screens.stage.StageCameraInspector
import com.funkyanvil.mobile.ui.screens.stage.StageCanvasPreview
import com.funkyanvil.mobile.ui.screens.stage.StageEntityInspector
import com.funkyanvil.mobile.ui.screens.stage.StageLayersPanel
import com.funkyanvil.mobile.ui.screens.stage.StageLiveTransformState
import com.funkyanvil.mobile.ui.theme.StudioColors

@Composable
fun StageEditorScreen(
    snapshot: ProjectSnapshot,
    selectedEntityId: String,
    entityBitmaps: Map<String, LoadedEntityBitmap>,
    onSelectEntity: (String) -> Unit,
    onAddEntity: (name: String, role: String) -> Unit,
    onUpdateEntity: (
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
    ) -> Unit,
    onReorderEntity: (entityId: String, action: String) -> Unit,
    onRemoveEntity: (entityId: String) -> Unit,
    onClearScene: () -> Unit,
    onRequestImportPng: (entityId: String) -> Unit,
    onUpdateCamera: (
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
    ) -> Unit,
    onUpdateCameraVignette: (
        enabled: Boolean,
        colorHex: String,
        alpha: Float,
        width: Float,
        pulse: Float,
        overHud: Boolean,
        commitSave: Boolean
    ) -> Unit,
    onSelectCameraSlot: (slotIndex: Int) -> Unit,
    onUpdateCameraSlot: (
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
    ) -> Unit,
    onAddCustomCamera: (
        name: String,
        targetKind: String,
        targetEntityId: String?,
        x: Float,
        y: Float,
        zoom: Float,
        smoothSpeed: Float,
        panStrength: Float
    ) -> Unit,
    onRemoveCustomCamera: (slotIndex: Int) -> Unit,
    onOpenCameraScript: () -> Unit,
    onImportStageConfig: () -> Unit,
    onOpenFilesGuide: () -> Unit,
    onSelectScene: (Int) -> Unit = {},
    onAddScene: (name: String, copyFromIndex: Int) -> Unit = { _, _ -> },
    onRenameScene: (sceneIndex: Int, newName: String) -> Unit = { _, _ -> },
    onDeleteScene: (Int) -> Unit = {},
    onSelectWeekSong: (Int) -> Unit = {},
    onAddWeekSong: (title: String, copyStageFromActive: Boolean) -> Unit = { _, _ -> }
) {
    val entities = snapshot.stageEntities
    val stageCamera = snapshot.stageCamera
    val scenes = snapshot.scenes
    val songs = snapshot.songs
    val activeSongIndex = snapshot.activeSongIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
    val activeSceneIndex = snapshot.activeSceneIndex.coerceIn(0, (scenes.size - 1).coerceAtLeast(0))
    val activeSceneName = scenes.getOrNull(activeSceneIndex)?.name ?: "Escena 1"
    val activeSongTitle = songs.getOrNull(activeSongIndex)?.title ?: snapshot.chart.title
    val isCameraSelected = selectedEntityId == CAMERA_SELECTION_ID
    val selected = remember(entities, selectedEntityId, isCameraSelected) {
        if (isCameraSelected) null else (entities.find { it.id == selectedEntityId } ?: entities.firstOrNull())
    }
    var stepPx by remember { mutableIntStateOf(10) }
    var showGrid by remember { mutableStateOf(true) }
    var wideView by remember { mutableStateOf(false) }
    var lockedEntityIds by remember { mutableStateOf(emptySet<String>()) }
    var pendingDeleteEntity by remember { mutableStateOf<StageEntitySnapshot?>(null) }
    var confirmClearScene by remember { mutableStateOf(false) }
    var addSceneCopyFrom by remember { mutableStateOf<Int?>(null) }
    var showAddFullSongSceneDialog by remember { mutableStateOf(false) }
    var newFullSongTitleDraft by remember { mutableStateOf("") }
    var newFullSongCopyStage by remember { mutableStateOf(true) }
    var newSceneNameDraft by remember { mutableStateOf("") }
    var renameSceneDraft by remember { mutableStateOf<String?>(null) }
    var confirmDeleteActiveScene by remember { mutableStateOf(false) }
    val liveTransform = remember { StageLiveTransformState() }

    fun toggleLock(id: String) {
        lockedEntityIds = if (lockedEntityIds.contains(id)) {
            lockedEntityIds - id
        } else {
            lockedEntityIds + id
        }
    }

    LaunchedEffect(
        selected?.id,
        selected?.x,
        selected?.y,
        selected?.scale,
        selected?.opacity
    ) {
        liveTransform.syncFromEntity(selected)
    }

    LaunchedEffect(
        stageCamera,
        entities
    ) {
        liveTransform.syncFromCamera(stageCamera, entities)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = null,
                    tint = StudioColors.AccentAmber,
                    modifier = Modifier.size(16.dp)
                )
                if (songs.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        songs.forEach { song ->
                            val isSongAct = song.index == activeSongIndex
                            Surface(
                                modifier = Modifier.clickable { onSelectWeekSong(song.index) },
                                shape = RoundedCornerShape(7.dp),
                                color = if (isSongAct) StudioColors.AccentEmerald.copy(alpha = 0.2f) else StudioColors.BgCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSongAct) StudioColors.AccentEmerald else StudioColors.BorderSubtle
                                )
                            ) {
                                Text(
                                    text = "${song.index + 1}. ${song.title}",
                                    color = if (isSongAct) StudioColors.AccentEmerald else StudioColors.TextMuted,
                                    fontSize = 10.sp,
                                    fontWeight = if (isSongAct) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "$activeSongTitle · Escena ${activeSceneIndex + 1}/${scenes.size.coerceAtLeast(1)}:",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (scenes.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = StudioColors.AccentAmber.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, StudioColors.AccentAmber)
                        ) {
                            Text(
                                text = "Escena 1 (${entities.size})",
                                color = StudioColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    } else {
                        scenes.forEach { sc ->
                            val isAct = sc.index == activeSceneIndex
                            Surface(
                                modifier = Modifier.clickable { onSelectScene(sc.index) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isAct) StudioColors.AccentAmber.copy(alpha = 0.18f) else StudioColors.BgCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isAct) StudioColors.AccentAmber else StudioColors.BorderSubtle
                                )
                            ) {
                                Text(
                                    text = "${sc.name} (${sc.entityCount})",
                                    color = if (isAct) StudioColors.AccentAmber else StudioColors.TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isAct) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { renameSceneDraft = activeSceneName },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Renombrar escena",
                        tint = StudioColors.TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (scenes.size > 1) {
                    IconButton(
                        onClick = { confirmDeleteActiveScene = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Eliminar escena",
                            tint = StudioColors.AccentCoral,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        newSceneNameDraft = "Escena ${scenes.size + 1}"
                        addSceneCopyFrom = -1
                    },
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Vacía", fontSize = 11.sp)
                }
                Button(
                    onClick = {
                        newSceneNameDraft = "$activeSceneName (Copia)"
                        addSceneCopyFrom = activeSceneIndex
                    },
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentAmber,
                        contentColor = Color(0xFF1F1202)
                    )
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Copiar", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = {
                        newFullSongTitleDraft = "Escena / Canción ${songs.size + 1}"
                        newFullSongCopyStage = true
                        showAddFullSongSceneDialog = true
                    },
                    contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentEmerald,
                        contentColor = Color(0xFF041A11)
                    )
                ) {
                    Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("+ Canción / Chart", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        StageLayersPanel(
            entities = entities,
            selected = selected,
            stageCamera = stageCamera,
            isCameraSelected = isCameraSelected,
            lockedEntityIds = lockedEntityIds,
            onSelectEntity = onSelectEntity,
            onSelectCamera = { onSelectEntity(CAMERA_SELECTION_ID) },
            onToggleCameraEnabled = {
                onUpdateCamera(
                    !stageCamera.enabled,
                    stageCamera.baseX,
                    stageCamera.baseY,
                    stageCamera.baseZoom,
                    stageCamera.followMode,
                    stageCamera.followIntervalBeats,
                    stageCamera.smoothSpeed,
                    stageCamera.panStrength,
                    stageCamera.clampToBackground,
                    true
                )
            },
            onAddEntity = onAddEntity,
            onImportStageConfig = onImportStageConfig,
            onOpenFilesGuide = onOpenFilesGuide,
            onToggleVisibility = { ent ->
                onUpdateEntity(
                    ent.id,
                    ent.displayName,
                    ent.role,
                    0f,
                    0f,
                    ent.x,
                    ent.y,
                    false,
                    ent.scale,
                    ent.opacity,
                    !ent.visible,
                    ent.flipX,
                    true
                )
            },
            onReorderEntity = onReorderEntity,
            onRemoveEntity = { ent -> pendingDeleteEntity = ent },
            onClearScene = {
                if (entities.isNotEmpty()) {
                    confirmClearScene = true
                }
            },
            modifier = Modifier.weight(0.24f)
        )

        StageCanvasPreview(
            entities = entities,
            selected = selected,
            stageCamera = stageCamera,
            isCameraSelected = isCameraSelected,
            showGrid = showGrid,
            wideView = wideView,
            lockedEntityIds = lockedEntityIds,
            entityBitmaps = entityBitmaps,
            liveTransform = liveTransform,
            onToggleGrid = { showGrid = !showGrid },
            onToggleWideView = { wideView = !wideView },
            onToggleSelectedLock = { selected?.let { toggleLock(it.id) } },
            onSelectEntity = onSelectEntity,
            onSelectCamera = { onSelectEntity(CAMERA_SELECTION_ID) },
            onSelectCameraSlot = onSelectCameraSlot,
            onUpdateEntity = onUpdateEntity,
            onUpdateCameraSlot = onUpdateCameraSlot,
            modifier = Modifier.weight(0.45f)
        )

        // Columna derecha: Inspector de Cámara o del objeto seleccionado
        Surface(
            modifier = Modifier
                .weight(0.31f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(12.dp),
            color = StudioColors.BgPanel,
            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
        ) {
            if (isCameraSelected) {
                StageCameraInspector(
                    camera = stageCamera,
                    entities = entities,
                    stepPx = stepPx,
                    liveTransform = liveTransform,
                    onStepChange = { stepPx = it },
                    onUpdateCamera = onUpdateCamera,
                    onUpdateCameraVignette = onUpdateCameraVignette,
                    onSelectCameraSlot = onSelectCameraSlot,
                    onUpdateCameraSlot = onUpdateCameraSlot,
                    onAddCustomCamera = onAddCustomCamera,
                    onRemoveCustomCamera = onRemoveCustomCamera,
                    onOpenCameraScript = onOpenCameraScript
                )
            } else if (selected == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (entities.isEmpty()) "Escena vacía · Usa + Objeto" else "Selecciona una capa",
                        color = StudioColors.TextMuted,
                        fontSize = 12.sp
                    )
                }
            } else {
                StageEntityInspector(
                    entity = selected,
                    stepPx = stepPx,
                    isLocked = lockedEntityIds.contains(selected.id),
                    liveTransform = liveTransform,
                    onStepChange = { stepPx = it },
                    onToggleLock = { toggleLock(selected.id) },
                    onUpdate = onUpdateEntity,
                    onRequestImportPng = { onRequestImportPng(selected.id) },
                    onRemoveEntity = { pendingDeleteEntity = selected }
                )
            }
        }
        }
    }

    addSceneCopyFrom?.let { copyIdx ->
        AlertDialog(
            onDismissRequest = { addSceneCopyFrom = null },
            containerColor = StudioColors.BgPanel,
            title = {
                Text(
                    text = if (copyIdx >= 0) "Copiar sub-escena visual" else "Nueva sub-escena visual",
                    color = StudioColors.TextPrimary,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Las sub-escenas visuales comparten la misma música y chart de \"$activeSongTitle\" (ideales para cambios en vivo con setStageScene).",
                        color = StudioColors.TextMuted,
                        fontSize = 11.sp
                    )
                    OutlinedTextField(
                        value = newSceneNameDraft,
                        onValueChange = { newSceneNameDraft = it },
                        singleLine = true,
                        label = { Text("Nombre de la sub-escena", fontSize = 11.sp) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val targetName = newSceneNameDraft.trim().ifBlank { "Escena ${scenes.size + 1}" }
                        addSceneCopyFrom = null
                        onAddScene(targetName, copyIdx)
                    }
                ) {
                    Text("Crear", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { addSceneCopyFrom = null }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }

    if (showAddFullSongSceneDialog) {
        AlertDialog(
            onDismissRequest = { showAddFullSongSceneDialog = false },
            containerColor = StudioColors.BgPanel,
            title = {
                Text(
                    text = "Nueva Escena Completa (Chart + Música)",
                    color = StudioColors.TextPrimary,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Crea una nueva canción en tu Semana con su propio Chart aparte, su propio mezclador de Audio (1-3 pistas) y su Escenario 1.",
                        color = StudioColors.TextMuted,
                        fontSize = 11.5.sp
                    )
                    OutlinedTextField(
                        value = newFullSongTitleDraft,
                        onValueChange = { newFullSongTitleDraft = it },
                        singleLine = true,
                        label = { Text("Nombre de la nueva canción / escena", fontSize = 11.sp) }
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { newFullSongCopyStage = !newFullSongCopyStage },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Heredar personajes y fondo actuales",
                            color = StudioColors.TextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = newFullSongCopyStage,
                            onCheckedChange = { newFullSongCopyStage = it }
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanTitle = newFullSongTitleDraft.trim()
                            .ifBlank { "Canción ${songs.size + 1}" }
                        showAddFullSongSceneDialog = false
                        onAddWeekSong(cleanTitle, newFullSongCopyStage)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentEmerald,
                        contentColor = Color(0xFF041A11)
                    )
                ) {
                    Text("Crear con Chart + Audio propios", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddFullSongSceneDialog = false }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }

    renameSceneDraft?.let { draft ->
        AlertDialog(
            onDismissRequest = { renameSceneDraft = null },
            containerColor = StudioColors.BgPanel,
            title = {
                Text("Renombrar escena", color = StudioColors.TextPrimary, fontSize = 15.sp)
            },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { renameSceneDraft = it },
                    singleLine = true,
                    label = { Text("Nombre", fontSize = 11.sp) }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draft.trim()
                        renameSceneDraft = null
                        if (trimmed.isNotEmpty()) {
                            onRenameScene(activeSceneIndex, trimmed)
                        }
                    }
                ) {
                    Text("Guardar", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renameSceneDraft = null }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }

    if (confirmDeleteActiveScene && scenes.size > 1) {
        AlertDialog(
            onDismissRequest = { confirmDeleteActiveScene = false },
            containerColor = StudioColors.BgPanel,
            title = {
                Text("¿Eliminar \"$activeSceneName\"?", color = StudioColors.TextPrimary, fontSize = 15.sp)
            },
            text = {
                Text(
                    text = "Se quitará esta escena de la canción actual. Las otras escenas de la canción no se verán afectadas.",
                    color = StudioColors.TextMuted,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteActiveScene = false
                        onDeleteScene(activeSceneIndex)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentCoral,
                        contentColor = Color.White
                    )
                ) {
                    Text("Eliminar", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmDeleteActiveScene = false }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }

    pendingDeleteEntity?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntity = null },
            containerColor = StudioColors.BgPanel,
            title = {
                Text(
                    text = "¿Eliminar capa de la escena?",
                    color = StudioColors.TextPrimary,
                    fontSize = 15.sp
                )
            },
            text = {
                Text(
                    text = "Se quitará \"${target.displayName}\" (${target.roleLabel}) de la escena actual y se limpiará cualquier enfoque directo de cámara a esta capa.",
                    color = StudioColors.TextMuted,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteEntity = null
                        onRemoveEntity(target.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentCoral,
                        contentColor = Color.White
                    )
                ) {
                    Text("Eliminar", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingDeleteEntity = null }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }

    if (confirmClearScene) {
        AlertDialog(
            onDismissRequest = { confirmClearScene = false },
            containerColor = StudioColors.BgPanel,
            title = {
                Text(
                    text = "¿Vaciar toda la escena?",
                    color = StudioColors.TextPrimary,
                    fontSize = 15.sp
                )
            },
            text = {
                Text(
                    text = "Se eliminarán las ${entities.size} capas de la escena actual para que puedas armarla desde cero. Las pistas de audio, chart y scripts se conservarán intactos.",
                    color = StudioColors.TextMuted,
                    fontSize = 12.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmClearScene = false
                        onClearScene()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentCoral,
                        contentColor = Color.White
                    )
                ) {
                    Text("Vaciar escena", fontSize = 12.sp)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { confirmClearScene = false }) {
                    Text("Cancelar", color = StudioColors.TextPrimary, fontSize = 12.sp)
                }
            }
        )
    }
}
