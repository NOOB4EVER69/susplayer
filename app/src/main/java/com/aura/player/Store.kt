package com.aura.player

import android.content.Context
import org.json.JSONObject

data class VideoLink(val uri: String, val offsetMs: Long, val name: String)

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

    fun notifLyrics(): Boolean = p.getBoolean("notif_lyrics", true)

    fun setNotifLyrics(v: Boolean) {
        p.edit().putBoolean("notif_lyrics", v).apply()
    }

    fun videoLinks(): Map<Long, VideoLink> {
        val out = mutableMapOf<Long, VideoLink>()
        try {
            val o = JSONObject(p.getString("videos", "{}") ?: "{}")
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toLongOrNull() ?: continue
                val j = o.getJSONObject(k)
                out[id] = VideoLink(j.getString("u"), j.optLong("o", 0L), j.optString("n", ""))
            }
        } catch (e: Exception) {
            // corrupted data: start empty
        }
        return out
    }

    fun saveVideoLinks(m: Map<Long, VideoLink>) {
        val o = JSONObject()
        for ((id, l) in m) {
            o.put(
                id.toString(),
                JSONObject().put("u", l.uri).put("o", l.offsetMs).put("n", l.name)
            )
        }
        p.edit().putString("videos", o.toString()).apply()
    }
}

// END OF FILE
