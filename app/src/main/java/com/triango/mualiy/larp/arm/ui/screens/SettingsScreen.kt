package com.triango.mualiy.larp.arm.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.BuildConfig
import com.triango.mualiy.larp.arm.core.env.EnvironmentSnapshot
import com.triango.mualiy.larp.arm.core.settings.ThemeMode
import com.triango.mualiy.larp.arm.core.settings.TriangoSettings
import com.triango.mualiy.larp.arm.core.shell.Shell
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.KeyValueRow
import com.triango.mualiy.larp.arm.ui.components.ScreenHeader
import com.triango.mualiy.larp.arm.ui.components.SectionHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.SwitchRow
import com.triango.mualiy.larp.arm.ui.components.Tone
import com.triango.mualiy.larp.arm.ui.components.toneColors
import com.triango.mualiy.larp.arm.ui.components.TogglePill
import com.triango.mualiy.larp.arm.ui.theme.TriangoAccent

@Composable
fun SettingsScreen(
    settings: TriangoSettings,
    environment: EnvironmentSnapshot,
    probing: Boolean,
    onTheme: (ThemeMode) -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onAccent: (TriangoAccent) -> Unit,
    onChroot: (Boolean) -> Unit,
    onFullscreen: (Boolean) -> Unit,
    onRunDiagnostics: () -> Unit,
    onPrepareEnvironment: () -> Unit,
    onInstallRuntime: () -> Unit,
    onReinstallFromCache: () -> Unit,
    onVariant: (com.triango.mualiy.larp.arm.core.settings.RuntimeVariant) -> Unit,
    onAutoResume: (Boolean) -> Unit,
    onAutoFinishFromCache: (Boolean) -> Unit,
    onKeepAwake: (Boolean) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = "Ayarlar",
                subtitle = "Ortam, tam ekran ve görünüm",
                trailing = {
                    if (probing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                },
            )
        }

        item { SectionHeader("Triango ortamı") }

        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Root durumu", style = MaterialTheme.typography.titleSmall)
                            Text(
                                environment.rootManager,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        StatusPill(
                            if (environment.rootAccess) "izinli" else "izin yok",
                            if (environment.rootAccess) Tone.Success else Tone.Danger,
                            icon = Icons.Rounded.Security,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    KeyValueRow("Kök dizin", environment.rootfsPath.ifBlank { settings.environmentRoot }, mono = true)
                    KeyValueRow("Kök dizin var mı", if (environment.rootfsPresent) "evet" else "hayır")
                    KeyValueRow(
                        "Ortam sürümü",
                        if (environment.environmentApiLevel > 0) "API ${environment.environmentApiLevel}" else "—",
                    )
                    KeyValueRow("Ortam ABI", environment.environmentAbi.ifBlank { "—" })
                    KeyValueRow("Ana sistem ABIsi", environment.hostAbiList.ifBlank { "—" }, mono = true)
                    KeyValueRow("Bildirilen 32-bit", environment.declaredAbi32.ifBlank { "—" }, mono = true)
                    KeyValueRow(
                        "32-bit testi (çekirdek)",
                        "${environment.native32.label} — ${environment.native32.detail}",
                    )
                    KeyValueRow(
                        "32-bit motoru",
                        environment.native32.engineDetail.ifBlank {
                            com.triango.mualiy.larp.arm.core.arm32.Arm32Engine.info()
                        },
                        mono = true,
                    )
                    KeyValueRow(
                        "Userland",
                        if (environment.runtimeInstalled) "kurulu (API ${environment.environmentApiLevel})" else "kurulmadı",
                    )
                    KeyValueRow("tar", if (environment.tarAvailable) "var" else "yok")
                    KeyValueRow(
                        "Boş alan",
                        if (environment.freeBytes > 0) Shell.humanBytes(environment.freeBytes) else "—",
                    )
                }
            }
        }

        item {
            SwitchRow(
                title = "Chroot ad alanı kullan",
                description = "pm/am komutları Triango kök dizininde çalıştırılır. Kapalıyken ana sistem kabuğu kullanılır.",
                checked = settings.useChroot,
                onCheckedChange = onChroot,
                icon = Icons.Rounded.Terminal,
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onInstallRuntime, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (environment.runtimeInstalled) "Android 13 imajını yeniden kur"
                        else "Kur (Android 13 · 32-bit)",
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.triango.mualiy.larp.arm.core.settings.RuntimeVariant.entries.forEach { v ->
                        TogglePill(
                            label = v.label.substringAfter("· ").trim(),
                            selected = settings.runtimeVariant == v,
                            onClick = { onVariant(v) },
                        )
                    }
                }
                OutlinedButton(onClick = onReinstallFromCache, modifier = Modifier.fillMaxWidth()) {
                    Text("Önbellekteki imajı yeniden yerleştir")
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeyValueRow("İndirme klasörü", settings.downloadDir, mono = true)
                    KeyValueRow(
                        "Son kurulum",
                        if (settings.runtimeInstalledAt > 0) {
                            java.text.SimpleDateFormat("dd.MM.yyyy HH:mm", java.util.Locale.getDefault())
                                .format(java.util.Date(settings.runtimeInstalledAt))
                        } else {
                            "—"
                        },
                    )
                }
                SwitchRow(
                    title = "Kurulumu kendiliğinden tamamla",
                    description = "Kurulum yarıda kalırsa (uygulama kapandı, cihaz yeniden başladı) " +
                        "Triango açılışta kaldığı yerden devam eder. Yalnızca bir kez Kur'a bastıysanız etkindir.",
                    checked = settings.autoResume,
                    onCheckedChange = onAutoResume,
                    icon = Icons.Rounded.Autorenew,
                )
                SwitchRow(
                    title = "İndirilmiş imajdan bitir",
                    description = "İmaj zaten indirildiyse uygulama açılışta yerleştirme adımlarını " +
                        "kendiliğinden tamamlar.",
                    checked = settings.autoFinishFromCache,
                    onCheckedChange = onAutoFinishFromCache,
                    icon = Icons.Rounded.CloudDownload,
                )
                SwitchRow(
                    title = "Kurulum sırasında uyanık kal",
                    description = "Uzun indirme sırasında cihaz uykuya geçmez; Wi-Fi kopmaz.",
                    checked = settings.keepAwake,
                    onCheckedChange = onKeepAwake,
                    icon = Icons.Rounded.Bolt,
                )
                Button(onClick = onPrepareEnvironment, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Ortam iskeletini oluştur")
                }
                Text(
                    "Kök dizini, alt klasörleri ve proc/sys/dev bağlarını hazırlar. " +
                        "Sistem imajına dokunmaz.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onRunDiagnostics, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Tanılamayı çalıştır")
                }
            }
        }

        if (environment.notes.isNotEmpty()) {
            item {
                InfoCard(
                    tone = Tone.Warning,
                    icon = Icons.Rounded.Info,
                    title = "Notlar",
                    body = environment.notes.joinToString("\n• ", prefix = "• "),
                )
            }
        }

        item { SectionHeader("Tam ekran") }

        item {
            SwitchRow(
                title = "Eski uygulamalar için otomatik tam ekran",
                description = "Triango üzerinden başlatılan uygulamalarda sistem çubukları gizlenir ve " +
                    "kalıcı immersive politikası uygulanır. Sorun çıkarırsa kapatın.",
                checked = settings.autoFullscreenLegacy,
                onCheckedChange = onFullscreen,
                icon = Icons.Rounded.Fullscreen,
            )
        }

        item { SectionHeader("Görünüm") }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        TogglePill(
                            label = when (mode) {
                                ThemeMode.System -> "Sistem"
                                ThemeMode.Light -> "Açık"
                                ThemeMode.Dark -> "Koyu"
                            },
                            selected = settings.themeMode == mode,
                            onClick = { onTheme(mode) },
                        )
                    }
                }
                SwitchRow(
                    title = "Dinamik renk (Material You)",
                    description = "Duvar kağıdından türetilen renk paletini kullan.",
                    checked = settings.dynamicColor,
                    onCheckedChange = onDynamicColor,
                    icon = Icons.Rounded.Palette,
                )
                if (!settings.dynamicColor) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TriangoAccent.entries.forEach { accent ->
                            AccentDot(
                                accent = accent,
                                selected = settings.accent == accent,
                                onClick = { onAccent(accent) },
                            )
                        }
                    }
                }
            }
        }

        item { SectionHeader("Yedek konumu") }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(10.dp))
                    Text(
                        settings.backupRoot,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item { SectionHeader("Hakkında") }

        item {
            InfoCard(
                tone = Tone.Accent,
                icon = Icons.Rounded.Lock,
                title = "Neutral yaklaşım",
                body = "Bu sürüm, sisteme yüklenen bir LKM/KernelSU modülü kullanmaz. " +
                    "Bootloop veya kararsızlık yaratabilecek hiçbir sistem dosyası değiştirilmez; " +
                    "tüm işlemler root kabuğu üzerinden Triango kök dizininde yapılır.",
            )
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Triango", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "com.triango.mualiy.larp.arm · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "32-bit Android 13 köprüsü · Material 3 Expressive",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentDot(accent: TriangoAccent, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent.seed)
                .then(
                    if (selected) Modifier.padding(4.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface) else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(accent.seed))
            }
        }
        Text(accent.label, style = MaterialTheme.typography.labelSmall)
    }
}
