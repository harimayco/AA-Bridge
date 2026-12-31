package dev.caraalink.mml

import android.graphics.Bitmap
import android.media.ImageReader
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Feeds [RfbServer] from the CarDisplay's [ImageReader].
 *
 * RGBA_8888 from the virtual display is cached as raw bytes so a static screen is not pulled
 * again; JPEG/raw conversions are cached too. Clean-room: only Android APIs.
 */
class MmlVideo(private val reader: ImageReader) : RfbVideo {

    override val width: Int get() = reader.width
    override val height: Int get() = reader.height

    private val lock = Any()
    private var rgba: ByteArray? = null
    private var lastJpeg: ByteArray? = null
    private var lastJpegQuality = -1

    override fun jpeg(quality: Int): ByteArray? = synchronized(lock) {
        val q = quality.coerceIn(0, 9)
        if (lastJpeg != null && lastJpegQuality == q && pull() == null) return lastJpeg
        val px = rgba ?: return null
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bmp.copyPixelsFromBuffer(ByteBuffer.wrap(px))
            val out = ByteArrayOutputStream(256 * 1024)
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, (q * 10 + 20).coerceAtMost(100), out)) return null
            return out.toByteArray().also {
                lastJpeg = it
                lastJpegQuality = q
            }
        } finally {
            bmp.recycle()
        }
    }

    override fun raw(): ByteArray? = synchronized(lock) {
        pull()
        val px = rgba ?: return null
        val out = ByteArray(px.size)
        var i = 0
        while (i < px.size) {
            out[i] = px[i + 2]
            out[i + 1] = px[i + 1]
            out[i + 2] = px[i]
            out[i + 3] = px[i + 3]
            i += 4
        }
        out
    }

    /** Pulls the newest frame if one is waiting; returns it (or null when the screen has not changed). */
    private fun pull(): ByteArray? {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
        try {
            val plane = image.planes[0]
            val buf = plane.buffer
            buf.rewind()
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val bytes = ByteArray(width * height * 4)
            if (pixelStride == 4 && rowStride == width * 4) {
                buf.get(bytes, 0, minOf(bytes.size, buf.remaining()))
            } else {
                var dst = 0
                for (y in 0 until height) {
                    val row = y * rowStride
                    if (pixelStride == 4 && row + width * 4 <= buf.limit()) {
                        buf.position(row)
                        buf.get(bytes, dst, width * 4)
                        dst += width * 4
                    } else {
                        for (x in 0 until width) {
                            val p = row + x * pixelStride
                            if (p + 3 >= buf.limit()) break
                            bytes[dst] = buf.get(p)
                            bytes[dst + 1] = buf.get(p + 1)
                            bytes[dst + 2] = buf.get(p + 2)
                            bytes[dst + 3] = buf.get(p + 3)
                            dst += 4
                        }
                    }
                }
            }
            rgba = bytes
            lastJpeg = null
            lastJpegQuality = -1
            return bytes
        } finally {
            image.close()
        }
    }
}
