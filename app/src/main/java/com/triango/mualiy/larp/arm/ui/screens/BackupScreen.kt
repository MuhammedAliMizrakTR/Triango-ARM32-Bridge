package com.triango.mualiy.larp.arm.ui.screens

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
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.model.BackupEntry
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.ui.components.AppIcon
import com.triango.mualiy.larp.arm.ui.components.ConfirmDialog
import com.triango.mualiy.larp.arm.ui.components.EmptyState
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.ScreenHeader
import com.triango.mualiy.larp.arm.ui.components.SectionHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.SwitchRow
import com.triango.mualiy.larp.arm.ui.components.Tone
import com.triango.mualiy.larp.arm.ui.viewmodel.BackupUiState

@Composable
fun BackupScreen(
    state: BackupUiState,
    backupRoot: String,
    onBackup: (PackageInfo) -> Unit,
    onRestore: (BackupEntry, PackageInfo) -> Unit,
    onDelete: (BackupEntry) -> Unit,
    onIncludeApk: (Boolean) -> Unit,
) {
    var restoreTarget by remember { mutableStateOf<BackupEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<BackupEntry?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = "Yedekleme",
                subtitle = "Uygulama verisini arşivle, gerektiğinde geri yükle",
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("Yedek klasörü", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        backupRoot,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${state.entries.size} yedek · ${Shell.humanBytes(state.entries.sumOf { it.sizeBytes })}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        item {
            SwitchRow(
                title = "APK'yı arşive ekle",
                description = "Yedekle birlikte kurulu APK kopyalanır; farklı bir sürümde geri yükleme kolaylaşır.",
                checked = state.includeApk,
                onCheckedChange = onIncludeApk,
                icon = Icons.Rounded.Backup,
            )
        }

        item { SectionHeader("Yedek al") }

        if (state.apps.isEmpty()) {
            item {
                InfoCard(
                    tone = Tone.Neutral,
                    icon = Icons.Rounded.History,
                    body = "Yedek alınacak uygulama yok. Önce Triango ortamına bir uygulama aktarın.",
                )
            }
        } else {
            items(state.apps, key = { "b-" + it.packageName }) { app ->
                BackupCandidate(app = app, onBackup = { onBackup(app) })
            }
        }

        item { SectionHeader("Mevcut yedekler") }

        if (state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (state.entries.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.History,
                    title = "Yedek yok",
                    body = "Yukarıdaki listeden bir uygulama seçip yedek oluşturun. " +
                        "Yedekler tar.gz olarak saklanır ve sahiplik bilgileri korunur.",
                )
            }
        } else {
            items(state.entries, key = { it.archivePath }) { entry ->
                BackupRow(
                    entry = entry,
                    onRestore = { restoreTarget = entry },
                    onDelete = { deleteTarget = entry },
                )
            }
        }
    }

    val restore = restoreTarget
    if (restore != null) {
        ConfirmDialog(
            title = "Yedek geri yüklensin mi?",
            body = "${restore.label} uygulamasının verisi bu yedekle değiştirilecek. " +
                "Mevcut veri kaybolur.",
            confirmLabel = "Geri yükle",
            destructive = true,
            onConfirm = {
                val app = state.apps.firstOrNull { it.packageName == restore.packageName }
                if (app != null) onRestore(restore, app)
            },
            onDismiss = { restoreTarget = null },
        )
    }

    val toDelete = deleteTarget
    if (toDelete != null) {
        ConfirmDialog(
            title = "Yedek silinsin mi?",
            body = "${toDelete.label} yedeği kalıcı olarak silinecek.",
            confirmLabel = "Sil",
            onConfirm = { onDelete(toDelete) },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun BackupCandidate(app: PackageInfo, onBackup: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
        onClick = onBackup,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(packageName = app.packageName, label = app.label)
            Column(Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    if (app.dataBytes > 0) Shell.humanBytes(app.dataBytes) + " veri" else app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            StatusPill("Yedekle", Tone.Accent, icon = Icons.Rounded.Backup)
        }
    }
}
