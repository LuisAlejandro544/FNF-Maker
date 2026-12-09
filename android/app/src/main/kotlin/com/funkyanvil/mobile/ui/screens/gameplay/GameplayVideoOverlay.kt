// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/screens/gameplay/GameplayVideoOverlay.kt
// Propósito: Componentes Compose para hostear `TextureView` en respaldo Canvas 2D y mostrar
// el botón discreto "Saltar video" cuando la cinemática `.mp4` (intro, evento o outro) lo permite.

package com.funkyanvil.mobile.ui.screens.gameplay

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.funkyanvil.mobile.GameplayHudState
import com.funkyanvil.mobile.ui.theme.StudioColors

@Composable
internal fun GameplayCanvas2dVideoHost(
    visible: Boolean,
    fit16_9: Boolean,
    opaqueBackdrop: Boolean,
    videoAspectRatio: Float,
    onSurfaceReady: (Surface?) -> Unit,
    onSurfaceDestroyed: (Surface?) -> Unit = { onSurfaceReady(null) },
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val currentOnSurfaceReady by rememberUpdatedState(onSurfaceReady)
    val currentOnSurfaceDestroyed by rememberUpdatedState(onSurfaceDestroyed)
    var activeSurface by remember { mutableStateOf<Surface?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            val old = activeSurface
            activeSurface = null
            if (old != null) {
                currentOnSurfaceDestroyed(old)
                try {
                    old.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    val safeAspect = videoAspectRatio.coerceIn(0.4f, 3.0f)
    Box(
        modifier = modifier.then(
            if (opaqueBackdrop) Modifier.background(Color.Black) else Modifier
        ),
        contentAlignment = Alignment.Center
    ) {
        val texModifier = if (fit16_9) {
            Modifier.aspectRatio(safeAspect)
        } else {
            Modifier.fillMaxSize()
        }
        AndroidView(
            modifier = texModifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) {
                            val surf = Surface(st)
                            activeSurface = surf
                            currentOnSurfaceReady(surf)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            st: SurfaceTexture,
                            width: Int,
                            height: Int
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            val old = activeSurface
                            activeSurface = null
                            if (old != null) {
                                currentOnSurfaceDestroyed(old)
                                try {
                                    old.release()
                                } catch (_: Throwable) {
                                }
                            }
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            }
        )
    }
}

@Composable
internal fun BoxScope.GameplayVideoSkipOverlay(
    hud: GameplayHudState,
    onSkipVideo: () -> Unit
) {
    val v = hud.video
    if (!v.active || !v.skipAllowed || hud.paused || hud.gameOver || hud.finished) {
        return
    }

    OutlinedButton(
        onClick = onSkipVideo,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, StudioColors.BorderSubtle),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier
            .align(Alignment.TopEnd)
            .displayCutoutPadding()
            .padding(top = 8.dp, end = 58.dp)
            .height(34.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.FastForward,
            contentDescription = null,
            tint = StudioColors.AccentCyan,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "Saltar video",
            color = StudioColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
