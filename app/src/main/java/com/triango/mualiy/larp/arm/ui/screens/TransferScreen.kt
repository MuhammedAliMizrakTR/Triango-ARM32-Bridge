package com.triango.mualiy.larp.arm.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.model.TransferMethod
import com.triango.mualiy.larp.arm.ui.components.ApkPickerCard
import com.triango.mualiy.larp.arm.ui.components.AppIcon
import com.triango.mualiy.larp.arm.ui.components.EmptyState
import com.triango.mualiy.larp.arm.ui.components.ScreenHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.Tone
import com.triango.mualiy.larp.arm.ui.components.TogglePill
import com.triango.mualiy.larp.arm.ui.viewmodel.TransferUiState

/**
 * App transfer.
 *
 * The primary path is the list of applications that are installed on the phone;
 * every row shows the real launcher icon, so the user picks the app they know
 * instead of hunting for an `.apk` file.  A raw file picker is still available
 * for APKs that are not installed yet, but it is a secondary action.
 */
@Composable
fun TransferScreen(
    state: TransferUiState,
    onQuery: (String) -> Unit,
    onMethod: (TransferMethod) -> Unit,
    onShowSystem: (Boolean) -> Unit,
    onOnly32Bit: (Boolean) -> Unit,
    onSelect: (PackageInfo?) -> Unit,
    onStart: (PackageInfo, TransferMethod) -> Unit,
    onPickUris: (List<Uri>) -> Unit,
    onClearPicked: () -> Unit,
    onInstallPicked: () -> Unit,
) {
    var target by remember { mutableStateOf<PackageInfo?>(null) }
    val selected = target ?: state.selected
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> -> if (uris.isNotEmpty()) onPickUris(uris) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = "Aktarım",
                subtitle = "Cihazdaki bir uygulamayı seç, Triango 32-bit ortamına taşı",
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cihazdaki uygulamalar",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { picker.launch(APK_MIME_TYPES) }) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("APK dosyası")
                }
            }
        }

        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Uygulama ara") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TogglePill(
                    label = "Kullanıcı",
                    selected = !state.showSystem,
                    onClick = { onShowSystem(false) },
                )
                TogglePill(
                    label = "Sistem dahil",
                    selected = state.showSystem,
                    onClick = { onShowSystem(true) },
                )
                TogglePill(
                    label = "Yalnızca 32-bit",
                    selected = state.only32Bit,
                    onClick = { onOnly32Bit(!state.only32Bit) },
                )
            }
        }

        if (state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.filtered.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Uygulama bulunamadı",
                    body = "Aramayı değiştirin veya sistem uygulamalarını dahil edin.",
                )
            }
        } else {
            items(state.filtered, key = { it.packageName }) { app ->
                HostCandidateRow(
                    app = app,
                    alreadyInEnv = state.envApps.contains(app.packageName),
                    selected = selected?.packageName == app.packageName,
                    onClick = {
                        target = app
                        onSelect(app)
                    },
                )
            }
        }

        // ------------------------------------------------------------ APK file
        item {
            ApkPickerCard(
                picked = state.pickedApks,
                installing = state.installing,
                onPickUris = onPickUris,
                onClear = onClearPicked,
                onInstall = onInstallPicked,
                picker = picker,
            )
        }
    }

    val targetApp = selected
    if (targetApp != null && !state.envApps.contains(targetApp.packageName)) {
        TransferConfirmBar(
            app = targetApp,
            method = state.method,
            onMethod = onMethod,
            onStart = { onStart(targetApp, state.method) },
            onDismiss = {
                target = null
                onSelect(null)
            },
        )
    }
}

@Composable
private fun HostCandidateRow(
    app: PackageInfo,
    alreadyInEnv: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(
                packageName = app.packageName,
                label = app.label.ifBlank { app.packageName },
                size = 46.dp,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    app.label.ifBlank { app.packageName },
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (alreadyInEnv) {
                        StatusPill("Triango'da kurulu", Tone.Success, icon = Icons.Rounded.CheckCircle)
                    }
                    if (app.abi.isNotBlank()) StatusPill(app.abi, Tone.Neutral)
                }
            }
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Bottom confirmation sheet: explains the two transfer methods in one line each
 * and starts the job with the chosen one.
 */
@Composable
private fun TransferConfirmBar(
    app: PackageInfo,
    method: TransferMethod,
    onMethod: (TransferMethod) -> Unit,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.fillMaxWidth(),
        shadowElevation = 12.dp,
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(packageName = app.packageName, label = app.label.ifBlank { app.packageName })
                Column(Modifier.weight(1f)) {
                    Text(
                        app.label.ifBlank { app.packageName },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        if (method == TransferMethod.Apk) {
                            "Yalnızca uygulama dosyası kopyalanır."
                        } else {
                            "Uygulama dosyası + verisi kopyalanır. Önce yedek alın."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TogglePill(
                    label = "1 · APK",
                    selected = method == TransferMethod.Apk,
                    onClick = { onMethod(TransferMethod.Apk) },
                )
                TogglePill(
                    label = "2 · APK + veri",
                    selected = method == TransferMethod.MainSystem,
                    onClick = { onMethod(TransferMethod.MainSystem) },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Vazgeç") }
                Button(onClick = onStart, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Triango'ya aktar")
                }
            }
        }
    }
}

private val APK_MIME_TYPES = arrayOf(
    "application/vnd.android.package-archive",
    "application/octet-stream",
    "*/*",
)
