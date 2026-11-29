// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/AppUpdateDialog.kt
// Propósito: Ventana modal del actualizador automático (solo Release) que muestra la nueva
// versión estable encontrada en GitHub Releases, el APK seleccionado para la arquitectura del
// teléfono (`arm64-v8a`, `armeabi-v7a` o `universal`), progreso de descarga e instalación nativa.

package com.funkyanvil.mobile.ui.popups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.BuildConfig
import com.funkyanvil.mobile.ui.components.StudioGlowingProgressBar
import com.funkyanvil.mobile.ui.theme.StudioColors
import com.funkyanvil.mobile.update.AppUpdateUiState

@Composable
fun AppUpdateDialog(
    updateState: AppUpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onOpenInstallPermissionSettings: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    val release = updateState.availableRelease ?: return
    val sizeMb = if (release.selectedAsset.sizeBytes > 0L) {
        String.format("%.1f MB", release.selectedAsset.sizeBytes / (1024f * 1024f))
    } else {
        "APK Release"
    }
    val pct = (updateState.downloadProgress * 100f).toInt().coerceIn(0, 100)

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.74f)
            .padding(vertical = 12.dp),
        containerColor = StudioColors.BgPanel,
        titleContentColor = StudioColors.TextPrimary,
        textContentColor = StudioColors.TextPrimary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.AccentEmerald.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, StudioColors.AccentEmerald.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = StudioColors.AccentEmerald,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Nueva actualización disponible (${release.tagName})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                        color = StudioColors.TextPrimary
                    )
                    Text(
                        text = "Instalada: v${BuildConfig.VERSION_NAME} · Release estable oficial",
                        fontSize = 11.sp,
                        color = StudioColors.TextMuted
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 250.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = StudioColors.BgCard,
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = release.releaseName,
                                color = StudioColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = "Paquete elegido: ${release.selectedAsset.name} ($sizeMb)",
                                color = StudioColors.AccentCyan,
                                fontSize = 11.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = StudioColors.AccentEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (release.body.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgCard,
                        border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                    ) {
                        Text(
                            text = release.body.take(1500),
                            color = StudioColors.TextMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (updateState.isDownloading) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Descargando APK...",
                                color = StudioColors.AccentCyan,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            )
                            Text(
                                text = "$pct%",
                                color = StudioColors.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                        }
                        StudioGlowingProgressBar(
                            progress = updateState.downloadProgress,
                            indeterminate = updateState.downloadProgress <= 0f,
                            height = 7.dp
                        )
                    }
                }

                if (!updateState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = StudioColors.AccentCoral.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StudioColors.AccentCoral.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = StudioColors.AccentCoral,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = updateState.errorMessage,
                                color = StudioColors.TextPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (updateState.needsInstallPermission) {
                    OutlinedButton(
                        onClick = onOpenInstallPermissionSettings,
                        border = BorderStroke(1.dp, StudioColors.AccentAmber)
                    ) {
                        Text("Permitir instalación", color = StudioColors.AccentAmber, fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onDownloadAndInstall,
                    enabled = !updateState.isDownloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioColors.AccentEmerald,
                        contentColor = Color(0xFF042117)
                    )
                ) {
                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = when {
                            updateState.isDownloading -> "Descargando..."
                            updateState.downloadedApkPath != null -> "Instalar APK"
                            else -> "Descargar e Instalar"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onOpenInBrowser,
                    enabled = !updateState.isDownloading
                ) {
                    Icon(
                        Icons.Rounded.OpenInBrowser,
                        null,
                        tint = StudioColors.AccentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("GitHub", color = StudioColors.AccentCyan, fontSize = 12.sp)
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !updateState.isDownloading
                ) {
                    Text("Más tarde", color = StudioColors.TextMuted, fontSize = 12.sp)
                }
            }
        }
    )
}
