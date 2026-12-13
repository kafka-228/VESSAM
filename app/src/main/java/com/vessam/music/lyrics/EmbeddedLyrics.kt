package com.vessam.music.lyrics

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal const val LYRICS_FILE_LIMIT = 512 * 1024
private const val ID3_TAG_LIMIT = 4 * 1024 * 1024

internal fun InputStream.readBounded(limit: Int): ByteArray? {
    val buffer = ByteArray(limit + 1)
    val size = readInto(buffer)
    return if (size <= limit) buffer.copyOf(size) else null
}

private fun InputStream.readInto(buffer: ByteArray): Int {
    var position = 0
    while (position < buffer.size) {
        val count = read(buffer, position, buffer.size - position)
        if (count <= 0) break
        position += count
    }
    return position
}

internal fun decodeLyricText(bytes: ByteArray): String? {
    val isUtf16 = bytes.size >= 2 && ((bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte()) ||
        (bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte()))
    val text = try {
        val charset = if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8
        charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        return null
    }
    return text.takeUnless { value -> value.any { it.isISOControl() && it !in "\r\n\t" } }
}

/** Reads uncompressed, unencrypted ID3v2.3/2.4 USLT frames. */
internal fun readEmbeddedLyrics(input: InputStream): Lyrics? {
    val header = ByteArray(10)
    if (input.readInto(header) != header.size || header.decodeToString(0, 3) != "ID3") return null
    val version = header[3].toInt()
    val flags = header[5].toInt()
    if (version !in 3..4 || flags and 0x80 != 0) return null
    val size = header.numberAt(6, syncSafe = true)
    if (size !in 10..ID3_TAG_LIMIT) return null
    val tag = ByteArray(size)
    if (input.readInto(tag) != size) return null
    var index = 0
    if (flags and 0x40 != 0) {
        val extended = tag.numberAt(0, syncSafe = version == 4)
        if (extended !in 4..size) return null
        index = extended + if (version == 3) 4 else 0
    }
    while (index <= tag.size - 10) {
        val length = tag.numberAt(index + 4, syncSafe = version == 4)
        val start = index + 10
        if (length <= 0 || length > tag.size - start) return null
        val end = start + length
        if (tag.decodeToString(index, index + 4) == "USLT" && tag[index + 9] == 0.toByte() &&
            length in 5..LYRICS_FILE_LIMIT) {
            val value = decodeUslt(tag, start, end)?.let(::parseLyrics)
            if (value != null) return value
        }
        index = end
    }
    return null
}

private fun ByteArray.numberAt(index: Int, syncSafe: Boolean): Int {
    var result = 0L
    for (position in index until index + 4) {
        val byte = this[position].toInt() and 0xff
        if (syncSafe && byte > 0x7f) return -1
        result = (result shl if (syncSafe) 7 else 8) or byte.toLong()
    }
    return if (result <= Int.MAX_VALUE) result.toInt() else -1
}

private fun decodeUslt(tag: ByteArray, start: Int, end: Int): String? {
    val encoding = tag[start].toInt()
    val description = start + 4
    val width = if (encoding in 1..2) 2 else 1
    val charset = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> if (end - description >= 2 && tag[description] == 0xff.toByte() &&
            tag[description + 1] == 0xfe.toByte()) Charsets.UTF_16LE else Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> return null
    }
    var cursor = description
    while (cursor <= end - width) {
        if (tag[cursor] == 0.toByte() && (width == 1 || tag[cursor + 1] == 0.toByte())) {
            return String(tag, cursor + width, end - cursor - width, charset)
                .removePrefix("\uFEFF").trimEnd('\u0000')
        }
        cursor += width
    }
    return null
}
