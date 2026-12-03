package com.triango.mualiy.larp.arm.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.env.EnvironmentSnapshot
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.settings.SortOrder
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.ui.components.AppRow
import com.triango.mualiy.larp.arm.ui.components.CompactStat
import com.triango.mualiy.larp.arm.ui.components.EmptyState
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.ScreenHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.Tone
import com.triango.mualiy.larp.arm.ui.components.TogglePill
import com.triango.mualiy.larp.arm.ui.components.TriangoMark
import com.triango.mualiy.larp.arm.ui.viewmodel.HomeUiState

@Composable
fun HomeScreen(
    state: HomeUiState,
    environment: EnvironmentSnapshot,
    runtimeVariant: com.triango.mualiy.larp.arm.core.settings.RuntimeVariant,
    job: com.triango.mualiy.larp.arm.core.model.JobState?,
    backups: Set<String>,
    onVariant: (com.triango.mualiy.larp.arm.core.settings.RuntimeVariant) -> Unit,
    onInstallRuntime: () -> Unit,
    onReinstallFromCache: () -> Unit,
    onRefresh: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenApp: (PackageInfo) -> Unit,
    onSort: (SortOrder) -> Unit,
    onShowSystem: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenBackup: () -> Unit,
) {
    var showSearch by remember { mutableStateOf(false) }
    val filtered = state.filtered

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    TriangoMark(size = 40.dp)
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Triango",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "32-bit Android 13 köprüsü",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { showSearch = !showSearch }) {
                    Icon(Icons.Rounded.Search, contentDescription = "Ara")
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Ayarlar")
                }
            }
        }

        item {
            SetupCard(
                environment = environment,
                variant = runtimeVariant,
                job = job,
                onVariant = onVariant,
                onInstall = onInstallRuntime,
                onReinstallFromCache = onReinstallFromCache,
                onOpenSettings = onOpenSettings,
            )
        }

        item { RuntimeHero(environment, apps = state.apps, onOpenSettings = onOpenSettings) }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                QuickAction(
                    icon = Icons.Rounded.SystemUpdate,
                    title = "Uygulama aktar",
                    body = "APK veya ana sistem",
                    onClick = onOpenTransfer,
                    modifier = Modifier.weight(1f),
                )
                QuickAction(
                    icon = Icons.Rounded.History,
                    title = "Yedekler",
                    body = "Veri yedekle / geri yükle",
                    onClick = onOpenBackup,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            AnimatedVisibility(showSearch) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    placeholder = { Text("Paket veya uygulama ara") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { TogglePill("Tümü", state.showSystem.not(), { onShowSystem(false) }) }
                    item { TogglePill("Sistem dahil", state.showSystem, { onShowSystem(true) }) }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SortOrder.entries) { order ->
                        TogglePill(
                            label = when (order) {
                                SortOrder.Name -> "Ada göre"
                                SortOrder.Updated -> "Son güncelleme"
                                SortOrder.BackupSize -> "Veri boyutu"
                            },
                            selected = state.sort == order,
                            onClick = { onSort(order) },
                        )
                    }
                }
            }
        }

        if (!environment.rootAccess) {
            item {
                InfoCard(
                    tone = Tone.Danger,
                    icon = Icons.Rounded.Warning,
                    title = "Root erişimi gerekli",
                    body = "Magisk, KernelSU veya APatch üzerinden Triango'ya root izni verin. " +
                        "Uygulama sistem dosyalarına dokunmaz; yalnızca Triango ortamındaki paketleri yönetir.",
                )
            }
        }

        if (state.loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Apps,
                    title = "Henüz uygulama yok",
                    body = "Triango ortamında kurulu bir uygulama bulunamadı. " +
                        "Aktarım ekranından APK ile veya ana sistemden uygulama taşıyın.",
                    action = {
                        FilledTonalButton(onClick = onOpenTransfer) {
                            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text("Aktarıma git")
                        }
                    },
                )
            }
        } else {
            item {
                Text(
                    "${filtered.size} uygulama · ${Shell.humanBytes(filtered.sumOf { if (it.dataBytes > 0) it.dataBytes else 0L })} veri",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(filtered, key = { it.packageName }) { app ->
                AppRow(
                    app = app,
                    onClick = { onOpenApp(app) },
                    hasBackup = backups.contains(app.packageName),
                )
            }
        }
    }
}

@Composable
private fun RuntimeHero(
    environment: EnvironmentSnapshot,
    apps: List<PackageInfo>,
    onOpenSettings: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = scheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            Modifier.background(
                Brush.linearGradient(
                    listOf(
                        scheme.primary.copy(alpha = 0.16f),
                        scheme.secondary.copy(alpha = 0.10f),
                        scheme.tertiary.copy(alpha = 0.06f),
                    ),
                ),
            ),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            when {
                                environment.ready -> "Ortam hazır"
                                environment.runtimeInstalled -> "Ortam doğrulanıyor"
                                environment.rootfsPresent -> "Ortam yapılandırılıyor"
                                else -> "Kurulum gerekli"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            buildString {
                                append("Cihaz API ").append(environment.hostAbiList.ifBlank { "—" })
                                if (environment.runtimeInstalled) {
                                    append(" · Ortam API ").append(environment.environmentApiLevel)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    StatusPill(
                        text = if (environment.rootAccess) environment.rootManager else "root yok",
                        tone = if (environment.rootAccess) Tone.Success else Tone.Danger,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    CompactStat("uygulama", apps.size.toString())
                    CompactStat(
                        "veri",
                        Shell.humanBytes(apps.sumOf { if (it.dataBytes > 0) it.dataBytes else 0L }),
                    )
                    CompactStat(
                        "boş alan",
                        if (environment.freeBytes > 0) Shell.humanBytes(environment.freeBytes) else "—",
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        if (environment.chrootEnabled) "chroot etkin" else "ana kabuk",
                        if (environment.chrootEnabled) Tone.Accent else Tone.Warning,
                        icon = Icons.Rounded.Android,
                    )
                    StatusPill(
                        text = environment.native32.label,
                        tone = when (environment.native32.status) {
                            com.triango.mualiy.larp.arm.core.env.Native32Status.Working -> Tone.Success
                            com.triango.mualiy.larp.arm.core.env.Native32Status.Bridged -> Tone.Accent
                            com.triango.mualiy.larp.arm.core.env.Native32Status.Unsupported -> Tone.Danger
                            else -> Tone.Warning
                        },
                    )
                    StatusPill(
                        if (environment.tarAvailable) "tar hazır" else "tar yok",
                        if (environment.tarAvailable) Tone.Neutral else Tone.Warning,
                    )
                }
                TextButton(onClick = onOpenSettings, contentPadding = PaddingValues(0.dp)) {
                    Text("Ortam ayrıntıları")
                }
            }
        }
    }
}

@Composable
private fun QuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
    }
}
