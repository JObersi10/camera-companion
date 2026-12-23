package io.github.jobersi10.cameracompanion.sony

import android.bluetooth.BluetoothDevice
import android.content.Context
import io.github.jobersi10.cameracompanion.link.GattClient
import java.util.UUID

/** Camera control, and location. */
private val SONY_SERVICES = setOf(
    UUID.fromString("8000cc00-cc00-ffff-ffff-ffffffffffff"),
    UUID.fromString("8000dd00-dd00-ffff-ffff-ffffffffffff"),
)

internal fun sonyGatt(context: Context, device: BluetoothDevice) = GattClient(context, device, SONY_SERVICES)
