package com.tsuki.onehome.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.IconLoader

/** Renders a real app icon bitmap (already masked) as a Compose image. */
@Composable
fun AppIcon(
    icons: IconLoader,
    entry: AppEntry,
    size: Dp = 54.dp,
    badge: Int = 0,
    modifier: Modifier = Modifier
) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp = remember(entry.key, px) { icons.iconFor(entry, px) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = entry.label,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size)
            )
        } else {
            Box(Modifier.size(size).background(Color(0xFF3A3A3C), RoundedCornerShape(14.dp)))
        }
        if (badge > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(9.dp)
                    .background(Color(0xFFFF453A), RoundedCornerShape(50))
            )
        }
    }
}
