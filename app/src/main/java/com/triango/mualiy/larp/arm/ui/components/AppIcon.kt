package com.triango.mualiy.larp.arm.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders the real launcher icon of an installed package.
 *
 * Loading happens off the main thread and is cached in-process per package, so
 * scrolling a long app list does not re-draw dozens of drawables.  When the
 * icon cannot be resolved (environment-only package, uninstalled host app) we
 * fall back to the lettered [AppAvatar], so a row never looks broken.
 */
private val iconCache = HashMap<String, ImageBitmap?>()

@Composable
fun AppIcon(
    packageName: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(iconCache[packageName]) }
    var loaded by remember(packageName) { mutableStateOf(iconCache.containsKey(packageName)) }

    LaunchedEffect(packageName) {
        if (loaded) return@LaunchedEffect
        val result = withContext(Dispatchers.IO) { loadIcon(context, packageName) }
        iconCache[packageName] = result
        bitmap = result
        loaded = true
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = label,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(percent = 30)),
            contentScale = ContentScale.Fit,
        )
    } else {
        AppAvatar(label = label, size = size)
    }
}

private fun loadIcon(context: Context, packageName: String): ImageBitmap? = runCatching {
    val pm = context.packageManager
    val drawable: Drawable = pm.getApplicationIcon(packageName)
    val scale = 144
    val bitmap: Bitmap = drawable.toBitmap(scale, scale)
    bitmap.asImageBitmap()
}.getOrNull()

/** Small labelled fallback avatar, kept for picker previews of un-parsed APKs. */
@Composable
fun IconBadge(icon: ImageBitmap?, label: String, size: Dp = 44.dp) {
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = label,
            modifier = Modifier.size(size).clip(RoundedCornerShape(percent = 30)),
            contentScale = ContentScale.Fit,
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(percent = 30))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label.trim().take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Loads icons ahead of the first frame so lists do not pop in letter avatars.
 *
 * Called from the ViewModel after each package load, on [Dispatchers.IO]; the
 * cache is then read synchronously by [AppIcon]'s first composition.
 */
fun prewarmIcons(context: Context, packages: List<String>) {
    val pending = packages.filterNot { iconCache.containsKey(it) }
    if (pending.isEmpty()) return
    pending.chunked(32).forEach { chunk ->
        chunk.forEach { pkg -> iconCache[pkg] = loadIcon(context, pkg) }
    }
}

fun clearIconCache() = iconCache.clear()
