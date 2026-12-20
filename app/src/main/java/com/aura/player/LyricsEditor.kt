package com.aura.player

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun stamp(ms: Long): String =
    if (ms < 0) "--:--"
    else "%02d:%02d.%02d".format(ms / 60000, (ms % 60000) / 1000, (ms % 1000) / 10)

@Composable
fun LyricsEditor(
    song: Song?,
    ui: PlayerUi,
    vm: PlayerViewModel,
    offsetMs: Long,
    lvm: LyricsViewModel,
    onClose: () -> Unit
) {
    val art = rememberArtColor(song)
    val initial = remember {
        val st = lvm.state.value
        if (st.lines.isNotEmpty()) st.lines
        else (st.plain ?: "").lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(-1L, it) }
    }
    val lines = remember { mutableStateListOf<LyricLine>().apply { addAll(initial) } }
    var mode by remember { mutableIntStateOf(0) }
    var pointer by remember { mutableIntStateOf(0) }
    var editIdx by remember { mutableStateOf<Int?>(null) }
    var showPaste by remember { mutableStateOf(false) }

    fun lyricPos(): Long {
        val p = vm.currentPositionMs()
        return if (ui.isVideo) p - offsetMs else p
    }

    fun shiftAll(d: Long) {
        for (i in lines.indices) {
            val l = lines[i]
            if (l.timeMs >= 0) {
                lines[i] = l.copy(
                    timeMs = (l.timeMs + d).coerceAtLeast(0L),
                    words = l.words.map { w -> w.copy(timeMs = (w.timeMs + d).coerceAtLeast(0L)) }
                )
            }
        }
    }

    val unsynced = lines.count { it.timeMs < 0 }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(art.copy(alpha = 0.5f), Color.Black)))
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
                    Text("Lyrics editor", fontWeight = FontWeight.Bold)
                    Text(
                        if (unsynced > 0) "$unsynced line(s) have no time yet" else "All lines timed",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(onClick = {
                    if (song != null) lvm.saveManual(song, lines.toList())
                    onClose()
                }) { Text("Save") }
                Spacer(Modifier.width(8.dp))
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    label = { Text("Edit lines") }
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = {
                        val first = lines.indexOfFirst { it.timeMs < 0 }
                        pointer = if (first < 0) 0 else first
                        mode = 1
                    },
                    label = { Text("Tap to sync") }
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showPaste = true }) { Text("Paste lyrics") }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (mode == 0) {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Shift all",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { shiftAll(-500L) }) { Text("-0.5s") }
                            TextButton(onClick = { shiftAll(500L) }) { Text("+0.5s") }
                        }
                        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                            if (lines.isEmpty()) {
                                item {
                                    Text(
                                        "No lyrics yet. Tap \"Paste lyrics\" to add the text, " +
                                                "then use Tap to sync.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(24.dp)
                                    )
                                }
                            }
                            itemsIndexed(lines) { i, l ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { editIdx = i }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        stamp(l.timeMs),
                                        color = if (l.timeMs < 0) Color(0xFFFF8A80) else art,
                                        fontSize = 13.sp,
                                        modifier = Modifier.width(76.dp)
                                    )
                                    Text(
                                        l.text.ifBlank { "♪" },
                                        style = TextStyle(textDirection = TextDirection.Content),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    val cur = lines.getOrNull(pointer)
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "Press TAP at the exact moment the highlighted line starts.",
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${minOf(pointer, lines.size)} / ${lines.size} lines timed",
                            fontSize = 12.sp,
                            color = art
                        )
                        Spacer(Modifier.height(16.dp))
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val prev = lines.getOrNull(pointer - 1)
                            if (prev != null) {
                                Text(
                                    prev.text.ifBlank { "♪" },
                                    color = Color.White.copy(alpha = 0.35f),
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(textDirection = TextDirection.Content)
                                )
                                Spacer(Modifier.height(12.dp))
                            }
                            if (cur != null) {
                                Text(
                                    cur.text.ifBlank { "♪" },
                                    color = Color.White,
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(textDirection = TextDirection.Content)
                                )
                            } else {
                                Text(
                                    "All lines are timed.",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedButton(onClick = { mode = 0 }) { Text("Back to edit") }
                            }
                            val n1 = lines.getOrNull(pointer + 1)
                            if (n1 != null) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    n1.text.ifBlank { "♪" },
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 18.sp,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(textDirection = TextDirection.Content)
                                )
                            }
                            val n2 = lines.getOrNull(pointer + 2)
                            if (n2 != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    n2.text.ifBlank { "♪" },
                                    color = Color.White.copy(alpha = 0.25f),
                                    fontSize = 16.sp,
                                    textAlign = TextAlign.Center,
                                    style = TextStyle(textDirection = TextDirection.Content)
                                )
                            }
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(if (cur != null) art else Color.DarkGray)
                                .clickable(enabled = cur != null) {
                                    val t = (lyricPos() - 200L).coerceAtLeast(0L)
                                    lines[pointer] = lines[pointer].copy(
                                        timeMs = t,
                                        words = emptyList()
                                    )
                                    pointer += 1
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "TAP",
                                fontSize = 34.sp,
                                fontWeight = FontWeight.Black,
                                color = Color.Black
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            if (pointer > 0) {
                                pointer -= 1
                                lines[pointer] = lines[pointer].copy(timeMs = -1L, words = emptyList())
                                vm.seekTo((vm.currentPositionMs() - 3000L).coerceAtLeast(0L))
                            }
                        }) { Text("Undo last tap") }
                    }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    vm.seekTo((vm.currentPositionMs() - 3000L).coerceAtLeast(0L))
                }) { Text("-3s") }
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(art)
                        .clickable(onClick = vm::togglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        null, tint = Color.Black, modifier = Modifier.size(34.dp)
                    )
                }
                TextButton(onClick = {
                    vm.seekTo(vm.currentPositionMs() + 3000L)
                }) { Text("+3s") }
            }
        }
    }

    val idx = editIdx
    if (idx != null && idx in lines.indices) {
        var text by remember(idx) { mutableStateOf(lines[idx].text) }
        var time by remember(idx) { mutableLongStateOf(lines[idx].timeMs) }
        val nudge: (Long) -> Unit = { d ->
            val base = if (time < 0) lyricPos() else time
            time = (base + d).coerceAtLeast(0L)
        }
        AlertDialog(
            onDismissRequest = { editIdx = null },
            title = { Text("Edit line") },
            text = {
                Column {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Time: ${stamp(time)}")
                    Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                        TextButton(onClick = { nudge(-500L) }) { Text("-.5") }
                        TextButton(onClick = { nudge(-100L) }) { Text("-.1") }
                        TextButton(onClick = { nudge(100L) }) { Text("+.1") }
                        TextButton(onClick = { nudge(500L) }) { Text("+.5") }
                    }
                    TextButton(onClick = { time = lyricPos().coerceAtLeast(0L) }) {
                        Text("Set to current position")
                    }
                    Row {
                        TextButton(onClick = {
                            lines.removeAt(idx)
                            editIdx = null
                        }) { Text("Delete line") }
                        TextButton(onClick = {
                            lines.add(idx + 1, LyricLine(-1L, ""))
                            editIdx = null
                        }) { Text("Add below") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val old = lines[idx]
                    val t = text.trim()
                    val keepWords = t == old.text && time == old.timeMs
                    lines[idx] = LyricLine(time, t, if (keepWords) old.words else emptyList())
                    editIdx = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editIdx = null }) { Text("Cancel") }
            }
        )
    }

    if (showPaste) {
        var txt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPaste = false },
            title = { Text("Paste lyrics") },
            text = {
                OutlinedTextField(
                    value = txt,
                    onValueChange = { txt = it },
                    minLines = 6,
                    maxLines = 10,
                    placeholder = { Text("One line per row") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ls = txt.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    if (ls.isNotEmpty()) {
                        lines.clear()
                        lines.addAll(ls.map { LyricLine(-1L, it) })
                        pointer = 0
                        mode = 1
                    }
                    showPaste = false
                }) { Text("Use") }
            },
            dismissButton = {
                TextButton(onClick = { showPaste = false }) { Text("Cancel") }
            }
        )
    }
}

// END OF FILE
