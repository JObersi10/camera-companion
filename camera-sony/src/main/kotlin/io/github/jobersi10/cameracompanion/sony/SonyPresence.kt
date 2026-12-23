package io.github.jobersi10.cameracompanion.sony

import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import io.github.jobersi10.cameracompanion.sony.protocol.SONY_COMPANY_ID
import io.github.jobersi10.cameracompanion.sony.protocol.parseAdvertisement
import io.github.jobersi10.cameracompanion.sony.protocol.switchedOnPatterns
import io.github.jobersi10.cameracompanion.sony.protocol.wantsToSendPatterns

/**
 * Match only cameras that are switched on. Cameras go on announcing themselves while they are off, so without this
 * the phone would wake up for every camera in a drawer. The Bluetooth chip checks it while the phone sleeps.
 */
fun switchedOnFilters(): List<ScanFilter> = switchedOnPatterns().map { (data, mask) -> ScanFilter.Builder().setManufacturerData(SONY_COMPANY_ID, data, mask).build() }

/** Match only cameras on which photos were chosen to be sent. */
fun wantsToSendFilters(): List<ScanFilter> = wantsToSendPatterns().map { (data, mask) -> ScanFilter.Builder().setManufacturerData(SONY_COMPANY_ID, data, mask).build() }

val ScanResult.isCameraWantingToSend: Boolean
    get() = scanRecord?.getManufacturerSpecificData(SONY_COMPANY_ID)?.let(::parseAdvertisement)?.wantsToSend == true

val ScanResult.isCameraSwitchedOn: Boolean
    get() = scanRecord?.getManufacturerSpecificData(SONY_COMPANY_ID)?.let(::parseAdvertisement)?.isPoweredOn == true
