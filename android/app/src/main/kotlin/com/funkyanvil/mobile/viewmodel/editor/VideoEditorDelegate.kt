// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/viewmodel/editor/VideoEditorDelegate.kt
// Propósito: Subdelegado modular de edición para Video Animaciones (.mp4) del proyecto:
// gestión del video Intro previo al conteo, video Outro al finalizar la canción y clips
// reutilizables sincronizados con pasos/scripts vía `NativeEngineBridge`.

package com.funkyanvil.mobile.viewmodel.editor

import com.funkyanvil.mobile.NativeEngineBridge
import kotlinx.coroutines.launch

internal class VideoEditorDelegate(
    private val helper: EditorStateHelper
) {
    fun clearIntroVideo() {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(NativeEngineBridge.nativeClearIntroVideo())
            helper.refreshProjectsInternal()
        }
    }

    fun updateIntroVideoSettings(
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(
                NativeEngineBridge.nativeUpdateIntroVideoSettings(
                    enabled = enabled,
                    skipAllowed = skipAllowed,
                    muteAudio = muteAudio,
                    volume = volume,
                    fit16_9 = fit16_9
                ),
                silentOk = true
            )
            helper.refreshProjectsInternal()
        }
    }

    fun clearOutroVideo() {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(NativeEngineBridge.nativeClearOutroVideo())
            helper.refreshProjectsInternal()
        }
    }

    fun updateOutroVideoSettings(
        enabled: Boolean,
        skipAllowed: Boolean,
        muteAudio: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(
                NativeEngineBridge.nativeUpdateOutroVideoSettings(
                    enabled = enabled,
                    skipAllowed = skipAllowed,
                    muteAudio = muteAudio,
                    volume = volume,
                    fit16_9 = fit16_9
                ),
                silentOk = true
            )
            helper.refreshProjectsInternal()
        }
    }

    fun updateVideoClipSettings(
        clipId: String,
        name: String,
        defaultLayer: String,
        defaultPauseSong: Boolean,
        defaultMuteAudio: Boolean,
        defaultLoop: Boolean,
        skipAllowed: Boolean,
        volume: Float,
        fit16_9: Boolean
    ) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(
                NativeEngineBridge.nativeUpdateVideoClipSettings(
                    clipId = clipId,
                    name = name,
                    defaultLayer = defaultLayer,
                    defaultPauseSong = defaultPauseSong,
                    defaultMuteAudio = defaultMuteAudio,
                    defaultLoop = defaultLoop,
                    skipAllowed = skipAllowed,
                    volume = volume,
                    fit16_9 = fit16_9
                ),
                silentOk = true
            )
            helper.refreshProjectsInternal()
        }
    }

    fun removeVideoClip(clipId: String) {
        helper.scope.launch(helper.engineIoDispatcher) {
            helper.applyActionJson(NativeEngineBridge.nativeRemoveVideoClip(clipId))
            helper.refreshProjectsInternal()
        }
    }
}
