package com.aura.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class VideoFile(val name: String, val uri: Uri, val durationMs: Long)

object VideoRepository {
    fun load(context: Context): List<VideoFile> {
        val out = mutableListOf<VideoFile>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION
        )
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection, null, null, null
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    out += VideoFile(
                        name = c.getString(nameCol) ?: "",
                        uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id
                        ),
                        durationMs = c.getLong(durCol)
                    )
                }
            }
        } catch (e: SecurityException) {
            // permission missing
        }
        return out
    }
}

fun normalizeName(s: String): String =
    s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")

fun matchVideos(
    songs: List<Song>,
    videos: List<VideoFile>,
    existing: Set<Long>
): Map<Long, VideoFile> {
    val out = mutableMapOf<Long, VideoFile>()
    val prepared = videos.map { v ->
        Triple(v, normalizeName(v.name.substringBeforeLast('.')), v.durationMs)
    }
    for (s in songs) {
        if (s.id in existing) continue
        val sn = normalizeName(s.title)
        if (sn.length < 3) continue
        var best: VideoFile? = null
        var bestScore = Long.MAX_VALUE
        for ((v, vn, vd) in prepared) {
            if (vn.length < 3) continue
            val exact = vn == sn
            val related = exact || vn.contains(sn) || sn.contains(vn)
            if (!related) continue
            val diff = Math.abs(vd - s.durationMs)
            if (exact && diff > 120_000) continue
            if (!exact && diff > 30_000) continue
            val score = if (exact) diff / 4 else diff
            if (score < bestScore) {
                best = v
                bestScore = score
            }
        }
        if (best != null) out[s.id] = best
    }
    return out
}
