package com.tsuki.onehome.ui

import com.tsuki.onehome.R

import com.tsuki.onehome.core.L

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tsuki.onehome.core.HomeItem
import com.tsuki.onehome.core.ItemType
import com.tsuki.onehome.core.Settings
import com.tsuki.onehome.ui.common.ActionSheet
import com.tsuki.onehome.ui.common.MenuAction

/**
 * Wallpaper behind the workspace. When the user picked an image we draw it
 * ourselves so blur and dim can apply; otherwise the window is transparent and
 * the system wallpaper shows through, including a live wallpaper.
 */
@Composable
fun WallpaperLayer(settings: Settings) {
    if (settings.wallpaperPath.isBlank()) return
    val bmp = remember(settings.wallpaperPath) {
        runCatching { BitmapFactory.decodeFile(settings.wallpaperPath) }.getOrNull()
    } ?: return
    val display = remember(bmp, settings.blurWallpaper) {
        if (settings.blurWallpaper && Build.VERSION.SDK_INT < 31) cheapBlur(bmp) else bmp
    }
    Box(Modifier.fillMaxSize()) {
        Image(
            bitmap = display.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (settings.blurWallpaper && Build.VERSION.SDK_INT >= 31) Modifier.blur(22.dp)
                    else Modifier
                )
        )
        if (settings.wallpaperDim > 0f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = settings.wallpaperDim)))
        }
    }
}

/** Downscale/upscale blur for Android 8-11, which have no RenderEffect. */
private fun cheapBlur(src: Bitmap): Bitmap {
    val smallW = (src.width / 18).coerceAtLeast(1)
    val smallH = (src.height / 18).coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(src, smallW, smallH, true)
    return Bitmap.createScaledBitmap(small, src.width, src.height, true)
}

/** One UI home edit mode: wallpaper, widgets, settings, page management. */
@Composable
fun EditToolbar(
    onWallpaper: () -> Unit,
    onWidgets: () -> Unit,
    onSettings: () -> Unit,
    onAddPage: () -> Unit,
    onRemovePage: () -> Unit,
    onDone: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xE61C1C1E))
                .padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolButton(L.s(R.string.wallpaper), onWallpaper)
            ToolButton(L.s(R.string.widgets), onWidgets)
            ToolButton(L.s(R.string.add_page), onAddPage)
            ToolButton(L.s(R.string.remove_page), onRemovePage)
            ToolButton(L.s(R.string.settings_title), onSettings)
            ToolButton(L.s(R.string.done), onDone, accent = true)
        }
    }
}

@Composable
private fun ToolButton(label: String, onClick: () -> Unit, accent: Boolean = false) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (accent) Color(0xFF4C9CFF) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (accent) Color.White else Color(0xFFD8D8DC),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

/** Long-press menu for a home screen item. Actions depend on the item type. */
@Composable
fun ItemContextSheet(
    item: HomeItem,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onRemove: () -> Unit,
    onEditIcon: () -> Unit,
    onResetIcon: () -> Unit,
    onShortcuts: () -> Unit,
    onResize: () -> Unit,
    onRenameFolder: (String) -> Unit
) {
    var renaming by remember { mutableStateOf(false) }
    var name by remember(item.id) { mutableStateOf(item.folderName) }

    val actions = when (item.type) {
        ItemType.APP, ItemType.SHORTCUT -> listOf(
            MenuAction(L.s(R.string.open)) { onLaunch() },
            MenuAction(L.s(R.string.shortcuts)) { onShortcuts() },
            MenuAction(L.s(R.string.edit_icon)) { onEditIcon() },
            MenuAction(L.s(R.string.reset_icon)) { onResetIcon() },
            MenuAction(L.s(R.string.app_info)) { onAppInfo() },
            MenuAction(L.s(R.string.remove_from_home), destructive = true) { onRemove() },
            MenuAction(L.s(R.string.uninstall), destructive = true) { onUninstall() },
            MenuAction(L.s(R.string.cancel)) { onDismiss() }
        )
        ItemType.FOLDER -> listOf(
            MenuAction(L.s(R.string.open)) { onLaunch() },
            MenuAction(L.s(R.string.rename)) { renaming = true },
            MenuAction(L.s(R.string.remove_folder), destructive = true) { onRemove() },
            MenuAction(L.s(R.string.cancel)) { onDismiss() }
        )
        ItemType.WIDGET -> listOf(
            MenuAction(L.s(R.string.resize)) { onResize() },
            MenuAction(L.s(R.string.remove), destructive = true) { onRemove() },
            MenuAction(L.s(R.string.cancel)) { onDismiss() }
        )
    }

    ActionSheet(
        title = when (item.type) {
            ItemType.FOLDER -> item.folderName
            ItemType.WIDGET -> L.s(R.string.widget)
            else -> item.label
        },
        actions = actions,
        onDismiss = onDismiss
    )

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(L.s(R.string.folder_name_row)) },
            text = { TextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    onRenameFolder(name.ifBlank { item.folderName })
                    renaming = false
                }) { Text(L.s(R.string.rename)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(L.s(R.string.cancel)) } }
        )
    }
}

/** Widget resize: sets the cell span the widget occupies. */
@Composable
fun ResizeDialog(
    item: HomeItem,
    columns: Int,
    rows: Int,
    onApply: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var spanX by remember(item.id) { mutableStateOf(item.cell.spanX.coerceIn(1, columns)) }
    var spanY by remember(item.id) { mutableStateOf(item.cell.spanY.coerceIn(1, rows)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.s(R.string.resize_widget)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.s(R.string.width), modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (spanX > 1) spanX-- }) { Text("-") }
                    Text("$spanX", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { if (spanX < columns) spanX++ }) { Text("+") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.s(R.string.height), modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (spanY > 1) spanY-- }) { Text("-") }
                    Text("$spanY", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { if (spanY < rows) spanY++ }) { Text("+") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(spanX, spanY) }) { Text(L.s(R.string.apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.s(R.string.cancel)) } }
    )
}
