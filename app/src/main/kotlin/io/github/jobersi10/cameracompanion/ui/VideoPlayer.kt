package io.github.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.TextureView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.SingleColorLut
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import io.github.jobersi10.cameracompanion.ColorTable
import io.github.jobersi10.cameracompanion.CompanionApplication
import io.github.jobersi10.cameracompanion.ExportFormat
import io.github.jobersi10.cameracompanion.PhotoStore
import io.github.jobersi10.cameracompanion.R
import io.github.jobersi10.cameracompanion.video.VideoFacts
import io.github.jobersi10.cameracompanion.video.Waveform
import io.github.jobersi10.cameracompanion.video.meterLevel
import io.github.jobersi10.cameracompanion.video.readVideoFacts
import io.github.jobersi10.cameracompanion.video.readWaveform
import io.github.jobersi10.cameracompanion.writeAs
import java.io.File
import java.io.IOException
import io.github.jobersi10.cameracompanion.video.syncBySound
import io.github.jobersi10.cameracompanion.video.syncByTimecode
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SPEEDS = listOf(0.1f, 0.25f, 0.5f, 1f, 1.5f, 2f, 4f)

/** The speed for a shuttle that is pushed this far, from -1 to 1. Fine near the middle, fast at the ends. */
fun shuttleSpeed(push: Float): Float = if (abs(push) < 0.06f) 0f else push * abs(push) * 8

/** The cube that Media3 wants, from the same table that the live view uses. */
@OptIn(UnstableApi::class)
internal fun lutEffect(table: ColorTable): Effect = SingleColorLut.createFromCube(cubeOf(table))

internal fun cubeOf(table: ColorTable, size: Int = 33): Array<Array<IntArray>> = FloatArray(3).let { color ->
    Array(size) { r -> Array(size) { g -> IntArray(size) { b ->
        val step = 255f / (size - 1)
        table.look(r * step, g * step, b * step, color)
        0xff000000.toInt() or (color[0].roundToInt() shl 16) or (color[1].roundToInt() shl 8) or color[2].roundToInt()
    } } }
}

/** One or two videos that run together. The second one follows the first and stays silent. */
@Stable
@OptIn(UnstableApi::class)
class VideoState(val players: List<ExoPlayer>) {
    private val main = players.first()
    var isPlaying by mutableStateOf(false)
        private set
    var position by mutableLongStateOf(0)
        private set
    var duration by mutableLongStateOf(0)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var hasFailed by mutableStateOf(false)
        private set
    var isMuted by mutableStateOf(false)
        private set
    var frameMillis = 40.0

    /** The part that repeats. */
    var loop by mutableStateOf<LongRange?>(null)

    /** Where a loop begins whose end is not set yet. */
    var loopStart by mutableStateOf<Long?>(null)
    var repeats by mutableStateOf(false)
        private set

    /** Where the second video is, compared with the first one. */
    var shift by mutableLongStateOf(0)
        private set
    private var wanted: Long? = null

    fun attach() {
        main.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                isPlaying = player.isPlaying
                duration = player.duration.coerceAtLeast(0)
            }

            override fun onPlayerError(error: PlaybackException) {
                hasFailed = true
            }
        })
    }

    /** Called many times a second. */
    fun tick() {
        position = wanted?.takeIf { main.playbackState == Player.STATE_BUFFERING } ?: main.currentPosition
        loop?.let { if (main.isPlaying && position !in it) seek(it.first) }
    }

    fun toggle() {
        if (!main.isPlaying && duration > 0 && position >= duration - 50) seek(loop?.first ?: 0)
        val plays = !main.isPlaying
        players.forEach { it.playWhenReady = plays }
    }

    fun pause() = players.forEach { it.playWhenReady = false }

    fun seek(millis: Long) {
        val place = millis.coerceIn(0, duration.coerceAtLeast(0))
        wanted = place
        position = place
        players.forEachIndexed { index, player -> player.seekTo((place + if (index == 0) 0 else shift).coerceAtLeast(0)) }
    }

    /** Counts in whole pictures, so that many small steps do not drift away. */
    fun step(frames: Int) {
        pause()
        val now = (position / frameMillis).roundToLong()
        // The middle of a picture is safe from rounding in the file.
        seek(((now + frames).coerceAtLeast(0) * frameMillis + frameMillis / 4).toLong())
    }

    fun changeSpeed(value: Float) {
        speed = value
        players.forEach { it.playbackParameters = PlaybackParameters(value.coerceIn(0.1f, 8f)) }
    }

    fun mute(isMuted: Boolean) {
        this.isMuted = isMuted
        main.volume = if (isMuted) 0f else 1f
    }

    fun repeat(isOn: Boolean) {
        repeats = isOn
        players.forEach { it.repeatMode = if (isOn) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    }

    fun moveSecond(millis: Long) {
        shift += millis
        players.getOrNull(1)?.seekTo((position + shift).coerceAtLeast(0))
    }

    /** While scrubbing, the player shows nearby pictures quickly instead of the exact one slowly. */
    fun scrub(isOn: Boolean) = players.forEach { it.setScrubbingModeEnabled(isOn) }
}

/** Plays a video with everything one needs to judge it. [others] are videos that can be shown next to it. */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(uri: Uri, name: String?, others: List<ViewerItem>, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val repository = (context.applicationContext as CompanionApplication).cameras
    val luts by repository.luts.files.collectAsState()
    LaunchedEffect(Unit) { repository.luts.refresh() }
    var lut by remember { mutableStateOf<String?>(null) }
    val table by produceState<ColorTable?>(null, lut) { value = lut?.let { repository.luts.table(it) } }
    var second by remember { mutableStateOf<ViewerItem?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    var showsControls by remember { mutableStateOf(true) }
    var showsFacts by remember { mutableStateOf(false) }
    var showsTools by rememberSaveable { mutableStateOf(false) }
    val facts by produceState<VideoFacts?>(null, uri) { value = readVideoFacts(context, uri) }
    val waveform by produceState<Waveform?>(null, uri) { value = readWaveform(context, uri) }
    val thumbnails by produceState(emptyList<Bitmap?>(), uri, facts != null) { facts?.let { known -> loadThumbnails(context, uri, known.durationMillis) { value = it } } }
    // Colour changes only work if the player was made for them, so it is made anew for the first LUT.
    val usesEffects = table != null
    val resume = remember { longArrayOf(0) }
    val state = remember(uri, second?.uri, usesEffects) {
        VideoState(listOfNotNull(uri, second?.uri).mapIndexed { index, source ->
            ExoPlayer.Builder(context).setSeekParameters(SeekParameters.EXACT).build().apply {
                if (usesEffects) setVideoEffects(emptyList())
                setMediaItem(MediaItem.fromUri(source))
                volume = if (index == 0) 1f else 0f
                prepare()
                seekTo(resume[0])
            }
        }).also { it.attach() }
    }
    DisposableEffect(state) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            resume[0] = state.position
            state.players.forEach { it.release() }
        }
    }
    LaunchedEffect(state, table) { table?.let { cube -> val effect = withContext(Dispatchers.Default) { lutEffect(cube) }; state.players.forEach { it.setVideoEffects(listOf(effect)) } } }
    LaunchedEffect(state, facts) { facts?.let { state.frameMillis = it.frameMillis } }
    LaunchedEffect(state) {
        while (isActive) {
            state.tick()
            delay(33)
        }
    }
    BackHandler(onBack = onClose)

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { showsControls = !showsControls } }) {
        val isWide = maxWidth > maxHeight
        val ratio = facts?.let { it.width / it.height.toFloat() } ?: (16f / 9)
        val pictures = @Composable { inner: Modifier ->
            state.players.forEachIndexed { index, player ->
                Box(inner, Alignment.Center) {
                    AndroidView({ TextureView(it) }, Modifier.aspectRatio(ratio), update = { player.setVideoTextureView(it) })
                    if (state.players.size > 1) Label(listOf(name, second?.saved?.name)[index] ?: "${index + 1}", Modifier.align(Alignment.TopStart).padding(top = if (index == 0) 64.dp else 0.dp))
                }
            }
        }
        val room = if (showsControls && !isWide) Modifier.fillMaxSize().padding(bottom = if (showsTools) 390.dp else 210.dp) else Modifier.fillMaxSize()
        if (isWide) Row(room) { pictures(Modifier.weight(1f).fillMaxHeight()) } else Column(room) { pictures(Modifier.weight(1f).fillMaxWidth()) }
        if (state.hasFailed) Text(stringResource(R.string.video_failed), Modifier.align(Alignment.Center).padding(32.dp), color = Color.White)
        if (showsControls) {
            Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Color.White) }
                Text(name.orEmpty(), Modifier.weight(1f), color = Color.White, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                IconButton({
                    state.pause()
                    scope.launch { Toast.makeText(context, if (saveFrame(context, uri, name, state.position)) R.string.video_frame_saved else R.string.edit_failed, Toast.LENGTH_LONG).show() }
                }) { Icon(painterResource(R.drawable.ic_camera), stringResource(R.string.video_frame), tint = Color.White) }
                IconButton({ state.pause(); showsFacts = true }) { Icon(Icons.Default.Info, stringResource(R.string.details), tint = Color.White) }
            }
            Controls(state, facts, waveform, thumbnails, showsTools, { showsTools = !showsTools }, Modifier.align(Alignment.BottomCenter)) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
                    SPEEDS.forEach { speed -> FilterChip(state.speed == speed, { state.changeSpeed(speed) }, { Text(if (speed == speed.toInt().toFloat()) "${speed.toInt()}×" else "$speed×") }) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
                    FilterChip(state.repeats, { state.repeat(!state.repeats) }, { Text(stringResource(R.string.video_repeat)) })
                    val start = state.loopStart
                    FilterChip(state.loop != null || start != null, {
                        when {
                            state.loop != null -> state.loop = null
                            start == null -> state.loopStart = state.position
                            else -> {
                                if (abs(state.position - start) > 100) state.loop = minOf(start, state.position)..maxOf(start, state.position)
                                state.loopStart = null
                            }
                        }
                    }, { Text(stringResource(if (start != null) R.string.video_loop_end else if (state.loop != null) R.string.video_loop_clear else R.string.video_loop_start)) })
                    FilterChip(state.isMuted, { state.mute(!state.isMuted) }, { Text(stringResource(R.string.video_mute)) })
                    if (luts.isNotEmpty()) FilterChip(lut == null, { lut = null }, { Text(stringResource(R.string.video_no_lut)) })
                    luts.forEach { file -> FilterChip(lut == file.name, { lut = file.name }, { Text(file.name.removeSuffix(".cube")) }) }
                }
                if (others.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Text(stringResource(R.string.video_compare), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    if (second != null) {
                        FilterChip(true, { second = null }, { Text(stringResource(R.string.off)) })
                        val other = second
                        QuietButton({
                            if (other != null) scope.launch {
                                isSyncing = true
                                val theirs = readVideoFacts(context, other.uri)
                                val sync = facts?.let { mine -> theirs?.let { syncByTimecode(mine, it) } }
                                    ?: waveform?.let { mine -> readWaveform(context, other.uri)?.let { heard -> withContext(Dispatchers.Default) { syncBySound(mine, heard) } } }
                                if (sync != null) state.moveSecond(sync.shiftMillis - state.shift)
                                Toast.makeText(context, if (sync == null) R.string.sync_failed else R.string.sync_done, Toast.LENGTH_LONG).show()
                                isSyncing = false
                            }
                        }, enabled = !isSyncing) { Text(stringResource(if (isSyncing) R.string.sync_running else R.string.sync)) }
                        listOf(-500L, -40L, 40L, 500L).forEach { millis -> QuietButton({ state.moveSecond(millis) }) { Text("%+.2f s".format(millis / 1000f)) } }
                    } else others.take(20).forEach { other -> FilterChip(false, { second = other }, { Text(other.saved?.name ?: "…") }) }
                }
            }
        }
    }
    if (showsFacts) FactsSheet(uri, name, facts?.groups.orEmpty()) { showsFacts = false }
}

@Composable
private fun Controls(state: VideoState, facts: VideoFacts?, waveform: Waveform?, thumbnails: List<Bitmap?>, showsTools: Boolean, onTools: () -> Unit, modifier: Modifier, more: @Composable () -> Unit) = Column(
    // Touches between the buttons must not hide them.
    modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).pointerInput(Unit) { detectTapGestures { } }.navigationBarsPadding().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp),
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column {
            Text(facts?.timecodeAt(state.position)?.toString() ?: exactClock(state.position), color = Color.White, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleLarge)
            Text("${exactClock(state.position)} / ${exactClock(state.duration)}", color = Color.White.copy(alpha = 0.7f), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelMedium)
        }
        val (left, right) = if (state.isPlaying) waveform?.levelAt(state.position) ?: (0f to 0f) else 0f to 0f
        if (waveform != null) Meters(left, right)
    }
    Timeline(state, waveform, thumbnails)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
            IconButton({ state.step(-1) }) { Icon(painterResource(R.drawable.ic_frame_back), stringResource(R.string.video_frame_back), tint = Color.White) }
            FilledIconButton(state::toggle, Modifier.size(60.dp)) {
                if (state.isPlaying) Icon(painterResource(R.drawable.ic_pause), stringResource(R.string.pause), Modifier.size(30.dp))
                else Icon(Icons.Default.PlayArrow, stringResource(R.string.play), Modifier.size(34.dp))
            }
            IconButton({ state.step(1) }) { Icon(painterResource(R.drawable.ic_frame_forward), stringResource(R.string.video_frame_forward), tint = Color.White) }
        }
        IconButton(onTools, Modifier.align(Alignment.CenterEnd)) {
            Icon(painterResource(R.drawable.ic_monitor), stringResource(R.string.video_tools), tint = if (showsTools) MaterialTheme.colorScheme.primary else Color.White)
        }
    }
    if (showsTools) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            JogWheel(state, Modifier.weight(1f))
            Shuttle(state, Modifier.weight(1f))
        }
        more()
    }
}

/** Minutes, seconds and hundredths. */
fun exactClock(millis: Long): String = "%s.%02d".format(clock((millis / 1000).toInt()), millis % 1000 / 10)

@Composable
private fun Meters(left: Float, right: Float) = Canvas(Modifier.width(120.dp).height(16.dp)) {
    listOf(left, right).forEachIndexed { row, peak ->
        val top = row * size.height * 0.55f
        val high = size.height * 0.42f
        drawRect(Color.White.copy(alpha = 0.15f), Offset(0f, top), Size(size.width, high))
        // Green until 18 decibels below the top, yellow until 6, then red.
        val brush = Brush.horizontalGradient(0f to Color(0xff35c46a), 0.7f to Color(0xff35c46a), 0.71f to Color(0xffe8c020), 0.9f to Color(0xffe8c020), 0.91f to Color(0xffe5342b), endX = size.width)
        drawRect(brush, Offset(0f, top), Size(size.width * meterLevel(peak), high))
    }
}

/** Small pictures of the video with its sound below. Dragging moves through it. */
@Composable
private fun Timeline(state: VideoState, waveform: Waveform?, thumbnails: List<Bitmap?>) {
    val label = stringResource(R.string.video_timeline)
    val images = remember(thumbnails) { thumbnails.map { it?.asImageBitmap() } }
    val accent = MaterialTheme.colorScheme.primary
    Canvas(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(68.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xff202024)).semantics { contentDescription = label }
            .pointerInput(state) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun go(x: Float) = state.seek((x / size.width * state.duration).toLong())
                    state.scrub(true)
                    go(down.position.x)
                    do {
                        val finger = awaitPointerEvent().changes.first()
                        if (finger.pressed) go(finger.position.x)
                        finger.consume()
                    } while (finger.pressed)
                    state.scrub(false)
                }
            },
    ) {
        val pictureHeight = size.height * 0.62f
        if (images.isNotEmpty()) {
            val each = size.width / images.size
            images.forEachIndexed { index, image ->
                if (image == null) return@forEachIndexed
                // The middle of the picture, cut to the space it has.
                val wide = minOf(image.width.toFloat(), image.height * each / pictureHeight)
                drawImage(image, IntOffset(((image.width - wide) / 2).toInt(), 0), IntSize(wide.toInt().coerceAtLeast(1), image.height), IntOffset((index * each).toInt(), 0), IntSize(each.roundToInt() + 1, pictureHeight.toInt()))
            }
        }
        waveform?.bars((size.width / 3.dp.toPx()).toInt())?.forEachIndexed { index, bar ->
            val high = (size.height - pictureHeight) * meterLevel(bar)
            drawRect(accent.copy(alpha = 0.8f), Offset(index * 3.dp.toPx(), size.height - high), Size(2.dp.toPx(), high))
        }
        if (state.duration > 0) {
            fun x(millis: Long) = size.width * millis / state.duration
            state.loop?.let { drawRect(accent.copy(alpha = 0.35f), Offset(x(it.first), 0f), Size(x(it.last) - x(it.first), size.height)) }
            state.loopStart?.let { drawRect(accent, Offset(x(it), 0f), Size(2.dp.toPx(), size.height)) }
            drawRect(Color.White, Offset(x(state.position) - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
        }
    }
}

/** Turning it by one notch moves by one picture. */
@Composable
private fun JogWheel(state: VideoState, modifier: Modifier) {
    val label = stringResource(R.string.video_jog)
    var turned by remember { mutableFloatStateOf(0f) }
    Canvas(
        modifier.height(44.dp).clip(CircleShape).background(Color(0xff2a2a2f)).semantics { contentDescription = label }.pointerInput(state) {
            awaitEachGesture {
                var last = awaitFirstDown().position.x
                val notch = NOTCH.toPx()
                var rest = 0f
                state.pause()
                do {
                    val finger = awaitPointerEvent().changes.first()
                    val moved = finger.position.x - last
                    last = finger.position.x
                    turned += moved
                    rest += moved
                    val steps = (rest / notch).toInt()
                    if (steps != 0) {
                        rest -= steps * notch
                        state.step(steps)
                    }
                    finger.consume()
                } while (finger.pressed)
            }
        },
    ) {
        val notch = NOTCH.toPx()
        var x = turned.mod(notch)
        while (x < size.width) {
            // Notches at the sides turn away and look closer together.
            val edge = 1 - abs(x / size.width * 2 - 1)
            drawLine(Color.White.copy(alpha = 0.2f + 0.7f * edge), Offset(x, size.height * 0.25f), Offset(x, size.height * 0.75f), 2.dp.toPx())
            x += notch
        }
        drawLine(Color(0xffff5a4e), Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
    }
}

private val NOTCH = 12.dp

/** Pushing it plays forwards or backwards, faster the further it goes. Letting go stops. */
@Composable
private fun Shuttle(state: VideoState, modifier: Modifier) {
    val label = stringResource(R.string.video_shuttle)
    var push by remember { mutableFloatStateOf(0f) }
    val latestState by rememberUpdatedState(state)
    val isBackwards = push < -0.06f
    // Players only go forwards, so going back is a quick row of jumps.
    LaunchedEffect(isBackwards) {
        while (isBackwards) {
            latestState.seek(latestState.position + (shuttleSpeed(push) * 80).toLong())
            delay(80)
        }
    }
    Canvas(
        modifier.height(44.dp).clip(CircleShape).background(Color(0xff2a2a2f)).semantics { contentDescription = label }.pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val before = state.speed
                fun set(x: Float) {
                    push = ((x / size.width) * 2 - 1).coerceIn(-1f, 1f)
                    val speed = shuttleSpeed(push)
                    if (speed > 0) {
                        state.changeSpeed(speed.coerceAtLeast(0.1f))
                        state.players.forEach { it.playWhenReady = true }
                    } else state.pause()
                }
                set(down.position.x)
                do {
                    val finger = awaitPointerEvent().changes.first()
                    if (finger.pressed) set(finger.position.x)
                    finger.consume()
                } while (finger.pressed)
                push = 0f
                state.pause()
                state.changeSpeed(before)
            }
        },
    ) {
        val middle = Offset(size.width / 2, size.height / 2)
        for (part in 1..4) for (side in listOf(-1, 1)) drawCircle(Color.White.copy(alpha = 0.35f), 2.dp.toPx(), middle + Offset(side * part * size.width / 9, 0f))
        drawCircle(Color.White, 15.dp.toPx(), middle + Offset(push * (size.width / 2 - 20.dp.toPx()), 0f))
    }
}

private const val THUMBNAILS = 9

private suspend fun loadThumbnails(context: android.content.Context, uri: Uri, duration: Long, onChange: (List<Bitmap?>) -> Unit) = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val found = arrayOfNulls<Bitmap>(THUMBNAILS)
        for (index in 0 until THUMBNAILS) {
            if (!isActive) break
            val at = duration * 1000 * (2 * index + 1) / (2 * THUMBNAILS)
            found[index] = retriever.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 240, 160)
            onChange(found.toList())
        }
    } catch (_: RuntimeException) {
        // Videos that this phone cannot read simply get no small pictures.
    } finally {
        retriever.release()
    }
}

/** Saves the picture that is shown in full size, without a LUT. */
private suspend fun saveFrame(context: android.content.Context, uri: Uri, name: String?, millis: Long): Boolean = withContext(Dispatchers.IO) {
    val retriever = MediaMetadataRetriever()
    val copy = File(context.cacheDir, "${name?.substringBeforeLast('.') ?: "video"}-${exactClock(millis).replace(Regex("[:.]"), "-")}.jpg")
    try {
        retriever.setDataSource(context, uri)
        val picture = retriever.getFrameAtTime(millis * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return@withContext false
        copy.outputStream().use { picture.writeAs(ExportFormat.Jpeg, 96, it) }
        PhotoStore(context).add(copy, ExportFormat.Jpeg.mimeType)
        true
    } catch (_: IOException) {
        false
    } catch (_: RuntimeException) {
        false
    } finally {
        copy.delete()
        retriever.release()
    }
}
