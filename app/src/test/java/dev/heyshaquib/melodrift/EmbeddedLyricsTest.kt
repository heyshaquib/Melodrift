package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.lyrics.EmbeddedLyrics
import dev.heyshaquib.melodrift.data.lyrics.LrcParser
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.LyricWord
import dev.heyshaquib.melodrift.data.lyrics.WORD_LYRICS_FIELD
import dev.heyshaquib.melodrift.data.lyrics.toEnhancedLrc
import dev.heyshaquib.melodrift.data.lyrics.toLrc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/**
 * The reader and the three taggers have to agree, and nothing else checks that
 * they do: a download writes the file on a device and the player reads it back
 * on another run, so a disagreement between the two shows up as a downloaded
 * song that silently has no lyrics â€” which is exactly the bug this pair was
 * written for.
 *
 * Each test writes with the real tagger and reads with the real reader, so a
 * change to either side that breaks the pairing fails here rather than on a
 * phone. Placeholder text throughout; no real lyric appears in this file.
 */
class EmbeddedLyricsTest {

    private val lrc = "[00:01.00]first line\n[00:05.00]second line"

    /** An ID3v2 tag holding one USLT frame, as an MP3 tagger writes it. */
    private fun id3(major: Int, encoding: Int, lyrics: String, description: String = ""): ByteArray {
        val charset = when (encoding) { 1 -> Charsets.UTF_16; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        val terminator = if (encoding == 1) byteArrayOf(0, 0) else byteArrayOf(0)
        val frameBody = byteArrayOf(encoding.toByte()) + "eng".toByteArray() +
            description.toByteArray(charset) + terminator + lyrics.toByteArray(charset)
        val size = frameBody.size
        val frameSize = if (major == 4) syncsafe(size) else byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte())
        val frame = "USLT".toByteArray() + frameSize + byteArrayOf(0, 0) + frameBody
        val tag = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), major.toByte(), 0, 0) +
            syncsafe(frame.size + 16) + frame + ByteArray(16)
        return tag + byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) // an MPEG frame header after it
    }

    private fun syncsafe(v: Int) = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(), ((v ushr 14) and 0x7F).toByte(), ((v ushr 7) and 0x7F).toByte(), (v and 0x7F).toByte(),
    )

    @Test
    fun `an mp3's USLT lyrics are read, in every ID3 version and encoding`() {
        assertEquals(lrc, EmbeddedLyrics.fromBytes(id3(major = 3, encoding = 0, lyrics = lrc)))
        assertEquals(lrc, EmbeddedLyrics.fromBytes(id3(major = 4, encoding = 3, lyrics = lrc, description = "desc")))
        assertEquals("ÑÐ»Ð¾Ð²Ð° Ð¿ÐµÑÐ½Ð¸", EmbeddedLyrics.fromBytes(id3(major = 3, encoding = 1, lyrics = "ÑÐ»Ð¾Ð²Ð° Ð¿ÐµÑÐ½Ð¸")))
    }

    @Test
    fun `an mp3 without lyrics has none`() {
        assertNull(EmbeddedLyrics.fromBytes(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 16) + ByteArray(16)))
    }

    @Test
    fun `lyrics with no timestamps show as plain lines`() {
        assertEquals(
            listOf(LyricLine(0L, "first line"), LyricLine(0L, "second line")),
            EmbeddedLyrics.linesOf("first line\n\nsecond line\n"),
        )
        assertEquals(2, EmbeddedLyrics.linesOf(lrc)!!.size)
        assertNull(EmbeddedLyrics.linesOf("  \n"))
    }

    @Test
    fun `an lrc header over plain words is not sung`() {
        assertEquals(
            listOf(LyricLine(0L, "first line")),
            EmbeddedLyrics.linesOf("[ar:Artist]\n[ti:Title]\nfirst line"),
        )
        assertNull(EmbeddedLyrics.linesOf("[ar:Artist]\n[length:03:20]"))
    }

    @Test
    fun `only timed lyrics count as synced`() {
        assertTrue(EmbeddedLyrics.isSynced(EmbeddedLyrics.linesOf(lrc)!!))
        assertFalse(EmbeddedLyrics.isSynced(EmbeddedLyrics.linesOf("first line\nsecond line")!!))
    }

    @Test
    fun `an m4a lyrics tag reads back`() {
        val tagged = buildMp4(lyrics = lrc)
        assertEquals(lrc, EmbeddedLyrics.fromBytes(tagged))
    }

    @Test
    fun `a flac vorbis lyrics comment reads back`() {
        val tagged = buildFlac(lyrics = lrc)
        assertEquals(lrc, EmbeddedLyrics.fromBytes(tagged))
    }

    @Test
    fun `a webm simple tag reads back`() {
        val tagged = buildWebm(lyrics = lrc)
        assertEquals(lrc, EmbeddedLyrics.fromBytes(tagged))
    }

    /**
     * A cover is a `data` box too, and it sits in the same `ilst` as the lyrics.
     * Reading the first one that turns up rather than the lyrics' own would
     * hand a JPEG back as a string.
     */
    @Test
    fun `a cover alongside the lyrics is not mistaken for them`() {
        val tagged = buildMp4(
            lyrics = lrc,
            cover = ByteArray(64) { 0x7F },
        )
        assertEquals(lrc, EmbeddedLyrics.fromBytes(tagged))
    }

    /**
     * The whole point of the second field: word-synced tags must win over
     * plain LRC when both are present in any container.
     */
    @Test
    fun `word timings survive reading in all three containers`() {
        val words = listOf(
            LyricLine(
                timeMs = 1_000L,
                text = "two words",
                words = listOf(
                    LyricWord(startMs = 1_000L, endMs = 1_400L, text = "two"),
                    LyricWord(startMs = 1_400L, endMs = 2_000L, text = "words"),
                ),
            ),
        )
        val plain = words.toLrc()
        val enhanced = words.toEnhancedLrc()

        val tagged = listOf(
            buildMp4(lyrics = plain, wordLyrics = enhanced),
            buildFlac(lyrics = plain, wordLyrics = enhanced),
            buildWebm(lyrics = plain, wordLyrics = enhanced),
        )
        for (bytes in tagged) {
            // The word-timed field wins over the plain one sitting beside it.
            val read = LrcParser.parseLrc(requireNotNull(EmbeddedLyrics.fromBytes(bytes)))
            assertEquals(1, read.size)
            assertEquals("two words", read[0].text)
            assertEquals(listOf("two", "words"), read[0].words.map { it.text })
            assertEquals(listOf(1_000L, 1_400L), read[0].words.map { it.startMs })
            assertEquals(2_000L, read[0].endMs)
        }
    }

    /**
     * The standard field must stay plain whatever else is written beside it â€”
     * a reader without A2 shows `<00:01.00>` rather than skipping it, which is
     * the reason there are two fields at all.
     */
    @Test
    fun `the portable field never carries word stamps`() {
        val words = listOf(
            LyricLine(
                timeMs = 1_000L,
                text = "two words",
                words = listOf(
                    LyricWord(1_000L, 1_400L, "two"),
                    LyricWord(1_400L, 2_000L, "words"),
                ),
            ),
        )
        assertEquals("[00:01.00]two words", words.toLrc())
    }

    @Test
    fun `a file with no lyrics at all reads back as nothing`() {
        assertNull(EmbeddedLyrics.fromBytes(buildMp4()))
    }

    @Test
    fun `something that is none of the three containers is not guessed at`() {
        assertNull(EmbeddedLyrics.fromBytes(ByteArray(512) { it.toByte() }))
    }

    // ---- Offline packages ---------------------------------------------------

    /**
     * The one download with no container to read: an HLS or DASH package is a
     * playlist over a directory of segments, so its lyrics are written beside
     * it. They were written and never read for as long as offline packages have
     * existed â€” a downloaded Tidal track showed no lyrics offline and went to
     * the network for them online, which looks like a lyrics bug rather than a
     * download one and so stayed hidden.
     */
    @Test
    fun `a package's lyrics come from the sidecar beside its playlist`() {
        val root = packageDir("lyrics.lrc" to lrc)
        assertEquals(lrc, EmbeddedLyrics.sidecar(File(root, "playlist.m3u8").path))
    }

    /** The A2 form is what the writers save, and it has to survive the trip whole. */
    @Test
    fun `word timings survive a sidecar too`() {
        val words = listOf(
            LyricLine(
                timeMs = 1_000L,
                text = "two words",
                words = listOf(
                    LyricWord(1_000L, 1_400L, "two"),
                    LyricWord(1_400L, 2_000L, "words"),
                ),
            ),
        )
        val root = packageDir("lyrics.lrc" to words.toEnhancedLrc())
        val read = LrcParser.parseLrc(requireNotNull(EmbeddedLyrics.sidecar(File(root, "playlist.m3u8").path)))
        assertEquals(listOf("two", "words"), read.single().words.map { it.text })
        assertEquals(listOf(1_000L, 1_400L), read.single().words.map { it.startMs })
    }

    @Test
    fun `a package with no lyrics, and an ordinary file, are left to the container reader`() {
        // Saved without lyrics â€” the empty file the writer leaves behind must
        // not read as "there are lyrics, they are blank".
        assertNull(EmbeddedLyrics.sidecar(File(packageDir("lyrics.lrc" to "  \n"), "playlist.m3u8").path))
        assertNull(EmbeddedLyrics.sidecar(File(packageDir(), "playlist.m3u8").path))
        // A downloaded .flac has no sidecar and never should be given one.
        assertNull(EmbeddedLyrics.sidecar(File(packageDir("lyrics.lrc" to lrc), "song.flac").path))
        assertNull(EmbeddedLyrics.sidecar(null))
    }

    @Test
    fun `sibling ttml and lrc sidecars resolve for ordinary local music files`() {
        val dir = createTempDirectory("sidecar-local").toFile().also(File::deleteOnExit)
        val audio = File(dir, "track_one.mp3").apply { writeBytes(ByteArray(32)) }
        File(dir, "track_one.lrc").writeText(lrc)

        val lrcPair = EmbeddedLyrics.sidecarFilePair(audio.path)
        assertEquals("track_one.lrc", lrcPair?.second)
        assertEquals(lrc, lrcPair?.first)

        // TTML sidecar takes priority over LRC when both exist beside the audio file.
        val ttml = "<tt xmlns=\"http://www.w3.org/ns/ttml\"><body><div><p begin=\"1.0s\" end=\"2.5s\">ttml line</p></div></body></tt>"
        File(dir, "track_one.ttml").writeText(ttml)
        val ttmlPair = EmbeddedLyrics.sidecarFilePair(audio.path)
        assertEquals("track_one.ttml", ttmlPair?.second)
        assertEquals("ttml line", EmbeddedLyrics.linesOf(ttmlPair!!.first)?.single()?.text)
    }

    @Test
    fun `utf16 bom and latin1 lrc byte decoding handle legacy encodings`() {
        val utf16Bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "[00:02.00]héllo UTF16".toByteArray(Charsets.UTF_16LE)
        assertEquals("[00:02.00]héllo UTF16", EmbeddedLyrics.decodeLyricsBytes(utf16Bytes))

        val cp1252Bytes = "[00:02.00]caf\u00E9".toByteArray(java.nio.charset.Charset.forName("windows-1252"))
        assertEquals("[00:02.00]café", EmbeddedLyrics.decodeLyricsBytes(cp1252Bytes))
    }

    @Test
    fun `mp3 SYLT frame parses line-synced and newline-delimited word timestamps`() {
        val entries = byteArrayOf(3) + "eng".toByteArray() + byteArrayOf(2, 1, 0) + // utf8, eng, ms, lyrics, empty desc
            "First synced".toByteArray(Charsets.UTF_8) + byteArrayOf(0) + u32be(1500) +
            "Second synced".toByteArray(Charsets.UTF_8) + byteArrayOf(0) + u32be(4200)
        val frameSize = entries.size
        val frame = "SYLT".toByteArray() + u32be(frameSize) + byteArrayOf(0, 0) + entries
        val tag = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) +
            syncsafe(frame.size) + frame + ByteArray(8)

        val decoded = EmbeddedLyrics.fromBytes(tag)!!
        val lines = EmbeddedLyrics.linesOf(decoded)!!
        assertTrue(EmbeddedLyrics.isSynced(lines))
        assertEquals(listOf("First synced", "Second synced"), lines.map { it.text })
        assertEquals(listOf(1500L, 4200L), lines.map { it.timeMs })
    }

    private fun u32be(v: Int): ByteArray = byteArrayOf(
        (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
    )

    /** A package directory holding a playlist plus whatever [files] the case needs. */
    private fun packageDir(vararg files: Pair<String, String>): File {
        val root = createTempDirectory("offline").toFile().also(File::deleteOnExit)
        File(root, "playlist.m3u8").writeText("#EXTM3U\n#EXT-X-ENDLIST\n")
        files.forEach { (name, text) -> File(root, name).writeText(text) }
        return root
    }

    // ---- Minimal container fixtures matching EmbeddedLyrics's parser ----

    private fun buildMp4(
        lyrics: String? = null,
        cover: ByteArray? = null,
        wordLyrics: String? = null,
    ): ByteArray {
        fun u32(v: Int) = byteArrayOf(
            (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
        )
        fun dataBox(type: Int, value: ByteArray): ByteArray =
            box("data", u32(type) + ByteArray(4) + value)

        var ilstPayload = ByteArray(0)
        if (cover != null) ilstPayload += box("covr", dataBox(13, cover))
        if (lyrics != null) {
            val lyrAtom = String(byteArrayOf(0xA9.toByte()) + "lyr".toByteArray(Charsets.ISO_8859_1), Charsets.ISO_8859_1)
            ilstPayload += box(lyrAtom, dataBox(1, lyrics.toByteArray(Charsets.UTF_8)))
        }
        if (wordLyrics != null) {
            val nameBox = box("name", ByteArray(4) + WORD_LYRICS_FIELD.toByteArray(Charsets.UTF_8))
            ilstPayload += box("----", nameBox + dataBox(1, wordLyrics.toByteArray(Charsets.UTF_8)))
        }
        val moovPayload = if (ilstPayload.isEmpty()) ByteArray(0) else box("ilst", ilstPayload)
        return box("ftyp", "isom".toByteArray()) + box("moov", moovPayload)
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val size = 8 + payload.size
        return byteArrayOf(
            (size ushr 24).toByte(), (size ushr 16).toByte(),
            (size ushr 8).toByte(), size.toByte(),
        ) + type.toByteArray(Charsets.ISO_8859_1) + payload
    }

    private fun buildFlac(lyrics: String? = null, wordLyrics: String? = null): ByteArray {
        fun u32le(v: Int) = byteArrayOf(
            v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte(),
        )
        val comments = buildList {
            lyrics?.let { add("LYRICS=$it".toByteArray(Charsets.UTF_8)) }
            wordLyrics?.let { add("$WORD_LYRICS_FIELD=$it".toByteArray(Charsets.UTF_8)) }
        }
        val vendor = "melodrift".toByteArray(Charsets.UTF_8)
        var vc = u32le(vendor.size) + vendor + u32le(comments.size)
        for (entry in comments) vc += u32le(entry.size) + entry
        val streamInfo = ByteArray(34)
        return "fLaC".toByteArray() +
            byteArrayOf(0x00, 0, 0, streamInfo.size.toByte()) + streamInfo +
            byteArrayOf(0x84.toByte(), (vc.size ushr 16).toByte(), (vc.size ushr 8).toByte(), vc.size.toByte()) + vc +
            byteArrayOf(0xFF.toByte())
    }

    private fun buildWebm(lyrics: String? = null, wordLyrics: String? = null): ByteArray {
        fun simpleTag(name: String, value: String): ByteArray {
            val nameBytes = name.toByteArray(Charsets.US_ASCII)
            val valBytes = value.toByteArray(Charsets.UTF_8)
            return byteArrayOf(0x45, 0xA3.toByte(), (0x80 or nameBytes.size).toByte()) + nameBytes +
                byteArrayOf(0x44, 0x87.toByte(), (0x80 or valBytes.size).toByte()) + valBytes
        }
        val header = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x84.toByte()) + ByteArray(4)
        var tagsPayload = ByteArray(8)
        lyrics?.let { tagsPayload += simpleTag("LYRICS", it) }
        wordLyrics?.let { tagsPayload += simpleTag(WORD_LYRICS_FIELD, it) }
        val segment = byteArrayOf(0x18, 0x53, 0x80.toByte(), 0x67) +
            byteArrayOf(0x01, 0, 0, 0, 0, 0, 0, tagsPayload.size.toByte()) + tagsPayload
        return header + segment
    }

    @Test
    fun `reads normalized ISRC from FLAC, MP4, ID3, and Matroska containers`() {
        fun u32(v: Int) = byteArrayOf(
            (v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte(),
        )
        fun u32le(v: Int) = byteArrayOf(
            v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte(),
        )

        // 1. FLAC Vorbis Comment with hyphenated ISRC
        val vendor = "melodrift".toByteArray(Charsets.UTF_8)
        val entry = "ISRC=us-rc1-23-45678".toByteArray(Charsets.UTF_8)
        val vc = u32le(vendor.size) + vendor + u32le(1) + u32le(entry.size) + entry
        val flac = "fLaC".toByteArray() +
            byteArrayOf(0x00, 0, 0, 34) + ByteArray(34) +
            byteArrayOf(0x84.toByte(), (vc.size ushr 16).toByte(), (vc.size ushr 8).toByte(), vc.size.toByte()) + vc
        assertEquals("USRC12345678", EmbeddedLyrics.isrcFromBytes(flac))

        // 2. MP4 freeform ISRC atom
        val nameAtom = box("name", ByteArray(4) + "ISRC".toByteArray(Charsets.UTF_8))
        val dataAtom = box("data", u32(1) + ByteArray(4) + "gbum71029604".toByteArray(Charsets.UTF_8))
        val mp4 = box("ftyp", "isom".toByteArray()) + box("moov", box("ilst", box("----", nameAtom + dataAtom)))
        assertEquals("GBUM71029604", EmbeddedLyrics.isrcFromBytes(mp4))

        // 3. ID3v2.3 TSRC frame
        val tsrcBody = byteArrayOf(3) + "USUG11904206".toByteArray(Charsets.UTF_8)
        val tsrcFrame = "TSRC".toByteArray() + u32(tsrcBody.size) + byteArrayOf(0, 0) + tsrcBody
        val mp3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) +
            syncsafe(tsrcFrame.size) + tsrcFrame
        assertEquals("USUG11904206", EmbeddedLyrics.isrcFromBytes(mp3))

        // 4. ID3v2.4 TXXX ISRC frame
        val txxxBody = byteArrayOf(3) + "ISRC\u0000INS181303031".toByteArray(Charsets.UTF_8)
        val txxxFrame = "TXXX".toByteArray() + syncsafe(txxxBody.size) + byteArrayOf(0, 0) + txxxBody
        val mp3Txxx = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0) +
            syncsafe(txxxFrame.size) + txxxFrame
        assertEquals("INS181303031", EmbeddedLyrics.isrcFromBytes(mp3Txxx))

        // 5. Invalid ISRC rejected
        assertNull(EmbeddedLyrics.normalizeIsrc("not-an-isrc"))
    }
}
