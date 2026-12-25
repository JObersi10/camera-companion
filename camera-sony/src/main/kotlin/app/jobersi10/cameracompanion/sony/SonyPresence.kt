package app.jobersi10.cameracompanion.sony

import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import app.jobersi10.cameracompanion.sony.protocol.SONY_COMPANY_ID
import app.jobersi10.cameracompanion.sony.protocol.parseAdvertisement
import app.jobersi10.cameracompanion.sony.protocol.switchedOnPatterns
import app.jobersi10.cameracompanion.sony.protocol.wantsToSendPatterns

/**
 * Match only cameras that are switched on. Cameras go on announcing themselves while they are off, so without this
 * the phone would wake up for every camera in a drawer. The Bluetooth chip checks it while the phone sleeps.
 */
fun switchedOnFilters(): List<ScanFilter> = switchedOnPatterns().map { (data, mask) -> ScanFilter.Builder().setManufacturerData(SONY_COMPANY_ID, data, mask).build() }

/** Match only cameras that could send photos which are chosen on them. */
fun wantsToSendFilters(): List<ScanFilter> = wantsToSendPatterns().map { (data, mask) -> ScanFilter.Builder().setManufacturerData(SONY_COMPANY_ID, data, mask).build() }

val ScanResult.isCameraWantingToSend: Boolean
    get() = scanRecord?.getManufacturerSpecificData(SONY_COMPANY_ID)?.let(::parseAdvertisement)?.wantsToSend == true

val ScanResult.isCameraSwitchedOn: Boolean
    get() = scanRecord?.getManufacturerSpecificData(SONY_COMPANY_ID)?.let(::parseAdvertisement)?.isPoweredOn == true
