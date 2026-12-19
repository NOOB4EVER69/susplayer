package com.aura.player

import android.app.Application
import android.content.ComponentName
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
    val speed: Float = 1f
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(app)

    val songs = MutableStateFlow<List<Song>>(emptyList())
    val ui = MutableStateFlow(PlayerUi())
    val favorites = MutableStateFlow(store.favorites())
    val counts = MutableStateFlow(store.playCounts())
    val recent = MutableStateFlow(store.recent())
    val sleepEndsAt = MutableStateFlow<Long?>(null)

    private var controller: MediaController? = null
    private var byId: Map<String, Song> = emptyMap()
    private var sleepJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.toLongOrNull()?.let { record(it) }
        }
    }

    init {
        val ctx = getApplication<Application>()
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            val c = future.get()
            controller = c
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
            speed = p.playbackParameters.speed
        )
    }

    private fun Song.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uri)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(artUri)
                    .build()
            )
            .build()

    fun play(list: List<Song>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(list.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
    }

    fun shuffleAll(list: List<Song>) {
        if (list.isEmpty()) return
        controller?.shuffleModeEnabled = true
        play(list, Random.nextInt(list.size))
    }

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
