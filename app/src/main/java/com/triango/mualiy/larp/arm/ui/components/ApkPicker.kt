package com.triango.mualiy.larp.arm.ui.components

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.pkg.PickedApk

/**
 * APK selection card, shown below the installed-app list.
 *
 * The picker launcher is owned by the caller so that the header button and this
 * card open exactly the same system document picker; passing it in avoids two
 * competing `rememberLauncherForActivityResult` registrations.
 */
@Composable
fun ApkPickerCard(
    picked: List<PickedApk>,
    installing: Boolean,
    onPickUris: (List<Uri>) -> Unit,
    onClear: () -> Unit,
    onInstall: () -> Unit,
    picker: ManagedActivityResultLauncher<Array<String>, List<Uri>>,
    modifier: Modifier = Modifier,
) {

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.UploadFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "APK dosyasından kur",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Cihazdan bir .apk seçin; Triango ortamına kurulur",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (picked.isNotEmpty()) {
                    IconButton(onClick = onClear, enabled = !installing) {
                        Icon(Icons.Rounded.Close, contentDescription = "Seçimi temizle")
                    }
                }
            }

            if (picked.isEmpty()) {
                FilledTonalButton(
                    onClick = { picker.launch(MIME_TYPES) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("APK seç")
                }
            } else {
                picked.forEach { apk ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                (apk.label ?: apk.displayName).trim().take(1).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                apk.label ?: apk.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                            )
                            Text(
                                listOfNotNull(
                                    apk.packageName,
                                    apk.versionName?.let { "v$it" },
                                    apk.sizeLabel.takeIf { it != "0 B" },
                                ).joinToString(" · ").ifBlank { apk.displayName },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { picker.launch(MIME_TYPES) },
                        enabled = !installing,
                    ) {
                        Text("Değiştir")
                    }
                    Button(
                        onClick = onInstall,
                        enabled = !installing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (installing) "Kuruluyor…" else "Triango'ya kur")
                    }
                }
            }
        }
    }
}

private val MIME_TYPES = arrayOf(
    "application/vnd.android.package-archive",
    "application/octet-stream",
    "*/*",
)
