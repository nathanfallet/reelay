package me.nathanfallet.reelay.infrastructure.media

import me.nathanfallet.reelay.domain.models.media.MediaKind
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaProbeTest {

    private val dir = createTempDirectory("reelay-probe").toFile()

    private fun box(type: String, vararg bodies: ByteArray): ByteArray {
        val body = bodies.fold(ByteArray(0)) { acc, b -> acc + b }
        return ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(type.toByteArray()).put(body).array()
    }

    private fun mvhd(timescale: Int, duration: Int) =
        box("mvhd", ByteBuffer.allocate(100).apply { putInt(0); putInt(0); putInt(0); putInt(timescale); putInt(duration) }.array())

    /** A v0 tkhd with the given matrix diagonal (a, d) and size. */
    private fun tkhd(a: Int, d: Int, width: Int, height: Int): ByteArray {
        val body = ByteBuffer.allocate(84)
        val matrix = 4 + 20 + 8 + 8
        body.putInt(matrix, a)
        body.putInt(matrix + 16, d)
        body.putInt(matrix + 36, width shl 16)
        body.putInt(matrix + 40, height shl 16)
        return box("tkhd", body.array())
    }

    private fun hdlr(handler: String) = box("hdlr", ByteArray(8) + handler.toByteArray() + ByteArray(12))

    private fun mp4(vararg moovChildren: ByteArray): File {
        val file = File(dir, "v${System.nanoTime()}.mp4")
        file.writeBytes(box("ftyp", "isom".toByteArray(), ByteArray(4)) + box("mdat", ByteArray(64)) + box("moov", *moovChildren))
        return file
    }

    @Test
    fun `reads the duration and size of a video track`() {
        val file = mp4(
            mvhd(1000, 12_500),
            box("trak", tkhd(0x10000, 0x10000, 1080, 1920), box("mdia", hdlr("vide"))),
        )

        val result = MediaProbe.probe(file, "video/mp4")

        assertEquals(MediaKind.VIDEO, result.kind)
        assertEquals(12.5, result.durationSeconds)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
    }

    @Test
    fun `a rotated track displays with its sides swapped, and audio tracks are skipped`() {
        val file = mp4(
            mvhd(600, 1200),
            box("trak", tkhd(0x10000, 0x10000, 0, 0), box("mdia", hdlr("soun"))),
            box("trak", tkhd(0, 0, 1920, 1080), box("mdia", hdlr("vide"))),
        )

        val result = MediaProbe.probe(file, "video/quicktime")

        assertEquals(2.0, result.durationSeconds)
        assertEquals(1080, result.width)
        assertEquals(1920, result.height)
    }

    @Test
    fun `an unreadable video is still a video, with nothing guessed`() {
        val file = File(dir, "broken.mp4").apply { writeBytes(ByteArray(10)) }

        val result = MediaProbe.probe(file, "video/mp4")

        assertEquals(MediaKind.VIDEO, result.kind)
        assertNull(result.durationSeconds)
        assertNull(result.width)
    }

    @Test
    fun `reads an image's size`() {
        val out = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(30, 40, BufferedImage.TYPE_INT_RGB), "png", out)
        val file = File(dir, "i.png").apply { writeBytes(out.toByteArray()) }

        val result = MediaProbe.probe(file, "image/png")

        assertEquals(MediaKind.IMAGE, result.kind)
        assertEquals(30, result.width)
        assertEquals(40, result.height)
    }

}
