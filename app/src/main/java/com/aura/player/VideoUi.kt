package com.aura.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.os.Build
import android.util.Rational
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

object VideoState {
    var active by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var inPip by mutableStateOf(false)
}

fun enterPip(activity: Activity) {
    if (Build.VERSION.SDK_INT >= 26) {
        try {
            activity.enterPictureInPictureMode(
                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()
            )
        } catch (e: Exception) {
            // not supported on this device
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: Player?, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                this.player = player
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
        modifier = modifier
    )
}

@Composable
private fun ModeButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    color: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) color else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Color.Black else Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            color = if (selected) Color.Black else Color.White,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun OffsetRow(offsetMs: Long, onChange: (Long) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Sync offset", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = { onChange(-50L) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Remove, null)
        }
        Text("%+.2fs".format(offsetMs / 1000f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = { onChange(50L) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Rounded.Add, null)
        }
    }
}

@Composable
fun VideoCard(
    vm: PlayerViewModel,
    ui: PlayerUi,
    video: VideoLink?,
    color: Color,
    onAttach: () -> Unit,
    onFullscreen: () -> Unit
) {
    val song = ui.current ?: return
    if (video == null) {
        OutlinedButton(onClick = onAttach, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Videocam, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Attach music video")
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(4.dp)
        ) {
            ModeButton("Audio", Icons.Rounded.Headphones, !ui.isVideo, color, Modifier.weight(1f)) {
                vm.setVideoMode(false)
            }
            ModeButton("Video", Icons.Rounded.Videocam, ui.isVideo, color, Modifier.weight(1f)) {
                vm.setVideoMode(true)
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OffsetRow(video.offsetMs) { vm.adjustOffset(song.id, it) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onFullscreen) { Icon(Icons.Rounded.Fullscreen, null) }
            IconButton(onClick = { vm.removeVideo(song.id) }) { Icon(Icons.Rounded.LinkOff, null) }
        }
    }
}

@Composable
fun VideoScreen(
    vm: PlayerViewModel,
    ui: PlayerUi,
    player: Player?,
    offsetMs: Long,
    onAudio: () -> Unit,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    var overlay by remember { mutableStateOf(true) }
    var landscape by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val inPip = VideoState.inPip

    SideEffect { VideoState.playing = ui.isPlaying }

    DisposableEffect(Unit) {
        VideoState.active = true
        val window = activity?.window
        val controller =
            if (window != null) WindowCompat.getInsetsController(window, window.decorView) else null
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            VideoState.active = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(overlay, ui.isPlaying) {
        if (overlay && ui.isPlaying) {
            delay(3500)
            overlay = false
        }
    }

    val fraction =
        drag ?: if (ui.durationMs > 0) ui.positionMs.toFloat() / ui.durationMs else 0f

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { overlay = !overlay }
    ) {
        VideoSurface(player, Modifier.fillMaxSize())

        if (!inPip && overlay) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.KeyboardArrowDown, null, modifier = Modifier.size(32.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            ui.current?.title ?: "", fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            ui.current?.artist ?: "", fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onAudio) { Icon(Icons.Rounded.Headphones, null) }
                    IconButton(onClick = {
                        landscape = !landscape
                        activity?.requestedOrientation =
                            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }) { Icon(Icons.Rounded.ScreenRotation, null) }
                    IconButton(onClick = { activity?.let { enterPip(it) } }) {
                        Icon(Icons.Rounded.PictureInPictureAlt, null)
                    }
                }

                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Slider(
                        value = fraction.coerceIn(0f, 1f),
                        onValueChange = { drag = it },
                        onValueChangeFinished = {
                            drag?.let { vm.seekTo((it * ui.durationMs).toLong()) }
                            drag = null
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Accent,
                            activeTrackColor = Accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(fmt((fraction * ui.durationMs).toLong()), fontSize = 12.sp)
                        Text(fmt(ui.durationMs), fontSize = 12.sp)
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = vm::previous, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Rounded.SkipPrevious, null, modifier = Modifier.size(36.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Box(
                            Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(Accent)
                                .clickable(onClick = vm::togglePlay),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (ui.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                null, tint = Color.Black, modifier = Modifier.size(38.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        IconButton(onClick = vm::next, modifier = Modifier.size(52.dp)) {
                            Icon(Icons.Rounded.SkipNext, null, modifier = Modifier.size(36.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        OffsetRow(offsetMs) { d -> ui.current?.let { vm.adjustOffset(it.id, d) } }
                    }
                }
            }
        }
    }
}
