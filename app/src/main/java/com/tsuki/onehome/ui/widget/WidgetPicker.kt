package com.tsuki.onehome.ui.widget

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.appwidget.AppWidgetProviderInfo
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tsuki.onehome.core.WidgetHostController

/**
 * Real widget picker: every entry is an AppWidgetProviderInfo the system
 * reports as installed. Selecting one binds it through AppWidgetHost.
 */
@Composable
fun WidgetPickerOverlay(
    providers: List<AppWidgetProviderInfo>,
    labelOf: (AppWidgetProviderInfo) -> String,
    onPick: (AppWidgetProviderInfo) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF2000000))
            .padding(top = 20.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                L.s(R.string.widgets),
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                modifier = Modifier.weight(1f)
            )
            Icon(
                Icons.Filled.Close, L.s(R.string.close), tint = Color(0xFF9B9BA1),
                modifier = Modifier.size(24.dp).clickable { onDismiss() }
            )
        }
        if (providers.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    L.s(R.string.no_widget_providers),
                    color = Color(0xFF9B9BA1),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                items(providers) { info ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF1D1D20))
                            .clickable { onPick(info) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(labelOf(info), color = Color.White, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${info.provider.packageName}  ·  min ${info.minWidth}×${info.minHeight} dp",
                                color = Color(0xFF8E8E93),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        if (info.configure != null) {
                            Text("configurable", color = Color(0xFF4C9CFF), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}
