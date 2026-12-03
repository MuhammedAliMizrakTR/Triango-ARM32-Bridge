package com.triango.mualiy.larp.arm.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.triango.mualiy.larp.arm.ui.components.ActionTile
import com.triango.mualiy.larp.arm.ui.components.AppIcon
import com.triango.mualiy.larp.arm.ui.components.ConfirmDialog
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.KeyValueRow
import com.triango.mualiy.larp.arm.ui.components.SectionHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.Tone

private enum class Pending { None, ClearData, Uninstall, ClearCache }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailSheet(
    app: PackageInfo,
    backups: List<BackupEntry>,
    autoFullscreen: Boolean,
    onDismiss: () -> Unit,
    onLaunch: (Boolean) -> Unit,
    onForceStop: () -> Unit,
    onClearCache: () -> Unit,
    onClearData: () -> Unit,
    onUninstall: () -> Unit,
    onExportApk: () -> Unit,
    onBackup: () -> Unit,
    onRestore: (BackupEntry) -> Unit,
    onToggleFullscreen: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pending by remember { mutableStateOf(Pending.None) }
    val myBackups = backups.filter { it.packageName == app.packageName }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        dragHandle = null,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 24.dp, bottom = 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(packageName = app.packageName, label = app.label.ifBlank { app.packageName }, size = 56.dp)
                    Spacer(Modifier.size(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            app.label.ifBlank { app.packageName },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            app.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    Modifier.padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusPill("Triango", Tone.Accent)
                    if (app.inHost) StatusPill("Ana sistemde de var", Tone.Neutral)
                    if (app.isProtected) StatusPill("Sistem", Tone.Warning)
                    if (app.is32Bit) StatusPill("32-bit", Tone.Success)
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onLaunch(true) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Rounded.Fullscreen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Tam ekran")
                    }
                    FilledTonalButton(
                        onClick = { onLaunch(false) },
                        modifier = Modifier.weight(1f),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Normal")
                    }
                }
            }

            item {
                SectionHeader("Yönetim")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionTile(
                            icon = Icons.Rounded.PowerSettingsNew,
                            label = "Zorla durdur",
                            onClick = onForceStop,
                            modifier = Modifier.weight(1f),
                        )
                        ActionTile(
                            icon = Icons.Rounded.CleaningServices,
                            label = "Cache sil",
                            onClick = { pending = Pending.ClearCache },
                            modifier = Modifier.weight(1f),
                            tone = Tone.Warning,
                        )
                        ActionTile(
                            icon = Icons.Rounded.Delete,
                            label = "Verileri sil",
                            onClick = { pending = Pending.ClearData },
                            modifier = Modifier.weight(1f),
                            tone = Tone.Danger,
                            enabled = !app.isProtected,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionTile(
                            icon = Icons.Rounded.FileDownload,
                            label = "APK dışa aktar",
                            onClick = onExportApk,
                            modifier = Modifier.weight(1f),
                        )
                        ActionTile(
                            icon = Icons.Rounded.History,
                            label = "Veriyi yedekle",
                            onClick = onBackup,
                            modifier = Modifier.weight(1f),
                            tone = Tone.Accent,
                        )
                        ActionTile(
                            icon = Icons.Rounded.DeleteForever,
                            label = "Kaldır",
                            onClick = { pending = Pending.Uninstall },
                            modifier = Modifier.weight(1f),
                            tone = Tone.Danger,
                            enabled = !app.isProtected,
                        )
                    }
                }
            }

            item {
                SectionHeader("Tam ekran davranışı")
                InfoCard(
                    tone = if (autoFullscreen) Tone.Accent else Tone.Neutral,
                    icon = Icons.Rounded.Fullscreen,
                    title = if (autoFullscreen) "Otomatik tam ekran açık" else "Otomatik tam ekran kapalı",
                    body = if (autoFullscreen) {
                        "Eski uygulamalar Triango üzerinden başlatıldığında sistem çubukları gizlenir " +
                            "ve kalıcı immersive politikası uygulanır."
                    } else {
                        "Uygulama normal pencere düzeninde açılır. Eski uygulamalarda tam ekran " +
                            "sorunları görülürse bu ayarı açın."
                    },
                )
                TextButton(onClick = onToggleFullscreen) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (autoFullscreen) "Bu uygulama için kapat" else "Bu uygulama için aç")
                }
            }

            item {
                SectionHeader("Teknik bilgiler")
                Column {
                    KeyValueRow("Paket", app.packageName, mono = true)
                    KeyValueRow("Sürüm", app.versionName ?: "—")
                    KeyValueRow("Sürüm kodu", app.versionCode.toString())
                    KeyValueRow("ABI", app.abi.ifBlank { "—" })
                    KeyValueRow("minSdk / targetSdk", "${app.minSdk} / ${app.targetSdk}")
                    KeyValueRow("APK sayısı", app.apkPaths.size.toString())
                    KeyValueRow("Veri boyutu", if (app.dataBytes > 0) Shell.humanBytes(app.dataBytes) else "—")
                    KeyValueRow("APK yolu", app.primaryApk ?: "—", mono = true)
                }
            }

            item {
                SectionHeader("Yedekler (${myBackups.size})")
                if (myBackups.isEmpty()) {
                    InfoCard(
                        tone = Tone.Neutral,
                        icon = Icons.Rounded.History,
                        body = "Bu uygulama için henüz yedek yok. “Veriyi yedekle” ile veri klasörü " +
                            "tar.gz olarak arşivlenir; geri yükleme aynı arşivi yerine açar.",
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        myBackups.forEach { entry ->
                            BackupRow(entry = entry, onRestore = { onRestore(entry) })
                        }
                    }
                }
            }
        }
    }

    when (pending) {
        Pending.ClearData -> ConfirmDialog(
            title = "Veriler silinsin mi?",
            body = "${app.label} uygulamasının tüm verileri silinecek. Bu işlem geri alınamaz; " +
                "önce yedek almanız önerilir.",
            confirmLabel = "Verileri sil",
            onConfirm = onClearData,
            onDismiss = { pending = Pending.None },
        )

        Pending.Uninstall -> ConfirmDialog(
            title = "Uygulama kaldırılsın mı?",
            body = "${app.label} Triango ortamından kaldırılacak. Uygulama verisi de silinir.",
            confirmLabel = "Kaldır",
            onConfirm = onUninstall,
            onDismiss = { pending = Pending.None },
        )

        Pending.ClearCache -> ConfirmDialog(
            title = "Önbellek silinsin mi?",
            body = "${app.label} uygulamasının önbelleği silinecek. Oturumlar ve ayarlar korunur.",
            confirmLabel = "Önbelleği sil",
            destructive = false,
            onConfirm = onClearCache,
            onDismiss = { pending = Pending.None },
        )

        Pending.None -> Unit
    }
}

@Composable
internal fun BackupRow(
    entry: BackupEntry,
    onRestore: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    androidx.compose.material3.Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(entry.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${formatDate(entry.createdAt)} · ${Shell.humanBytes(entry.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.includedApk) StatusPill("APK", Tone.Neutral)
                if (entry.isMissing) StatusPill("eksik", Tone.Danger)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onRestore, enabled = !entry.isMissing) {
                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Geri yükle")
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Sil")
                    }
                }
            }
        }
    }
}

internal fun formatDate(epochMs: Long): String {
    val fmt = java.text.SimpleDateFormat("dd MMM yyyy · HH:mm", java.util.Locale.forLanguageTag("tr-TR"))
    return fmt.format(java.util.Date(epochMs))
}
