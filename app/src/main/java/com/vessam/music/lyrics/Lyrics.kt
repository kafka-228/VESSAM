package com.vessam.music.lyrics

internal data class LyricLine(val timeMs: Long?, val text: String)

internal data class Lyrics(val lines: List<LyricLine>, val fileOffsetMs: Long = 0) {
    val synchronized get() = lines.first().timeMs != null

    fun seekPosition(index: Int, delayMs: Int): Long {
        return (requireNotNull(lines[index].timeMs) - fileOffsetMs + delayMs).coerceAtLeast(0)
    }

    fun activeLine(positionMs: Long, delayMs: Int): Int {
        if (!synchronized) return -1
        val time = positionMs + fileOffsetMs - delayMs
        var low = 0
        var high = lines.size
        while (low < high) {
            val middle = (low + high) / 2
            if (requireNotNull(lines[middle].timeMs) <= time) low = middle + 1 else high = middle
        }
        return low - 1
    }
}

private val timestamp = Regex("""\[(\d{1,6}):([0-5]\d)(?:[.:](\d{1,3}))?]""")
private val metadata = Regex("""^\[([a-zA-Z]+)\s*:(.*)]$""")
private val wordTime = Regex("""<\d{1,6}:[0-5]\d(?:[.:]\d{1,3})?>""")

internal fun parseLyrics(text: String): Lyrics? {
    val timed = mutableListOf<LyricLine>()
    val plain = mutableListOf<LyricLine>()
    var offset = 0L
    for (rawLine in text.removePrefix("\uFEFF").lineSequence()) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        val header = metadata.matchEntire(line)
        if (header != null) {
            if (header.groupValues[1].equals("offset", ignoreCase = true)) {
                offset = header.groupValues[2].trim().toIntOrNull()?.toLong() ?: offset
            }
            continue
        }
        val firstTag = timed.size
        var start = 0
        while (true) {
            val tag = timestamp.matchAt(line, start) ?: break
            val (minutes, seconds, fraction) = tag.destructured
            val time = minutes.toLong() * 60000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
            timed += LyricLine(time, "")
            start = tag.range.last + 1
        }
        if (start == 0) {
            plain += LyricLine(null, line)
        } else {
            val lyric = wordTime.replace(line.substring(start), "").trim()
            for (index in firstTag until timed.size) {
                timed[index] = timed[index].copy(text = lyric)
            }
        }
    }
    return when {
        timed.any { it.text.isNotEmpty() } -> Lyrics(timed.sortedBy { it.timeMs }, offset)
        plain.isNotEmpty() -> Lyrics(plain)
        else -> null
    }
}
