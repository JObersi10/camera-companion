package app.jobersi10.cameracompanion

import app.jobersi10.cameracompanion.edit.Tone
import app.jobersi10.cameracompanion.edit.heavier
import app.jobersi10.cameracompanion.edit.presetsFrom
import app.jobersi10.cameracompanion.edit.Preset
import app.jobersi10.cameracompanion.edit.Curve
import app.jobersi10.cameracompanion.edit.lightroomPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The files here were written for this test. */
class LightroomPresetTest {
    private val xmp = """
        <x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF><rdf:Description rdf:about=""
           crs:PresetType="Normal" crs:Exposure2012="+1.00" crs:Contrast2012="-20" crs:Highlights2012="-100" crs:Shadows2012="+35"
           crs:Vibrance="+15" crs:HueAdjustmentOrange="-10" crs:SaturationAdjustmentBlue="-40" crs:PostCropVignetteAmount="-30"
           crs:SplitToningShadowHue="220" crs:SplitToningShadowSaturation="20" crs:GrainAmount="25" crs:ConvertToGrayscale="False">
          <crs:Name><rdf:Alt><rdf:li xml:lang="x-default">Salt &amp; Sea</rdf:li></rdf:Alt></crs:Name>
          <crs:ToneCurvePV2012><rdf:Seq><rdf:li>0, 20</rdf:li><rdf:li>128, 128</rdf:li><rdf:li>255, 240</rdf:li></rdf:Seq></crs:ToneCurvePV2012>
          <crs:ToneCurvePV2012Red><rdf:Seq><rdf:li>0, 0</rdf:li><rdf:li>255, 255</rdf:li></rdf:Seq></crs:ToneCurvePV2012Red>
          <crs:MaskGroupBasedCorrections><rdf:Seq><rdf:li crs:Exposure2012="-4.0" crs:Saturation="-100"/></rdf:Seq></crs:MaskGroupBasedCorrections>
        </rdf:Description></rdf:RDF></x:xmpmeta>"""

    @Test
    fun `a preset for Lightroom is read with its name, and without what belongs to a mask`() {
        val preset = lightroomPreset(xmp, "file")!!
        assertEquals("Salt & Sea", preset.name)
        val edits = preset.edits
        assertEquals(0.5f, edits.exposure, 0.001f)
        assertEquals(listOf(-0.2f, -1f, 0.35f, 0.15f, 0.3f, 0.25f, 0f), edits.run { listOf(contrast, highlights, shadows, vibrance, vignette, grain, saturation) })
        assertEquals(-0.1f, edits.mixer[1]!!.hue, 0.001f)
        assertEquals(-0.4f, edits.mixer[5]!!.saturation, 0.001f)
        assertEquals(Tone(220f, 0.14f).hue, edits.grade.shadows.hue)
        assertEquals(3, edits.curves.all.points.size)
        assertEquals(20 / 255f, edits.curves.all.points.first().second, 0.001f)
        assertTrue("a straight line is no curve", edits.curves.red.isStraight)
    }

    @Test
    fun `the older kind is read as well, and other files are none`() {
        val old = """s = { id = "1", internalName = "x", title = "Old film", type = "Develop", value = { settings = { Clarity2012 = 30, Saturation = -12, ToneCurvePV2012 = { 0, 10, 255, 255, }, ConvertToGrayscale = true, }, uuid = "2", }, version = 0, }"""
        val preset = lightroomPreset(old, "file")!!
        assertEquals("Old film", preset.name)
        assertEquals(0.3f, preset.edits.clarity, 0.001f)
        assertEquals(-1f, preset.edits.saturation)
        assertEquals(2, preset.edits.curves.all.points.size)
        assertNull(lightroomPreset("just a letter", "file"))
        assertNull(lightroomPreset("<x crs:Version=\"15.0\"/>", "file"))
    }

    @Test
    fun `sliders stay calm up to the middle and are strong at their end`() {
        assertEquals(0.3f, heavier(0.3f), 0f)
        assertEquals(-0.5f, heavier(-0.5f), 0f)
        assertEquals(1.6f, heavier(1f), 0.001f)
        assertEquals(-1.6f, heavier(-1f), 0.001f)
        assertEquals("no colour is no colour", -1f, PhotoEdits(saturation = -1f).heavier().saturation)
        assertTrue((0..99).all { heavier(it / 100f) < heavier((it + 1) / 100f) })
    }

    private val packet = """<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:Description crs:Contrast2012="+20" crs:Vibrance="+10"/></x:xmpmeta>"""

    @Test
    fun `presets are found in photos, in ZIP files and in those of other programs`() {
        val photo = byteArrayOf(0x49, 0x49, 0x2a, 0) + ByteArray(5_000) { (it * 31).toByte() } + packet.encodeToByteArray() + ByteArray(900)
        presetsFrom(photo, "Warm evening.dng").single().let { assertEquals("Warm evening", it.name); assertEquals(0.2f, it.edits.contrast, 0.001f) }
        val zip = java.io.ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use { file ->
                for ((name, content) in listOf("Pack/One.xmp" to packet, "Pack/Two.xmp" to packet, "Pack/Read me.txt" to "Thank you", "__MACOSX/._One.xmp" to "x")) {
                    file.putNextEntry(java.util.zip.ZipEntry(name))
                    file.write(content.encodeToByteArray())
                }
            }
        }.toByteArray()
        assertEquals(listOf("One", "Two"), presetsFrom(zip, "Pack.zip").map { it.name })
        assertEquals(emptyList<Preset>(), presetsFrom(zip.copyOf(60), "Broken.zip"))
        val style = """<?xml version="1.0"?><SL Engine="1200"><E K="Exposure" V="0.5" /><E K="Saturation" V="-30" /><E K="GradationCurve" V="0,0.1;0.5,0.6;1,1" /><E K="Name" V="Soft" /></SL>"""
        presetsFrom(style.encodeToByteArray(), "x.costyle").single().let {
            assertEquals("Soft", it.name)
            assertEquals(-0.3f, it.edits.saturation, 0.001f)
            assertEquals(listOf(0f to 0.1f, 0.5f to 0.6f, 1f to 1f), it.edits.curves.all.points)
        }
        // Version 4 with two curves: all colours are lifted in the middle, and red stays as it is.
        val curves = listOf(4, 2, 3, 0, 0, 153, 128, 255, 255, 2, 0, 0, 255, 255).flatMap { listOf((it shr 8).toByte(), it.toByte()) }.toByteArray()
        presetsFrom(curves, "Lift.acv").single().edits.curves.let { assertEquals(0.6f, it.all.points[1].second, 0.001f); assertEquals(Curve(), it.red) }
        assertEquals(emptyList<Preset>(), presetsFrom(byteArrayOf(0, 4, 0), "Short.acv"))
        assertEquals(emptyList<Preset>(), presetsFrom("nothing".encodeToByteArray(), "note.txt"))
    }
}
