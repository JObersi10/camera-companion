package io.github.jobersi10.cameracompanion

import android.net.Uri
import kotlinx.coroutines.flow.Flow

/** What the user thinks of a photo or video. */
enum class Rating { Favourite, Rejected }

/** Keeps ratings on this phone only. The files themselves are never changed. */
interface Ratings {
    val all: Flow<Map<String, Rating>>
    suspend fun rate(uri: Uri, rating: Rating?)
}
