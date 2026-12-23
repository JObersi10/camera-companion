package io.github.jobersi10.cameracompanion.media

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * What newer Sony cameras hide in their notes: how often the shutter was released, and which lens was used. Where it
 * stands was found out by ExifTool, https://exiftool.org.
 */
internal class SonySecrets(val shutterCount: Int?, val lensId: Int?) {
    val lens: String? get() = lensId?.let(lenses::get)

    companion object {
        /** The notes stand near the beginning of every file. */
        const val HEAD = 1 shl 20

        /** These count at the same place. Of them, only the mechanical shutter counts. */
        private val COUNTS_AT_10 = Regex("ILCE-(6700|7CM2|7CR|1M2|7M5|7RM6)|ILME-FX2")
        private val COUNTS_AT_58 = Regex("ILCE-(6100A?|6300|6400A?|6500|6600|7C|7M3|7RM2|7RM3A?|7RM4A?|7SM2|9|9M2|1|7M4|7RM5|7SM3)|ZV-E10|ILME-FX3")
        private const val E_MOUNT = 2

        /** How the notes of cameras begin that keep the lens at this place. */
        private val NEWER_9405 = setOf(0x3a, 0xb3, 0x7e, 0x9a, 0x25, 0xe1, 0x76, 0x8b)

        fun read(file: InputStream): SonySecrets? {
            val head = ByteArray(HEAD)
            var size = 0
            while (size < HEAD) {
                val count = file.read(head, size, HEAD - size)
                if (count < 0) break
                size += count
            }
            return find(head.copyOf(size))
        }

        fun find(head: ByteArray): SonySecrets? = starts(head).firstNotNullOfOrNull { start ->
            try {
                Tiff(head, start).secrets()
            } catch (_: IndexOutOfBoundsException) {
                null
            }
        }

        /** RAW files begin with it. In JPEG and HIF, it follows the word Exif. */
        private fun starts(head: ByteArray): List<Int> {
            fun isTiff(at: Int) = at + 8 < head.size && (head[at] == 'I'.code.toByte() && head[at + 1] == 'I'.code.toByte() && head[at + 2] == 42.toByte() || head[at] == 'M'.code.toByte() && head[at + 1] == 'M'.code.toByte() && head[at + 3] == 42.toByte())
            if (isTiff(0)) return listOf(0)
            val word = byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0)
            return (0 until head.size - 14).filter { at -> word.indices.all { head[at + it] == word[it] } && isTiff(at + 6) }.map { it + 6 }
        }

        /** Every byte was replaced by the last part of its cube. The few that share one do not matter here. */
        private val plain = IntArray(256) { it }.also { table -> for (byte in 248 downTo 0) table[byte * byte * byte % 249] = byte }
        fun decipher(bytes: ByteArray): IntArray = IntArray(bytes.size) { plain[bytes[it].toInt() and 0xff] }

        private val lenses: Map<Int, String> by lazy {
            SonySecrets::class.java.getResourceAsStream("/sony-lenses.txt")?.bufferedReader()?.useLines { lines ->
                lines.filterNot { it.startsWith("#") }.associate { it.substringBefore(' ').toInt() to it.substringAfter(' ') }
            }.orEmpty()
        }
    }

    private class Tiff(private val bytes: ByteArray, private val start: Int) {
        private val data = ByteBuffer.wrap(bytes).order(if (bytes[start] == 'I'.code.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)

        private class Entry(val count: Int, val place: Int, val value: Int)

        private fun entry(list: Int, wanted: Int): Entry? {
            val count = data.getShort(list).toInt() and 0xffff
            return (0 until count).map { list + 2 + it * 12 }.firstOrNull { data.getShort(it).toInt() and 0xffff == wanted }
                ?.let { Entry(data.getInt(it + 4), it + 8, data.getInt(it + 8)) }
        }

        private fun content(entry: Entry): ByteArray {
            val from = if (entry.count <= 4) entry.place else start + entry.value
            if (entry.count < 0 || from < 0 || from + entry.count > bytes.size) throw IndexOutOfBoundsException()
            return bytes.copyOfRange(from, from + entry.count)
        }

        fun secrets(): SonySecrets? {
            val first = start + data.getInt(start + 4)
            val model = entry(first, 0x110)?.let(::content)?.toString(Charsets.US_ASCII)?.trim(' ', '\u0000') ?: return null
            val exif = start + (entry(first, 0x8769) ?: return null).value
            val note = entry(exif, 0x927c) ?: return null
            // The words "SONY DSC " and some zeros stand in front of the list. Older cameras leave them out.
            val list = start + note.value + if (bytes[start + note.value] == 'S'.code.toByte()) 12 else 0
            val shutter = entry(list, 0x9050)?.let { decipher(content(it)) }?.let { plain ->
                val at = if (COUNTS_AT_10.matches(model)) 10 else if (COUNTS_AT_58.matches(model)) 58 else return@let null
                if (plain.size < at + 4) null else plain[at] or (plain[at + 1] shl 8) or (plain[at + 2] shl 16)
            }
            val lens = entry(list, 0x9416)?.let { decipher(content(it)) }?.takeIf { it.size > 0x4c && it[0x4a] == E_MOUNT }?.let { it[0x4b] or (it[0x4c] shl 8) }
                ?: entry(list, 0x9405)?.let(::content)?.takeIf { it.isNotEmpty() && it[0].toInt() and 0xff in NEWER_9405 }?.let(::decipher)?.takeIf { it.size > 0x61 && it[0x5e] == E_MOUNT }?.let { it[0x60] or (it[0x61] shl 8) }
            return SonySecrets(shutter?.takeIf { it in 1..5_000_000 }, lens?.takeIf { it > 0 })
        }
    }
}
