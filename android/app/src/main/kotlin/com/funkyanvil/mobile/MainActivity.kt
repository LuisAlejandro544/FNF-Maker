// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/MainActivity.kt
// Propósito: Actividad principal (`ComponentActivity` + Jetpack Compose) conectada al motor
// nativo Rust (`libpulse_android.so`) vía JNI a través de `StudioViewModel`.
// Configura pantalla horizontal de borde a borde respetando muescas/cámara (`displayCutoutPadding`),
// barra de navegación lateral compacta (`StudioNavRail`) y selector nativo SAF en `Dispatchers.IO`.

package com.funkyanvil.mobile

import android.app.Activity
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.funkyanvil.mobile.ai.AiAssistantUiState
import com.funkyanvil.mobile.gfx.RenderBackendKind
import com.funkyanvil.mobile.ui.components.StudioEqualizerBars
import com.funkyanvil.mobile.ui.components.StudioGlowingProgressBar
import com.funkyanvil.mobile.ui.components.StudioNavRail
import com.funkyanvil.mobile.ui.components.StudioOrbitProgressRing
import com.funkyanvil.mobile.ui.popups.AppUpdateDialog
import com.funkyanvil.mobile.ui.popups.ArrowSkinDialog
import com.funkyanvil.mobile.ui.popups.ChangelogWelcomeDialog
import com.funkyanvil.mobile.ui.popups.CharacterIconsDialog
import com.funkyanvil.mobile.ui.popups.CountdownAssetsDialog
import com.funkyanvil.mobile.ui.popups.DevApiDialog
import com.funkyanvil.mobile.ui.popups.DialogueEditorDialog
import com.funkyanvil.mobile.ui.popups.ModFilesGuideDialog
import com.funkyanvil.mobile.ui.popups.VideoCutscenesDialog
import com.funkyanvil.mobile.ui.screens.AudioAdaptScreen
import com.funkyanvil.mobile.ui.screens.AudioScreen
import com.funkyanvil.mobile.ui.screens.ChartScreen
import com.funkyanvil.mobile.ui.screens.GameplayScreen
import com.funkyanvil.mobile.ui.screens.HotCompileScreen
import com.funkyanvil.mobile.ui.screens.HubScreen
import com.funkyanvil.mobile.ui.screens.ProjectLoadingScreen
import com.funkyanvil.mobile.ui.screens.ProjectsScreen
import com.funkyanvil.mobile.ui.screens.ScriptAiAssistantScreen
import com.funkyanvil.mobile.ui.screens.ScriptStudioScreen
import com.funkyanvil.mobile.ui.screens.SpriteLabScreen
import com.funkyanvil.mobile.ui.screens.StageEditorScreen
import com.funkyanvil.mobile.ui.theme.FunkyAnvilTheme
import com.funkyanvil.mobile.ui.theme.StudioColors
import com.funkyanvil.mobile.update.AppUpdateUiState
import java.io.File

class MainActivity : ComponentActivity() {

    private val studioViewModel: StudioViewModel by viewModels()

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                studioViewModel.onUriPicked(uri)
            }
        }

    private val createChartDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
            if (uri != null) {
                studioViewModel.exportChartToUri(uri)
            }
        }

    private val createDialogueDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
            if (uri != null) {
                studioViewModel.exportDialogueToUri(uri)
            }
        }

    private val createModDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
            if (uri != null) {
                studioViewModel.onExportModUriPicked(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            launchCrashScreen(
                "Error inesperado en FunkyAnvil Mobile",
                throwable.stackTraceToString()
            )
            try {
                Thread.sleep(150)
            } catch (_: InterruptedException) {
            }
            Process.killProcess(Process.myPid())
        }

        try {
            NativeEngineBridge.ensureLoaded()
        } catch (t: Throwable) {
            launchCrashScreen(
                "No se pudo cargar el motor nativo Rust (libpulse_android.so)",
                t.stackTraceToString()
            )
            finish()
            return
        }

        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(0xFF101012.toInt()))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        configureImmersiveLandscape()

        studioViewModel.registerPickerLauncher { mimeTypes ->
            openDocumentLauncher.launch(mimeTypes)
        }
        studioViewModel.registerExportChartLauncher { suggestedName ->
            createChartDocumentLauncher.launch(suggestedName)
        }
        studioViewModel.registerExportDialogueLauncher { suggestedName ->
            createDialogueDocumentLauncher.launch(suggestedName)
        }
        studioViewModel.registerExportModLauncher { suggestedName ->
            createModDocumentLauncher.launch(suggestedName)
        }

        setContent {
            FunkyAnvilTheme {
                val state by studioViewModel.uiState.collectAsStateWithLifecycle()
                val aiState by studioViewModel.aiState.collectAsStateWithLifecycle()
                val updateState by studioViewModel.updateState.collectAsStateWithLifecycle()
                FunkyAnvilRootContent(
                    state = state,
                    aiState = aiState,
                    updateState = updateState,
                    viewModel = studioViewModel
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        configureImmersiveLandscape()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            configureImmersiveLandscape()
        }
    }

    override fun onPause() {
        super.onPause()
        studioViewModel.flushSave()
    }

    override fun onStop() {
        studioViewModel.flushSave()
        super.onStop()
    }

    private fun configureImmersiveLandscape() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun launchCrashScreen(title: String, details: String) {
        try {
            File(filesDir, "last_java_crash.txt").writeText("$title\n\n$details")
        } catch (_: Throwable) {
        }
        val intent = Intent(this, CrashReportActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(CrashReportActivity.EXTRA_TITLE, title)
            putExtra(CrashReportActivity.EXTRA_DETAILS, details)
        }
        startActivity(intent)
    }
}

@Composable
private fun FunkyAnvilRootContent(
    state: StudioUiState,
    aiState: AiAssistantUiState,
    updateState: AppUpdateUiState,
    viewModel: StudioViewModel
) {
    val context = LocalContext.current
    val isGameplayScreen = state.initialized &&
        !state.isLoadingProject &&
        state.hasSelectedProject &&
        state.currentScreen == StudioScreen.Gameplay
    val isGlesGameplayScreen = isGameplayScreen &&
        RenderBackendKind.fromKey(state.snapshot.preferredRenderBackend) != RenderBackendKind.Canvas2d

    val hostActivity = context as? Activity
    DisposableEffect(hostActivity, isGlesGameplayScreen) {
        val window = hostActivity?.window
        if (window != null && isGlesGameplayScreen) {
            // Quitar el fondo opaco de PhoneWindow para permitir el hole-punching del GLSurfaceView
            window.setBackgroundDrawable(ColorDrawable(AndroidColor.TRANSPARENT))
        }
        onDispose {
            if (window != null && isGlesGameplayScreen) {
                window.setBackgroundDrawable(ColorDrawable(0xFF101012.toInt()))
            }
        }
    }

    Row(
        modifier = when {
            isGlesGameplayScreen -> Modifier.fillMaxSize()
            isGameplayScreen -> Modifier
                .fillMaxSize()
                .background(StudioColors.BgDark)
            else -> Modifier
                .fillMaxSize()
                .background(StudioColors.BgDark)
                .displayCutoutPadding()
                .imePadding()
        }
    ) {
        if (!state.initialized) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.52f)
                        .padding(16.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = StudioColors.BgPanel,
                    border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 26.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StudioOrbitProgressRing(
                            progress = 0.5f,
                            indeterminate = true,
                            size = 68.dp,
                            strokeWidth = 4.5.dp
                        ) {
                            StudioEqualizerBars(barCount = 4, maxHeight = 20.dp, barWidth = 4.dp)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "FunkyAnvil Mobile",
                                color = StudioColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Preparando tu estudio musical...",
                                color = StudioColors.TextMuted,
                                fontSize = 12.sp
                            )
                        }
                        StudioGlowingProgressBar(
                            progress = 0.5f,
                            indeterminate = true,
                            height = 6.dp
                        )
                    }
                }
            }
            return@Row
        }

        if (state.isLoadingProject) {
            ProjectLoadingScreen(
                projectName = state.loadingProjectName,
                phase = state.loadingPhase,
                progress = state.loadingProgress,
                gfxCapabilities = state.gfxCapabilities,
                preferredBackend = state.snapshot.preferredRenderBackend
            )
            return@Row
        }

        if (!state.hasSelectedProject) {
            Box(Modifier.fillMaxSize()) {
                ProjectsScreen(
                    projects = state.projects,
                    activeProjectName = state.snapshot.name,
                    isLobbyMode = true,
                    gfxCapabilities = state.gfxCapabilities,
                    activeRenderBackend = state.snapshot.preferredRenderBackend,
                    onReturnToLobby = null,
                    onCreateProject = { name, author -> viewModel.createProject(name, author) },
                    onImportModPackage = { viewModel.requestImport(ImportKind.ModPackage) },
                    onOpenProject = { id -> viewModel.openProject(id) },
                    onExportProject = { id, name -> viewModel.requestExportModPackage(id, name) },
                    onDuplicateProject = { id -> viewModel.duplicateProject(id) },
                    onDeleteProject = { id -> viewModel.deleteProject(id) },
                    onOpenChangelog = { viewModel.openChangelogDialog() }
                )

                val lobbyBanner = state.statusBanner
                if (!lobbyBanner.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgElevated,
                        border = BorderStroke(
                            1.dp,
                            if (state.statusIsError) StudioColors.AccentCoral else StudioColors.AccentEmerald
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.statusIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (state.statusIsError) StudioColors.AccentCoral else StudioColors.AccentEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(lobbyBanner, color = StudioColors.TextPrimary, fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = { viewModel.dismissBanner() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
            if (state.changelogDialogOpen) {
                ChangelogWelcomeDialog(
                    changelogMarkdown = state.changelogMarkdown,
                    isCheckingUpdate = updateState.isChecking,
                    onCheckUpdatesNow = { viewModel.checkForAppUpdates(manual = true) },
                    onDismiss = { viewModel.dismissChangelogDialog() }
                )
            } else if (updateState.dialogOpen) {
                AppUpdateDialog(
                    updateState = updateState,
                    onDownloadAndInstall = { viewModel.downloadAndInstallUpdate(context) },
                    onOpenInstallPermissionSettings = { viewModel.openInstallPermissionSettings(context) },
                    onOpenInBrowser = { viewModel.openUpdateReleaseInBrowser(context) },
                    onDismiss = { viewModel.dismissUpdateDialog() }
                )
            }
            return@Row
        }

        if (state.currentScreen != StudioScreen.Gameplay &&
            state.currentScreen != StudioScreen.HotCompile &&
            state.currentScreen != StudioScreen.AudioAdapt
        ) {
            StudioNavRail(
                currentScreen = state.currentScreen,
                onNavigate = { viewModel.navigateTo(it) },
                onOpenArrowSkin = { viewModel.setArrowSkinDialogOpen(true) },
                onCompileAndPlay = { viewModel.startCompileAndPlay() }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            if (state.isBusy &&
                state.currentScreen != StudioScreen.HotCompile &&
                state.currentScreen != StudioScreen.AudioAdapt
            ) {
                StudioGlowingProgressBar(
                    progress = 0.5f,
                    indeterminate = true,
                    height = 4.dp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (state.currentScreen) {
                    StudioScreen.Hub -> HubScreen(
                        snapshot = state.snapshot,
                        gfxCapabilities = state.gfxCapabilities,
                        onSelectRenderBackend = { kind -> viewModel.setPreferredRenderBackend(kind) },
                        onUpdateMeta = { name, author, downscroll, controlMode, offset, speed ->
                            viewModel.updateProjectMeta(name, author, downscroll, controlMode, offset, speed)
                        },
                        onNavigate = { viewModel.navigateTo(it) },
                        onOpenArrowSkin = { viewModel.setArrowSkinDialogOpen(true) },
                        onCompileAndPlay = { viewModel.startCompileAndPlay() },
                        onOpenDevApiDialog = { viewModel.setDevApiDialogOpen(true) }
                    )

                    StudioScreen.Projects -> ProjectsScreen(
                        projects = state.projects,
                        activeProjectName = state.snapshot.name,
                        isLobbyMode = false,
                        gfxCapabilities = state.gfxCapabilities,
                        activeRenderBackend = state.snapshot.preferredRenderBackend,
                        onReturnToLobby = { viewModel.returnToProjectMenu() },
                        onCreateProject = { name, author -> viewModel.createProject(name, author) },
                        onImportModPackage = { viewModel.requestImport(ImportKind.ModPackage) },
                        onOpenProject = { id -> viewModel.openProject(id) },
                        onExportProject = { id, name -> viewModel.requestExportModPackage(id, name) },
                        onDuplicateProject = { id -> viewModel.duplicateProject(id) },
                        onDeleteProject = { id -> viewModel.deleteProject(id) },
                        onOpenChangelog = { viewModel.openChangelogDialog() }
                    )

                    StudioScreen.Chart -> ChartScreen(
                        snapshot = state.snapshot,
                        audioPreviewPlaying = state.audioPreviewPlaying,
                        onRequestImport = { viewModel.requestImport(it) },
                        onRequestExportJson = { viewModel.requestExportChartJson() },
                        onRestoreDemoChart = { viewModel.restoreDemoChart() },
                        onSetChartBpm = { viewModel.setChartBpm(it) },
                        onUpdateChartDetails = { title, speed, p1, p2, gf, stage, voices ->
                            viewModel.updateChartDetails(title, speed, p1, p2, gf, stage, voices)
                        },
                        onUpdateChartIntroUi = { sb, ba, hh, ha, ros, rdm, fs ->
                            viewModel.updateChartIntroUi(sb, ba, hh, ha, ros, rdm, fs)
                        },
                        onSetSectionBpm = { secIdx, bpm, changeBpm ->
                            viewModel.setSectionBpm(secIdx, bpm, changeBpm)
                        },
                        onAddChartEvent = { timeMs, name, v1, v2 ->
                            viewModel.addChartEvent(timeMs, name, v1, v2)
                        },
                        onRemoveChartEvent = { idx -> viewModel.removeChartEvent(idx) },
                        onOpenStageEventsScript = { viewModel.openStageEventsScriptInStudio() },
                        onOpenUiBlackoutScript = { viewModel.openUiBlackoutScriptInStudio() },
                        onOpenDialogueDialog = { viewModel.setDialogueDialogOpen(true) },
                        onOpenVideosDialog = { viewModel.setVideoCutscenesDialogOpen(true) },
                        onAddSection = { viewModel.addChartSection(it) },
                        onToggleSectionMustHit = { viewModel.toggleSectionMustHit(it) },
                        onSetSectionCameraSlot = { secIdx, camSlot ->
                            viewModel.setSectionCameraSlot(secIdx, camSlot)
                        },
                        onToggleChartNote = { sec, step, col, sustain, noteType ->
                            viewModel.toggleChartNote(sec, step, col, sustain, noteType)
                        },
                        onSetAudioPreviewTransport = { play, seekMs ->
                            viewModel.setAudioPreviewTransport(play, seekMs)
                        },
                        onReadAudioPreviewStateFast = { viewModel.readAudioPreviewStateFast() }
                    )

                    StudioScreen.Audio -> AudioScreen(
                        snapshot = state.snapshot,
                        audioPreviewPlaying = state.audioPreviewPlaying,
                        onRequestImport = { viewModel.requestImport(it) },
                        onToggleAudioPreview = { viewModel.toggleAudioPreview(0.0) },
                        onUpdateTrackConfig = { slot, gain, muted, duck ->
                            viewModel.updateAudioTrackConfig(slot, gain, muted, duck)
                        },
                        onRemoveTrack = { viewModel.removeAudioTrack(it) },
                        onSetAudioAdaptEnabled = { viewModel.setAudioAdaptEnabled(it) },
                        onOpenCountdownDialog = { viewModel.setCountdownAssetsDialogOpen(true) }
                    )

                    StudioScreen.SpriteLab -> SpriteLabScreen(
                        snapshot = state.snapshot,
                        selectedEntityId = state.selectedEntityId,
                        entityBitmaps = state.entityBitmaps,
                        onSelectEntity = { viewModel.selectEntity(it) },
                        onRequestImport = { viewModel.requestImport(it) },
                        onOpenIconsDialog = { viewModel.setCharacterIconsDialogOpen(true) },
                        onOpenCountdownDialog = { viewModel.setCountdownAssetsDialogOpen(true) },
                        onOpenFilesGuide = { viewModel.setModFilesGuideDialogOpen(true) },
                        onSetBinding = { entityId, kind, prefix ->
                            viewModel.setSparrowBinding(entityId, kind, prefix)
                        },
                        onSetAnimOffset = { entityId, kind, ox, oy ->
                            viewModel.setEntityAnimOffset(entityId, kind, ox, oy)
                        },
                        onQuerySparrowFrame = { entityId, kind, elapsed ->
                            viewModel.querySparrowFrame(entityId, kind, elapsed)
                        },
                        onDecodeRegionFrame = { imagePath, frame ->
                            viewModel.decodeSparrowRegionBitmap(imagePath, frame)
                        }
                    )

                    StudioScreen.StageEditor -> StageEditorScreen(
                        snapshot = state.snapshot,
                        selectedEntityId = state.selectedEntityId,
                        entityBitmaps = state.entityBitmaps,
                        onSelectEntity = { viewModel.selectEntity(it) },
                        onAddEntity = { name, role -> viewModel.addStageEntity(name, role) },
                        onUpdateEntity = { id, name, role, dx, dy, ax, ay, useAbs, scale, op, vis, fx, commitSave ->
                            viewModel.updateStageEntity(
                                id, name, role, dx, dy, ax, ay, useAbs, scale, op, vis, fx, commitSave
                            )
                        },
                        onReorderEntity = { id, action -> viewModel.reorderStageEntity(id, action) },
                        onRemoveEntity = { id -> viewModel.removeStageEntity(id) },
                        onClearScene = { viewModel.clearStageScene() },
                        onRequestImportPng = { entityId ->
                            viewModel.requestImport(ImportKind.SpritePng(entityId))
                        },
                        onUpdateCamera = { enabled, bx, by, bz, mode, beats, smooth, pan, clampBg, commit ->
                            viewModel.updateStageCamera(enabled, bx, by, bz, mode, beats, smooth, pan, clampBg, commit)
                        },
                        onUpdateCameraVignette = { enabled, colorHex, alpha, width, pulse, overHud, commit ->
                            viewModel.updateStageCameraVignette(enabled, colorHex, alpha, width, pulse, overHud, commit)
                        },
                        onSelectCameraSlot = { slotIdx -> viewModel.selectStageCamera(slotIdx) },
                        onUpdateCameraSlot = { slotIdx, name, kind, entityId, x, y, zoom, smooth, pan, commit ->
                            viewModel.updateCameraSlot(slotIdx, name, kind, entityId, x, y, zoom, smooth, pan, commit)
                        },
                        onAddCustomCamera = { name, kind, entityId, x, y, zoom, smooth, pan ->
                            viewModel.addCustomCamera(name, kind, entityId, x, y, zoom, smooth, pan)
                        },
                        onRemoveCustomCamera = { slotIdx -> viewModel.removeCustomCamera(slotIdx) },
                        onOpenCameraScript = { viewModel.openCameraScriptInStudio() },
                        onImportStageConfig = { viewModel.requestImport(ImportKind.StageConfig) },
                        onOpenFilesGuide = { viewModel.setModFilesGuideDialogOpen(true) }
                    )

                    StudioScreen.ScriptStudio -> ScriptStudioScreen(
                        snapshot = state.snapshot,
                        selectedScriptId = state.selectedScriptId,
                        validationMsg = state.scriptValidationMsg,
                        validationOk = state.scriptValidationOk,
                        onSelectScript = { viewModel.selectScript(it) },
                        onAddScript = { viewModel.addScript(it) },
                        onRequestImportScript = { viewModel.requestImport(ImportKind.Script) },
                        onUpdateScript = { id, enabled, src, silent ->
                            viewModel.updateScript(id, enabled, src, silent)
                        },
                        onValidateScript = { id, enabled, src ->
                            viewModel.validateScript(id, enabled, src)
                        },
                        onOpenAiAssistant = { viewModel.openAiAssistantFromScripts() }
                    )

                    StudioScreen.AiAssistant -> ScriptAiAssistantScreen(
                        snapshot = state.snapshot,
                        selectedScriptId = state.selectedScriptId,
                        aiState = aiState,
                        onBackToScripts = { viewModel.navigateTo(StudioScreen.ScriptStudio) },
                        onSendMessage = { viewModel.sendAiMessage(it) },
                        onStopStreaming = { viewModel.stopAiStreaming() },
                        onClearChat = { viewModel.clearAiConversation() },
                        onUpdateApiKey = { viewModel.updateAiApiKey(it) },
                        onSelectModel = { viewModel.selectAiModel(it) },
                        onAddCustomModel = { viewModel.addAiCustomModel(it) },
                        onRemoveCustomModel = { viewModel.removeAiCustomModel(it) },
                        onUpdateSystemPrompt = { viewModel.updateAiSystemPrompt(it) },
                        onRestoreDefaultSystemPrompt = { viewModel.restoreDefaultAiSystemPrompt() },
                        onToggleSkill = { id, enabled -> viewModel.toggleAiSkill(id, enabled) }
                    )

                    StudioScreen.HotCompile -> HotCompileScreen(
                        tier = state.selectedTier,
                        progress = state.hotCompileProgress
                    )

                    StudioScreen.AudioAdapt -> AudioAdaptScreen(
                        progress = state.audioAdaptProgress,
                        report = state.snapshot.lastAudioAdaptReport
                    )

                    StudioScreen.Gameplay -> {
                        val playerEntId = state.snapshot.stageEntities.firstOrNull { it.role == "player" }?.id
                        val oppEntId = state.snapshot.stageEntities.firstOrNull { it.role == "opponent" }?.id
                        val backendKind = RenderBackendKind.fromKey(state.snapshot.preferredRenderBackend)
                        GameplayScreen(
                            frameState = viewModel.gameplayFrameState,
                            arrowBitmaps = state.arrowBitmaps,
                            receptorBitmaps = state.receptorBitmaps,
                            hurtArrowXBitmap = state.hurtArrowXBitmap,
                            healthBarBitmap = state.healthBarBitmap,
                            healthBarConfig = state.snapshot.healthBar,
                            ratingBitmaps = state.ratingBitmaps,
                            noteSplashBitmap = state.noteSplashBitmap,
                            noteSplash = state.snapshot.noteSplash,
                            customSplashBitmap = state.customSplashBitmap,
                            countdownSlots = state.snapshot.countdownSlots,
                            countdownBitmaps = state.countdownBitmaps,
                            fallbackPlayerId = playerEntId,
                            fallbackOpponentId = oppEntId,
                            entityNormalIcons = state.entityNormalIcons,
                            entityLosingIcons = state.entityLosingIcons,
                            entityWinningIcons = state.entityWinningIcons,
                            defaultPlayerNormalIcon = state.defaultPlayerNormalIcon,
                            defaultPlayerLosingIcon = state.defaultPlayerLosingIcon,
                            defaultOpponentNormalIcon = state.defaultOpponentNormalIcon,
                            defaultOpponentLosingIcon = state.defaultOpponentLosingIcon,
                            dialoguePortraits = state.snapshot.dialogue.portraits,
                            dialoguePortraitBitmaps = state.dialoguePortraitBitmaps,
                            stageEntities = state.snapshot.stageEntities,
                            compiledBitmapsByIndex = state.compiledBitmapsByIndex,
                            debugShowRam = state.debugShowRam,
                            debugShowTelemetry = state.debugShowTelemetry,
                            debugBotplay = state.debugBotplay,
                            debugPracticeMode = state.debugPracticeMode,
                            debugHideHud = state.debugHideHud,
                            renderBackendKey = backendKind.key,
                            renderBackendLabel = backendKind.shortBadge,
                            onStepFrame = { dt, pressed, justPressed ->
                                viewModel.stepGameplayFrame(dt, pressed, justPressed)
                            },
                            onChangeControlMode = { mode -> viewModel.updateControlMode(mode) },
                            onSetPaused = { viewModel.setGameplayPaused(it) },
                            onRestart = { viewModel.restartGameplay() },
                            onTriggerGameOver = { viewModel.triggerGameOver() },
                            onConfirmGameOverRetry = { viewModel.confirmGameOverRetry() },
                            onAdvanceDialogue = { viewModel.advanceDialogue() },
                            onSkipDialogue = { viewModel.skipDialogue() },
                            onFinishVideo = { viewModel.finishActiveVideo() },
                            onSkipVideo = { viewModel.skipActiveVideo() },
                            onUpdateDebug = { ram, tel, bot, prac, hide ->
                                viewModel.setGameplayDebugOptions(ram, tel, bot, prac, hide)
                            },
                            onExitToStudio = { viewModel.stopGameplayAndNavigate(StudioScreen.Hub) }
                        )
                    }
                }

                // Banner de notificación flotante
                val banner = state.statusBanner
                if (!banner.isNullOrBlank() && state.currentScreen != StudioScreen.Gameplay) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgElevated,
                        border = BorderStroke(
                            1.dp,
                            if (state.statusIsError) StudioColors.AccentCoral else StudioColors.AccentEmerald
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (state.statusIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (state.statusIsError) StudioColors.AccentCoral else StudioColors.AccentEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(banner, color = StudioColors.TextPrimary, fontSize = 12.sp)
                            Spacer(Modifier.width(8.dp))
                            IconButton(
                                onClick = { viewModel.dismissBanner() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, "Cerrar", tint = StudioColors.TextMuted, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.arrowSkinDialogOpen) {
        ArrowSkinDialog(
            skinName = state.snapshot.arrowSkinName,
            customPaths = state.snapshot.customArrowPaths,
            hasCustomPngArrowSkin = state.snapshot.hasCustomPngArrowSkin,
            stagedPngPath = state.stagedArrowAtlasPngPath,
            stagedXmlPath = state.stagedArrowAtlasXmlPath,
            arrowBitmaps = state.arrowBitmaps,
            hurtArrowXBitmap = state.hurtArrowXBitmap,
            noteSplash = state.snapshot.noteSplash,
            noteSplashBitmap = state.noteSplashBitmap,
            customSplashBitmap = state.customSplashBitmap,
            receptorBitmaps = state.receptorBitmaps,
            stagedSplashImagePath = state.stagedNoteSplashImagePath,
            stagedSplashAtlasPath = state.stagedNoteSplashAtlasPath,
            stagedSplashSpritemapPath = state.stagedNoteSplashSpritemapPath,
            stagedSplashConfigPath = state.stagedNoteSplashConfigPath,
            onImportSvg = { dir -> viewModel.requestImport(ImportKind.ArrowSvg(dir)) },
            onImportArrowAtlasPng = { viewModel.requestImport(ImportKind.ArrowAtlasPng) },
            onImportArrowAtlasXml = { viewModel.requestImport(ImportKind.ArrowAtlasXml) },
            onClearStagedArrowAtlas = { viewModel.clearStagedArrowAtlas() },
            onRestoreDefault = { viewModel.restoreDefaultArrowSvg() },
            onImportSplashImage = { viewModel.requestImport(ImportKind.NoteSplashImage) },
            onImportSplashAtlas = { viewModel.requestImport(ImportKind.NoteSplashAtlas) },
            onImportSplashSpritemap = { viewModel.requestImport(ImportKind.NoteSplashSpritemap) },
            onImportSplashConfig = { viewModel.requestImport(ImportKind.NoteSplashConfig) },
            onApplyNoteSplashImport = { viewModel.applyNoteSplashImport() },
            onClearStagedNoteSplash = { viewModel.clearStagedNoteSplash() },
            onUpdateNoteSplashSettings = { enabled, fps, scale, alpha, offX, offY, tintByLane, antialiasing ->
                viewModel.updateNoteSplashSettings(enabled, fps, scale, alpha, offX, offY, tintByLane, antialiasing)
            },
            onClearNoteSplash = { viewModel.clearNoteSplash() },
            onDismiss = {
                viewModel.clearStagedArrowAtlas()
                viewModel.clearStagedNoteSplash()
                viewModel.setArrowSkinDialogOpen(false)
            }
        )
    }

    if (state.characterIconsDialogOpen) {
        CharacterIconsDialog(
            entities = state.snapshot.stageEntities,
            healthBarSvgPath = state.snapshot.healthBarSvgPath,
            healthBarConfig = state.snapshot.healthBar,
            healthBarBitmap = state.healthBarBitmap,
            entityNormalIcons = state.entityNormalIcons,
            entityLosingIcons = state.entityLosingIcons,
            entityWinningIcons = state.entityWinningIcons,
            defaultPlayerNormal = state.defaultPlayerNormalIcon,
            defaultPlayerLosing = state.defaultPlayerLosingIcon,
            defaultOpponentNormal = state.defaultOpponentNormalIcon,
            defaultOpponentLosing = state.defaultOpponentLosingIcon,
            stagedIconSheetImageName = state.stagedIconSheetImageName,
            stagedIconSheetXmlName = state.stagedIconSheetXmlName,
            hasStagedIconSheetImage = !state.stagedIconSheetImagePath.isNullOrBlank(),
            iconSheetSliceResult = state.iconSheetSliceResult,
            iconSheetPreviewBitmaps = state.iconSheetPreviewBitmaps,
            isSlicingIconSheet = state.isSlicingIconSheet,
            onRequestImport = { kind -> viewModel.requestImport(kind) },
            onSliceIconSheet = { cols, rows -> viewModel.sliceIconSheet(cols, rows) },
            onAssignSlicedIcon = { entId, slot, filePath ->
                viewModel.assignSlicedIconToCharacterSlot(entId, slot, filePath)
            },
            onClearIconSheet = { viewModel.clearIconSheetState() },
            onClearEntityIcons = { entId -> viewModel.clearCharacterIcons(entId) },
            onRestoreDefaultHealthBar = { viewModel.restoreDefaultHealthBarSvg() },
            onSetHealthBarColorOverrides = { oppHex, plrHex ->
                viewModel.setHealthBarColorOverrides(oppHex, plrHex)
            },
            onSetEntityHealthBarColor = { entId, hex ->
                viewModel.setEntityHealthBarColor(entId, hex)
            },
            onDismiss = {
                viewModel.clearIconSheetState()
                viewModel.setCharacterIconsDialogOpen(false)
            }
        )
    }

    if (state.modFilesGuideDialogOpen) {
        ModFilesGuideDialog(
            onDismiss = { viewModel.setModFilesGuideDialogOpen(false) }
        )
    }

    if (state.countdownAssetsDialogOpen) {
        CountdownAssetsDialog(
            slots = state.snapshot.countdownSlots,
            countdownBitmaps = state.countdownBitmaps,
            onRequestImport = { kind -> viewModel.requestImport(kind) },
            onClearSprite = { slot -> viewModel.clearCountdownSprite(slot) },
            onClearAudio = { slot -> viewModel.clearCountdownAudio(slot) },
            onPreviewAudio = { slot -> viewModel.previewCountdownAudio(slot) },
            onRestoreDefaults = { viewModel.restoreDefaultCountdownAssets() },
            onDismiss = { viewModel.setCountdownAssetsDialogOpen(false) }
        )
    }

    if (state.dialogueDialogOpen) {
        DialogueEditorDialog(
            dialogue = state.snapshot.dialogue,
            entities = state.snapshot.stageEntities,
            onSetDialogueSettings = { enabled, skipAllowed, boxStyle ->
                viewModel.setDialogueSettings(enabled, skipAllowed, boxStyle)
            },
            onUpsertLine = { idx, spk, disp, side, text, expr, boxState, speed, sound, portraitId ->
                viewModel.upsertDialogueLine(idx, spk, disp, side, text, expr, boxState, speed, sound, portraitId)
            },
            onRemoveLine = { idx -> viewModel.removeDialogueLine(idx) },
            onMoveLine = { fromIdx, toIdx -> viewModel.moveDialogueLine(fromIdx, toIdx) },
            onClearDialogue = { viewModel.clearDialogue() },
            onRemovePortrait = { portraitId -> viewModel.removeDialoguePortrait(portraitId) },
            onRequestImportDialogue = { kind -> viewModel.requestImport(kind) },
            onRequestExportDialogue = { viewModel.requestExportDialogueJson() },
            onDismiss = { viewModel.setDialogueDialogOpen(false) }
        )
    }

    if (state.videoCutscenesDialogOpen) {
        VideoCutscenesDialog(
            videos = state.snapshot.videos,
            onRequestImport = { kind -> viewModel.requestImport(kind) },
            onClearIntroVideo = { viewModel.clearIntroVideo() },
            onUpdateIntroVideoSettings = { enabled, skipAllowed, muteAudio, volume, fit16_9 ->
                viewModel.updateIntroVideoSettings(enabled, skipAllowed, muteAudio, volume, fit16_9)
            },
            onClearOutroVideo = { viewModel.clearOutroVideo() },
            onUpdateOutroVideoSettings = { enabled, skipAllowed, muteAudio, volume, fit16_9 ->
                viewModel.updateOutroVideoSettings(enabled, skipAllowed, muteAudio, volume, fit16_9)
            },
            onUpdateVideoClipSettings = { clipId, name, layer, pauseSong, muteAudio, loop, skipAllowed, volume, fit16_9 ->
                viewModel.updateVideoClipSettings(
                    clipId, name, layer, pauseSong, muteAudio, loop, skipAllowed, volume, fit16_9
                )
            },
            onRemoveVideoClip = { clipId -> viewModel.removeVideoClip(clipId) },
            onQuickTriggerClipAtZero = { clip ->
                val kv = listOf(
                    "layer=${clip.defaultLayer}",
                    "pause=${if (clip.defaultPauseSong) 1 else 0}",
                    "mute=${if (clip.defaultMuteAudio) 1 else 0}",
                    "loop=${if (clip.defaultLoop) 1 else 0}",
                    "skip=${if (clip.skipAllowed) 1 else 0}",
                    "fit=${if (clip.fit16_9) 1 else 0}",
                    String.format(java.util.Locale.US, "vol=%.2f", clip.volume.coerceIn(0f, 1f))
                ).joinToString(";")
                viewModel.addChartEvent(0.0, "Play Video", clip.id, kv)
            },
            onDismiss = { viewModel.setVideoCutscenesDialogOpen(false) }
        )
    }

    if (state.devApiDialogOpen) {
        DevApiDialog(
            snapshot = state.snapshot,
            onUpgrade = { viewModel.upgradeProjectDevApi() },
            onDismiss = { viewModel.setDevApiDialogOpen(false) }
        )
    }

    if (state.changelogDialogOpen) {
        ChangelogWelcomeDialog(
            changelogMarkdown = state.changelogMarkdown,
            isCheckingUpdate = updateState.isChecking,
            onCheckUpdatesNow = { viewModel.checkForAppUpdates(manual = true) },
            onDismiss = { viewModel.dismissChangelogDialog() }
        )
    } else if (updateState.dialogOpen) {
        AppUpdateDialog(
            updateState = updateState,
            onDownloadAndInstall = { viewModel.downloadAndInstallUpdate(context) },
            onOpenInstallPermissionSettings = { viewModel.openInstallPermissionSettings(context) },
            onOpenInBrowser = { viewModel.openUpdateReleaseInBrowser(context) },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }
}
