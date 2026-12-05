package dev.heyshaquib.melodrift.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

class EbuR128AndReplayGainTest {

    @Test
    fun ebuR128Measures1kHzSineAccuratelyAndRecommendsTargetGain() {
        val fs = 48_000
        val seconds = 2
        val total = fs * seconds
        // 1 kHz stereo reference sine at -20 dBFS -> amplitude = 0.1
        val samples = FloatArray(total) { i ->
            (0.1 * sin(2.0 * PI * 997.0 * i / fs)).toFloat()
        }
        val meter = EbuR128Loudness(sampleRateHz = fs, channelCount = 2)
        meter.processMono(samples)
        val result = meter.measure(targetLufs = -14.0f)
        assertNotNull(result)
        val m = result!!
        // -20 dBFS RMS sine on 1 kHz stereo is ~ -20.2 LUFS after K-weighting shelf (+0.4dB) -> around -19.7 LUFS.
        assertTrue("Expected around -20 LUFS but got ${m.integratedLufs}", m.integratedLufs in -21.5f..-18.5f)
        assertTrue("Expected positive gain boost toward -14 LUFS but got ${m.recommendedGainDb}", m.recommendedGainDb > 4.0f)
        assertEquals(0.1f, m.peakLinear, 0.005f)
    }

    @Test
    fun peakLimiterCapsPositiveGainWhenSignalIsHot() {
        val gain = EbuR128Loudness.computeSafeGainDb(
            trackLufs = -24.0f,
            peakLinear = 0.95f,
            targetLufs = -14.0f,
        )
        // Raw +10 dB boost would clip 0.95 (-0.44 dBFS) well above -1 dBFS ceiling -> capped <= 0 dB.
        assertTrue("Expected peak-safe gain cap, got $gain", gain <= 0.0f)
    }

    @Test
    fun id3ReplayGainAndGenreParseCorrectly() {
        val txxx = id3Txxx("REPLAYGAIN_TRACK_GAIN", "-7.50 dB")
        val peak = id3Txxx("REPLAYGAIN_TRACK_PEAK", "0.912345")
        val genre = id3Frame("TCON", byteArrayOf(3) + "(17)".toByteArray(Charsets.UTF_8))
        val bpm = id3Frame("TBPM", byteArrayOf(3) + "120".toByteArray(Charsets.UTF_8))
        val key = id3Frame("TKEY", byteArrayOf(3) + "Am".toByteArray(Charsets.UTF_8))
        val tagBody = txxx + peak + genre + bpm + key
        val mp3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0) +
            syncsafe(tagBody.size) + tagBody + ByteArray(32)

        val parsed = ReplayGainTagReader.fromBytes(mp3)
        assertNotNull(parsed)
        assertEquals(-7.50f, parsed!!.replayGainTrackDb!!, 0.01f)
        assertEquals(0.912345f, parsed.replayGainPeak!!, 0.001f)
        // RG -7.5 dB ref -18 LUFS => track is -10.5 LUFS => target -14 LUFS needs -3.5 dB!
        assertEquals(-10.5f, parsed.estimatedLufs!!, 0.05f)
        assertEquals(-3.5f, parsed.recommendedGainDb!!, 0.05f)
        assertEquals("Rock", parsed.genre)
        assertEquals(120.0, parsed.bpm!!, 0.01)
        assertEquals("Am", parsed.musicalKey)
    }

    @Test
    fun flacVorbisR128AndReplayGainParseCorrectly() {
        val flac = buildFlacVorbis(
            listOf(
                "R128_TRACK_GAIN=-2560", // -10.0 dB vs -23 LUFS => track is -13 LUFS => -1.0 dB vs -14 LUFS
                "GENRE=Synthwave",
                "BPM=92",
                "INITIALKEY=C",
            ),
        )
        val parsed = ReplayGainTagReader.fromBytes(flac)
        assertNotNull(parsed)
        assertEquals(-10.0f, parsed!!.r128TrackGainDb!!, 0.01f)
        assertEquals(-13.0f, parsed.estimatedLufs!!, 0.05f)
        assertEquals(-1.0f, parsed.recommendedGainDb!!, 0.05f)
        assertEquals("Synthwave", parsed.genre)
        assertEquals(92.0, parsed.bpm!!, 0.01)
        assertEquals("C", parsed.musicalKey)
    }

    @Test
    fun soundCheckITunNormParsesCorrectly() {
        // Hex 00000FA0 = 4000 => -10 * log10(4.0) = -6.02 dB
        val parsed = ReplayGainTagReader.parseITunNormDb(
            " 00000FA0 00000FA0 00000800 00000800 00024CA8 00024CA8 00007FFF 00007FFF",
        )
        assertNotNull(parsed)
        assertEquals(-6.02f, parsed!!, 0.05f)
    }

    private fun id3Txxx(key: String, value: String): ByteArray {
        val payload = byteArrayOf(3) + key.toByteArray(Charsets.UTF_8) + byteArrayOf(0) + value.toByteArray(Charsets.UTF_8)
        return id3Frame("TXXX", payload)
    }

    private fun id3Frame(id: String, body: ByteArray): ByteArray =
        id.toByteArray(Charsets.ISO_8859_1) + syncsafe(body.size) + byteArrayOf(0, 0) + body

    private fun syncsafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte(),
    )

    private fun buildFlacVorbis(comments: List<String>): ByteArray {
        fun u32le(v: Int) = byteArrayOf(
            (v and 0xFF).toByte(),
            ((v ushr 8) and 0xFF).toByte(),
            ((v ushr 16) and 0xFF).toByte(),
            ((v ushr 24) and 0xFF).toByte(),
        )
        val block = ByteArrayOutputStream().apply {
            val vendor = "melodrift-test".toByteArray(Charsets.UTF_8)
            write(u32le(vendor.size))
            write(vendor)
            write(u32le(comments.size))
            comments.forEach { entry ->
                val b = entry.toByteArray(Charsets.UTF_8)
                write(u32le(b.size))
                write(b)
            }
        }.toByteArray()
        val header = byteArrayOf(
            0x84.toByte(), // last-metadata-block + VORBIS_COMMENT(4)
            ((block.size ushr 16) and 0xFF).toByte(),
            ((block.size ushr 8) and 0xFF).toByte(),
            (block.size and 0xFF).toByte(),
        )
        return "fLaC".toByteArray(Charsets.US_ASCII) + header + block + ByteArray(32)
    }
}
