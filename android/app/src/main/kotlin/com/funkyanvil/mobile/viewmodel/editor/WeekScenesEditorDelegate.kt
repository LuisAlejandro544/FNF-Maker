// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/editor/WeekScenesEditorDelegate.kt
// Propósito: Subdelegado modular de `StudioEditorDelegate` para gestionar las **Semanas**
// (renombrar semana, agregar/seleccionar/renombrar/reordenar/eliminar canciones) y las
// **Escenas por Canción** (crear vacía o clonada, cambiar escena activa, renombrar y eliminar)
// ejecutando las llamadas JNI hacia Rust en `engineIoDispatcher`.

package com.funkyanvil.mobile.viewmodel.editor

import com.funkyanvil.mobile.NativeEngineBridge
import com.funkyanvil.mobile.StudioScreen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class WeekScenesEditorDelegate(
    private val helper: EditorStateHelper
) {
    fun renameWeek(weekName: String) {
        helper.scope.launch(helper.engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeRenameWeek(weekName)
            helper.applyActionJson(raw, silentOk = false)
        }
    }

    fun addWeekSong(
        title: String,
        copyStageFromActive: Boolean,
        targetScreen: StudioScreen? = null
    ) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            if (helper.uiState.value.audioPreviewPlaying) {
                NativeEngineBridge.nativeToggleAudioPreview(false, 0.0)
            }
            val raw = NativeEngineBridge.nativeAddWeekSong(title, copyStageFromActive)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = true)
            helper.setBusy(false)
            if (targetScreen != null) {
                helper.uiState.update { it.copy(currentScreen = targetScreen, statusBanner = null) }
            }
        }
    }

    fun selectWeekSong(songIndex: Int, targetScreen: StudioScreen? = null) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            if (helper.uiState.value.audioPreviewPlaying) {
                NativeEngineBridge.nativeToggleAudioPreview(false, 0.0)
            }
            val raw = NativeEngineBridge.nativeSelectWeekSong(songIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = true)
            helper.setBusy(false)
            if (targetScreen != null) {
                helper.uiState.update { it.copy(currentScreen = targetScreen, statusBanner = null) }
            }
        }
    }

    fun renameWeekSong(songIndex: Int, newTitle: String) {
        helper.scope.launch(helper.engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeRenameWeekSong(songIndex, newTitle)
            helper.applyActionJson(raw, silentOk = false)
        }
    }

    fun moveWeekSong(fromIndex: Int, toIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeMoveWeekSong(fromIndex, toIndex)
            helper.applyActionJson(raw, silentOk = false)
        }
    }

    fun deleteWeekSong(songIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            if (helper.uiState.value.audioPreviewPlaying) {
                NativeEngineBridge.nativeToggleAudioPreview(false, 0.0)
            }
            val raw = NativeEngineBridge.nativeDeleteWeekSong(songIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = true)
            helper.setBusy(false)
        }
    }

    fun addSongScene(name: String, copyFromIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val raw = NativeEngineBridge.nativeAddSongScene(name, copyFromIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = false)
            helper.setBusy(false)
        }
    }

    fun selectSongScene(sceneIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val raw = NativeEngineBridge.nativeSelectSongScene(sceneIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = false)
            helper.setBusy(false)
        }
    }

    fun selectSongSceneAndOpenStage(sceneIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val raw = NativeEngineBridge.nativeSelectSongScene(sceneIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = false)
            helper.setBusy(false)
            helper.uiState.update { it.copy(currentScreen = StudioScreen.StageEditor, statusBanner = null) }
        }
    }

    fun renameSongScene(sceneIndex: Int, newName: String) {
        helper.scope.launch(helper.engineIoDispatcher) {
            val raw = NativeEngineBridge.nativeRenameSongScene(sceneIndex, newName)
            helper.applyActionJson(raw, silentOk = false)
        }
    }

    fun deleteSongScene(sceneIndex: Int) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.setBusy(true)
            val raw = NativeEngineBridge.nativeDeleteSongScene(sceneIndex)
            helper.applySceneOrSongSwitchJson(raw, stopAudioPreview = false)
            helper.setBusy(false)
        }
    }
}
