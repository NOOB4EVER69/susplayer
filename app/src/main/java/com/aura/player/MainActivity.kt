package com.aura.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { SusTheme { Root() } }
    }
}

data class Group(val title: String, val songs: List<Song>)

@Composable
fun Root(vm: PlayerViewModel = viewModel()) {
    val ctx = LocalContext.current
    val audioPerm = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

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

    val songs by vm.songs.collectAsState()
    val ui by vm.ui.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPlayer by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf<Group?>(null) }
    var query by rememberSaveable { mutableStateOf("") }

    BackHandler(showPlayer) { showPlayer = false }
    BackHandler(group != null && !showPlayer) { group = null }

    val albums = remember(songs) {
        songs.groupBy { it.album }.map { Group(it.key, it.value) }.sortedBy { it.title.lowercase() }
    }
    val artists = remember(songs) {
        songs.groupBy { it.artist }.map { Group(it.key, it.value) }.sortedBy { it.title.lowercase() }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    MiniPlayer(ui, onToggle = vm::togglePlay, onOpen = { showPlayer = true })
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = androidx.compose.ui.graphics.Color.Black,
                            indicatorColor = Accent
                        )
                        NavigationBarItem(
                            selected = tab == 0, colors = colors,
                            onClick = { tab = 0; group = null },
                            icon = { Icon(Icons.Rounded.MusicNote, null) },
                            label = { Text("Songs") })
                        NavigationBarItem(
                            selected = tab == 1, colors = colors,
                            onClick = { tab = 1; group = null },
                            icon = { Icon(Icons.Rounded.Album, null) },
                            label = { Text("Albums") })
                        NavigationBarItem(
                            selected = tab == 2, colors = colors,
                            onClick = { tab = 2; group = null },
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
                        SongList(g.songs, ui.current) { vm.play(g.songs, it) }
                    }

                    tab == 0 -> Column {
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
                        if (filtered.isEmpty()) {
                            Text(
                                "No songs found",
                                modifier = Modifier.padding(24.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SongList(filtered, ui.current) { vm.play(filtered, it) }
                    }

                    tab == 1 -> GroupList(albums) { group = it }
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
                NowPlaying(vm, ui) { showPlayer = false }
            }
        }
    }
}

@Composable
fun SongList(songs: List<Song>, current: Song?, onPlay: (Int) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
            SongRow(song, playing = song.id == current?.id) { onPlay(index) }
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
