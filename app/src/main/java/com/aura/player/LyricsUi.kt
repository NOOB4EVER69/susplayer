package com.aura.player

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LyricsButton(onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.Subject, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Lyrics")
    }
}

@Composable
private fun LyricLineRow(text: String, active: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        if (active) Color.White else Color.White.copy(alpha = 0.45f),
        tween(300),
        label = "lyricColor"
    )
    Text(
        text = text.ifBlank { "♪" },
        color = color,
        fontSize = if (active) 26.sp else 22.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
        textAlign = TextAlign.Center,
        style = TextStyle(textDirection = TextDirection.Content),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
    )
}

@Composable
fun SyncedLyrics(lines: List<LyricLine>, positionMs: Long, onSeek: (Long) -> Unit) {
    val listState = rememberLazyListState()
    val idx = lines.indexOfLast { it.timeMs <= positionMs + 250 }

    LaunchedEffect(idx) {
        if (idx >= 0) listState.animateScrollToItem(idx)
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp,
                top = maxHeight / 3, bottom = maxHeight / 2
            ),
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(lines) { i, line ->
                LyricLineRow(line.text, i == idx) { onSeek(line.timeMs) }
            }
        }
    }
}

@Composable
fun LyricsScreen(
    song: Song?,
    positionMs: Long,
    lvm: LyricsViewModel,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val st by lvm.state.collectAsState()
    val art = rememberArtColor(song)
    var menu by remember { mutableStateOf(false) }
    var showResults by remember { mutableStateOf(false) }

    LaunchedEffect(song?.id) {
        if (song != null) lvm.load(song)
    }

    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && song != null) lvm.importLrc(song, uri)
        }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                lvm.exportLrc(uri) { ok ->
                    Toast.makeText(ctx, if (ok) "Saved" else "Nothing to save", Toast.LENGTH_SHORT).show()
                }
            }
        }

    val openResults: () -> Unit = {
        if (song != null) {
            lvm.loadAlternatives(song)
            showResults = true
        }
    }
    val openImport: () -> Unit = { importLauncher.launch(arrayOf("*/*")) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(art.copy(alpha = 0.6f), Color.Black)))
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.KeyboardArrowDown, null, modifier = Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title ?: "", fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        song?.artist ?: "", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Other results") },
                            onClick = { menu = false; openResults() }
                        )
                        DropdownMenuItem(
                            text = { Text("Import .lrc / .srt") },
                            onClick = { menu = false; openImport() }
                        )
                        DropdownMenuItem(
                            text = { Text("Export .lrc") },
                            onClick = {
                                menu = false
                                exportLauncher.launch("${song?.title ?: "lyrics"}.lrc")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh from internet") },
                            onClick = {
                                menu = false
                                if (song != null) lvm.load(song, force = true)
                            }
                        )
                    }
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    st.loading -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = Accent
                    )

                    st.lines.isNotEmpty() -> SyncedLyrics(st.lines, positionMs, onSeek)

                    st.plain != null -> Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Not synced - plain text only",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.size(12.dp))
                        Text(
                            st.plain ?: "",
                            fontSize = 20.sp,
                            lineHeight = 30.sp,
                            textAlign = TextAlign.Center,
                            style = TextStyle(textDirection = TextDirection.Content)
                        )
                    }

                    else -> Column(
                        Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                    ) {
                        Text(
                            st.message ?: "No lyrics",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.size(16.dp))
                        OutlinedButton(onClick = openResults) { Text("Search other results") }
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = openImport) { Text("Import .lrc / .srt") }
                    }
                }
            }
        }
    }

    if (showResults) {
        AlertDialog(
            onDismissRequest = { showResults = false },
            confirmButton = {
                TextButton(onClick = { showResults = false }) { Text("Close") }
            },
            title = { Text("Lyrics results") },
            text = {
                if (st.searchingAlt) {
                    CircularProgressIndicator(color = Accent)
                } else if (st.results.isEmpty()) {
                    Text("No results found")
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(st.results) { r ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (song != null) lvm.choose(song, r)
                                        showResults = false
                                    }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    "${r.trackName} - ${r.artistName}",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                val kind = if (!r.synced.isNullOrBlank()) "Synced" else "Plain"
                                Text(
                                    "${r.albumName} • ${fmt(r.durationSec * 1000L)} • $kind",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        )
    }
}

// END OF FILE
