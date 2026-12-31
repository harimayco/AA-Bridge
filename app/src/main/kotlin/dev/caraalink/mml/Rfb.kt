package dev.caraalink.mml

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Source of frames for the RFB server. Kept free of Android types so the protocol can be
 * unit-tested on a plain JVM; the Android implementation is MmlVideo (ImageReader).
 *
 * Pixel format advertised in ServerInit: 32 bpp, depth 24, little-endian, true colour,
 * R<<16 | G<<8 | B, i.e. raw bytes are B,G,R,0 per pixel.
 */
interface RfbVideo {
    val width: Int
    val height: Int
    /** JPEG bytes for the current frame, or null when nothing has been drawn yet. */
    fun jpeg(quality: Int): ByteArray?
    /** Raw pixels in the ServerInit format, or null when nothing has been drawn yet. */
    fun raw(): ByteArray?
}

/** Callbacks from the viewer. None of these block the server. */
interface RfbListener {
    fun onPointer(buttonMask: Int, x: Int, y: Int) {}
    fun onKey(down: Boolean, keysym: Int) {}
    fun onConnected(encoding: String) {}
    fun onDisconnected() {}
    fun log(line: String) {}
}

/**
 * Minimal clean-room RFB 3.8 server for one viewer (RFC 6143 + Tight JPEG):
 * security type None, ServerInit, SetEncodings, FramebufferUpdateRequest,
 * PointerEvent, KeyEvent. Raw is always available; Tight-JPEG is used when the viewer
 * offers Tight (7) and the frame source can produce JPEG.
 *
 * Not implemented yet (waiting for a real head unit capture): password/reverse auth,
 * TLS, VA H.264 (RFB4), SetDesktopSize. See docs/mm-link-plan.md.
 */
class RfbServer(
    private val input: InputStream,
    private val output: OutputStream,
    private val video: RfbVideo,
    private val listener: RfbListener = object : RfbListener {},
    private val desktopName: String = "AA-Bridge MM-Link",
    private val jpegQuality: Int = 7,
) {
    private var tight = false

    fun run() {
        try {
            val minor = handshake()
            if (minor == 0) return
            listener.log("client RFB 003.${"%03d".format(minor)}")
            serve()
        } catch (e: EOFException) {
            // Normal end of a short-lived viewer.
        } catch (e: IOException) {
            listener.log("connection error: ${e.message}")
        } finally {
            runCatching { output.flush() }
            listener.onDisconnected()
        }
    }

    private fun handshake(): Int {
        output.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
        val version = String(readFully(12), Charsets.US_ASCII)
        val m = VERSION_RE.matchEntire(version.trim()) ?: throw IOException("bad client version '$version'")
        val minor = m.groupValues[2].toInt()
        if (minor >= 7) {
            // Security types: one entry, None (1).
            output.write(byteArrayOf(1, 1))
            output.flush()
            val chosen = readU8()
            if (chosen != 1) throw IOException("viewer chose security type $chosen, only None (1) is offered")
            if (minor >= 8) {
                writeU32(0) // SecurityResult: OK
                output.flush()
            }
        }
        readU8() // ClientInit: shared flag, we only serve one viewer anyway
        writeU16(video.width)
        writeU16(video.height)
        // PIXEL_FORMAT: bpp=32, depth=24, bigEndian=0, trueColour=1, max=255, shifts 16/8/0
        output.write(byteArrayOf(32, 24, 0, 1, 0, 0xff.toByte(), 0, 0xff.toByte(), 0, 0xff.toByte(), 16, 8, 0, 0, 0, 0))
        val name = desktopName.toByteArray(Charsets.UTF_8)
        writeU32(name.size.toLong())
        output.write(name)
        output.flush()
        return minor
    }

    private fun serve() {
        while (true) {
            val type = input.read()
            if (type < 0) return
            when (type) {
                0 -> skip(19) // SetPixelFormat: 3 pad + 16
                1 -> { // SetColourMapEntries
                    readU8()
                    readU16()
                    val count = readU16()
                    skip(count * 6)
                }
                2 -> { // SetEncodings
                    readU8()
                    val count = readU16()
                    val encodings = IntArray(count) { readU32() }
                    tight = encodings.contains(ENCODING_TIGHT)
                    listener.log("SetEncodings ${encodings.joinToString()} -> ${if (tight) "Tight-JPEG" else "Raw"}")
                }
                3 -> { // FramebufferUpdateRequest
                    readU8() // incremental
                    readU16(); readU16(); readU16(); readU16()
                    sendUpdate()
                }
                4 -> { // KeyEvent
                    val down = readU8() != 0
                    skip(2)
                    val keysym = readU32()
                    listener.onKey(down, keysym)
                }
                5 -> { // PointerEvent
                    val mask = readU8()
                    val x = readU16()
                    val y = readU16()
                    listener.onPointer(mask, x, y)
                }
                6 -> { // ClientCutText
                    skip(3)
                    val len = readU32()
                    skip(len)
                }
                150 -> skip(9) // EnableContinuousUpdates: enable + x,y,w,h
                248 -> { // ClientFence: 3 pad + 4 flags + 1 len + data
                    skip(7)
                    skip(readU8())
                }
                251 -> { // SetDesktopSize: 1 pad + w,h + screens + 1 pad + 16 bytes per screen
                    skip(5)
                    val screens = readU8()
                    skip(1 + screens * 16)
                }
                else -> throw IOException("unhandled client message type $type")
            }
        }
    }

    private fun sendUpdate() {
        val jpeg = if (tight) runCatching { video.jpeg(jpegQuality) }.getOrNull() else null
        if (jpeg != null) {
            listener.onConnected("Tight-JPEG")
            writeU8(0); writeU8(0); writeU16(1) // FramebufferUpdate, 1 rectangle
            writeU16(0); writeU16(0); writeU16(video.width); writeU16(video.height)
            writeU32(ENCODING_TIGHT.toLong())
            writeU8(0x90 or (jpegQuality and 0x0f)) // Tight control: JPEG with quality level
            writeCompactLength(jpeg.size)
            output.write(jpeg)
        } else {
            listener.onConnected("Raw")
            val raw = runCatching { video.raw() }.getOrNull() ?: ByteArray(video.width * video.height * 4)
            writeU8(0); writeU8(0); writeU16(1)
            writeU16(0); writeU16(0); writeU16(video.width); writeU16(video.height)
            writeU32(ENCODING_RAW.toLong())
            output.write(raw)
        }
        output.flush()
    }

    /** Tight "compact length": little-endian 7-bit groups, high bit set on every byte but the last. */
    private fun writeCompactLength(length: Int) {
        var len = length
        while (true) {
            var b = len and 0x7f
            len = len ushr 7
            if (len != 0) b = b or 0x80
            output.write(b)
            if (len == 0) return
        }
    }

    private fun readFully(n: Int): ByteArray {
        val b = ByteArray(n)
        var off = 0
        while (off < n) {
            val got = input.read(b, off, n - off)
            if (got < 0) throw EOFException()
            off += got
        }
        return b
    }

    private fun readU8(): Int = input.read().let { if (it < 0) throw EOFException() else it }

    private fun readU16(): Int = (readU8() shl 8) or readU8()

    private fun readU32(): Int = (readU16() shl 16) or readU16()

    private fun skip(n: Int) {
        var left = n
        val buf = ByteArray(4096)
        while (left > 0) {
            val got = input.read(buf, 0, minOf(buf.size, left))
            if (got < 0) throw EOFException()
            left -= got
        }
    }

    private fun writeU8(v: Int) = output.write(v and 0xff)

    private fun writeU16(v: Int) {
        output.write((v ushr 8) and 0xff)
        output.write(v and 0xff)
    }

    private fun writeU32(v: Long) {
        output.write(((v ushr 24) and 0xff).toInt())
        output.write(((v ushr 16) and 0xff).toInt())
        output.write(((v ushr 8) and 0xff).toInt())
        output.write((v and 0xff).toInt())
    }

    companion object {
        const val ENCODING_RAW = 0
        const val ENCODING_TIGHT = 7
        private val VERSION_RE = Regex("RFB (\\d{3})\\.(\\d{3})")
    }
}
