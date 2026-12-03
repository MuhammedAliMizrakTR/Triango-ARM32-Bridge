package com.triango.mualiy.larp.arm.ui.launch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.triango.mualiy.larp.arm.TriangoApp
import com.triango.mualiy.larp.arm.ui.components.TriangoMark
import com.triango.mualiy.larp.arm.ui.theme.TriangoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen launch pad.
 *
 * Every app started through Triango passes through this Activity.  It shows a
 * short branded transition while root applies the persistent immersive policy
 * (and, for legacy apps, re-applies the full-screen fix), then hands the
 * foreground to the target app.
 *
 * The pad is excluded from recents and uses its own task affinity so it never
 * pollutes the user's normal task stack.
 */
class LaunchPadActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val packageName = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { packageName }
        val fixEnabled = intent.getBooleanExtra(EXTRA_FULLSCREEN, true)
        val graph = (application as TriangoApp).graph

        setContent {
            val settings by graph.settings.settings.collectAsStateWithLifecycle()
            TriangoTheme(settings = settings) {
                LaunchPad(
                    label = label,
                    fixEnabled = fixEnabled,
                    onLaunch = {
                        lifecycleScope.launch {
                            if (fixEnabled) {
                                graph.fullscreen.launchFullscreen(packageName)
                            } else {
                                graph.fullscreen.plainLaunch(packageName)
                            }
                            delay(300)
                            finish()
                        }
                    },
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
        const val EXTRA_LABEL = "label"
        const val EXTRA_FULLSCREEN = "fullscreen"
    }
}

@Composable
private fun LaunchPad(label: String, fixEnabled: Boolean, onLaunch: () -> Unit) {
    var started by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(if (started) 1f else 0.15f, tween(900), label = "progress")

    LaunchedEffect(Unit) {
        delay(120)
        started = true
        onLaunch()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        MaterialTheme.colorScheme.surfaceContainer,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    ),
                ),
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TriangoMark(size = 84.dp)
            Spacer(Modifier.size(24.dp))
            Text(
                label,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                if (fixEnabled) "Tam ekran hazırlanıyor" else "Başlatılıyor",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.size(28.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.size(width = 160.dp, height = 5.dp).clip(MaterialTheme.shapes.small),
            )
            Spacer(Modifier.size(18.dp))
            if (fixEnabled) {
                Text(
                    "policy_control=immersive.full",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Triango · 32-bit köprü",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
        )
    }
}
