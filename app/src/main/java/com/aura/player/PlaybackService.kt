package com.aura.player

import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private var exo: ExoPlayer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var settings: Store
    private lateinit var lyricStore: LyricsStore
    private var lyricsFor = ""
    private var lines: List<LyricLine> = emptyList()

    override fun onCreate() {
        super.onCreate()
        settings = Store(this)
        lyricStore = LyricsStore(this)

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo = player

        session = MediaSession.Builder(this, player)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map {
                        it.buildUpon()
                            .setUri(it.requestMetadata.mediaUri ?: it.localConfiguration?.uri)
                            .build()
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }
            })
            .build()

        scope.launch {
            while (true) {
                delay(400)
                try {
                    tick()
                } catch (e: Exception) {
                    // never crash the service because of lyrics
                }
            }
        }
    }

    private fun tick() {
        val p = exo ?: return
        val item = p.currentMediaItem ?: return
        val ex = item.mediaMetadata.extras ?: return
        val origTitle = ex.getString("title") ?: return
        val origArtist = ex.getString("artist") ?: ""

        if (item.mediaId != lyricsFor) {
            lyricsFor = item.mediaId
            lines = emptyList()
            loadLines(item)
        }

        val off = ex.getLong("off", 0L)
        var target = -1
        if (settings.notifLyrics() && lines.isNotEmpty()) {
            val pos = p.currentPosition - off + 250
            val idx = lines.indexOfLast { it.timeMs <= pos }
            if (idx >= 0 && lines[idx].text.isNotBlank()) target = idx
        }

        val wantTitle = if (target >= 0) lines[target].text else origTitle
        if (item.mediaMetadata.title?.toString() == wantTitle) return

        val md = item.mediaMetadata.buildUpon()
        if (target >= 0) {
            md.setTitle(wantTitle)
            md.setArtist("$origTitle • $origArtist")
        } else {
            md.setTitle(origTitle)
            md.setArtist(origArtist)
        }
        val updated = item.buildUpon().setMediaMetadata(md.build()).build()
        p.replaceMediaItem(p.currentMediaItemIndex, updated)
    }

    private fun loadLines(item: MediaItem) {
        val ex = item.mediaMetadata.extras ?: return
        val id = item.mediaId.toLongOrNull() ?: return
        val title = ex.getString("title") ?: return
        val song = Song(
            id = id,
            title = title,
            artist = ex.getString("artist") ?: "",
            album = ex.getString("album") ?: "",
            albumId = 0L,
            durationMs = ex.getLong("dur", 0L),
            uri = Uri.EMPTY
        )
        val mediaId = item.mediaId
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                val cached = lyricStore.read(id)
                if (cached != null) cached
                else if (settings.notifLyrics()) {
                    val fetched = LyricsRepo.fetchFirst(song)
                    if (fetched != null) lyricStore.write(id, fetched)
                    fetched
                } else null
            }
            if (lyricsFor != mediaId) return@launch
            val s = r?.synced
            lines = if (!s.isNullOrBlank()) parseLrc(s) else emptyList()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        exo = null
        super.onDestroy()
    }
}

// END OF FILE
