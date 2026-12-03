package com.triango.mualiy.larp.arm.ui.screens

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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.env.EnvironmentSnapshot
import com.triango.mualiy.larp.arm.core.model.JobState
import com.triango.mualiy.larp.arm.core.settings.RuntimeVariant
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.Tone

/**
 * The "one tap and everything is ready" card.
 *
 * It is the first thing a fresh install shows: the user picks a flavour
 * (Vanilla / GApps) and presses **Kur**; the app then downloads the Android 13
 * 32-bit image, verifies and extracts it, prepares the chroot and verifies the
 * result — every step reported live in the job sheet.
 */
@Composable
fun SetupCard(
    environment: EnvironmentSnapshot,
    variant: RuntimeVariant,
    job: JobState? = null,
    onVariant: (RuntimeVariant) -> Unit,
    onInstall: () -> Unit,
    onReinstallFromCache: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val needsSetup = !environment.ready
    // Only the installer job belongs in this card; transfers and backups have
    // their own sheet.
    val setupJob = job?.takeIf { it.running && it.steps.size >= 5 && it.title.contains("Kur", ignoreCase = true) }
    val rootOk = environment.rootAccess
    val canRun32 = environment.canRun32Bit
    // The engine covers kernels without AArch32, so "blocked" now means *both*
    // routes failed — that is the only case worth a warning before a 1 GB
    // download.
    val kernelBlocks = environment.native32.status ==
        com.triango.mualiy.larp.arm.core.env.Native32Status.Unsupported
    val bridged = environment.native32.status ==
        com.triango.mualiy.larp.arm.core.env.Native32Status.Bridged

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = if (needsSetup) scheme.primaryContainer.copy(alpha = 0.45f)
        else scheme.surfaceContainer,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (needsSetup) scheme.primary else scheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (needsSetup) Icons.Rounded.CloudDownload else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (needsSetup) scheme.onPrimary else scheme.onTertiaryContainer,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (needsSetup) "Android 13 · 32-bit ortamı kur" else "Ortam kurulu",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (needsSetup) {
                            "Tek dokunuş: imaj iner, açılır, yapılandırılır ve doğrulanır."
                        } else {
                            "Android ${environment.environmentApiLevel} · ${environment.environmentAbi.ifBlank { "armeabi-v7a" }}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (setupJob != null) {
                    StatusPill("kuruluyor", Tone.Accent)
                } else if (needsSetup) {
                    Button(onClick = onInstall, enabled = rootOk) {
                        Icon(Icons.Rounded.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(if (kernelBlocks) "Yine de kur" else "Kur")
                    }
                }
            }

            if (setupJob != null) {
                val done = setupJob.steps.count { it.state == com.triango.mualiy.larp.arm.core.model.StepState.Done }
                val current = setupJob.steps.getOrNull(done)
                LinearProgressIndicator(
                    progress = { done.toFloat() / setupJob.steps.size.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        current?.label ?: "Tamamlanıyor",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${done + 1}/${setupJob.steps.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            // Pre-flight checklist, so a failure is never a surprise.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CheckRow("Root erişimi", if (rootOk) environment.rootManager else "verilmedi", rootOk)
                CheckRow(
                    "32-bit yürütme",
                    when {
                        bridged -> "köprü etkin (ARM32 ELF çevrildi)"
                        canRun32 -> "çalışıyor (çekirdek AArch32)"
                        kernelBlocks -> "desteklenmiyor"
                        else -> environment.native32.detail.ifBlank { "test edilecek" }
                    },
                    canRun32,
                    neutralWhenFalse = !kernelBlocks,
                )
                CheckRow("Loop mount", if (environment.loopMount) "hazır" else "sınırlı", environment.loopMount, neutralWhenFalse = true)
                CheckRow("İndirme alanı", if (environment.freeBytes > 0) com.triango.mualiy.larp.arm.core.shell.Shell.humanBytes(environment.freeBytes) else "—", environment.freeBytes > 3_000_000_000)
            }

            if (bridged && needsSetup) {
                InfoCard(
                    tone = Tone.Accent,
                    icon = Icons.Rounded.Bolt,
                    title = "Çekirdek 32-bit desteklemiyor — Triango köprüsü devrede",
                    body = "Gerçek ARM32 ELF testi çekirdekte başarısız oldu, ama Triango motoru aynı " +
                        "dosyayı çalıştırdı (${environment.native32.engineDetail}). 32-bit uygulamalar " +
                        "çevrilerek çalışır; yerel hızdan yavaş olabilir.",
                )
            }
            if (kernelBlocks && needsSetup) {
                InfoCard(
                    tone = Tone.Danger,
                    icon = Icons.Rounded.Warning,
                    title = "32-bit yürütme kullanılamıyor",
                    body = "Ne çekirdek ne de Triango motoru ARM32 ELF çalıştırabildi " +
                        "(${environment.native32.detail}).",
                )
            }

            if (needsSetup) {
                Text(
                    "Yaklaşık ${variant.sizeMb} MB indirme · Wi-Fi önerilir",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuntimeVariant.entries.forEach { v ->
                        val selected = v == variant
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) scheme.secondary else scheme.surfaceContainerHighest,
                            onClick = { onVariant(v) },
                        ) {
                            Text(
                                v.label.substringAfter("· ").trim(),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) scheme.onSecondary else scheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onReinstallFromCache) { Text("Önbellekten kur") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onOpenSettings) { Text("Ayarlar") }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        if (canRun32) "32-bit hazır" else "32-bit yok",
                        if (canRun32) Tone.Success else Tone.Warning,
                    )
                    StatusPill(
                        if (environment.runtimeInstalled) "userland hazır" else "userland eksik",
                        if (environment.runtimeInstalled) Tone.Success else Tone.Danger,
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onOpenSettings) { Text("Yönet") }
                }
            }

            if (environment.notes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    environment.notes.take(2).forEach { note ->
                        Text(
                            "• $note",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(label: String, value: String, ok: Boolean, neutralWhenFalse: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val color = when {
        ok -> com.triango.mualiy.larp.arm.ui.theme.LocalTriangoColors.current.success
        neutralWhenFalse -> scheme.onSurfaceVariant
        else -> scheme.error
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, color = color)
    }
}
