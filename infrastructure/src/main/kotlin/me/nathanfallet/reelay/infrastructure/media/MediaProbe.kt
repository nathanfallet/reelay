package me.nathanfallet.reelay.infrastructure.media

import me.nathanfallet.reelay.domain.models.media.MediaKind
import me.nathanfallet.reelay.domain.models.media.MediaProbeResult
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import javax.imageio.ImageIO

/**
 * Reads duration and dimensions from a file's header, without ffmpeg: the ISO base media boxes of an
 * MP4 / MOV (`moov/mvhd` for the duration, the video `tkhd` for the size, its matrix for a 90° rotation),
 * and ImageIO for images. Anything it does not recognize comes back as nulls — never guessed.
 */
object MediaProbe {

    fun probe(file: File, contentType: String): MediaProbeResult {
        val type = contentType.lowercase()
        return when {
            type.startsWith("image/") -> probeImage(file)
            type.startsWith("video/") || file.extension.lowercase() in setOf("mp4", "mov", "m4v") ->
                probeVideo(file) ?: MediaProbeResult(MediaKind.VIDEO, null, null, null)

            else -> MediaProbeResult(null, null, null, null)
        }
    }

    private fun probeImage(file: File): MediaProbeResult {
        val image = try {
            ImageIO.read(file)
        } catch (_: Exception) {
            null
        }
        return MediaProbeResult(MediaKind.IMAGE, null, image?.width, image?.height)
    }

    private fun probeVideo(file: File): MediaProbeResult? = try {
        RandomAccessFile(file, "r").use { raf ->
            val moov = findTopLevelBox(raf, "moov") ?: return null
            val buffer = ByteBuffer.wrap(moov)
            var duration: Double? = null
            var width: Int? = null
            var height: Int? = null
            for ((type, body) in children(buffer)) {
                when (type) {
                    "mvhd" -> duration = parseMvhd(body)
                    "trak" -> if (width == null) parseTrak(body)?.let { (w, h) -> width = w; height = h }
                }
            }
            MediaProbeResult(MediaKind.VIDEO, duration, width, height)
        }
    } catch (_: Exception) {
        null
    }

    /** Reads the whole body of the first top-level box of [type] (moov is small: a few MB at most). */
    private fun findTopLevelBox(raf: RandomAccessFile, type: String): ByteArray? {
        var position = 0L
        val length = raf.length()
        while (position + 8 <= length) {
            raf.seek(position)
            var size = raf.readInt().toLong() and 0xffffffffL
            val boxType = ByteArray(4).also { raf.readFully(it) }.decodeToString()
            var header = 8L
            if (size == 1L) {
                size = raf.readLong()
                header = 16L
            } else if (size == 0L) {
                size = length - position
            }
            if (size < header) return null
            if (boxType == type) {
                val bodySize = size - header
                if (bodySize > 64L * 1024 * 1024) return null
                return ByteArray(bodySize.toInt()).also { raf.readFully(it) }
            }
            position += size
        }
        return null
    }

    /** The child boxes of a container body: (type, body). */
    private fun children(buffer: ByteBuffer): List<Pair<String, ByteBuffer>> {
        val result = mutableListOf<Pair<String, ByteBuffer>>()
        while (buffer.remaining() >= 8) {
            val start = buffer.position()
            var size = buffer.int.toLong() and 0xffffffffL
            val type = ByteArray(4).also { buffer.get(it) }.decodeToString()
            var header = 8
            if (size == 1L) {
                size = buffer.long
                header = 16
            } else if (size == 0L) {
                size = (buffer.limit() - start).toLong()
            }
            if (size < header || start + size > buffer.limit()) break
            val body = buffer.duplicate().apply {
                position(start + header)
                limit((start + size).toInt())
            }.slice()
            result += type to body
            buffer.position((start + size).toInt())
        }
        return result
    }

    private fun parseMvhd(body: ByteBuffer): Double? {
        val version = body.get(0).toInt()
        val (timescale, duration) = if (version == 1) {
            body.getInt(20).toLong() to body.getLong(24)
        } else {
            (body.getInt(12).toLong() and 0xffffffffL) to (body.getInt(16).toLong() and 0xffffffffL)
        }
        if (timescale <= 0) return null
        return duration.toDouble() / timescale
    }

    /** The display size of a video track, rotation applied; null for a non-video track. */
    private fun parseTrak(body: ByteBuffer): Pair<Int, Int>? {
        val boxes = children(body)
        val isVideo = boxes.firstOrNull { it.first == "mdia" }?.let { (_, mdia) ->
            children(mdia).firstOrNull { it.first == "hdlr" }?.second?.let { hdlr ->
                ByteArray(4).also { hdlr.duplicate().apply { position(8) }.get(it) }.decodeToString() == "vide"
            }
        } ?: false
        if (!isVideo) return null
        val tkhd = boxes.firstOrNull { it.first == "tkhd" }?.second ?: return null
        val version = tkhd.get(0).toInt()
        // version/flags (4) + times and ids: 20 bytes in v0, 32 in v1; then reserved (8), layer, group,
        // volume, reserved (8), the 3x3 matrix (36), width and height (16.16 fixed point).
        val matrixOffset = 4 + (if (version == 1) 32 else 20) + 8 + 8
        val a = tkhd.getInt(matrixOffset)
        val d = tkhd.getInt(matrixOffset + 16)
        val width = tkhd.getInt(matrixOffset + 36) ushr 16
        val height = tkhd.getInt(matrixOffset + 40) ushr 16
        if (width == 0 || height == 0) return null
        // A 90° / 270° rotation zeroes the diagonal: the video displays with its sides swapped.
        return if (a == 0 && d == 0) height to width else width to height
    }

}
