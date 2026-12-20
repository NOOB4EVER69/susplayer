package com.aura.player

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
private fun LyricLineRow(
    line: LyricLine,
    translation: String?,
    active: Boolean,
    positionMs: Long,
    accent: Color,
    onClick: () -> Unit
) {
    val color by animateColorAsState(
        if (active) Color.White else Color.White.copy(alpha = 0.45f),
        tween(300),
        label = "lyricColor"
    )
    val size = if (active) 26.sp else 22.sp
    val weight = if (active) FontWeight.Bold else FontWeight.SemiBold

    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (active && line.words.isNotEmpty()) {
            val annotated = buildAnnotatedString {
                for (w in line.words) {
                    val sung = w.timeMs <= positionMs
                    withStyle(
                        SpanStyle(
                            color = if (sung) Color.White else Color.White.copy(alpha = 0.4f)
                        )
                    ) { append(w.text) }
                }
            }
            Text(
                text = annotated,
                fontSize = size,
                fontWeight = weight,
                textAlign = TextAlign.Center,
                style = TextStyle(textDirection = TextDirection.Content)
            )
        } else {
            Text(
                text = line.text.ifBlank { "♪" },
                color = color,
                fontSize = size,
                fontWeight = weight,
                textAlign = TextAlign.Center,
                style = TextStyle(textDirection = TextDirection.Content)
            )
        }
        if (!translation.isNullOrBlank()) {
            Text(
                text = translation,
                color = if (active) accent else accent.copy(alpha = 0.55f),
                fontSize = if (active) 18.sp else 15.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(textDirection = TextDirection.Content),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
fun SyncedLyrics(
    lines: List<LyricLine>,
    translation: List<String>,
    positionMs: Long,
    accent: Color,
    onSeek: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    val idx = lines.indexOfLast { it.timeMs <= positionMs + 250 }
    val hasTr = translation.size == lines.size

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
                LyricLineRow(
                    line = line,
                    translation = if (hasTr) translation[i] else null,
                    active = i == idx,
                    positionMs = if (i == idx) positionMs else 0L,
                    accent = accent,
                    onClick = { onSeek(line.timeMs) }
                )
            }
        }
    }
}

@Composable
fun LyricsControls(vm: PlayerViewModel, ui: PlayerUi, accent: Color) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        val progress = if (ui.durationMs > 0) ui.positionMs.toFloat() / ui.durationMs else 0f
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = accent,
            trackColor = Color.White.copy(alpha = 0.15f)
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = vm::previous) { Icon(Icons.Rounded.SkipPrevious, null) }
            IconButton(onClick = {
                vm.seekTo((vm.currentPositionMs() - 10_000L).coerceAtLeast(0L))
            }) { Icon(Icons.Rounded.Replay10, null) }
            Box(
                Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable(onClick = vm::togglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    null, tint = Color.Black, modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = {
                vm.seekTo(vm.currentPositionMs() + 10_000L)
            }) { Icon(Icons.Rounded.Forward10, null) }
            IconButton(onClick = vm::next) { Icon(Icons.Rounded.SkipNext, null) }
        }
    }
}

@Composable
fun LyricsScreen(
    song: Song?,
    ui: PlayerUi,
    vm: PlayerViewModel,
    offsetMs: Long,
    lvm: LyricsViewModel,
    onEdit: () -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val st by lvm.state.collectAsState()
    val art = rememberArtColor(song)
    var menu by remember { mutableStateOf(false) }
    var tmenu by remember { mutableStateOf(false) }
    var showResults by remember { mutableStateOf(false) }
    val settings = remember { Store(ctx) }
    var notif by remember { mutableStateOf(settings.notifLyrics()) }

    val positionMs = if (ui.isVideo) ui.positionMs - offsetMs else ui.positionMs

    LaunchedEffect(song?.id) {
        if (song != null) lvm.load(song)
    }
    LaunchedEffect(st.toast) {
        val t = st.toast
        if (t != null) {
            Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()
            lvm.clearToast()
        }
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
                    IconButton(onClick = { tmenu = true }) {
                        Icon(
                            Icons.Rounded.Translate, null,
                            tint = if (st.translateLang != null) art else Color.White
                        )
                    }
                    DropdownMenu(expanded = tmenu, onDismissRequest = { tmenu = false }) {
                        LyricTranslator.languages.forEach { (code, name) ->
                            DropdownMenuItem(
                                text = { Text("Translate to $name") },
                                onClick = {
                                    tmenu = false
                                    if (song != null) lvm.translate(song, code)
                                }
                            )
                        }
                        if (st.translateLang != null) {
                            DropdownMenuItem(
                                text = { Text("Hide translation") },
                                onClick = {
                                    tmenu = false
                                    lvm.clearTranslation()
                                }
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, null) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit / tap to sync") },
                            onClick = { menu = false; onEdit() }
                        )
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
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (notif) "Lyrics in notification: ON"
                                    else "Lyrics in notification: OFF"
                                )
                            },
                            onClick = {
                                menu = false
                                notif = !notif
                                settings.setNotifLyrics(notif)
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

                    st.lines.isNotEmpty() -> SyncedLyrics(
                        lines = st.lines,
                        translation = st.translation,
                        positionMs = positionMs,
                        accent = art,
                        onSeek = { ms -> vm.seekTo(if (ui.isVideo) ms + offsetMs else ms) }
                    )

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
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = onEdit) { Text("Sync it with tap-to-sync") }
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
                        verticalArrangement = Arrangement.Center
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
                        Spacer(Modifier.size(8.dp))
                        OutlinedButton(onClick = onEdit) { Text("Write lyrics and sync them") }
                    }
                }

                if (st.translating) {
                    Text(
                        "Translating... (first use downloads a language model)",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 4.dp)
                    )
                }
            }

            LyricsControls(vm, ui, art)
            Spacer(Modifier.height(4.dp))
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

@Composable
fun VideoLyricOverlay(lvm: LyricsViewModel, positionMs: Long, modifier: Modifier = Modifier) {
    val st by lvm.state.collectAsState()
    if (st.lines.isEmpty()) return
    val idx = st.lines.indexOfLast { it.timeMs <= positionMs + 250 }
    if (idx < 0) return
    val line = st.lines[idx]
    if (line.text.isBlank()) return
    val tr = if (st.translation.size == st.lines.size) st.translation[idx] else ""
    val shadow = Shadow(Color.Black, Offset(0f, 2f), 10f)

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = line.text,
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            style = TextStyle(textDirection = TextDirection.Content, shadow = shadow)
        )
        if (tr.isNotBlank()) {
            Text(
                text = tr,
                color = Color(0xFFD9CCFF),
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(textDirection = TextDirection.Content, shadow = shadow)
            )
        }
    }
}

// END OF FILE
