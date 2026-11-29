// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/popups/ChangelogWelcomeDialog.kt
// Propósito: Cartel modal mostrado la primera vez que se abre FunkyAnvil Mobile en cada
// versión (o desde el botón de Novedades del menú principal), conectado directamente con
// el archivo `CHANGELOG.md` empaquetado desde la raíz del proyecto.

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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.funkyanvil.mobile.BuildConfig
import com.funkyanvil.mobile.ui.theme.StudioColors
import com.funkyanvil.mobile.update.AppUpdatePrefsStore

@Composable
fun ChangelogWelcomeDialog(
    changelogMarkdown: String,
    isCheckingUpdate: Boolean,
    onCheckUpdatesNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val sections = remember(changelogMarkdown) {
        AppUpdatePrefsStore.parseChangelogSections(changelogMarkdown)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.78f)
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
                    color = StudioColors.AccentCyan.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, StudioColors.AccentCyan.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NewReleases,
                        contentDescription = null,
                        tint = StudioColors.AccentCyan,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Bienvenido a FunkyAnvil Mobile v${BuildConfig.VERSION_NAME}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = StudioColors.TextPrimary
                    )
                    Text(
                        text = "Novedades del lanzamiento oficial (CHANGELOG.md)",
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
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sections.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioColors.BgCard,
                        border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                    ) {
                        Text(
                            text = changelogMarkdown.ifBlank {
                                "Primera versión estable v${BuildConfig.VERSION_NAME} lista para crear y jugar mods rítmicos en tu teléfono."
                            },
                            color = StudioColors.TextMuted,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                } else {
                    sections.forEach { sec ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioColors.BgCard,
                            border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = StudioColors.AccentAmber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = sec.title,
                                        color = StudioColors.AccentCyan,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                                sec.items.forEach { bullet ->
                                    Text(
                                        text = "• $bullet",
                                        color = StudioColors.TextMuted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioColors.AccentEmerald,
                    contentColor = Color(0xFF042117)
                )
            ) {
                Text("¡Empezar!", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            if (!BuildConfig.DEBUG) {
                OutlinedButton(
                    onClick = onCheckUpdatesNow,
                    enabled = !isCheckingUpdate,
                    border = BorderStroke(1.dp, StudioColors.BorderSubtle)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = StudioColors.AccentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (isCheckingUpdate) "Buscando..." else "Buscar actualización",
                        color = StudioColors.TextPrimary,
                        fontSize = 12.sp
                    )
                }
            }
        }
    )
}
