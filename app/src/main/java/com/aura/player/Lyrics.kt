package com.aura.player

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class LyricLine(val timeMs: Long, val text: String)

data class LyricsResult(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val plain: String?,
    val synced: String?
) {
    fun toJson(): String = JSONObject()
        .put("id", id)
        .put("trackName", trackName)
        .put("artistName", artistName)
        .put("albumName", albumName)
        .put("duration", durationSec)
        .put("plainLyrics", plain ?: JSONObject.NULL)
        .put("syncedLyrics", synced ?: JSONObject.NULL)
        .toString()
}

fun lyricsFromJson(o: JSONObject): LyricsResult {
    fun s(key: String): String? =
        if (o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
    return LyricsResult(
        id = o.optLong("id", -1L),
        trackName = o.optString("trackName", ""),
        artistName = o.optString("artistName", ""),
        albumName = o.optString("albumName", ""),
        durationSec = o.optDouble("duration", 0.0).toInt(),
        plain = s("plainLyrics"),
        synced = s("syncedLyrics")
    )
}

private val LRC_TS = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")
private val SRT_TS = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->")

fun parseLrc(text: String): List<LyricLine> {
    val out = mutableListOf<LyricLine>()
    for (raw in text.lines()) {
        val matches = LRC_TS.findAll(raw).toList()
        if (matches.isEmpty()) continue
        val content = raw.substring(matches.last().range.last + 1).trim()
        for (m in matches) {
            val min = m.groupValues[1].toLong()
            val sec = m.groupValues[2].toLong()
            val frac = m.groupValues[3]
            val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
            out += LyricLine(min * 60000 + sec * 1000 + ms, content)
        }
    }
    return out.sortedBy { it.timeMs }
}

fun parseSrt(text: String): List<LyricLine> {
    val out = mutableListOf<LyricLine>()
    val blocks = text.replace("\r", "").split(Regex("\n\\s*\n"))
    for (b in blocks) {
        val ls = b.trim().lines()
        val i = ls.indexOfFirst { it.contains("-->") }
        if (i < 0) continue
        val m = SRT_TS.find(ls[i]) ?: continue
        val h = m.groupValues[1].toLong()
        val mi = m.groupValues[2].toLong()
        val s = m.groupValues[3].toLong()
        val ms = m.groupValues[4].padEnd(3, '0').take(3).toLong()
        val body = ls.drop(i + 1).joinToString(" ").trim()
        out += LyricLine(((h * 60 + mi) * 60 + s) * 1000 + ms, body)
    }
    return out.sortedBy { it.timeMs }
}

fun linesToLrc(lines: List<LyricLine>): String = lines.joinToString("\n") {
    val m = it.timeMs / 60000
    val s = (it.timeMs % 60000) / 1000
    val cs = (it.timeMs % 1000) / 10
    "[%02d:%02d.%02d]%s".format(m, s, cs, it.text)
}

object LyricsRepo {
    private const val BASE = "https://lrclib.net/api"

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "SusPlayer/0.5 (Android)")
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchExact(song: Song): LyricsResult? {
        if (song.artist == "Unknown artist") return null
        val url = "$BASE/get?track_name=${enc(song.title)}" +
                "&artist_name=${enc(song.artist)}" +
                "&album_name=${enc(song.album)}" +
                "&duration=${song.durationMs / 1000}"
        val body = httpGet(url) ?: return null
        return try {
            lyricsFromJson(JSONObject(body))
        } catch (e: Exception) {
            null
        }
    }

    fun search(song: Song): List<LyricsResult> {
        val artist = if (song.artist == "Unknown artist") "" else song.artist
        val q = "${song.title} $artist".trim()
        val body = httpGet("$BASE/search?q=${enc(q)}") ?: return emptyList()
        val arr = try {
            JSONArray(body)
        } catch (e: Exception) {
            return emptyList()
        }
        val list = (0 until arr.length()).mapNotNull { i ->
            try {
                lyricsFromJson(arr.getJSONObject(i))
            } catch (e: Exception) {
                null
            }
        }.filter { !it.synced.isNullOrBlank() || !it.plain.isNullOrBlank() }
        val sec = (song.durationMs / 1000).toInt()
        return list
            .sortedWith(
                compareBy<LyricsResult>(
                    { it.synced.isNullOrBlank() },
                    { Math.abs(it.durationSec - sec) }
                )
            )
            .take(20)
    }
}

data class LyricsUi(
    val loading: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val plain: String? = null,
    val results: List<LyricsResult> = emptyList(),
    val searchingAlt: Boolean = false,
    val message: String? = null
)

class LyricsViewModel(app: Application) : AndroidViewModel(app) {

    val state = MutableStateFlow(LyricsUi())
    private var loadedId = -1L
    private var current: LyricsResult? = null

    private fun cacheFile(id: Long): File {
        val dir = File(getApplication<Application>().filesDir, "lyrics")
        dir.mkdirs()
        return File(dir, "$id.json")
    }

    private fun readCache(id: Long): LyricsResult? = try {
        val f = cacheFile(id)
        if (f.exists()) lyricsFromJson(JSONObject(f.readText())) else null
    } catch (e: Exception) {
        null
    }

    private fun writeCache(id: Long, r: LyricsResult) {
        try {
            cacheFile(id).writeText(r.toJson())
        } catch (e: Exception) {
            // ignore cache errors
        }
    }

    private fun show(r: LyricsResult) {
        current = r
        val s = r.synced
        val lines = if (s != null && s.isNotBlank()) parseLrc(s) else emptyList()
        state.value = state.value.copy(
            loading = false,
            lines = lines,
            plain = r.plain,
            message = null
        )
    }

    fun load(song: Song, force: Boolean = false) {
        if (!force && song.id == loadedId) return
        loadedId = song.id
        current = null
        state.value = LyricsUi(loading = true)
        viewModelScope.launch {
            if (!force) {
                val cached = withContext(Dispatchers.IO) { readCache(song.id) }
                if (cached != null) {
                    show(cached)
                    return@launch
                }
            }
            val found = withContext(Dispatchers.IO) {
                LyricsRepo.fetchExact(song) ?: LyricsRepo.search(song).firstOrNull()
            }
            if (loadedId != song.id) return@launch
            if (found == null || (found.synced.isNullOrBlank() && found.plain.isNullOrBlank())) {
                state.value = LyricsUi(
                    message = "No lyrics found. Check your internet, pick another result, " +
                            "or import an .lrc file."
                )
            } else {
                withContext(Dispatchers.IO) { writeCache(song.id, found) }
                show(found)
            }
        }
    }

    fun loadAlternatives(song: Song) {
        state.value = state.value.copy(searchingAlt = true)
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { LyricsRepo.search(song) }
            state.value = state.value.copy(results = list, searchingAlt = false)
        }
    }

    fun choose(song: Song, r: LyricsResult) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { writeCache(song.id, r) }
            show(r)
        }
    }

    fun importLrc(song: Song, uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                } catch (e: Exception) {
                    null
                }
            }
            if (text.isNullOrBlank()) {
                state.value = state.value.copy(message = "Could not read that file")
                return@launch
            }
            val lrcText = if (text.contains("-->")) linesToLrc(parseSrt(text)) else text
            val isLrc = parseLrc(lrcText).isNotEmpty()
            val r = LyricsResult(
                id = -1L,
                trackName = song.title,
                artistName = song.artist,
                albumName = song.album,
                durationSec = (song.durationMs / 1000).toInt(),
                plain = if (isLrc) null else text,
                synced = if (isLrc) lrcText else null
            )
            withContext(Dispatchers.IO) { writeCache(song.id, r) }
            show(r)
        }
    }

    fun exportLrc(uri: Uri, onDone: (Boolean) -> Unit) {
        val ctx = getApplication<Application>()
        val text = current?.synced?.takeIf { it.isNotBlank() } ?: current?.plain
        viewModelScope.launch {
            val ok = if (text == null) false else withContext(Dispatchers.IO) {
                try {
                    ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            onDone(ok)
        }
    }
}

// END OF FILE
