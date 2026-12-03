package com.triango.mualiy.larp.arm.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
 * APK selection card.
 *
 * The system document picker is opened through
 * [ActivityResultContracts.OpenMultipleDocuments], which is what the previous
 * build was missing: the "APK ile aktar" method had no picker wired up at all.
 * `application/vnd.android.package-archive` is the MIME type of an APK, and
 * `*/*` is added as a fallback because several file managers report
 * `application/octet-stream` for them.
 */
@Composable
fun ApkPickerCard(
    picked: List<PickedApk>,
    installing: Boolean,
    onPickUris: (List<Uri>) -> Unit,
    onClear: () -> Unit,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) onPickUris(uris)
    }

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
                    onClick = { launcher.launch(arrayOf(MIME_APK, "application/octet-stream", "*/*")) },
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
                        onClick = { launcher.launch(arrayOf(MIME_APK, "application/octet-stream", "*/*")) },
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

private const val MIME_APK = "application/vnd.android.package-archive"
