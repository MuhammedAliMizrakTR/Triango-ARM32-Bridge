package com.triango.mualiy.larp.arm.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triango.mualiy.larp.arm.core.model.JobState
import com.triango.mualiy.larp.arm.core.model.StepState
import com.triango.mualiy.larp.arm.ui.theme.LocalTriangoColors

/**
 * The one and only progress surface.  Transfer, backup, restore and uninstall
 * all render through this sheet so the user always sees the same stepper, the
 * same live shell log and the same cancel/close affordances.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobSheet(
    job: JobState?,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    if (job == null) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showLog by remember(job.id) { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        job.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (job.subtitle.isNotBlank()) {
                        Text(
                            job.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                if (job.running) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                } else {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat")
                    }
                }
            }

            val animated by animateFloatAsState(job.progress, label = "progress")
            if (job.running) {
                LinearProgressIndicator(
                    progress = { animated },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                job.steps.forEach { step ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        StepDot(step.state)
                        Column(Modifier.weight(1f)) {
                            Text(
                                step.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = when (step.state) {
                                    StepState.Pending, StepState.Skipped ->
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    StepState.Failed -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                            )
                            if (step.detail.isNotBlank()) {
                                Text(
                                    step.detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (job.error != null) {
                InfoCard(
                    tone = Tone.Danger,
                    icon = Icons.Rounded.ErrorOutline,
                    title = "İşlem durdu",
                    body = job.error,
                )
            }

            if (job.log.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { showLog = !showLog }) {
                        Icon(
                            if (showLog) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(if (showLog) "Günlüğü gizle" else "Komut günlüğü (${job.log.size})")
                    }
                }
                AnimatedVisibility(showLog) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        LazyColumn(
                            modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(job.log) { line ->
                                Text(
                                    line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (job.running) {
                    TextButton(onClick = onCancel) { Text("İptal") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Kapat") }
                }
            }
        }
    }
}

@Composable
private fun StepDot(state: StepState) {
    val extras = LocalTriangoColors.current
    val (bg, fg, icon) = when (state) {
        StepState.Done -> Triple(extras.successContainer, extras.onSuccessContainer, Icons.Rounded.Check)
        StepState.Failed -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Rounded.ErrorOutline,
        )
        StepState.Running -> Triple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.onPrimary,
            null,
        )
        StepState.Skipped -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
            Icons.Rounded.Remove,
        )
        StepState.Pending -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.onSurfaceVariant,
            null,
        )
    }
    Box(
        modifier = Modifier.size(26.dp).clip(CircleShape).background(bg as Color),
        contentAlignment = Alignment.Center,
    ) {
        if (state == StepState.Running) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = fg as Color,
            )
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg as Color, modifier = Modifier.size(16.dp))
        }
    }
}
