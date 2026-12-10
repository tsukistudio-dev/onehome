@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.tsuki.onehome.ui.drawer

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.IconLoader
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.ui.common.AppIcon

/**
 * One UI app drawer: full screen, wallpaper behind, paged grid, search entry at
 * the top. Apps come from LauncherApps only; nothing here is hardcoded.
 */
@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    settings: Settings,
    badges: Map<String, Int>,
    icons: IconLoader,
    onLaunch: (AppEntry) -> Unit,
    onAppMenu: (AppEntry) -> Unit,
    onOpenSearch: () -> Unit,
    recent: List<AppEntry> = emptyList(),
    suggested: List<AppEntry> = emptyList(),
    modifier: Modifier = Modifier
) {
    val grid = settings.drawerGrid
    val perPage = (grid.columns * grid.rows).coerceAtLeast(1)
    val pages = remember(apps, perPage) { apps.chunked(perPage) }
    val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })

    Column(
        modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .padding(top = 33.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(Color(0x22FFFFFF))
                    .clickable { onOpenSearch() }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, tint = Color(0xFFB8B8BE), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    L.s(R.string.search_apps),
                    color = Color(0xFFB8B8BE),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp),
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }

        if (settings.showRecentApps && recent.isNotEmpty()) {
            SuggestionRow(L.s(R.string.recent_row), recent, settings, icons, onLaunch, onAppMenu)
        }
        if (settings.showSuggestions && suggested.isNotEmpty()) {
            SuggestionRow(L.s(R.string.suggested_row), suggested, settings, icons, onLaunch, onAppMenu)
        }

        if (apps.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(L.s(R.string.no_apps_found), color = Color(0xFF9B9BA1), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 6.dp)
            ) { pageIndex ->
                val pageApps = pages.getOrElse(pageIndex) { emptyList() }
                Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp)) {
                    for (row in 0 until grid.rows) {
                        Row(Modifier.fillMaxWidth().weight(1f)) {
                            for (col in 0 until grid.columns) {
                                val idx = row * grid.columns + col
                                val entry = pageApps.getOrNull(idx)
                                Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                                    if (entry != null) {
                                        DrawerCell(
                                            entry = entry,
                                            settings = settings,
                                            badge = badges[entry.pkg] ?: 0,
                                            icons = icons,
                                            onLaunch = { onLaunch(entry) },
                                            onLongPress = { onAppMenu(entry) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(pages.size) { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (i == pagerState.currentPage) 7.dp else 5.dp)
                            .clip(CircleShape)
                            .background(if (i == pagerState.currentPage) Color.White else Color(0x66FFFFFF))
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerCell(
    entry: AppEntry,
    settings: Settings,
    badge: Int,
    icons: IconLoader,
    onLaunch: () -> Unit,
    onLongPress: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onLaunch, onLongClick = onLongPress)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(
            icons = icons,
            entry = entry,
            size = settings.iconSizeDp.dp,
            badge = if (settings.showBadges) badge else 0
        )
        if (settings.showLabels) {
            Text(
                entry.label,
                color = if (entry.suspended) Color(0x66FFFFFF) else Color.White,
                style = MaterialTheme.typography.bodySmall,
                fontSize = settings.labelSizeSp.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Normal,
                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}

/**
 * One row of predicted apps above the grid: recently used, or most used. Both
 * come from UsageStats and are empty without the usage access grant, in which
 * case the row is not drawn at all.
 */
@Composable
private fun SuggestionRow(
    label: String,
    apps: List<AppEntry>,
    settings: Settings,
    icons: IconLoader,
    onLaunch: (AppEntry) -> Unit,
    onLongPress: (AppEntry) -> Unit
) {
    val shown = apps.take(5)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
        Text(
            label,
            color = Color(0xFF9B9BA1),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 4.dp)
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            shown.forEach { entry ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .combinedClickable(
                            onClick = { onLaunch(entry) },
                            onLongClick = { onLongPress(entry) }
                        )
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AppIcon(icons, entry, 46.dp)
                    if (settings.showLabels) {
                        Text(
                            entry.label,
                            color = Color(0xFFD8D8DC),
                            fontSize = (settings.labelSizeSp - 2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)
                        )
                    }
                }
            }
            repeat(5 - shown.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
