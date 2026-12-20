package com.aura.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.Calendar

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { SusTheme { Root() } }
        requestHighRefreshRate()
    }

    override fun onResume() {
        super.onResume()
        requestHighRefreshRate()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (VideoState.active && VideoState.playing) enterPip(this)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        VideoState.inPip = isInPictureInPictureMode
    }

    private fun requestHighRefreshRate() {
        try {
            val d: Display? = if (Build.VERSION.SDK_INT >= 30) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            if (d == null) return
            val cur = d.mode
            val best = d.supportedModes
                .filter {
                    it.physicalWidth == cur.physicalWidth &&
                            it.physicalHeight == cur.physicalHeight
                }
                .maxByOrNull { it.refreshRate } ?: return
            val lp = window.attributes
            lp.preferredDisplayModeId = best.modeId
            lp.preferredRefreshRate = best.refreshRate
            window.attributes = lp
        } catch (e: Exception) {
            // device does not allow it; ignore
        }
    }
}

data class Group(val title: String, val songs: List<Song>)

@Composable
fun Root(vm: PlayerViewModel = viewModel()) {
    val ctx = LocalContext.current
    val audioPerm = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val videoPerm = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, audioPerm) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val audioLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            granted = it
        }

    LaunchedEffect(granted) {
        if (granted) {
            vm.loadLibrary()
            if (Build.VERSION.SDK_INT >= 33) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    if (!granted) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Sus Player", fontSize = 32.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(12.dp))
            Text(
                "Allow access to your music files so the app can find your songs. " +
                        "Nothing is uploaded anywhere.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.size(24.dp))
            Button(onClick = { audioLauncher.launch(audioPerm) }) { Text("Allow access") }
        }
        return
    }

    val lvm: LyricsViewModel = viewModel()

    val songs by vm.songs.collectAsState()
    val ui by vm.ui.collectAsState()
    val favs by vm.favorites.collectAsState()
    val counts by vm.counts.collectAsState()
    val recent by vm.recent.collectAsState()
    val sleepEnd by vm.sleepEndsAt.collectAsState()
    val videos by vm.videos.collectAsState()
    val player by vm.playerFlow.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPlayer by remember { mutableStateOf(false) }
    var showVideoFull by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf<Group?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var pickFor by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(ui.current?.id) {
        val s = ui.current
        if (s != null) lvm.load(s)
    }

    val doMatch: () -> Unit = {
        vm.autoMatchVideos { matched, scanned ->
            val msg = if (scanned == 0) "No videos found on this phone"
            else "Matched $matched song(s) from $scanned video file(s)"
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }
    val videoPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) doMatch()
            else Toast.makeText(ctx, "Video access is needed to match videos", Toast.LENGTH_LONG).show()
        }
    val videoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val id = pickFor
            if (uri != null && id != null) {
                try {
                    ctx.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {
                    // not persistable; still works for this session
                }
                vm.attachVideo(id, uri.toString(), uri.lastPathSegment ?: "video")
            }
        }

    BackHandler(showPlayer) { showPlayer = false }
    BackHandler(group != null && !showPlayer) { group = null }
    BackHandler(showVideoFull) { showVideoFull = false }
    BackHandler(showLyrics) { showLyrics = false }
    BackHandler(showEditor) { showEditor = false }

    val albums = remember(songs) {
        songs.groupBy { it.album }.map { Group(it.key, it.value) }.sortedBy { it.title.lowercase() }
    }
    val artists = remember(songs) {
        songs.groupBy { it.artist }.map { Group(it.key, it.value) }.sortedBy { it.title.lowercase() }
    }

    val curOffset = ui.current?.id?.let { videos[it]?.offsetMs } ?: 0L

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    MiniBar(
                        ui = ui,
                        onPrev = vm::previous,
                        onToggle = vm::togglePlay,
                        onNext = vm::next,
                        onOpen = { showPlayer = true }
                    )
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.Black,
                            indicatorColor = Accent
                        )
                        NavigationBarItem(
                            selected = tab == 0, colors = colors,
                            onClick = { tab = 0; group = null },
                            icon = { Icon(Icons.Rounded.Home, null) },
                            label = { Text("Home") })
                        NavigationBarItem(
                            selected = tab == 1, colors = colors,
                            onClick = { tab = 1; group = null },
                            icon = { Icon(Icons.Rounded.MusicNote, null) },
                            label = { Text("Songs") })
                        NavigationBarItem(
                            selected = tab == 2, colors = colors,
                            onClick = { tab = 2; group = null },
                            icon = { Icon(Icons.Rounded.Album, null) },
                            label = { Text("Albums") })
                        NavigationBarItem(
                            selected = tab == 3, colors = colors,
                            onClick = { tab = 3; group = null },
                            icon = { Icon(Icons.Rounded.Person, null) },
                            label = { Text("Artists") })
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad)) {
                val g = group
                when {
                    g != null -> Column {
                        Row(
                            Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { group = null }) {
                                Icon(Icons.Rounded.ArrowBack, null)
                            }
                            Text(
                                g.title, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        SongList(g.songs, ui.current, favs, { vm.toggleFavorite(it.id) }) {
                            vm.play(g.songs, it)
                        }
                    }

                    tab == 0 -> Home(
                        songs = songs, favs = favs, counts = counts, recent = recent,
                        current = ui.current,
                        onFav = { vm.toggleFavorite(it.id) },
                        onPlay = { list, i -> vm.play(list, i) }
                    )

                    tab == 1 -> Column {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            placeholder = { Text("Search songs, artists, albums") },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                        )
                        val filtered = remember(songs, query) {
                            if (query.isBlank()) songs else songs.filter {
                                it.title.contains(query, true) ||
                                        it.artist.contains(query, true) ||
                                        it.album.contains(query, true)
                            }
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${filtered.size} songs",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                if (ContextCompat.checkSelfPermission(ctx, videoPerm) ==
                                    PackageManager.PERMISSION_GRANTED
                                ) doMatch() else videoPermLauncher.launch(videoPerm)
                            }) {
                                Icon(Icons.Rounded.VideoLibrary, contentDescription = "Match videos")
                            }
                            Button(onClick = { vm.shuffleAll(filtered) }) {
                                Icon(Icons.Rounded.Shuffle, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Shuffle all")
                            }
                        }
                        if (filtered.isEmpty()) {
                            Text(
                                "No songs found",
                                modifier = Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SongList(filtered, ui.current, favs, { vm.toggleFavorite(it.id) }) {
                            vm.play(filtered, it)
                        }
                    }

                    tab == 2 -> GroupList(albums) { group = it }
                    else -> GroupList(artists) { group = it }
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                NowPlaying(
                    vm = vm,
                    ui = ui,
                    isFav = ui.current?.id?.let { it in favs } ?: false,
                    sleepEnd = sleepEnd,
                    video = ui.current?.id?.let { videos[it] },
                    player = player,
                    fullscreen = showVideoFull,
                    onAttach = {
                        pickFor = ui.current?.id
                        videoPicker.launch(arrayOf("video/*"))
                    },
                    onFullscreen = {
                        vm.setVideoMode(true)
                        showVideoFull = true
                    },
                    onLyrics = { showLyrics = true },
                    onClose = { showPlayer = false }
                )
            }
        }

        AnimatedVisibility(
            visible = showLyrics,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            LyricsScreen(
                song = ui.current,
                ui = ui,
                vm = vm,
                offsetMs = curOffset,
                lvm = lvm,
                onEdit = { showEditor = true },
                onClose = { showLyrics = false }
            )
        }

        AnimatedVisibility(
            visible = showEditor,
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            LyricsEditor(
                song = ui.current,
                ui = ui,
                vm = vm,
                offsetMs = curOffset,
                lvm = lvm,
                onClose = { showEditor = false }
            )
        }

        AnimatedVisibility(
            visible = showVideoFull,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(Modifier.fillMaxSize()) {
                VideoScreen(
                    vm = vm,
                    ui = ui,
                    player = player,
                    offsetMs = curOffset,
                    onAudio = {
                        vm.setVideoMode(false)
                        showVideoFull = false
                    },
                    onClose = { showVideoFull = false }
                )
                if (!VideoState.inPip) {
                    VideoLyricOverlay(
                        lvm = lvm,
                        positionMs = ui.positionMs - curOffset,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 230.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun Home(
    songs: List<Song>,
    favs: Set<Long>,
    counts: Map<Long, Int>,
    recent: List<Long>,
    current: Song?,
    onFav: (Song) -> Unit,
    onPlay: (List<Song>, Int) -> Unit
) {
    val byId = remember(songs) { songs.associateBy { it.id } }
    val favList = remember(songs, favs) { songs.filter { it.id in favs } }
    val mostList = remember(songs, counts) {
        songs.filter { (counts[it.id] ?: 0) > 0 }
            .sortedByDescending { counts[it.id] ?: 0 }
            .take(10)
    }
    val recentList = remember(songs, recent) { recent.mapNotNull { byId[it] }.take(10) }
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Good night"
        }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Column(Modifier.padding(start = 16.dp, top = 20.dp, end = 16.dp)) {
                Text(
                    greeting,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Sus Player",
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "${songs.size} songs in your library",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (favList.isEmpty() && mostList.isEmpty() && recentList.isEmpty()) {
            item {
                Text(
                    "Play some songs and tap the heart. Your favorites, most played and " +
                            "recently played will show up here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        if (favList.isNotEmpty()) {
            item { SectionHeader("Favorites") }
            itemsIndexed(favList.take(10), key = { _, s -> "fav${s.id}" }) { i, s ->
                SongRow(s, s.id == current?.id, true, { onFav(s) }) { onPlay(favList, i) }
            }
        }
        if (mostList.isNotEmpty()) {
            item { SectionHeader("Most played") }
            itemsIndexed(mostList, key = { _, s -> "most${s.id}" }) { i, s ->
                SongRow(s, s.id == current?.id, s.id in favs, { onFav(s) }) { onPlay(mostList, i) }
            }
        }
        if (recentList.isNotEmpty()) {
            item { SectionHeader("Recently played") }
            itemsIndexed(recentList, key = { _, s -> "rec${s.id}" }) { i, s ->
                SongRow(s, s.id == current?.id, s.id in favs, { onFav(s) }) { onPlay(recentList, i) }
            }
        }
    }
}

@Composable
fun SongList(
    songs: List<Song>,
    current: Song?,
    favs: Set<Long>,
    onFav: (Song) -> Unit,
    onPlay: (Int) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
            SongRow(song, song.id == current?.id, song.id in favs, { onFav(song) }) {
                onPlay(index)
            }
        }
    }
}

@Composable
fun GroupList(groups: List<Group>, onOpen: (Group) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(groups, key = { _, g -> g.title }) { _, g ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(g) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(g.songs.first(), Modifier.size(56.dp))
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(g.title, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        "${g.songs.size} songs",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

// END OF FILE
