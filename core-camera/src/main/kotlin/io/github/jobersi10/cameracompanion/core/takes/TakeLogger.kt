package io.github.jobersi10.cameracompanion.core.takes

import io.github.jobersi10.cameracompanion.core.CameraDevice
import io.github.jobersi10.cameracompanion.core.CameraStatus
import io.github.jobersi10.cameracompanion.core.ConnectionState
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Keeps the sessions between two starts of the app. */
interface SessionStore {
    suspend fun load(): List<RecordingSession>
    suspend fun save(session: RecordingSession)
    suspend fun delete(session: RecordingSession)
}

/**
 * Notes every recording of whichever camera is connected, and what the user thinks of it. Knows nothing about
 * brands: a camera that reports recording in its status is enough. [clock] counts evenly, while [wallClock] is
 * the time of day.
 */
class TakeLogger(
    private val scope: CoroutineScope,
    private val store: SessionStore,
    private val clock: () -> Long,
    private val wallClock: () -> Long,
) {
    private val mutableSessions = MutableStateFlow(emptyList<RecordingSession>())

    /** Newest first. The first one may still be running. */
    val sessions = mutableSessions.asStateFlow()
    private val mutableNext = MutableStateFlow("1" to 1)

    /** Scene and take of the next recording. */
    val next = mutableNext.asStateFlow()
    private var startedAt = 0L
    private var finder: StartFinder? = null
    private var lastSeen = 0L

    val running get() = mutableSessions.value.firstOrNull { it.isRunning }

    suspend fun run(states: Flow<ConnectionState>, statuses: Flow<CameraStatus>) {
        val stored = store.load().sortedByDescending { it.startedAtMillis }
        // The app ended during a recording, so nobody saw how it went on.
        val closed = stored.map { if (it.isRunning) it.copy(durationMillis = it.markers.maxOfOrNull(RecordingMarker::atMillis) ?: 0) else it }
        mutableSessions.value = closed
        closed.zip(stored).forEach { (new, old) -> if (new != old) store.save(new) }
        closed.firstOrNull()?.let { mutableNext.value = it.scene to it.take + 1 }
        combine(states, statuses) { state, status -> state to status }.collect { (state, status) -> onCamera(state, status) }
    }

    private suspend fun onCamera(state: ConnectionState, status: CameraStatus) {
        val session = running
        val isByHand = session?.startSource == StartSource.ByHand
        when (state) {
            is ConnectionState.Connected -> {
                // Right after connecting, the status is still empty and says nothing about recording.
                if (status.settings.isEmpty() || isByHand) return
                val now = clock()
                if (session != null && session.cameraId != state.device.id) finish(lastSeen)
                val current = running
                when {
                    status.isRecording && current == null -> begin(state.device, state.capabilities.model, status, now)
                    status.isRecording && current != null -> refine(current, status, now)
                    !status.isRecording && current != null -> finish(now)
                }
                lastSeen = now
                wasConnected = true
            }
            // The camera goes on recording, and the app looks again once it is back.
            is ConnectionState.Reconnecting -> Unit
            else -> {
                if (session != null && !isByHand) finish(lastSeen)
                wasConnected = false
            }
        }
    }

    private var wasConnected = false

    private suspend fun begin(camera: CameraDevice, model: String?, status: CameraStatus, now: Long) {
        // Only a change from not recording to recording shows the start.
        val isSeen = wasConnected
        val seconds = status.recordingSeconds
        val source = if (isSeen) StartSource.Seen else if (seconds != null) StartSource.Counted else StartSource.Unknown
        val found = StartFinder(now, isSeen)
        finder = found
        startedAt = if (seconds != null) found.update(seconds, now) else now
        val (scene, take) = mutableNext.value
        put(
            RecordingSession(
                UUID.randomUUID().toString(), camera.id, model ?: camera.name, wallClock() - (now - startedAt), source, scene = scene, take = take,
                settings = status.settings.associate { it.kind.name to it.current.label },
            ),
        )
    }

    private fun refine(session: RecordingSession, status: CameraStatus, now: Long) {
        val seconds = status.recordingSeconds ?: return
        val better = finder?.update(seconds, now) ?: return
        val shift = startedAt - better
        if (shift == 0L) return
        startedAt = better
        // Everything that was marked so far happened at the same moment, which now has another number.
        mutableSessions.update { list ->
            list.map {
                if (it.id != session.id) it else it.copy(
                    startedAtMillis = it.startedAtMillis - shift,
                    markers = it.markers.map { marker -> marker.copy(atMillis = (marker.atMillis + shift).coerceAtLeast(0)) },
                    voices = it.voices.map { voice -> voice.copy(atMillis = voice.atMillis + shift) },
                )
            }
        }
    }

    private suspend fun finish(now: Long) {
        val session = running ?: return
        val duration = (now - startedAt).coerceAtLeast(0)
        finder = null
        // Pressed by accident, and nobody marked anything.
        if (duration < SHORTEST_MILLIS && session.markers.isEmpty() && session.voices.isEmpty()) return remove(session)
        put(session.copy(durationMillis = duration))
        mutableNext.value = session.scene to session.take + 1
    }

    /** Milliseconds since the running recording began. */
    fun elapsed(): Long? = running?.let { clock() - startedAt }

    fun startByHand(name: String) {
        if (running != null) return
        startedAt = clock()
        val (scene, take) = mutableNext.value
        scope.launch {
            put(RecordingSession(UUID.randomUUID().toString(), null, name, wallClock(), StartSource.ByHand, scene = scene, take = take))
        }
    }

    fun stopByHand() {
        val now = clock()
        if (running?.startSource == StartSource.ByHand) scope.launch { finish(now) }
    }

    /** Changes the running recording as well, because one notices a wrong number only then. */
    fun setNext(scene: String, take: Int) {
        val clean = scene.trim().take(20).ifEmpty { "1" }
        mutableNext.value = clean to take.coerceIn(1, 999)
        running?.let { change(it.id) { session -> session.copy(scene = clean, take = take.coerceIn(1, 999)) } }
    }

    /** Marks this moment. Between recordings, it is about the end of the last one. Returns null if there is none. */
    fun mark(kind: MarkerKind, note: String = ""): RecordingMarker? {
        val session = running ?: mutableSessions.value.firstOrNull() ?: return null
        val at = if (session.isRunning) elapsed() ?: 0 else session.length
        val marker = RecordingMarker(UUID.randomUUID().toString(), at, kind, note.trim())
        change(session.id) { it.copy(markers = (it.markers + marker).sortedBy(RecordingMarker::atMillis)) }
        return marker
    }

    fun change(id: String, block: (RecordingSession) -> RecordingSession) {
        mutableSessions.update { list -> list.map { if (it.id == id) block(it) else it } }
        mutableSessions.value.firstOrNull { it.id == id }?.let { scope.launch { store.save(it) } }
    }

    fun delete(session: RecordingSession) {
        scope.launch { remove(session) }
    }

    private suspend fun put(session: RecordingSession) {
        mutableSessions.update { list -> if (list.any { it.id == session.id }) list.map { if (it.id == session.id) session else it } else listOf(session) + list }
        store.save(session)
    }

    private suspend fun remove(session: RecordingSession) {
        mutableSessions.update { list -> list.filterNot { it.id == session.id } }
        store.delete(session)
    }

    private companion object {
        const val SHORTEST_MILLIS = 700L
    }
}
