package com.aura.player

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class PlayerUi(
    val current: Song? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val speed: Float = 1f,
    val isVideo: Boolean = false
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(app)

    val songs = MutableStateFlow<List<Song>>(emptyList())
    val ui = MutableStateFlow(PlayerUi())
    val favorites = MutableStateFlow(store.favorites())
    val counts = MutableStateFlow(store.playCounts())
    val recent = MutableStateFlow(store.recent())
    val sleepEndsAt = MutableStateFlow<Long?>(null)
    val videos = MutableStateFlow(store.videoLinks())
    val videoMode = MutableStateFlow(false)
    val playerFlow = MutableStateFlow<Player?>(null)

    private var controller: MediaController? = null
    private var byId: Map<String, Song> = emptyMap()
    private var sleepJob: Job? = null
    private var queue: List<Song> = emptyList()
    private var ignoreUntil = 0L
    private var lastRecordedId = -1L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (System.currentTimeMillis() < ignoreUntil) return
            val id = mediaItem?.mediaId?.toLongOrNull() ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                id == lastRecordedId
            ) return
            lastRecordedId = id
            record(id)
            val isVid = mediaItem.mediaMetadata.extras?.getBoolean("video") == true
            if (videoMode.value && !isVid && videos.value[id] != null) {
                rebuild(true)
            }
        }
    }

    init {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
            playerFlow.value = c
            c.addListener(listener)
            sync(c)
        }, ContextCompat.getMainExecutor(ctx))

        viewModelScope.launch {
            while (true) {
                delay(300)
                val c = controller
                if (c != null && c.isPlaying) {
                    ui.update { it.copy(positionMs = c.currentPosition) }
                }
            }
        }
    }

    private fun record(id: Long) {
        val c = counts.value.toMutableMap()
        c[id] = (c[id] ?: 0) + 1
        counts.value = c
        store.saveCounts(c)
        val r = (listOf(id) + recent.value.filter { it != id }).take(30)
        recent.value = r
        store.saveRecent(r)
    }

    fun loadLibrary() {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { MusicRepository.load(ctx) }
            songs.value = list
            byId = list.associateBy { it.id.toString() }
            controller?.let { sync(it) }
        }
    }

    private fun sync(p: Player) {
        ui.value = PlayerUi(
            current = p.currentMediaItem?.mediaId?.let { byId[it] },
            isPlaying = p.isPlaying,
            positionMs = p.currentPosition,
            durationMs = p.duration.coerceAtLeast(0),
            shuffle = p.shuffleModeEnabled,
            repeatMode = p.repeatMode,
            speed = p.playbackParameters.speed,
            isVideo = p.currentMediaItem?.mediaMetadata?.extras?.getBoolean("video") == true
        )
    }

    private fun Song.toMediaItem(video: VideoLink? = null): MediaItem {
        val u = if (video != null) Uri.parse(video.uri) else uri
        val extras = Bundle().apply {
            putBoolean("video", video != null)
            putString("title", title)
            putString("artist", artist)
            putString("album", album)
            putLong("dur", durationMs)
            putLong("off", video?.offsetMs ?: 0L)
        }
        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(u)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(u).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artUri)
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    fun play(list: List<Song>, index: Int) {
        val c = controller ?: return
        queue = list
        lastRecordedId = -1L
        c.setMediaItems(list.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        controller?.shuffleModeEnabled = true
        play(list, Random.nextInt(list.size))
    }

    private fun rebuild(asVideo: Boolean) {
        val c = controller ?: return
        val idx = c.currentMediaItemIndex
        val cur = queue.getOrNull(idx) ?: return
        val link = videos.value[cur.id]
        val nowVideo = c.currentMediaItem?.mediaMetadata?.extras?.getBoolean("video") == true
        if (asVideo == nowVideo) return
        if (asVideo && link == null) return
        val offset = link?.offsetMs ?: 0L
        val pos = c.currentPosition
        val target = (if (asVideo) pos + offset else pos - offset).coerceAtLeast(0L)
        val items = queue.mapIndexed { i, s ->
            s.toMediaItem(if (i == idx && asVideo) link else null)
        }
        ignoreUntil = System.currentTimeMillis() + 1500
        c.setMediaItems(items, idx, target)
        c.prepare()
    }

    fun setVideoMode(on: Boolean) {
        videoMode.value = on
        rebuild(on)
    }

    fun attachVideo(songId: Long, uri: String, name: String) {
        val m = videos.value.toMutableMap()
        m[songId] = VideoLink(uri, 0L, name)
        videos.value = m
        store.saveVideoLinks(m)
    }

    fun removeVideo(songId: Long) {
        if (ui.value.isVideo && ui.value.current?.id == songId) rebuild(false)
        val m = videos.value.toMutableMap()
        m.remove(songId)
        videos.value = m
        store.saveVideoLinks(m)
    }

    fun adjustOffset(songId: Long, deltaMs: Long) {
        val link = videos.value[songId] ?: return
        val m = videos.value.toMutableMap()
        m[songId] = link.copy(offsetMs = link.offsetMs + deltaMs)
        videos.value = m
        store.saveVideoLinks(m)
    }

    fun autoMatchVideos(onDone: (matched: Int, scanned: Int) -> Unit) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val vids = VideoRepository.load(ctx)
                val found = matchVideos(songs.value, vids, videos.value.keys)
                Pair(found, vids.size)
            }
            val found = result.first
            if (found.isNotEmpty()) {
                val m = videos.value.toMutableMap()
                for ((id, v) in found) {
                    m[id] = VideoLink(v.uri.toString(), 0L, v.name)
                }
                videos.value = m
                store.saveVideoLinks(m)
            }
            onDone(found.size, result.second)
        }
    }

    fun currentPositionMs(): Long = controller?.currentPosition ?: 0L

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNext() }
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms) }
    fun setSpeed(speed: Float) { controller?.setPlaybackSpeed(speed) }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun toggleFavorite(id: Long) {
        val s = favorites.value.toMutableSet()
        if (!s.add(id)) s.remove(id)
        favorites.value = s
        store.saveFavorites(s)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        controller?.volume = 1f
        if (minutes == null) {
            sleepEndsAt.value = null
            return
        }
        val total = minutes * 60_000L
        sleepEndsAt.value = System.currentTimeMillis() + total
        sleepJob = viewModelScope.launch {
            delay((total - 10_000L).coerceAtLeast(0L))
            for (i in 9 downTo 0) {
                controller?.volume = i / 10f
                delay(1000)
            }
            controller?.pause()
            controller?.volume = 1f
            sleepEndsAt.value = null
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        controller?.release()
        super.onCleared()
    }
}

// END OF FILE
