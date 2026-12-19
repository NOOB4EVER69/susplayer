package com.aura.player

import android.content.Context

class Store(context: Context) {
    private val p = context.getSharedPreferences("sus_store", Context.MODE_PRIVATE)

    fun favorites(): Set<Long> =
        (p.getStringSet("fav", emptySet()) ?: emptySet()).mapNotNull { it.toLongOrNull() }.toSet()

    fun saveFavorites(s: Set<Long>) {
        p.edit().putStringSet("fav", s.map { it.toString() }.toSet()).apply()
    }

    fun playCounts(): Map<Long, Int> {
        val out = mutableMapOf<Long, Int>()
        for (part in (p.getString("counts", "") ?: "").split(",")) {
            val a = part.split(":")
            if (a.size == 2) {
                val id = a[0].toLongOrNull() ?: continue
                out[id] = a[1].toIntOrNull() ?: continue
            }
        }
        return out
    }

    fun saveCounts(m: Map<Long, Int>) {
        p.edit().putString("counts", m.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()
    }

    fun recent(): List<Long> =
        (p.getString("recent", "") ?: "").split(",").mapNotNull { it.toLongOrNull() }

    fun saveRecent(l: List<Long>) {
        p.edit().putString("recent", l.joinToString(",")).apply()
    }
}
