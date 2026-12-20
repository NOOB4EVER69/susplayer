package com.aura.player

import android.app.Application
import android.content.Context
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

data class LyricWord(val timeMs: Long, val text: String)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList()
)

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
private val WORD_TS = Regex("<(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?>")
private val SRT_TS = Regex("(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->")

private fun tsToMs(min: String, sec: String, frac: String): Long {
    val ms = if (frac.isEmpty()) 0L else frac.padEnd(3, '0').take(3).toLong()
    return min.toLong() * 60000 + sec.toLong() * 1000 + ms
}

private fun parseWords(content: String): List<LyricWord> {
    val tags = WORD_TS.findAll(content).toList()
    if (tags.isEmpty()) return emptyList()
    val out = mutableListOf<LyricWord>()
    for ((i, m) in tags.withIndex()) {
        val start = m.range.last + 1
        val end = if (i + 1 < tags.size) tags[i + 1].range.first else content.length
        val w = content.substring(start, end)
        if (w.isNotBlank()) {
            out += LyricWord(tsToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]), w)
        }
    }
    return out
}

fun parseLrc(text: String): List<LyricLine> {
    val out = mutableListOf<LyricLine>()
    for (raw in text.lines()) {
        val matches = LRC_TS.findAll(raw).toList()
        if (matches.isEmpty()) continue
        val content = raw.substring(matches.last().range.last + 1).trim()
        val words = parseWords(content)
        val lineText =
            if (words.isEmpty()) content else words.joinToString("") { it.text }.trim()
        for (m in matches) {
            out += LyricLine(
                tsToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3]),
                lineText,
                words
            )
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

fun tsTag(ms: Long, open: String, close: String): String {
    val m = ms / 60000
    val s = (ms % 60000) / 1000
    val cs = (ms % 1000) / 10
    return open + "%02d:%02d.%02d".format(m, s, cs) + close
}

fun linesToLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { l ->
    val body = if (l.words.isEmpty()) l.text
    else l.words.joinToString("") { tsTag(it.timeMs, "<", ">") + it.text }
    tsTag(l.timeMs, "[", "]") + body
}

class LyricsStore(private val context: Context) {
    private fun dir(): File {
        val d = File(context.filesDir, "lyrics")
        d.mkdirs()
        return d
    }

    fun read(id: Long): LyricsResult? = try {
        val f = File(dir(), "$id.json")
        if (f.exists()) lyricsFromJson(JSONObject(f.readText())) else null
    } catch (e: Exception) {
        null
    }

    fun write(id: Long, r: LyricsResult) {
        try {
            File(dir(), "$id.json").writeText(r.toJson())
        } catch (e: Exception) {
            // ignore cache errors
        }
    }

    fun readTranslation(id: Long, lang: String): List<String>? = try {
        val f = File(dir(), "$id.$lang.txt")
        if (f.exists()) f.readText().split("\n") else null
    } catch (e: Exception) {
        null
    }

    fun writeTranslation(id: Long, lang: String, lines: List<String>) {
        try {
            File(dir(), "$id.$lang.txt").writeText(lines.joinToString("\n"))
        } catch (e: Exception) {
            // ignore
        }
    }

    fun deleteTranslations(id: Long) {
        dir().listFiles()
            ?.filter { it.name.startsWith("$id.") && it.name.endsWith(".txt") }
            ?.forEach { it.delete() }
    }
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
            conn.setRequestProperty("User-Agent", "SusPlayer/0.6 (Android)")
            if (conn.responseCode != 200) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun fetchExact(song: Song): LyricsResult? {
        if (song.artist == "Unknown artist" || song.artist.isBlank()) return null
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

    fun fetchFirst(song: Song): LyricsResult? {
        val r = fetchExact(song)
        if (r != null && (!r.synced.isNullOrBlank() || !r.plain.isNullOrBlank())) return r
        return search(song).firstOrNull()
    }
}

data class LyricsUi(
    val loading: Boolean = false,
    val songId: Long = -1L,
    val lines: List<LyricLine> = emptyList(),
    val plain: String? = null,
    val results: List<LyricsResult> = emptyList(),
    val searchingAlt: Boolean = false,
    val message: String? = null,
    val translation: List<String> = emptyList(),
    val translating: Boolean = false,
    val translateLang: String? = null,
    val toast: String? = null
)

class LyricsViewModel(app: Application) : AndroidViewModel(app) {

    val state = MutableStateFlow(LyricsUi())
    private val store = LyricsStore(app)
    private var loadedId = -1L
    private var current: LyricsResult? = null
    private var autoLang: String? = null

    private fun show(r: LyricsResult) {
        current = r
        val s = r.synced
        val lines = if (s != null && s.isNotBlank()) parseLrc(s) else emptyList()
        state.value = state.value.copy(
            loading = false,
            lines = lines,
            plain = r.plain,
            message = null,
            translation = emptyList(),
            translateLang = null,
            translating = false
        )
    }

    private fun autoTranslate(song: Song) {
        val l = autoLang
        if (l != null) translate(song, l)
    }

    fun clearToast() {
        state.value = state.value.copy(toast = null)
    }

    fun load(song: Song, force: Boolean = false) {
        if (!force && song.id == loadedId) return
        loadedId = song.id
        current = null
        state.value = LyricsUi(loading = true, songId = song.id)
        viewModelScope.launch {
            if (!force) {
                val cached = withContext(Dispatchers.IO) { store.read(song.id) }
                if (loadedId != song.id) return@launch
                if (cached != null) {
                    show(cached)
                    autoTranslate(song)
                    return@launch
                }
            }
            val found = withContext(Dispatchers.IO) { LyricsRepo.fetchFirst(song) }
            if (loadedId != song.id) return@launch
            if (found == null || (found.synced.isNullOrBlank() && found.plain.isNullOrBlank())) {
                state.value = LyricsUi(
                    songId = song.id,
                    message = "No lyrics found. Check your internet, pick another result, " +
                            "import an .lrc file, or write them yourself."
                )
            } else {
                withContext(Dispatchers.IO) {
                    store.write(song.id, found)
                    store.deleteTranslations(song.id)
                }
                show(found)
                autoTranslate(song)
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
            withContext(Dispatchers.IO) {
                store.write(song.id, r)
                store.deleteTranslations(song.id)
            }
            show(r)
            autoTranslate(song)
        }
    }

    fun saveManual(song: Song, lines: List<LyricLine>) {
        val synced = linesToLrc(lines.filter { it.timeMs >= 0 }.sortedBy { it.timeMs })
        val r = LyricsResult(
            id = -1L,
            trackName = song.title,
            artistName = song.artist,
            albumName = song.album,
            durationSec = (song.durationMs / 1000).toInt(),
            plain = lines.joinToString("\n") { it.text },
            synced = synced.ifBlank { null }
        )
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                store.write(song.id, r)
                store.deleteTranslations(song.id)
            }
            loadedId = song.id
            show(r)
            autoTranslate(song)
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
                state.value = state.value.copy(toast = "Could not read that file")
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
            withContext(Dispatchers.IO) {
                store.write(song.id, r)
                store.deleteTranslations(song.id)
            }
            loadedId = song.id
            show(r)
            autoTranslate(song)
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

    fun translate(song: Song, lang: String) {
        val lines = state.value.lines
        if (lines.isEmpty()) {
            state.value = state.value.copy(toast = "Translation needs synced lyrics")
            return
        }
        autoLang = lang
        val id = song.id
        state.value = state.value.copy(
            translating = true,
            translateLang = lang,
            translation = emptyList()
        )
        viewModelScope.launch {
            val texts = lines.map { it.text }
            val cached = withContext(Dispatchers.IO) { store.readTranslation(id, lang) }
            val result: List<String>? =
                if (cached != null && cached.size == texts.size) cached
                else {
                    val source = LyricTranslator.detectSource(texts)
                    if (source == lang) emptyList()
                    else {
                        val r = LyricTranslator.translate(texts, source, lang)
                        if (r != null) {
                            withContext(Dispatchers.IO) { store.writeTranslation(id, lang, r) }
                        }
                        r
                    }
                }
            if (loadedId != id) return@launch
            if (state.value.translateLang != lang) return@launch
            when {
                result == null -> state.value = state.value.copy(
                    translating = false,
                    translateLang = null,
                    toast = "Translation failed. It needs internet once per language, " +
                            "and Google Play services."
                )

                result.isEmpty() -> state.value = state.value.copy(
                    translating = false,
                    translateLang = null,
                    toast = "The lyrics are already in that language"
                )

                else -> state.value = state.value.copy(
                    translating = false,
                    translation = result
                )
            }
        }
    }

    fun clearTranslation() {
        autoLang = null
        state.value = state.value.copy(
            translation = emptyList(),
            translateLang = null,
            translating = false
        )
    }
}

// END OF FILE
