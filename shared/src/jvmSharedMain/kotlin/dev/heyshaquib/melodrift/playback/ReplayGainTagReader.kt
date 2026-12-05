package dev.heyshaquib.melodrift.playback

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.log10

/**
 * Pure-Kotlin reader for loudness normalization and genre metadata embedded in
 * MP3 (ID3v2 TXXX/COMM/RVA2/TCON), FLAC/Ogg (Vorbis comments), and MP4/M4A
 * (`moov/udta/meta/ilst` atoms including `iTunNORM`, `REPLAYGAIN_*`, `©gen`).
 */
object ReplayGainTagReader {

    data class TagInfo(
        val replayGainTrackDb: Float? = null,
        val replayGainAlbumDb: Float? = null,
        val replayGainPeak: Float? = null,
        val r128TrackGainDb: Float? = null,
        val iTunNormDb: Float? = null,
        val estimatedLufs: Float? = null,
        val recommendedGainDb: Float? = null,
        val genre: String? = null,
        val bpm: Double? = null,
        val musicalKey: String? = null,
    )

    fun fromBytes(bytes: ByteArray): TagInfo? {
        if (bytes.size < 12) return null
        val raw = when {
            bytes.startsWith(FLAC_MAGIC) -> flac(bytes)
            bytes.startsWith(OGG_MAGIC) -> oggVorbisComment(bytes)
            bytes.isMp4() -> mp4(bytes)
            bytes.startsWith(ID3_MAGIC) -> id3(bytes)
            else -> null
        } ?: return null

        val lufs = when {
            raw.r128TrackGainDb != null -> EbuR128Loudness.R128_REFERENCE_LUFS - raw.r128TrackGainDb
            raw.replayGainTrackDb != null -> EbuR128Loudness.REPLAY_GAIN_REFERENCE_LUFS - raw.replayGainTrackDb
            raw.replayGainAlbumDb != null -> EbuR128Loudness.REPLAY_GAIN_REFERENCE_LUFS - raw.replayGainAlbumDb
            raw.iTunNormDb != null -> EbuR128Loudness.ITUNES_SOUNDCHECK_REFERENCE_LUFS - raw.iTunNormDb
            else -> null
        }
        val gain = lufs?.let { EbuR128Loudness.computeSafeGainDb(it, raw.replayGainPeak) }
        return raw.copy(
            estimatedLufs = lufs,
            recommendedGainDb = gain,
        )
    }

    internal fun parseDbValue(raw: String?): Float? {
        val token = raw?.trim()
            ?.substringBefore(' ')
            ?.trim()
            ?.replace(',', '.')
            ?: return null
        return token.toFloatOrNull()?.takeIf { it.isFinite() && it in -60f..60f }
    }

    internal fun parsePeakValue(raw: String?): Float? =
        raw?.trim()?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f && it <= 10f }

    /** Q7.8 fixed point used by RFC 7845 `R128_TRACK_GAIN` / `R128_ALBUM_GAIN`. */
    internal fun parseR128Value(raw: String?): Float? {
        val text = raw?.trim() ?: return null
        text.toIntOrNull()?.let { q78 ->
            return (q78 / 256.0f).takeIf { it in -60f..60f }
        }
        return parseDbValue(text)
    }

    /**
     * Apple SoundCheck (`iTunNORM`): whitespace-separated hex integers, where
     * values 0 and 1 (and optionally 2 and 3) encode linear power scaling around 1000.
     */
    internal fun parseITunNormDb(raw: String?): Float? {
        val tokens = raw?.trim()?.split(Regex("\\s+"))?.filter { it.isNotEmpty() } ?: return null
        if (tokens.size < 2) return null
        val values = tokens.take(4).mapNotNull { it.toLongOrNull(16) }.filter { it > 0L }
        if (values.isEmpty()) return null
        // Take the louder channel (larger SoundCheck unit -> stronger attenuation -> lower dB)
        val unit = values.take(2).maxOrNull() ?: values.first()
        val db = (-10.0 * log10(unit.toDouble() / 1000.0)).toFloat()
        return db.takeIf { it.isFinite() && it in -40f..30f }
    }

    private fun MutableMap<String, String>.applyComment(nameRaw: String, valueRaw: String, out: Accumulator) {
        val name = nameRaw.trim().uppercase(Locale.ROOT)
        val value = valueRaw.trim()
        if (value.isEmpty()) return
        when (name) {
            "REPLAYGAIN_TRACK_GAIN" -> out.rgTrack = parseDbValue(value) ?: out.rgTrack
            "REPLAYGAIN_ALBUM_GAIN" -> out.rgAlbum = parseDbValue(value) ?: out.rgAlbum
            "REPLAYGAIN_TRACK_PEAK" -> out.rgPeak = parsePeakValue(value) ?: out.rgPeak
            "R128_TRACK_GAIN" -> out.r128Track = parseR128Value(value) ?: out.r128Track
            "ITUNNORM" -> out.iTunNorm = parseITunNormDb(value) ?: out.iTunNorm
            "GENRE" -> if (out.genre == null) out.genre = cleanGenre(value)
            "BPM", "TBPM", "TEMPO" -> if (out.bpm == null) out.bpm = parseBpm(value)
            "INITIALKEY", "TKEY", "KEY" -> if (out.musicalKey == null) out.musicalKey = cleanKey(value)
        }
    }

    private class Accumulator(
        var rgTrack: Float? = null,
        var rgAlbum: Float? = null,
        var rgPeak: Float? = null,
        var r128Track: Float? = null,
        var iTunNorm: Float? = null,
        var genre: String? = null,
        var bpm: Double? = null,
        var musicalKey: String? = null,
    ) {
        fun build(): TagInfo? {
            if (rgTrack == null && rgAlbum == null && rgPeak == null &&
                r128Track == null && iTunNorm == null && genre == null &&
                bpm == null && musicalKey == null
            ) {
                return null
            }
            return TagInfo(
                replayGainTrackDb = rgTrack,
                replayGainAlbumDb = rgAlbum,
                replayGainPeak = rgPeak,
                r128TrackGainDb = r128Track,
                iTunNormDb = iTunNorm,
                genre = genre,
                bpm = bpm,
                musicalKey = musicalKey,
            )
        }
    }

    // ---- FLAC --------------------------------------------------------------

    private fun flac(bytes: ByteArray): TagInfo? {
        var pos = FLAC_MAGIC.size
        while (pos + 4 <= bytes.size) {
            val flags = bytes[pos].toInt() and 0xFF
            val length = ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            val start = pos + 4
            if (start + length > bytes.size) return null
            if (flags and 0x7F == 4) {
                return parseVorbisCommentBlock(bytes, start, start + length)
            }
            if (flags and 0x80 != 0) return null
            pos = start + length
        }
        return null
    }

    // ---- Ogg Vorbis / Opus -------------------------------------------------

    private fun oggVorbisComment(bytes: ByteArray): TagInfo? {
        val vorbisMarker = "\u0003vorbis".toByteArray(Charsets.ISO_8859_1)
        val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
        val atVorbis = bytes.indexOf(vorbisMarker, 0, bytes.size)?.let { it + vorbisMarker.size }
        val atOpus = bytes.indexOf(opusMarker, 0, bytes.size)?.let { it + opusMarker.size }
        val start = atVorbis ?: atOpus ?: return null
        return parseVorbisCommentBlock(bytes, start, bytes.size)
    }

    private fun parseVorbisCommentBlock(bytes: ByteArray, start: Int, end: Int): TagInfo? {
        var pos = start
        fun u32(): Int? {
            if (pos + 4 > end) return null
            val v = (bytes[pos].toInt() and 0xFF) or
                ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 3].toInt() and 0xFF) shl 24)
            pos += 4
            return v
        }
        val vendorLen = u32() ?: return null
        if (vendorLen < 0 || pos + vendorLen > end) return null
        pos += vendorLen
        val count = u32() ?: return null
        val acc = Accumulator()
        val dummy = mutableMapOf<String, String>()
        repeat(count.coerceAtMost(4_096)) {
            val len = u32() ?: return acc.build()
            if (len < 0 || pos + len > end) return acc.build()
            val entry = String(bytes, pos, len, Charsets.UTF_8)
            pos += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                dummy.applyComment(entry.substring(0, eq), entry.substring(eq + 1), acc)
            }
        }
        return acc.build()
    }

    // ---- MP4 / M4A ---------------------------------------------------------

    private fun mp4(bytes: ByteArray): TagInfo? {
        val moov = findBox(bytes, 0, bytes.size, "moov") ?: return null
        val udta = findBox(bytes, moov.first + 8, moov.last + 1, "udta") ?: return null
        val meta = findBox(bytes, udta.first + 8, udta.last + 1, "meta") ?: return null
        val metaContent = meta.first + 12 // version+flags (4 bytes)
        if (metaContent > meta.last + 1) return null
        val ilst = findBox(bytes, metaContent, meta.last + 1, "ilst") ?: return null

        val acc = Accumulator()
        val dummy = mutableMapOf<String, String>()
        var pos = ilst.first + 8
        val end = ilst.last + 1
        while (pos + 8 <= end) {
            val boxRange = readBoxRange(bytes, pos, end) ?: break
            val headerLen = if (readU32(bytes, pos) == 1L) 16 else 8
            val typeBytes = bytes.copyOfRange(pos + 4, pos + 8)
            val contentStart = boxRange.first + headerLen
            val contentEnd = boxRange.last + 1
            if (typeBytes.contentEquals(ATOM_DASH)) {
                val nameBox = findBox(bytes, contentStart, contentEnd, "name")
                val dataBox = findBox(bytes, contentStart, contentEnd, "data")
                if (nameBox != null && dataBox != null) {
                    val keyName = readAtomText(bytes, nameBox.first + 12, nameBox.last + 1)
                    val value = readDataAtomText(bytes, dataBox.first, dataBox.last + 1)
                    if (!keyName.isNullOrBlank() && !value.isNullOrBlank()) {
                        dummy.applyComment(keyName, value, acc)
                    }
                }
            } else if (typeBytes.contentEquals(ATOM_GENRE)) {
                findBox(bytes, contentStart, contentEnd, "data")?.let { dataBox ->
                    val g = readDataAtomText(bytes, dataBox.first, dataBox.last + 1)
                    if (!g.isNullOrBlank() && acc.genre == null) acc.genre = cleanGenre(g)
                }
            }
            pos = contentEnd
        }
        return acc.build()
    }

    private fun readAtomText(bytes: ByteArray, start: Int, end: Int): String? {
        if (start >= end) return null
        return String(bytes, start, end - start, Charsets.UTF_8).trimEnd('\u0000').trim()
    }

    private fun readDataAtomText(bytes: ByteArray, dataStart: Int, dataEnd: Int): String? {
        if (dataStart + 16 > dataEnd) return null
        val type = readU32(bytes, dataStart + 8).toInt()
        if (type != 1 && type != 0) return null
        return String(bytes, dataStart + 16, dataEnd - (dataStart + 16), Charsets.UTF_8)
            .trimEnd('\u0000')
            .trim()
    }

    private fun findBox(bytes: ByteArray, from: Int, endExclusive: Int, type: String): IntRange? {
        var pos = from
        val needle = type.toByteArray(Charsets.ISO_8859_1)
        while (pos + 8 <= endExclusive) {
            val range = readBoxRange(bytes, pos, endExclusive) ?: return null
            if (bytes[pos + 4] == needle[0] &&
                bytes[pos + 5] == needle[1] &&
                bytes[pos + 6] == needle[2] &&
                bytes[pos + 7] == needle[3]
            ) {
                return range
            }
            pos = range.last + 1
        }
        return null
    }

    private fun readBoxRange(bytes: ByteArray, pos: Int, endExclusive: Int): IntRange? {
        if (pos + 8 > endExclusive) return null
        val declared = readU32(bytes, pos)
        val size = when (declared) {
            1L -> if (pos + 16 <= endExclusive) readU64(bytes, pos + 8) else return null
            0L -> (endExclusive - pos).toLong()
            else -> declared
        }
        if (size < 8 || size > Int.MAX_VALUE) return null
        val boxEnd = (pos + size).toInt().coerceAtMost(endExclusive)
        return pos until boxEnd
    }

    // ---- ID3v2 (MP3) -------------------------------------------------------

    private fun id3(head: ByteArray): TagInfo? {
        if (head.size < 10) return null
        val major = head[3].toInt() and 0xFF
        if (major !in 2..4) return null
        val flags = head[5].toInt() and 0xFF
        val tagEnd = minOf(head.size, 10 + syncsafe(head, 6))
        val bytes = if (flags and 0x80 != 0 && major < 4) {
            deUnsync(head, 10, tagEnd)
        } else {
            head.copyOfRange(10, tagEnd)
        }
        var at = 0
        if (flags and 0x40 != 0 && major >= 3 && bytes.size >= 4) {
            at += if (major == 4) syncsafe(bytes, 0) else readU32(bytes, 0).toInt() + 4
        }
        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10

        val acc = Accumulator()
        val dummy = mutableMapOf<String, String>()
        while (at in 0..bytes.size - headerLength) {
            if (bytes[at] == 0.toByte()) break
            val id = String(bytes, at, idLength, Charsets.ISO_8859_1)
            val size = when (major) {
                2 -> ((bytes[at + 3].toInt() and 0xFF) shl 16) or
                    ((bytes[at + 4].toInt() and 0xFF) shl 8) or
                    (bytes[at + 5].toInt() and 0xFF)
                4 -> syncsafe(bytes, at + 4)
                else -> readU32(bytes, at + 4).toInt()
            }
            val body = at + headerLength
            if (size <= 0 || body + size > bytes.size) break
            val frameEnd = body + size
            when (id) {
                "TXXX", "TXX" -> parseId3Pair(bytes, body, frameEnd)?.let { (k, v) ->
                    dummy.applyComment(k, v, acc)
                }
                "COMM", "COM" -> parseId3Comment(bytes, body, frameEnd)?.let { (desc, value) ->
                    if (desc.equals("iTunNORM", ignoreCase = true)) {
                        dummy.applyComment("ITUNNORM", value, acc)
                    }
                }
                "RVA2" -> parseRva2(bytes, body, frameEnd)?.let { gainDb ->
                    if (acc.rgTrack == null) acc.rgTrack = gainDb
                }
                "TCON", "TCO" -> if (acc.genre == null) {
                    parseId3Text(bytes, body, frameEnd)?.let { rawGenre ->
                        acc.genre = cleanGenre(rawGenre)
                    }
                }
                "TBPM", "TBP" -> if (acc.bpm == null) {
                    parseId3Text(bytes, body, frameEnd)?.let { rawBpm ->
                        acc.bpm = parseBpm(rawBpm)
                    }
                }
                "TKEY", "TKE" -> if (acc.musicalKey == null) {
                    parseId3Text(bytes, body, frameEnd)?.let { rawKey ->
                        acc.musicalKey = cleanKey(rawKey)
                    }
                }
            }
            at = frameEnd
        }
        return acc.build()
    }

    private fun id3Charset(encoding: Int) = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> null
    }

    private fun parseId3Text(bytes: ByteArray, from: Int, until: Int): String? {
        if (until - from < 2) return null
        val charset = id3Charset(bytes[from].toInt() and 0xFF) ?: return null
        return String(bytes, from + 1, until - (from + 1), charset)
            .trimEnd('\u0000')
            .takeIf { it.isNotBlank() }
    }

    private fun parseId3Pair(bytes: ByteArray, from: Int, until: Int): Pair<String, String>? {
        if (until - from < 3) return null
        val enc = bytes[from].toInt() and 0xFF
        val charset = id3Charset(enc) ?: return null
        val wide = enc == 1 || enc == 2
        val sep = findTerminator(bytes, from + 1, until, wide) ?: return null
        val key = String(bytes, from + 1, sep.first - (from + 1), charset).trimEnd('\u0000')
        val valueStart = sep.second
        if (valueStart >= until) return null
        val value = String(bytes, valueStart, until - valueStart, charset).trimEnd('\u0000')
        return key to value
    }

    private fun parseId3Comment(bytes: ByteArray, from: Int, until: Int): Pair<String, String>? {
        if (until - from < 5) return null
        val enc = bytes[from].toInt() and 0xFF
        val charset = id3Charset(enc) ?: return null
        val wide = enc == 1 || enc == 2
        val descStart = from + 4 // encoding(1) + lang(3)
        val sep = findTerminator(bytes, descStart, until, wide) ?: return null
        val desc = String(bytes, descStart, sep.first - descStart, charset).trimEnd('\u0000')
        val valueStart = sep.second
        if (valueStart >= until) return null
        val value = String(bytes, valueStart, until - valueStart, charset).trimEnd('\u0000')
        return desc to value
    }

    private fun parseRva2(bytes: ByteArray, from: Int, until: Int): Float? {
        var pos = from
        while (pos < until && bytes[pos] != 0.toByte()) pos++
        pos++ // skip null-terminated identification
        while (pos + 4 <= until) {
            val channelType = bytes[pos].toInt() and 0xFF
            val rawGain = ((bytes[pos + 1].toInt() shl 8) or (bytes[pos + 2].toInt() and 0xFF)).toShort()
            val peakBits = bytes[pos + 3].toInt() and 0xFF
            val peakBytes = (peakBits + 7) / 8
            if (channelType == 1) {
                return (rawGain / 512.0f).takeIf { it in -60f..60f }
            }
            pos += 4 + peakBytes
        }
        return null
    }

    private fun findTerminator(bytes: ByteArray, from: Int, until: Int, wide: Boolean): Pair<Int, Int>? {
        var at = from
        if (wide) {
            while (at + 1 < until) {
                if (bytes[at] == 0.toByte() && bytes[at + 1] == 0.toByte()) {
                    return at to (at + 2)
                }
                at += 2
            }
        } else {
            while (at < until) {
                if (bytes[at] == 0.toByte()) {
                    return at to (at + 1)
                }
                at++
            }
        }
        return null
    }

    internal fun cleanGenre(raw: String): String? {
        val trimmed = raw.trim().trim('\u0000')
        if (trimmed.isEmpty()) return null
        val numericMatch = Regex("""^\((\d{1,3})\)(?:\s*(.*))?$""").matchEntire(trimmed)
        if (numericMatch != null) {
            val suffix = numericMatch.groupValues[2].trim()
            if (suffix.isNotEmpty()) return suffix
            val idx = numericMatch.groupValues[1].toIntOrNull()
            return idx?.let { ID3V1_GENRES.getOrNull(it) }
        }
        trimmed.toIntOrNull()?.let { idx ->
            return ID3V1_GENRES.getOrNull(idx)
        }
        return trimmed
    }

    internal fun parseBpm(raw: String?): Double? =
        raw?.trim()?.trim('\u0000')?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 20.0..400.0 }

    internal fun cleanKey(raw: String?): String? =
        raw?.trim()?.trim('\u0000')?.takeIf { it.isNotEmpty() && it.length <= 24 }

    private fun syncsafe(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0x7F) shl 21) or
            ((b[off + 1].toInt() and 0x7F) shl 14) or
            ((b[off + 2].toInt() and 0x7F) shl 7) or
            (b[off + 3].toInt() and 0x7F)

    private fun deUnsync(b: ByteArray, from: Int, until: Int): ByteArray {
        val out = ByteArrayOutputStream(until - from)
        var i = from
        while (i < until) {
            out.write(b[i].toInt())
            i += if (b[i] == 0xFF.toByte() && i + 1 < until && b[i + 1] == 0.toByte()) 2 else 1
        }
        return out.toByteArray()
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private fun ByteArray.isMp4(): Boolean =
        size > 12 && this[4] == 'f'.code.toByte() && this[5] == 't'.code.toByte() &&
            this[6] == 'y'.code.toByte() && this[7] == 'p'.code.toByte()

    private fun ByteArray.indexOf(needle: ByteArray, from: Int, until: Int): Int? {
        val last = minOf(until, size) - needle.size
        var i = from.coerceAtLeast(0)
        outer@ while (i <= last) {
            for (j in needle.indices) {
                if (this[i + j] != needle[j]) {
                    i++
                    continue@outer
                }
            }
            return i
        }
        return null
    }

    private fun readU32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)

    private fun readU64(b: ByteArray, off: Int): Long {
        var v = 0L
        for (i in 0 until 8) v = (v shl 8) or (b[off + i].toLong() and 0xFF)
        return v
    }

    private val FLAC_MAGIC = "fLaC".toByteArray(Charsets.US_ASCII)
    private val ID3_MAGIC = "ID3".toByteArray(Charsets.US_ASCII)
    private val OGG_MAGIC = "OggS".toByteArray(Charsets.US_ASCII)
    private val ATOM_DASH = "----".toByteArray(Charsets.ISO_8859_1)
    private val ATOM_GENRE = byteArrayOf(0xA9.toByte()) + "gen".toByteArray(Charsets.ISO_8859_1)

    private val ID3V1_GENRES = listOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop",
        "Jazz", "Metal", "New Age", "Oldies", "Other", "Pop", "R&B", "Rap",
        "Reggae", "Rock", "Techno", "Industrial", "Alternative", "Ska", "Death Metal", "Pranks",
        "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion", "Trance",
        "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
        "Alt. Rock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock",
        "Ethnic", "Gothic", "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream",
        "Southern Rock", "Comedy", "Cult", "Gangsta", "Top 40", "Christian Rap", "Pop/Funk", "Jungle",
        "Native American", "Cabaret", "New Wave", "Psychedelic", "Rave", "Showtunes", "Trailer", "Lo-Fi",
        "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock",
        "Folk", "Folk-Rock", "National Folk", "Swing", "Fast Fusion", "Bebop", "Latin", "Revival",
        "Celtic", "Bluegrass", "Avantgarde", "Gothic Rock", "Progressive Rock", "Psychedelic Rock",
        "Symphonic Rock", "Slow Rock", "Big Band", "Chorus", "Easy Listening", "Acoustic", "Humour",
        "Speech", "Chanson", "Opera", "Chamber Music", "Sonata", "Symphony", "Booty Bass", "Primus",
        "Porn Groove", "Satire", "Slow Jam", "Club", "Tango", "Samba", "Folklore", "Ballad",
        "Power Ballad", "Rhythmic Soul", "Freestyle", "Duet", "Punk Rock", "Drum Solo", "A Cappella",
        "Euro-House", "Dance Hall", "Goa", "Drum & Bass", "Club-House", "Hardcore", "Terror", "Indie",
        "BritPop", "Negerpunk", "Polsk Punk", "Beat", "Christian Gangsta Rap", "Heavy Metal", "Black Metal",
        "Crossover", "Contemporary Christian", "Christian Rock", "Merengue", "Salsa", "Thrash Metal",
        "Anime", "JPop", "Synthpop",
    )
}
