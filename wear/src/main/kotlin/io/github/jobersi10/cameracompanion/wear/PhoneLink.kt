package io.github.jobersi10.cameracompanion.wear

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import io.github.jobersi10.cameracompanion.core.WatchAction
import io.github.jobersi10.cameracompanion.core.WatchPaths
import io.github.jobersi10.cameracompanion.core.WatchState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class Phone { Looking, Missing, Found }

/** Everything goes through the phone, which knows the camera. The watch only shows what it says. */
class PhoneLink(application: Application) : AndroidViewModel(application) {
    private val messages = Wearable.getMessageClient(application)
    private val capabilities = Wearable.getCapabilityClient(application)
    private var phoneId: String? = null
    private val mutablePhone = MutableStateFlow(Phone.Looking)
    val phone = mutablePhone.asStateFlow()
    private val mutableState = MutableStateFlow(WatchState())
    val state = mutableState.asStateFlow()
    private val mutablePicture = MutableStateFlow<Bitmap?>(null)
    val picture = mutablePicture.asStateFlow()

    private val listener = MessageClient.OnMessageReceivedListener { event ->
        when (event.path) {
            WatchPaths.STATE -> {
                val state = WatchState.ofBytes(event.data)
                mutableState.value = state
                if (!state.isConnected) mutablePicture.value = null
            }
            WatchPaths.PICTURE -> BitmapFactory.decodeByteArray(event.data, 0, event.data.size)?.let { mutablePicture.value = it }
        }
    }

    /** Runs while the app is on the watch's screen. */
    suspend fun run() {
        messages.addListener(listener)
        try {
            while (true) {
                findPhone()
                send(WatchPaths.HELLO)
                delay(WatchPaths.HELLO_MILLIS)
            }
        } finally {
            messages.removeListener(listener)
        }
    }

    private fun findPhone() {
        capabilities.getCapability(WatchPaths.CAPABILITY, CapabilityClient.FILTER_REACHABLE).addOnSuccessListener { found ->
            val before = phoneId
            phoneId = (found.nodes.firstOrNull { it.isNearby } ?: found.nodes.firstOrNull())?.id
            mutablePhone.value = if (phoneId == null) Phone.Missing else Phone.Found
            // The first hello found nobody to go to.
            if (before == null && phoneId != null) send(WatchPaths.HELLO)
        }.addOnFailureListener { mutablePhone.value = Phone.Missing }
    }

    fun ask(action: WatchAction) = send(WatchPaths.DO, action.name.toByteArray())

    private fun send(path: String, data: ByteArray = ByteArray(0)) {
        val id = phoneId ?: return
        messages.sendMessage(id, path, data).addOnFailureListener { viewModelScope.launch { findPhone() } }
    }
}
