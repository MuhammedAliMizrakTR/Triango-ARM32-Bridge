package com.triango.mualiy.larp.arm.ui.screens

import android.net.Uri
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
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import com.triango.mualiy.larp.arm.ui.components.ChoiceMarker
import com.triango.mualiy.larp.arm.ui.components.EmptyState
import com.triango.mualiy.larp.arm.ui.components.InfoCard
import com.triango.mualiy.larp.arm.ui.components.ScreenHeader
import com.triango.mualiy.larp.arm.ui.components.StatusPill
import com.triango.mualiy.larp.arm.ui.components.Tone
import com.triango.mualiy.larp.arm.ui.components.TogglePill
import com.triango.mualiy.larp.arm.ui.viewmodel.TransferUiState

@Composable
fun TransferScreen(
    state: TransferUiState,
    onQuery: (String) -> Unit,
    onMethod: (TransferMethod) -> Unit,
    onShowSystem: (Boolean) -> Unit,
    onSelect: (PackageInfo?) -> Unit,
    onStart: (PackageInfo, TransferMethod) -> Unit,
    onPickUris: (List<Uri>) -> Unit,
    onClearPicked: () -> Unit,
    onInstallPicked: () -> Unit,
) {
    var target by remember { mutableStateOf<PackageInfo?>(null) }
    val selected = target ?: state.selected

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = "Aktarım",
                subtitle = "APK dosyasından veya ana sistemden Triango'ya taşı",
            )
        }

        // ---------------------------------------------------------- APK file
        item {
            ApkPickerCard(
                picked = state.pickedApks,
                installing = state.installing,
                onPickUris = onPickUris,
                onClear = onClearPicked,
                onInstall = onInstallPicked,
            )
        }

        item {
            Text(
                "veya ana sistemde kurulu bir uygulamayı taşı",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp),
            )
        }

        // ------------------------------------------------------ method cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MethodCard(
                    selected = state.method == TransferMethod.Apk,
                    icon = Icons.Rounded.Shield,
                    title = "1 · APK ile aktar",
                    body = "Kurulu APK (bölünmüş APK'lar dahil) Triango ortamına kopyalanır ve orada " +
                        "yeniden kurulur. Veri taşınmaz — en güvenli yöntem.",
                    bullets = listOf("Yalnızca uygulama dosyaları", "Mevcut Triango verisi korunur"),
                    onClick = { onMethod(TransferMethod.Apk) },
                )
                MethodCard(
                    selected = state.method == TransferMethod.MainSystem,
                    icon = Icons.Rounded.DataUsage,
                    title = "2 · Ana sistemden aktar",
                    body = "APK ile birlikte uygulamanın /data/data klasörü de kopyalanır. Oturumlar, " +
                        "veritabanları ve ayarlar korunur.",
                    bullets = listOf("APK + uygulama verisi", "Triango verisi üzerine yazılır"),
                    onClick = { onMethod(TransferMethod.MainSystem) },
                )
            }
        }

        item {
            InfoCard(
                tone = Tone.Neutral,
                icon = Icons.Rounded.Android,
                title = "Hangi yöntemi seçmeliyim?",
                body = "Elinizde .apk dosyası varsa yukarıdaki “APK seç” ile doğrudan kurun. " +
                    "Ana sistemde oturum açtığınız bir uygulamanın verisini taşımak istiyorsanız " +
                    "aşağıdaki listeden “Ana sistemden aktar” yöntemini seçin; önce yedek almanız önerilir.",
            )
        }

        // -------------------------------------------------------- host list
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Ana sistemde ara") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TogglePill(
                    label = "Kullanıcı uygulamaları",
                    selected = !state.showSystem,
                    onClick = { onShowSystem(false) },
                )
                TogglePill(
                    label = "Sistem dahil",
                    selected = state.showSystem,
                    onClick = { onShowSystem(true) },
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
                    title = "Aktarılacak uygulama bulunamadı",
                    body = "Arama ölçütlerini değiştirin veya sistem uygulamalarını dahil edin.",
                )
            }
        } else {
            items(state.filtered, key = { it.packageName }) { app ->
                HostCandidateRow(
                    app = app,
                    method = state.method,
                    alreadyInEnv = state.envApps.contains(app.packageName),
                    selected = selected?.packageName == app.packageName,
                    onClick = {
                        target = app
                        onSelect(app)
                    },
                )
            }
        }
    }

    val targetApp = selected
    if (targetApp != null && !state.envApps.contains(targetApp.packageName)) {
        TransferConfirmBar(
            app = targetApp,
            method = state.method,
            onStart = { onStart(targetApp, state.method) },
            onDismiss = {
                target = null
                onSelect(null)
            },
        )
    }
}

@Composable
private fun MethodCard(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    bullets: List<String>,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (selected) scheme.primaryContainer.copy(alpha = 0.55f) else scheme.surfaceContainerLow
    val border = if (selected) scheme.primary else scheme.outlineVariant.copy(alpha = 0.6f)
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = bg,
        border = androidx.compose.foundation.BorderStroke(1.2.dp, border),
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) scheme.primary else scheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.size(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                ChoiceMarker(selected)
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                bullets.forEach { StatusPill(it, if (selected) Tone.Accent else Tone.Neutral) }
            }
        }
    }
}

@Composable
private fun HostCandidateRow(
    app: PackageInfo,
    method: TransferMethod,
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
            AppIcon(packageName = app.packageName, label = app.label)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(app.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (alreadyInEnv) StatusPill("Triango'da kurulu", Tone.Success, icon = Icons.Rounded.CheckCircle)
                    if (app.abi.isNotBlank()) StatusPill(app.abi, Tone.Neutral)
                    if (method == TransferMethod.MainSystem && !app.isProtected) {
                        StatusPill("veri dahil", Tone.Warning)
                    }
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

@Composable
private fun TransferConfirmBar(
    app: PackageInfo,
    method: TransferMethod,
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
            Text(
                (if (method == TransferMethod.Apk) "APK ile aktar: " else "Ana sistemden aktar: ") + app.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (method == TransferMethod.Apk) {
                    "Yalnızca APK kopyalanacak, uygulama verisi taşınmayacak."
                } else {
                    "APK ve ana sistemdeki uygulama verisi kopyalanacak. Önce yedek almanız önerilir."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss) { Text("Vazgeç") }
                Button(onClick = onStart, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Android, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Aktarımı başlat")
                }
            }
        }
    }
}
