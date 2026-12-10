package com.tsuki.onehome.ui.search

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.tsuki.onehome.core.AppEntry
import com.tsuki.onehome.core.IconLoader
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.ui.common.AppIcon

/**
 * Finder: searches installed apps by label and package, plus the launcher's own
 * recent searches. Results are real: an empty query shows recents, a query with
 * no match shows an explicit no-results state.
 */
@Composable
fun FinderOverlay(
    apps: List<AppEntry>,
    settings: Settings,
    icons: IconLoader,
    recent: List<String>,
    onSearch: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val results = remember(query, apps) {
        val q = query.trim()
        if (q.isEmpty()) emptyList()
        else apps.filter {
            it.label.contains(q, ignoreCase = true) ||
                it.pkg.contains(q, ignoreCase = true) ||
                it.cls.contains(q, ignoreCase = true)
        }.take(40)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xE6000000))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = query,
                onValueChange = { query = it; if (it.isNotBlank()) onSearch(it) },
                placeholder = { Text(L.s(R.string.search_apps), color = Color(0xFF9B9BA1)) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = Color(0xFF9B9BA1)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Filled.Close, L.s(R.string.clear),
                            modifier = Modifier.clickable { query = "" }.padding(8.dp),
                            tint = Color(0xFF9B9BA1)
                        )
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0x22FFFFFF),
                    unfocusedContainerColor = Color(0x22FFFFFF),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let(onLaunch) }),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .focusRequester(focus)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                L.s(R.string.cancel),
                color = Color(0xFF4C9CFF),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.clickable { onDismiss() }.padding(8.dp)
            )
        }
        Spacer(Modifier.height(12.dp))

        when {
            query.isBlank() -> {
                if (recent.isEmpty()) {
                    EmptyState(L.s(R.string.search_placeholder))
                } else {
                    Text(
                        L.s(R.string.recent_searches),
                        color = Color(0xFF9B9BA1),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
                    )
                    recent.forEach { r ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { query = r }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Search, null, tint = Color(0xFF9B9BA1), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(r, color = Color.White)
                        }
                    }
                }
            }
            results.isEmpty() -> EmptyState("No results for \"$query\"")
            else -> LazyColumn {
                items(results, key = { it.key }) { entry ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onLaunch(entry) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(icons, entry, settings.iconSizeDp.dp * 0.8f)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(entry.label, color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text(entry.pkg, color = Color(0xFF8E8E93), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
        Text(message, color = Color(0xFF8E8E93), style = MaterialTheme.typography.bodyLarge)
    }
}
