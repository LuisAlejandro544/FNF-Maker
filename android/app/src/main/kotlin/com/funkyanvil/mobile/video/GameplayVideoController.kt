// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/video/GameplayVideoController.kt
// Propósito: Controlador nativo de reproducción `.mp4` durante Gameplay con `MediaPlayer`
// (compatible con Android 8.0+ / API 26+). Gestiona reproducción actual, precarga anticipada
// (`prepareAsync()` con 4000ms de adelanto), mezcla de audio o silencio, loop, pausa sincronizada
// con el menú de pausa del juego, relación de aspecto natural y notificación automática de fin/error.

package com.funkyanvil.mobile.video

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.funkyanvil.mobile.GameplayVideoState
import java.io.File

internal class GameplayVideoController(
    private val onVideoCompleted: (completedNonce: Int) -> Unit,
    private val onVideoSizeChanged: (width: Int, height: Int) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activePlayer: MediaPlayer? = null
    private var activePrepared: Boolean = false
    private var activeStarted: Boolean = false
    private var activePath: String = ""
    private var activeNonce: Int = 0
    private var lastLoop: Boolean = false
    private var lastVolume: Float = -1f

    private var preloadPlayer: MediaPlayer? = null
    private var preloadPrepared: Boolean = false
    private var preloadPath: String = ""
    private var preloadNonce: Int = 0
    private var preloadWidth: Int = 16
    private var preloadHeight: Int = 9

    private var currentSurface: Surface? = null
    private var lastPausedByUi: Boolean = false
    private var isReleased: Boolean = false

    fun attachSurface(surface: Surface?) {
        currentSurface = surface
        val mp = activePlayer ?: return
        try {
            mp.setSurface(surface)
        } catch (_: Throwable) {
        }
    }

    fun detachSurface(surface: Surface?) {
        if (surface != null && currentSurface !== surface) {
            return
        }
        currentSurface = null
        val mp = activePlayer ?: return
        try {
            mp.setSurface(null)
        } catch (_: Throwable) {
        }
    }

    fun syncPreload(preloadNonce: Int, preloadFilePath: String) {
        if (isReleased) return
        if (preloadNonce <= 0 || preloadFilePath.isBlank()) return
        if (preloadNonce == this.preloadNonce && preloadFilePath == this.preloadPath) return
        if (preloadFilePath == this.activePath && activePlayer != null) return

        val file = File(preloadFilePath)
        if (!file.isFile) return

        releasePreloadPlayer()
        this.preloadNonce = preloadNonce
        this.preloadPath = preloadFilePath
        this.preloadPrepared = false
        this.preloadWidth = 16
        this.preloadHeight = 9

        try {
            val mp = MediaPlayer()
            configureAudioAttributes(mp)
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    preloadWidth = w
                    preloadHeight = h
                }
            }
            mp.setOnPreparedListener {
                if (isReleased || this.preloadPlayer !== mp) {
                    safeReleasePlayer(mp)
                } else {
                    preloadPrepared = true
                }
            }
            mp.setOnErrorListener { failedMp, _, _ ->
                if (this.preloadPlayer === failedMp) {
                    releasePreloadPlayer()
                } else {
                    safeReleasePlayer(failedMp)
                }
                true
            }
            mp.setDataSource(preloadFilePath)
            mp.prepareAsync()
            preloadPlayer = mp
        } catch (_: Throwable) {
            releasePreloadPlayer()
        }
    }

    fun syncPlayback(
        video: GameplayVideoState,
        paused: Boolean,
        gameOver: Boolean,
        finished: Boolean
    ) {
        if (isReleased) return

        if (!video.active || gameOver || finished || video.filePath.isBlank()) {
            stopActivePlayback()
            return
        }

        val needsNewPlayback = video.nonce != activeNonce || video.filePath != activePath
        if (needsNewPlayback) {
            startOrSwapVideo(video, paused)
        }

        val mp = activePlayer ?: return

        val effectiveVol = if (video.muteAudio) 0f else video.volume.coerceIn(0f, 1f)
        if (effectiveVol != lastVolume) {
            lastVolume = effectiveVol
            try {
                mp.setVolume(effectiveVol, effectiveVol)
            } catch (_: Throwable) {
            }
        }

        if (video.loopClip != lastLoop) {
            lastLoop = video.loopClip
            try {
                mp.isLooping = video.loopClip
            } catch (_: Throwable) {
            }
        }

        if (paused != lastPausedByUi) {
            lastPausedByUi = paused
            if (activePrepared) {
                try {
                    if (paused) {
                        if (mp.isPlaying) mp.pause()
                    } else if (!mp.isPlaying) {
                        mp.start()
                        activeStarted = true
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun startOrSwapVideo(video: GameplayVideoState, paused: Boolean) {
        stopActivePlayback()

        val file = File(video.filePath)
        if (!file.isFile) {
            notifyFinishedAsync(video.nonce)
            return
        }

        val targetNonce = video.nonce
        val effVol = if (video.muteAudio) 0f else video.volume.coerceIn(0f, 1f)

        activeNonce = targetNonce
        activePath = video.filePath
        lastLoop = video.loopClip
        lastVolume = effVol
        lastPausedByUi = paused

        val preloaded = preloadPlayer
        if (preloaded != null && preloadPrepared && preloadPath == video.filePath) {
            preloadPlayer = null
            preloadPrepared = false
            preloadPath = ""
            preloadNonce = 0

            activePlayer = preloaded
            activePrepared = true
            try {
                attachListeners(preloaded, targetNonce)
                preloaded.setSurface(currentSurface)
                preloaded.isLooping = video.loopClip
                preloaded.setVolume(effVol, effVol)
                if (preloadWidth > 0 && preloadHeight > 0) {
                    onVideoSizeChanged(preloadWidth, preloadHeight)
                }
                if (!paused) {
                    preloaded.start()
                    activeStarted = true
                }
            } catch (_: Throwable) {
                stopActivePlayback()
                notifyFinishedAsync(targetNonce)
            }
            return
        }

        try {
            val mp = MediaPlayer()
            configureAudioAttributes(mp)
            attachListeners(mp, targetNonce)
            mp.setSurface(currentSurface)
            mp.isLooping = video.loopClip
            mp.setVolume(effVol, effVol)
            mp.setOnPreparedListener { readyMp ->
                if (isReleased || activePlayer !== readyMp || activeNonce != targetNonce) {
                    safeReleasePlayer(readyMp)
                    return@setOnPreparedListener
                }
                activePrepared = true
                try {
                    readyMp.setSurface(currentSurface)
                    readyMp.isLooping = lastLoop
                    readyMp.setVolume(lastVolume, lastVolume)
                    if (!lastPausedByUi) {
                        readyMp.start()
                        activeStarted = true
                    }
                } catch (_: Throwable) {
                    stopActivePlayback()
                    notifyFinishedAsync(targetNonce)
                }
            }
            mp.setDataSource(video.filePath)
            activePlayer = mp
            mp.prepareAsync()
        } catch (_: Throwable) {
            stopActivePlayback()
            notifyFinishedAsync(targetNonce)
        }
    }

    private fun attachListeners(mp: MediaPlayer, targetNonce: Int) {
        mp.setOnVideoSizeChangedListener { player, w, h ->
            if (!isReleased && activePlayer === player && w > 0 && h > 0) {
                onVideoSizeChanged(w, h)
            }
        }
        mp.setOnCompletionListener { completedMp ->
            if (!isReleased && activePlayer === completedMp && activeNonce == targetNonce && !lastLoop) {
                notifyFinishedAsync(targetNonce)
            }
        }
        mp.setOnErrorListener { errorMp, _, _ ->
            if (!isReleased && activePlayer === errorMp && activeNonce == targetNonce) {
                stopActivePlayback()
                notifyFinishedAsync(targetNonce)
            } else {
                safeReleasePlayer(errorMp)
            }
            true
        }
    }

    private fun configureAudioAttributes(mp: MediaPlayer) {
        mp.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
        )
    }

    private fun notifyFinishedAsync(targetNonce: Int) {
        mainHandler.post {
            if (!isReleased) {
                onVideoCompleted(targetNonce)
            }
        }
    }

    private fun stopActivePlayback() {
        val old = activePlayer
        activePlayer = null
        activePrepared = false
        activeStarted = false
        activeNonce = 0
        activePath = ""
        lastVolume = -1f
        lastPausedByUi = false
        if (old != null) {
            safeReleasePlayer(old)
        }
    }

    private fun releasePreloadPlayer() {
        val old = preloadPlayer
        preloadPlayer = null
        preloadPrepared = false
        preloadPath = ""
        preloadNonce = 0
        if (old != null) {
            safeReleasePlayer(old)
        }
    }

    private fun safeReleasePlayer(mp: MediaPlayer) {
        try {
            mp.setSurface(null)
        } catch (_: Throwable) {
        }
        try {
            if (mp.isPlaying) {
                mp.stop()
            }
        } catch (_: Throwable) {
        }
        try {
            mp.reset()
        } catch (_: Throwable) {
        }
        try {
            mp.release()
        } catch (_: Throwable) {
        }
    }

    fun release() {
        isReleased = true
        currentSurface = null
        stopActivePlayback()
        releasePreloadPlayer()
    }
}
