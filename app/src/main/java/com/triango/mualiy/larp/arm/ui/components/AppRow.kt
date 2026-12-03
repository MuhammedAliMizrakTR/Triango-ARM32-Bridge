package com.triango.mualiy.larp.arm.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.model.PackageInfo
import com.triango.mualiy.larp.arm.core.shell.Shell

/**
 * A single application row.  Shows the three facts that matter for the bridge:
 * whether the app lives in the Triango world, whether it is 32-bit, and whether
 * a backup exists for it.
 */
@Composable
fun AppRow(
    app: PackageInfo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    highlighted: Boolean = false,
    hasBackup: Boolean = false,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerLow,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppIcon(packageName = app.packageName, label = app.label.ifBlank { app.packageName })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    app.label.ifBlank { app.packageName },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (app.inEnvironment) {
                        StatusPill("Triango", Tone.Accent, icon = Icons.Rounded.Android)
                    }
                    if (app.inHost) {
                        StatusPill("Ana sistem", Tone.Neutral)
                    }
                    if (app.abi.startsWith("arm") && !app.abi.contains("64")) {
                        StatusPill("32-bit", Tone.Success, icon = Icons.Rounded.Memory)
                    }
                    if (app.dataBytes > 0) {
                        StatusPill(Shell.humanBytes(app.dataBytes), Tone.Neutral, icon = Icons.Rounded.Storage)
                    }
                    if (hasBackup) {
                        StatusPill("Yedek", Tone.Warning, icon = Icons.Rounded.History)
                    }
                }
            }
            trailing?.invoke()
        }
    }
}

@Composable
fun CompactStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
fun TinyIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tone: Tone = Tone.Neutral,
) {
    ToneIcon(icon, tone, Modifier.size(32.dp))
}
