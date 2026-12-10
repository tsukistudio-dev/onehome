package com.tsuki.onehome.core

import android.content.Context
import android.net.Uri
import android.util.Log
import org.json.JSONObject

/** Export / import of the whole launcher configuration as one JSON document. */
object BackupManager {

    const val VERSION = 1

    fun export(context: Context, store: WorkspaceStore, settings: SettingsStore, uri: Uri): Boolean =
        runCatching {
            val root = JSONObject().apply {
                put("app", "OneHome")
                put("version", VERSION)
                put("exportedAt", System.currentTimeMillis())
                put("settings", settings.exportJson())
                put("workspace", store.encode(store.state.value))
            }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray())
                out.flush()
            } ?: return false
            true
        }.getOrElse {
            Log.e("Backup", "export failed", it)
            false
        }

    fun import(context: Context, store: WorkspaceStore, settings: SettingsStore, uri: Uri): Boolean =
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                ?: return false
            val root = JSONObject(text)
            root.optJSONObject("settings")?.let { settings.importJson(it) }
            root.optJSONObject("workspace")?.let { store.replace(store.decode(it)) }
            true
        }.getOrElse {
            Log.e("Backup", "import failed", it)
            false
        }

    fun exportToString(store: WorkspaceStore, settings: SettingsStore): String = JSONObject().apply {
        put("app", "OneHome")
        put("version", VERSION)
        put("exportedAt", System.currentTimeMillis())
        put("settings", settings.exportJson())
        put("workspace", store.encode(store.state.value))
    }.toString(2)
}
