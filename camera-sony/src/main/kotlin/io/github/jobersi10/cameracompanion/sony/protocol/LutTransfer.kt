package io.github.jobersi10.cameracompanion.sony.protocol

import io.github.jobersi10.cameracompanion.core.LutSlot
import io.github.jobersi10.cameracompanion.core.LutStatus

internal const val CUBE_FILE = 0x20001
internal const val LUT_IMPORT = 0x20000
internal const val ALL_NAMES = 0
internal const val LUT_NAMES = 3
internal const val CREATIVE_LOOK_NAMES = 19
internal const val USER_SLOTS = 16

/** Where the name and the file start and how long they are, followed by both. */
internal fun lutUpload(version: Int, fileName: String, content: ByteArray): ByteArray {
    val name = fileName.encodeToByteArray()
    return littleEndian(LUT_HEADER + name.size + content.size) {
        putInt(version)
        putInt(LUT_HEADER)
        putInt(name.size)
        putInt(LUT_HEADER + name.size)
        putInt(content.size)
        put(name)
        put(content)
    }
}

internal fun lutDestination(version: Int, index: Int) = littleEndian(6) {
    putInt(version)
    putShort(index.toShort())
}

/** Names that the camera shows for the values of a property. The reply holds several lists, told apart by [type]. */
internal fun parseDisplayNames(data: ByteArray, type: Int): Map<Long, String> = parse(data) {
    val start = getInt()
    checkProtocol(start in 0..data.size)
    position(start)
    val lists = uint16()
    skip(2)
    repeat(lists) {
        val listType = getInt()
        val size = 1 shl ((uint16().also { checkProtocol(it in 1..8) } - 1) / 2)
        val names = List(uint16()) {
            var value = 0L
            repeat(size) { value = value or (uint8().toLong() shl (8 * it)) }
            val text = ByteArray(uint16().also { checkProtocol(it <= remaining()) })
            get(text)
            value to text.decodeToString().trimEnd('\u0000')
        }
        if (listType == type) return@parse names.toMap()
    }
    emptyMap()
}

/** The high byte of a look's value tells user slots from the camera's own looks. The low byte is its number. */
internal fun lutStatus(look: SonyProperty?, names: Map<Long, String>, canImport: Boolean): LutStatus? {
    if (look == null && !canImport) return null
    val known = (look?.options.orEmpty() + names.keys).distinct()
    val presets = known.filter { it shr 8 == 0L }
        .map { LutSlot((it and 0xff).toInt(), false, names[it], it.takeIf { value -> value in look?.options.orEmpty() }) }
    val users = known.filter { it shr 8 != 0L }.associateBy { (it and 0xff).toInt() }
    val userSlots = (if (canImport) 1..USER_SLOTS else users.keys.sorted()).map { index ->
        val value = users[index]
        LutSlot(index, true, value?.let(names::get)?.ifBlank { null }, value?.takeIf { it in look?.options.orEmpty() })
    }
    return LutStatus(presets + userSlots, look?.number, canImport, canSelect = look?.isWritable == true)
}

private const val LUT_HEADER = 20
