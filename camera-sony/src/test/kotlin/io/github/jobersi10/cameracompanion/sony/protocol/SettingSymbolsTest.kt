package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.OptionSymbol
import io.github.jobersi10.cameracompanion.core.SettingKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingSymbolsTest {
    private fun shown(kind: SettingKind, value: Long) =
        settingOption(kind, value, label(kind, value)!!).let { it.symbol to it.short }

    @Test
    fun `long names get a symbol and a short text`() {
        assertEquals(OptionSymbol.Burst to "Hi+", shown(SettingKind.DriveMode, 98320))
        assertEquals(OptionSymbol.Timer to "10 s", shown(SettingKind.DriveMode, 229380))
        assertEquals(OptionSymbol.Bracket to "5×0.3", shown(SettingKind.DriveMode, 296247))
        assertEquals(OptionSymbol.Movie to "M", shown(SettingKind.ExposureMode, 0x8053))
        assertEquals(OptionSymbol.SlowMotion to "Auto", shown(SettingKind.ExposureMode, 0x805d))
        assertEquals(null to "M", shown(SettingKind.ExposureMode, 1))
        assertEquals(null to "Auto+", shown(SettingKind.ExposureMode, 0x8001))
    }

    @Test
    fun `every white balance and drive mode has a symbol`() {
        val drives = listOf(1L, 98322, 98325, 65538, 98320, 229381, 229379, 229380, 295735, 295767, 295799)
        assertTrue(drives.all { shown(SettingKind.DriveMode, it).first != null })
        val whites = (0L..0x8100L).filter { label(SettingKind.WhiteBalance, it) != null }
        assertTrue(whites.size > 10 && whites.all { shown(SettingKind.WhiteBalance, it).first != null })
    }
}
