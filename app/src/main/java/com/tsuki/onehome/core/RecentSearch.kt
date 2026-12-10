package com.tsuki.onehome.core

import android.content.Context

/** Recent Finder queries, persisted so they survive restarts. */
class RecentSearchStore(context: Context) {

    private val prefs = context.getSharedPreferences("recent_search", Context.MODE_PRIVATE)

    fun list(): List<String> {
        val raw = prefs.getString("items", null) ?: return emptyList()
        return raw.split("\u0001").filter { it.isNotBlank() }
    }

    fun add(query: String) {
        val q = query.trim()
        if (q.length < 2) return
        val next = (listOf(q) + list().filterNot { it.equals(q, true) }).take(8)
        prefs.edit().putString("items", next.joinToString("\u0001")).apply()
    }

    fun clear() = prefs.edit().remove("items").apply()
}
