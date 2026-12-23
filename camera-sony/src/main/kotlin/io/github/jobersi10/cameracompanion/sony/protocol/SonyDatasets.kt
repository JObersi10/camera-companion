package io.github.jobersi10.cameracompanion.sony.protocol

import java.io.IOException
import java.net.URI
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class ExtendedDeviceInfo(val properties: Set<Int>, val controls: Set<Int>)

internal class SonyProperty(
    val type: Int,
    val isEnabled: Boolean,
    val isWritable: Boolean,
    val number: Long?,
    val text: String?,
    val options: List<Long>,
) {
    /** Encodes [value] with the size this property uses, ready to send back to the camera. */
    fun encode(value: Long): ByteArray = ByteArray(scalarSize(type)) { index -> (value shr (8 * index)).toByte() }
}

internal inline fun <T> parse(data: ByteArray, block: ByteBuffer.() -> T): T = try {
    ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).block()
} catch (error: BufferUnderflowException) {
    throw IOException("Truncated camera data", error)
}

internal fun ByteBuffer.skip(count: Int) {
    if (count !in 0..remaining()) throw BufferUnderflowException()
    position(position() + count)
}

private fun ByteBuffer.codeSet(): Set<Int> {
    val count = getInt()
    checkProtocol(count in 0..remaining() / 2)
    return buildSet { repeat(count) { add(uint16()) } }
}

/** Reads the standard PTP DeviceInfo only as far as its operation list. */
internal fun parseSupportedOperations(data: ByteArray): Set<Int> = parse(data) {
    skip(8)
    skip(uint8() * 2)
    skip(2)
    codeSet()
}

/** The model behind the lists of the standard PTP DeviceInfo. Null when a camera leaves it out. */
internal fun parseModel(data: ByteArray): String? = try {
    parse(data) {
        skip(8)
        skip(uint8() * 2)
        skip(2)
        // Operations, events, properties and two lists of formats.
        repeat(5) { codeSet() }
        ptpString()
        ptpString().trim().takeIf { it.isNotEmpty() }
    }
} catch (_: IOException) {
    null
}

internal fun parseExtendedDeviceInfo(data: ByteArray): ExtendedDeviceInfo = parse(data) {
    skip(2)
    ExtendedDeviceInfo(properties = codeSet(), controls = codeSet())
}

/** Reads Sony's all-properties dataset. [controls] share the same list but carry no value. */
internal fun parseProperties(data: ByteArray, controls: Set<Int>): Map<Int, SonyProperty> = parse(data) {
    val count = getLong()
    checkProtocol(count in 0..4096)
    buildMap {
        repeat(count.toInt()) {
            val code = uint16()
            val type = uint16()
            val isSettable = uint8() == 1
            val availability = uint8()
            if (code in controls) {
                skip(4)
                checkProtocol(uint8() == 0)
                return@repeat
            }
            skipValue(type)
            val text = if (type == TYPE_STRING) ptpString() else null
            val number = if (type == TYPE_STRING) null else numberOrSkip(type)
            var options = emptyList<Long>()
            when (uint8()) {
                0 -> Unit
                1 -> options = steps(type, first = numberOrSkip(type), last = numberOrSkip(type), step = numberOrSkip(type))
                2 -> {
                    val settable = values(type)
                    // The second list is the one the camera accepts right now, when it sends one.
                    options = values(type).ifEmpty { settable }
                }

                else -> throw IOException("Unknown camera property form")
            }
            // Availability 1 means usable and 2 means visible but locked.
            put(code, SonyProperty(type, availability in 1..2, isSettable && availability == 1, number, text, options))
        }
    }
}

/** Turns a short range, such as colour temperature, into choices. Long or odd ranges are left out. */
private fun steps(type: Int, first: Long?, last: Long?, step: Long?): List<Long> {
    if (first == null || last == null || step == null || step <= 0) return emptyList()
    val bits = 8 * scalarSize(type)
    // Types with odd numbers have a sign, so -9 has to be counted up from, and sent back in its own size.
    fun signed(value: Long) = if (type % 2 == 1) value shl (64 - bits) shr (64 - bits) else value
    val range = signed(first)..signed(last)
    if (range.isEmpty() || (range.last - range.first) / step >= MAX_STEPS) return emptyList()
    return (range step step).map { if (bits == 64) it else it and ((1L shl bits) - 1) }
}

private fun ByteBuffer.values(type: Int): List<Long> = buildList {
    repeat(uint16()) { if (type == TYPE_STRING) skipValue(type) else numberOrSkip(type)?.let(::add) }
}

private const val MAX_STEPS = 200
private const val TYPE_STRING = 0xffff
private const val TYPE_ARRAY = 0x4000

private fun scalarSize(type: Int): Int {
    if (type !in 1..10) throw IOException("Unknown camera property type $type")
    return 1 shl ((type - 1) / 2)
}

private fun ByteBuffer.skipValue(type: Int) {
    when {
        type == TYPE_STRING -> skip(uint8() * 2)
        type in TYPE_ARRAY + 1..TYPE_ARRAY + 10 -> {
            val count = getInt()
            checkProtocol(count in 0..remaining())
            skip(count * scalarSize(type - TYPE_ARRAY))
        }

        else -> skip(scalarSize(type))
    }
}

private fun ByteBuffer.numberOrSkip(type: Int): Long? {
    val size = if (type in 1..10) scalarSize(type) else 0
    if (size !in 1..8) {
        skipValue(type)
        return null
    }
    var value = 0L
    repeat(size) { index -> value = value or (uint8().toLong() shl (8 * index)) }
    return value
}

private fun ByteBuffer.ptpString(): String {
    val count = uint8()
    return buildString { repeat(count) { append(getChar()) } }.trimEnd('\u0000')
}

internal fun xmlValue(xml: ByteArray, tag: String): String? =
    Regex("""<(?:[\w.-]+:)?$tag(?:\s[^<>]*)?>([^<]*)</""")
        .find(xml.decodeToString())?.groupValues?.get(1)?.trim()
        ?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&quot;", "\"")
        ?.replace("&apos;", "'")?.replace("&amp;", "&")
        ?.takeIf { it.isNotEmpty() }

/** The preview address comes from the camera, so it may only ever point back at the camera. */
internal fun isCameraUrl(url: String, cameraHost: String): Boolean = try {
    URI(url).let { it.scheme == "http" && it.host == cameraHost && it.userInfo == null }
} catch (_: java.net.URISyntaxException) {
    false
}
