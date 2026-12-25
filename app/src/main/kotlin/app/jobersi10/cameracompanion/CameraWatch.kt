package app.jobersi10.cameracompanion

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.IntentCompat
import app.jobersi10.cameracompanion.link.hasBluetoothPermissions
import app.jobersi10.cameracompanion.sony.isCameraSwitchedOn
import app.jobersi10.cameracompanion.sony.switchedOnFilters
import app.jobersi10.cameracompanion.sony.isCameraWantingToSend
import app.jobersi10.cameracompanion.sony.wantsToSendFilters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Lets Android wake the app when a camera is switched on nearby. Nothing of the app runs in between: the search is
 * done by the Bluetooth chip, and goes on after the app was closed.
 */
@SuppressLint("MissingPermission")
class CameraWatch(private val context: Context) {
    private val mutablePresent = MutableStateFlow(emptySet<String>())

    /** The cameras that are switched on nearby, as far as they announce it. They do not while they are connected. */
    val present = mutablePresent.asStateFlow()

    private val scanner: BluetoothLeScanner?
        get() = if (!context.hasBluetoothPermissions()) null
        else context.getSystemService(BluetoothManager::class.java)?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner

    /** Starting anew also reports the cameras that are there already. */
    fun start() {
        val scanner = scanner ?: return
        scanner.stopScan(target())
        // Android tells once when a camera appears and once when it is gone. Phones that cannot do so tell all the time.
        val result = scanner.startScan(switchedOnFilters(), settings(ScanSettings.CALLBACK_TYPE_FIRST_MATCH or ScanSettings.CALLBACK_TYPE_MATCH_LOST), target())
        if (result != 0) {
            Log.i(TAG, "Watching the simple way: $result")
            scanner.startScan(switchedOnFilters(), settings(ScanSettings.CALLBACK_TYPE_ALL_MATCHES), target())
        }
        scanner.stopScan(target(SENDING))
        val sending = scanner.startScan(wantsToSendFilters(), settings(ScanSettings.CALLBACK_TYPE_FIRST_MATCH or ScanSettings.CALLBACK_TYPE_MATCH_LOST), target(SENDING))
        if (sending != 0) Log.i(TAG, "Not watching for cameras that want to send: $sending")
    }

    fun stop() {
        scanner?.stopScan(target())
        scanner?.stopScan(target(SENDING))
        mutablePresent.value = emptySet()
    }

    private fun settings(type: Int) = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).setCallbackType(type).build()

    /** Android writes the results into it, so it has to be changeable. */
    private fun target(search: Int = 0) = PendingIntent.getBroadcast(
        context, search, Intent(context, CameraSeenReceiver::class.java).putExtra(EXTRA_SENDING, search == SENDING), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** Returns true if it was not there before. */
    fun note(id: String): Boolean = (id !in present.value).also { mutablePresent.update { it + id } }
    fun forget(id: String) = mutablePresent.update { it - id }

    companion object {
        private const val TAG = "CameraWatch"
        private const val SENDING = 1
        const val EXTRA_SENDING = "sending"
    }
}

/** Called by Android, also when the app was not running. */
class CameraSeenReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val results = IntentCompat.getParcelableArrayListExtra(intent, BluetoothLeScannerExtras.RESULTS, ScanResult::class.java).orEmpty()
        if (results.isEmpty()) return
        val isGone = intent.getIntExtra(BluetoothLeScannerExtras.TYPE, 0) == ScanSettings.CALLBACK_TYPE_MATCH_LOST
        val cameras = (context.applicationContext as CompanionApplication).cameras
        if (intent.getBooleanExtra(CameraWatch.EXTRA_SENDING, false)) {
            val finished = goAsync()::finish
            val id = results.first().device.address
            if (!isGone && results.any { it.isCameraWantingToSend }) cameras.background.onMayWantToSend(id, finished) else cameras.background.onWantsToSend(id, wantsToSend = false, finished)
            return
        }
        cameras.background.handle(
            seen = if (isGone) emptyList() else results.filter { it.isCameraSwitchedOn }.map { it.device.address }.distinct(),
            gone = if (isGone) results.map { it.device.address }.distinct() else emptyList(), finished = goAsync()::finish,
        )
    }
}

private object BluetoothLeScannerExtras {
    const val RESULTS = BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT
    const val TYPE = BluetoothLeScanner.EXTRA_CALLBACK_TYPE
}

/**
 * Android forgets the search after a restart, an update of the app, or when Bluetooth was off. Starting the app's
 * process is enough to begin again, because that is what the repository does first. Nothing in the message is used.
 */
class WakeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cameras = (context.applicationContext as CompanionApplication).cameras
        cameras.background.handle(emptyList(), emptyList(), isRestart = intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED, finished = goAsync()::finish)
    }
}

internal val Intent.isBluetoothOn get() = getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON
