package com.karrar.downloadmanager.feature.player

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.karrar.downloadmanager.R
import com.karrar.downloadmanager.core.designsystem.BidiText
import com.karrar.downloadmanager.core.designsystem.MediaDetailsDialog
import com.karrar.downloadmanager.core.designsystem.ResolutionBadge
import com.karrar.downloadmanager.core.designsystem.centered
import com.karrar.downloadmanager.core.designsystem.SourceActionsMenu
import com.karrar.downloadmanager.core.designsystem.TooltipIconButton
import com.karrar.downloadmanager.core.designsystem.formatDuration
import com.karrar.downloadmanager.core.designsystem.mediaTransitionKey
import com.karrar.downloadmanager.core.designsystem.sharedMediaElement
import com.karrar.downloadmanager.core.model.LibraryItem
import com.karrar.downloadmanager.core.model.MediaKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Compose-first Media3 player.
 *
 * The bundled [PlayerView] is used only as the rendering surface (its own
 * controller is off); every control is Material 3 Expressive Compose: a large
 * centre play/pause/replay button, a rounded seek surface, speed chips, mute,
 * resume-from-last-position and keep-screen-on. Works for video, audio and
 * images alike.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
fun PlayerScreen(
    item: LibraryItem?,
    onBack: () -> Unit,
    onFullscreenChange: (Boolean) -> Unit = {},
    onOpenBrowser: (String) -> Unit = {},
) {
    if (item == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TooltipIconButton(
                tooltip = stringResource(R.string.close),
                onClick = onBack,
                colors = IconButtonDefaults.filledIconButtonColors(),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            }
        }
        return
    }

    // Images are not decodable by ExoPlayer; show them in the same full-screen
    // surface so the library stays playable from one place.
    if (item.kind == MediaKind.IMAGE) {
        ImageViewer(item, onBack, onOpenBrowser)
        return
    }

    val uri = remember(item.filePath) {
        if (item.filePath.startsWith("/")) Uri.fromFile(File(item.filePath))
        else Uri.parse(item.filePath)
    }
    val context = LocalContext.current
    val controller = rememberMediaController(context)
    if (controller == null) {
        // The session binds in milliseconds; a plain black surface avoids a
        // visible player rebuild and keeps the entrance animation honest.
        Box(
            Modifier.fillMaxSize().background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }
    val player: Player = controller

    var isPlaying by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var speed by remember { mutableFloatStateOf(1f) }
    var muted by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val currentOnFullscreenChange by rememberUpdatedState(onFullscreenChange)

    LaunchedEffect(fullscreen) { currentOnFullscreenChange(fullscreen) }
    DisposableEffect(Unit) {
        onDispose { currentOnFullscreenChange(false) }
    }

    var fillScreen by remember { mutableStateOf(false) }
    var trackMenuOpen by remember { mutableStateOf(false) }
    var currentTracks by remember(player) { mutableStateOf(player.currentTracks) }
    var playerError by remember(player) { mutableStateOf<String?>(null) }
    var videoWidth by remember(player) { mutableStateOf(0) }
    var videoHeight by remember(player) { mutableStateOf(0) }

    val activity = remember(context) { context.findActivity() }
    val originalOrientation = rememberSaveable {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    DisposableEffect(activity) {
        onDispose { activity?.requestedOrientation = originalOrientation }
    }

    LaunchedEffect(activity, fullscreen) {
        activity?.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            originalOrientation
        }
    }

    // Picture-in-picture: offered only while a video is actually playing and
    // sized from the real decoded video. The floating window hides the Compose
    // controls so it shows the picture alone. Audio-only items never float:
    // they keep playing in the background through the media session instead.
    val canFloat = PipController.isSupported && item.kind != MediaKind.AUDIO
    val inPip = PipController.inPip
    LaunchedEffect(activity, canFloat, isPlaying, videoWidth, videoHeight) {
        val host = activity ?: return@LaunchedEffect
        if (videoWidth > 0 && videoHeight > 0) {
            PipController.setAspect(videoWidth, videoHeight)
        }
        PipController.autoEnterEnabled = canFloat && isPlaying
        if (canFloat) PipController.sync(host) else PipController.clear(host)
    }
    DisposableEffect(activity) {
        onDispose {
            PipController.autoEnterEnabled = false
            activity?.let { PipController.clear(it) }
        }
    }
    LaunchedEffect(inPip) { if (!inPip) controlsVisible = true }

    // The media session owns playback; the screen only asks it to load this
    // file. The metadata below is exactly what the system notification, lock
    // screen and Android 13+ media controls display.
    val prefs = remember {
        context.getSharedPreferences("player_state", Context.MODE_PRIVATE)
    }
    val positionKey = remember(item.filePath) { "pos_${item.filePath.hashCode()}" }
    val audioLabel = stringResource(R.string.player_audio)
    val videoLabel = stringResource(R.string.player_video)

    LaunchedEffect(controller, uri) {
        // Re-binding the same file (for example after a configuration change)
        // must not restart playback: the session already owns it at the right
        // position, so only a different file is loaded.
        val current = controller.currentMediaItem?.localConfiguration?.uri
        if (current == uri) return@LaunchedEffect
        val metadata = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(if (item.kind == MediaKind.AUDIO) audioLabel else videoLabel)
            .apply {
                item.thumbnailUrl
                    ?.takeIf { it.startsWith("http") }
                    ?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        controller.setMediaItem(
            MediaItem.Builder().setUri(uri).setMediaMetadata(metadata).build()
        )
        val saved = prefs.getLong(positionKey, 0L)
        if (saved > 5_000L) controller.seekTo(saved)
        controller.prepare()
        controller.playWhenReady = true
    }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                ended = playbackState == Player.STATE_ENDED
                if (playbackState == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                    playerError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isPlaying = false
                val msg = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED -> "هذا الملف غير مدعوم أو تالف على هذا الجهاز."
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "تعذر الوصول إلى الملف."
                    else -> "لا يمكن تشغيل هذا الملف."
                }
                playerError = msg
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
            }
        }
        controller.addListener(listener)
        onDispose {
            controller.removeListener(listener)
            // Leaving the player stops the session player; background/PiP
            // playback keeps the screen composed, so it is never disposed.
            runCatching { controller.stop() }
            runCatching { controller.clearMediaItems() }
        }
    }

    LaunchedEffect(player) {
        var ticks = 0
        while (true) {
            val position = player.currentPosition.coerceAtLeast(0L)
            val duration = player.duration.coerceAtLeast(0L)
            val buffered = player.bufferedPosition.coerceAtLeast(0L)
            positionMs = position
            durationMs = duration
            bufferedMs = buffered
            // Keep the UI in sync even if a state change happened before the
            // listener attached (e.g. re-binding to a session still playing).
            isPlaying = player.isPlaying
            ended = player.playbackState == Player.STATE_ENDED
            // Persist regularly while a real position exists. A zero read
            // before the item is prepared must never clobber the saved spot.
            if (++ticks % 2 == 0 && (position > 0L || duration > 0L)) {
                runCatching { prefs.edit().putLong(positionKey, position).apply() }
            }
            delay(300)
        }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3_500)
            controlsVisible = false
        }
    }

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Liquid entrance: the video surface grows from the card and fades in with
    // the M3E expressive spring, instead of popping onto the screen.
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val enterScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f),
        label = "player-enter-scale",
    )
    val enterAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 520f),
        label = "player-enter-alpha",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .sharedMediaElement(mediaTransitionKey(item.id))
            .graphicsLayer {
                scaleX = enterScale
                scaleY = enterScale
                alpha = enterAlpha
            }
            .background(Color.Black),
    ) {
        PinchZoomBox(
            modifier = Modifier.fillMaxSize(),
            onSingleTap = { controlsVisible = !controlsVisible },
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        this.player = player
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { view ->
                    view.resizeMode = if (fillScreen) AspectRatioFrameLayout.RESIZE_MODE_FILL else AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                modifier = Modifier.fillMaxSize(),
                onRelease = { view -> view.player = null },
            )
        }

        if (item.kind == MediaKind.AUDIO && !item.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(36.dp)),
                contentScale = ContentScale.Crop,
            )
        } else if (item.kind == MediaKind.AUDIO) {
            Icon(
                Icons.Filled.Audiotrack,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center).size(96.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(12.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    tonalElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TooltipIconButton(
                            tooltip = stringResource(R.string.close),
                            onClick = onBack,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.close),
                            )
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                            BidiText(
                                text = item.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (item.kind == MediaKind.AUDIO) {
                                    stringResource(R.string.player_audio)
                                } else {
                                    stringResource(R.string.player_video)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SourceActionsMenu(
                            sourceUrl = item.sourceUrl,
                            title = item.title,
                            filePath = item.filePath,
                            onOpenInBrowser = onOpenBrowser,
                        )
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // ±10 s with a normal tap; holding keeps stepping every 90 ms
                    // so a long press rewinds or fast-forwards continuously.
                    SeekStepButton(
                        icon = Icons.Filled.Replay10,
                        description = stringResource(R.string.player_rewind_10),
                        stepMs = -10_000L,
                        durationMs = durationMs,
                        onStep = { delta ->
                            val target = (player.currentPosition + delta).coerceIn(0L, durationMs.coerceAtLeast(0L))
                            player.seekTo(target)
                            positionMs = target
                            ended = false
                        },
                    )

                    TooltipIconButton(
                        tooltip = stringResource(
                            when {
                                ended -> R.string.replay
                                isPlaying -> R.string.pause
                                else -> R.string.play
                            }
                        ),
                        onClick = {
                            when {
                                ended -> {
                                    player.seekTo(0L)
                                    player.play()
                                    ended = false
                                }
                                isPlaying -> player.pause()
                                else -> player.play()
                            }
                            controlsVisible = true
                        },
                        modifier = Modifier.size(80.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(),
                    ) {
                        Icon(
                            imageVector = when {
                                ended -> Icons.Filled.Replay
                                isPlaying -> Icons.Filled.Pause
                                else -> Icons.Filled.PlayArrow
                            },
                            contentDescription = stringResource(
                                if (isPlaying) R.string.pause else R.string.play
                            ),
                            modifier = Modifier.size(42.dp),
                        )
                    }

                    SeekStepButton(
                        icon = Icons.Filled.Forward10,
                        description = stringResource(R.string.player_forward_10),
                        stepMs = 10_000L,
                        durationMs = durationMs,
                        onStep = { delta ->
                            val target = (player.currentPosition + delta).coerceIn(0L, durationMs.coerceAtLeast(0L))
                            player.seekTo(target)
                            positionMs = target
                            ended = false
                        },
                    )
                }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    tonalElevation = 4.dp,
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        val sliderValue = when {
                            scrubbing -> scrubValue
                            durationMs > 0L -> (positionMs.toFloat() / durationMs)
                                .coerceIn(0f, 1f)
                            else -> 0f
                        }
                        val shownPositionMs = if (scrubbing && durationMs > 0L) {
                            (scrubValue.coerceIn(0f, 1f) * durationMs).toLong()
                        } else {
                            positionMs
                        }
                        // No buffered rail above the slider: the requested bar
                        // duplicated the slider track and made the control look
                        // like two competing progress lines. The seek bar alone
                        // reports playback position.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Slider(
                                value = sliderValue,
                                onValueChange = {
                                    scrubbing = true
                                    scrubValue = it.coerceIn(0f, 1f)
                                },
                                onValueChangeFinished = {
                                    if (durationMs > 0L) {
                                        val target = (scrubValue * durationMs).toLong()
                                            .coerceIn(0L, durationMs)
                                        player.seekTo(target)
                                        positionMs = target
                                    }
                                    scrubbing = false
                                },
                                enabled = durationMs > 0L,
                                modifier = Modifier.weight(1f),
                            )
                            TooltipIconButton(
                                tooltip = stringResource(
                                    if (isPlaying) R.string.pause else R.string.resume,
                                ),
                                onClick = {
                                    when {
                                        ended -> {
                                            player.seekTo(0)
                                            player.play()
                                        }
                                        isPlaying -> player.pause()
                                        else -> player.play()
                                    }
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(
                                        if (isPlaying) R.string.pause else R.string.resume,
                                    ),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = formatDuration(shownPositionMs / 1000L),
                                style = MaterialTheme.typography.labelSmall,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = formatDuration(durationMs / 1000L),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(0.5f, 1f, 1.5f, 2f).forEach { value ->
                                FilterChip(
                                    selected = speed == value,
                                    onClick = {
                                        speed = value
                                        player.setPlaybackSpeed(value)
                                    },
                                    shapes = FilterChipDefaults.shapes(),
                                    label = {
                                        Text(
                                            text = if (value == value.toInt().toFloat()) {
                                                "${value.toInt()}x"
                                            } else {
                                                "${value}x"
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    },
                                )
                            }
                            Spacer(Modifier.size(4.dp))
                            TooltipIconButton(
                                tooltip = stringResource(R.string.player_details),
                                onClick = { trackMenuOpen = true },
                            ) {
                                Icon(Icons.Filled.Tune, contentDescription = stringResource(R.string.player_details))
                            }
                            TooltipIconButton(
                                tooltip = stringResource(if (muted) R.string.player_unmute else R.string.player_mute),
                                onClick = {
                                    muted = !muted
                                    player.volume = if (muted) 0f else 1f
                                },
                            ) {
                                Icon(
                                    imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                                    contentDescription = stringResource(if (muted) R.string.player_unmute else R.string.player_mute),
                                )
                            }
                            TooltipIconButton(
                                tooltip = stringResource(R.string.player_fill_fit),
                                onClick = { fillScreen = !fillScreen },
                            ) {
                                Icon(Icons.Filled.Crop, contentDescription = stringResource(R.string.player_fill_fit))
                            }
                            TooltipIconButton(
                                tooltip = stringResource(R.string.player_fullscreen),
                                onClick = { fullscreen = !fullscreen },
                            ) {
                                Icon(
                                    if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = stringResource(R.string.player_fullscreen),
                                )
                            }
                            if (canFloat) {
                                TooltipIconButton(
                                    tooltip = stringResource(R.string.player_pip),
                                    onClick = { activity?.let { PipController.enter(it) } },
                                ) {
                                    Icon(
                                        Icons.Filled.PictureInPictureAlt,
                                        contentDescription = stringResource(R.string.player_pip),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }

        val error = playerError
        if (error != null) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                tonalElevation = 4.dp,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Button(shapes = androidx.compose.material3.ButtonDefaults.shapes(), 
                        onClick = {
                            playerError = null
                            player.prepare()
                            player.play()
                        },
                    ) {
                        Icon(
                            Icons.Filled.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.retry), maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }

    if (trackMenuOpen) {
        PlayerTrackDialog(
            player = player,
            tracks = currentTracks,
            item = item,
            onDismiss = { trackMenuOpen = false },
        )
    }
}

@Composable
private fun SeekStepButton(
    icon: ImageVector,
    description: String,
    stepMs: Long,
    durationMs: Long,
    onStep: (Long) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var longPressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            // Short hop first, then a steady stream while the finger stays down.
            delay(420L)
            longPressed = true
            while (true) {
                onStep(stepMs)
                delay(90L)
            }
        } else {
            longPressed = false
        }
    }
    TooltipIconButton(
        tooltip = description,
        onClick = { if (!longPressed) onStep(stepMs) },
        interactionSource = interaction,
        modifier = Modifier.size(52.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(30.dp),
        )
    }
}

@Composable
private fun ImageViewer(item: LibraryItem, onBack: () -> Unit, onOpenBrowser: (String) -> Unit = {}) {
    val context = LocalContext.current
    val model = remember(item.filePath) {
        if (item.filePath.startsWith("/")) Uri.fromFile(File(item.filePath))
        else Uri.parse(item.filePath)
    }
    val activity = remember(context) { context.findActivity() }
    val inPip = PipController.inPip
    var showDetails by remember { mutableStateOf(false) }

    if (showDetails) {
        MediaDetailsDialog(
            title = item.title,
            sourceUrl = item.sourceUrl,
            filePath = item.filePath,
            addedAt = item.addedAt,
            sizeBytes = item.sizeBytes,
            mimeType = item.mimeType,
            onDismiss = { showDetails = false },
        )
    }

    // Images float in PiP exactly like videos: the window keeps the real image
    // aspect ratio (read from the file header, no full decode).
    LaunchedEffect(activity, model) {
        val host = activity ?: return@LaunchedEffect
        val (width, height) = withContext(Dispatchers.IO) { imageSize(context, model) }
        if (width > 0 && height > 0) PipController.setAspect(width, height)
        PipController.autoEnterEnabled = true
        PipController.sync(host)
    }
    DisposableEffect(activity) {
        onDispose {
            PipController.autoEnterEnabled = false
            activity?.let { PipController.sync(it) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        PinchZoomBox(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = model,
                contentDescription = item.title,
                modifier = Modifier
                    .fillMaxSize()
                    .sharedMediaElement(mediaTransitionKey(item.id)),
                contentScale = ContentScale.Fit,
            )
        }
        if (!inPip) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(12.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                tonalElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TooltipIconButton(
                        tooltip = stringResource(R.string.close),
                        onClick = onBack,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.close),
                        )
                    }
                    BidiText(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )
                    if (PipController.isSupported) {
                        TooltipIconButton(
                            tooltip = stringResource(R.string.player_pip),
                            onClick = { activity?.let { PipController.enter(it) } },
                        ) {
                            Icon(
                                Icons.Filled.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.player_pip),
                            )
                        }
                    }
                    SourceActionsMenu(
                        sourceUrl = item.sourceUrl,
                        title = item.title,
                        filePath = item.filePath,
                        onOpenInBrowser = onOpenBrowser,
                        onDetails = { showDetails = true },
                    )
                }
            }
        }
    }
}

/**
 * Real pixel size of a local/content image, read from the header only. Used for
 * the PiP aspect ratio so a portrait photo is not shown in a 16:9 window.
 */
private fun imageSize(context: Context, uri: Uri): Pair<Int, Int> {
    val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching {
        when (uri.scheme?.lowercase()) {
            "file" -> android.graphics.BitmapFactory.decodeFile(uri.path, options)
            else -> context.contentResolver.openInputStream(uri)?.use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream, null, options)
            }
        }
    }
    return options.outWidth to options.outHeight
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
@Composable
private fun PlayerTrackDialog(
    player: Player,
    tracks: Tracks,
    item: com.karrar.downloadmanager.core.model.LibraryItem,
    onDismiss: () -> Unit,
) {
    val supportedGroups = tracks.groups.mapNotNull { group ->
        if (group.type != C.TRACK_TYPE_VIDEO &&
            group.type != C.TRACK_TYPE_AUDIO &&
            group.type != C.TRACK_TYPE_TEXT
        ) return@mapNotNull null
        val supportedIndices = (0 until group.length).filter { group.isTrackSupported(it) }
        if (supportedIndices.isEmpty()) null else group to supportedIndices
    }

    val isRemoteSource = !item.sourceUrl.isNullOrBlank() && item.sourceUrl.startsWith("http")
    val sourceLabel = if (isRemoteSource) {
        runCatching { android.net.Uri.parse(item.sourceUrl).host?.removePrefix("www.") }.getOrNull()
            ?: stringResource(R.string.detail_original_link)
    } else {
        stringResource(R.string.detail_local_file)
    }
    val dateText = remember(item.addedAt) {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(item.addedAt))
    }
    val file = remember(item.filePath) { java.io.File(item.filePath) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val sizeText = remember(item.sizeBytes, item.filePath) {
        val bytes = when {
            item.sizeBytes > 0L -> item.sizeBytes
            file.exists() -> file.length()
            else -> 0L
        }
        if (bytes > 0L) android.text.format.Formatter.formatShortFileSize(context, bytes) else ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.player_details),
                style = MaterialTheme.typography.headlineSmall.centered(),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DetailLine(stringResource(R.string.detail_source), sourceLabel)
                if (isRemoteSource) {
                    DetailLine(stringResource(R.string.detail_original_link), item.sourceUrl.orEmpty())
                }
                DetailLine(stringResource(R.string.detail_file_path), item.filePath)
                DetailLine(stringResource(R.string.detail_date_time), dateText)
                if (sizeText.isNotBlank()) DetailLine(stringResource(R.string.detail_size), sizeText)
                DetailLine(stringResource(R.string.detail_type), item.mimeType)

                if (supportedGroups.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.player_tracks),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    supportedGroups.forEach { (group, supportedIndices) ->
                        val section = when (group.type) {
                            C.TRACK_TYPE_VIDEO -> R.string.player_tracks_video
                            C.TRACK_TYPE_AUDIO -> R.string.player_tracks_audio
                            else -> R.string.player_tracks_subtitles
                        }
                        Text(
                            stringResource(section),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        supportedIndices.forEach { index ->
                            val selected = group.isTrackSelected(index)
                            val trackFormat = group.getTrackFormat(index)
                            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(group.type, false)
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(index)))
                                    .build()
                                onDismiss()
                            }) {
                                val details = trackDetailLine(trackFormat, group.type)
                                val label = trackDisplayName(group, index)
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(if (selected) "✓ $label" else label)
                                    if (details.isNotBlank() && details != label) {
                                        Text(
                                            text = com.karrar.downloadmanager.core.designsystem.bidiSafe(details),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(shapes = androidx.compose.material3.ButtonDefaults.shapes(), onClick = onDismiss) {
                Text(stringResource(R.string.close), maxLines = 1, softWrap = false)
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    if (value.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            text = com.karrar.downloadmanager.core.designsystem.bidiSafe(value),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun trackDisplayName(group: Tracks.Group, index: Int): String {
    val format = group.getTrackFormat(index)
    val parts = mutableListOf<String>()
    format.label?.takeIf { it.isNotBlank() }?.let(parts::add)
    format.language?.takeIf { it.isNotBlank() && it != "und" }?.let(parts::add)
    if (parts.isEmpty()) {
        when (group.type) {
            C.TRACK_TYPE_VIDEO -> if (format.height > 0) parts += "${format.height}p"
            C.TRACK_TYPE_AUDIO -> format.codecs?.takeIf { it.isNotBlank() }?.let(parts::add)
        }
    }
    return parts.distinct().joinToString(" · ").ifBlank { "Track ${index + 1}" }
}

/**
 * Full technical facts for one selectable track: quality tier + exact
 * width×height, codec, frame rate, bitrate, HDR, language, channels and sample
 * rate. Only values the player actually reported are printed.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun trackDetailLine(format: androidx.media3.common.Format, trackType: Int): String {
    val parts = mutableListOf<String>()
    val codec = when (format.sampleMimeType.orEmpty().lowercase()) {
        "video/avc" -> "H.264"
        "video/hevc" -> "H.265"
        "video/av01" -> "AV1"
        "video/vp9" -> "VP9"
        "video/vp8" -> "VP8"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/mpeg" -> "MP3"
        "audio/flac" -> "FLAC"
        "audio/ac3" -> "AC-3"
        "audio/eac3" -> "E-AC-3"
        else -> format.sampleMimeType?.substringAfter('/')?.substringBefore(';')
            ?.takeIf { it.isNotBlank() }
    }
    when (trackType) {
        C.TRACK_TYPE_VIDEO -> {
            val h = format.height
            if (h > 0) {
                parts += when {
                    h >= 4320 -> "8K"
                    h >= 2160 -> "4K"
                    h >= 1440 -> "1440p"
                    h >= 1080 -> "1080p"
                    h >= 720 -> "720p"
                    h >= 480 -> "480p"
                    h >= 360 -> "360p"
                    else -> "${h}p"
                }
            }
            if (format.width > 0 && h > 0) parts += "${format.width}×${h}"
            codec?.uppercase()?.let(parts::add)
            if (format.frameRate > 0f) {
                val fps = if (format.frameRate % 1f < 0.05f) {
                    format.frameRate.toInt().toString()
                } else {
                    String.format(java.util.Locale.US, "%.2f", format.frameRate)
                }
                parts += "$fps fps"
            }
            if (format.bitrate > 0) parts += "${format.bitrate / 1000} kbps"
            hdrLabel(format)?.let(parts::add)
            format.language?.takeIf { it.isNotBlank() && it != "und" }?.let { parts += "lang $it" }
        }
        C.TRACK_TYPE_AUDIO -> {
            codec?.uppercase()?.let(parts::add)
            if (format.bitrate > 0) parts += "${format.bitrate / 1000} kbps"
            if (format.channelCount > 0) parts += "${format.channelCount}ch"
            if (format.sampleRate > 0) parts += "${format.sampleRate / 1000} kHz"
            hdrLabel(format)?.let(parts::add)
            format.language?.takeIf { it.isNotBlank() && it != "und" }?.let { parts += "lang $it" }
        }
        else -> {
            codec?.uppercase()?.let(parts::add)
            format.language?.takeIf { it.isNotBlank() && it != "und" }?.let { parts += "lang $it" }
            format.label?.takeIf { it.isNotBlank() }?.let(parts::add)
        }
    }
    return parts.distinct().joinToString(" · ")
}

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
private fun hdrLabel(format: androidx.media3.common.Format): String? {
    val color = format.colorInfo ?: return null
    return when (color.colorTransfer) {
        C.COLOR_TRANSFER_ST2084 -> "HDR10"
        C.COLOR_TRANSFER_HLG -> "HLG"
        else -> when {
            color.lumaBitdepth >= 10 -> "10-bit"
            color.colorSpace == C.COLOR_SPACE_BT2020 -> "BT.2020"
            else -> null
        }
    }
}

/**
 * Connects to [PlaybackService]'s MediaSession. The returned controller is the
 * same player the system notification, lock screen, headset buttons and Android
 * 13+ media controls drive, so the in-app UI and the system surface can never
 * drift apart.
 */
@Composable
private fun rememberMediaController(context: Context): MediaController? {
    var controller by remember(context) { mutableStateOf<MediaController?>(null) }
    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener(
            { controller = runCatching { future.get() }.getOrNull() },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            // Stop the session player when the player screen itself leaves the
            // composition (back navigation). Background/PiP keeps the screen
            // composed, so playback continues there. Position persistence is
            // owned by the player tick loop, not by disposal order.
            runCatching { MediaController.releaseFuture(future) }
        }
    }
    return controller
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

@Composable
private fun PinchZoomBox(
    modifier: Modifier = Modifier,
    onSingleTap: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    // Zoom survives orientation changes from entering/leaving fullscreen.
    var scale by rememberSaveable { mutableStateOf(1f) }
    var offset by rememberSaveable(stateSaver = PinchOffsetSaver) { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onSingleTap?.invoke() },
                    onDoubleTap = {
                        scale = 1f
                        offset = Offset.Zero
                    },
                )
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, panChange, zoomChange, _ ->
                    val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                    val scaleRatio = if (scale > 0f) newScale / scale else 1f
                    scale = newScale
                    offset = if (scale <= 1.01f) {
                        Offset.Zero
                    } else {
                        offset * scaleRatio + panChange
                    }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    ) {
        content()
    }
}

private val PinchOffsetSaver = listSaver<Offset, Float>(
    save = { listOf(it.x, it.y) },
    restore = { Offset(it[0], it[1]) },
)


