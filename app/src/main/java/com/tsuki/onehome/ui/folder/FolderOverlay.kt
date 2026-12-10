@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.tsuki.onehome.ui.folder

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.tsuki.onehome.core.FolderApp
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.IconLoader
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.ui.common.AppIcon

private val folderColors = listOf(
    0x33FFFFFF, 0xFF3E91FF.toInt(), 0xFF30D158.toInt(), 0xFFFF9F0A.toInt(),
    0xFFFF453A.toInt(), 0xFFBF5AF2.toInt(), 0xFF64D2FF.toInt(), 0x66000000
)

/** Folder contents, rename, colour and app management. */
@Composable
fun FolderOverlay(
    item: HomeItem,
    settings: Settings,
    icons: IconLoader,
    allApps: List<AppEntry>,
    onLaunch: (FolderApp) -> Unit,
    onRemoveApp: (String) -> Unit,
    onAddApp: (FolderApp) -> Unit,
    onRename: (String) -> Unit,
    onColor: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var renaming by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var name by remember(item.id) { mutableStateOf(item.folderName) }

    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000)).clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xF21C1C1E))
                .clickable(enabled = false) {}
                .padding(vertical = 18.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    item.folderName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).clickable { renaming = true }
                )
                Icon(
                    Icons.Filled.Close, L.s(R.string.close), tint = Color(0xFF9B9BA1),
                    modifier = Modifier.size(22.dp).clickable { onDismiss() }
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val cols = settings.folderColumns.coerceIn(2, 5)
                item.folderApps.chunked(cols).forEach { rowApps ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        rowApps.forEach { fa ->
                            Box(Modifier.weight(1f)) {
                                FolderCell(
                                    app = fa,
                                    settings = settings,
                                    icons = icons,
                                    onLaunch = { onLaunch(fa) },
                                    onRemove = { onRemoveApp(fa.key) }
                                )
                            }
                        }
                        repeat(cols - rowApps.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Add, L.s(R.string.add_apps), tint = Color(0xFF4C9CFF),
                        modifier = Modifier.size(20.dp).clickable { adding = true }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        L.s(R.string.add_apps), color = Color(0xFF4C9CFF),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.clickable { adding = true }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    folderColors.take(5).forEach { c ->
                        Box(
                            Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .clickable { onColor(c) }
                        )
                    }
                }
            }
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(L.s(R.string.folder_name_row)) },
            text = {
                TextField(value = name, onValueChange = { name = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { onRename(name.ifBlank { item.folderName }); renaming = false }) {
                    Text(L.s(R.string.rename))
                }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(L.s(R.string.cancel)) } }
        )
    }

    if (adding) {
        val existing = remember(item.folderApps) { item.folderApps.map { it.key }.toSet() }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(L.s(R.string.add_to_folder)) },
            text = {
                LazyColumn(Modifier.height(320.dp)) {
                    items(allApps.filterNot { it.key in existing }, key = { it.key }) { entry ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddApp(FolderApp(entry.pkg, entry.cls, entry.userSerial, entry.label))
                                    adding = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(icons, entry, 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(entry.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { adding = false }) { Text(L.s(R.string.done)) } }
        )
    }
}

@Composable
private fun FolderCell(
    app: FolderApp,
    settings: Settings,
    icons: IconLoader,
    onLaunch: () -> Unit,
    onRemove: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onLaunch, onLongClick = onRemove)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val entry = remember(app.key) {
            AppEntry(app.pkg, app.cls, app.userSerial, app.label)
        }
        AppIcon(icons, entry, (settings.iconSizeDp - 8).dp)
        Text(
            app.label,
            color = Color(0xFFD8D8DC),
            fontSize = (settings.labelSizeSp - 1).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.padding(top = 5.dp, start = 4.dp, end = 4.dp)
        )
    }
}
