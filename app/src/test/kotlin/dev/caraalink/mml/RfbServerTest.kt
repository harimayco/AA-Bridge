package dev.caraalink.mml

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class RfbServerTest {

    private class Cursor(private val b: ByteArray) {
        var p = 0
        fun u8(): Int = b[p++].toInt() and 0xff
        fun u16(): Int = (u8() shl 8) or u8()
        fun u32(): Int = (u16() shl 16) or u16()
        fun bytes(n: Int): ByteArray = b.copyOfRange(p, p + n).also { p += n }
        fun ascii(n: Int): String = String(bytes(n), Charsets.US_ASCII)
    }

    private class Recorder : RfbListener {
        val pointers = mutableListOf<Triple<Int, Int, Int>>()
        val keys = mutableListOf<Pair<Boolean, Int>>()
        override fun onPointer(buttonMask: Int, x: Int, y: Int) {
            pointers.add(Triple(buttonMask, x, y))
        }
        override fun onKey(down: Boolean, keysym: Int) {
            keys.add(down to keysym)
        }
    }

    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun u32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    private fun setEncodings(vararg enc: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(2); out.write(0)
        out.write(u16(enc.size))
        enc.forEach { out.write(u32(it)) }
        return out.toByteArray()
    }

    private fun updateRequest(): ByteArray = byteArrayOf(3, 0, 0, 0, 0, 0, 0, 0, 0, 0)

    private fun pointer(mask: Int, x: Int, y: Int): ByteArray =
        byteArrayOf(5, mask.toByte()) + u16(x) + u16(y)

    private fun key(down: Boolean, keysym: Int): ByteArray =
        byteArrayOf(4, if (down) 1 else 0, 0, 0) + u32(keysym)

    private fun clientBytes(encodings: ByteArray, vararg after: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
        out.write(1) // security type None
        out.write(1) // shared flag
        out.write(encodings)
        after.forEach { out.write(it) }
        return out.toByteArray()
    }

    @Test
    fun `raw update carries pixels and input events reach the listener`() {
        val raw = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val video = object : RfbVideo {
            override val width = 2
            override val height = 1
            override fun jpeg(quality: Int) = byteArrayOf(9)
            override fun raw() = raw
        }
        val input = clientBytes(
            setEncodings(0),
            updateRequest(),
            pointer(1, 10, 20),
            pointer(0, 11, 21),
            key(true, 0xff1b),
            key(false, 0xff1b),
        )
        val out = ByteArrayOutputStream()
        val rec = Recorder()
        RfbServer(ByteArrayInputStream(input), out, video, rec, desktopName = "test").run()

        val c = Cursor(out.toByteArray())
        assertEquals("RFB 003.008\n", c.ascii(12))
        assertEquals(1, c.u8())
        assertEquals(1, c.u8())
        assertEquals(0, c.u32())
        assertEquals(2, c.u16())
        assertEquals(1, c.u16())
        val pf = c.bytes(16)
        assertEquals(32, pf[0].toInt())
        assertEquals(24, pf[1].toInt())
        assertEquals(16, pf[10].toInt()) // redShift
        assertEquals(8, pf[11].toInt()) // greenShift
        assertEquals(0, pf[12].toInt()) // blueShift
        val nameLen = c.u32()
        assertEquals("test", c.ascii(nameLen))
        assertEquals(0, c.u8()) // FramebufferUpdate
        assertEquals(0, c.u8())
        assertEquals(1, c.u16())
        assertEquals(0, c.u16()); assertEquals(0, c.u16())
        assertEquals(2, c.u16()); assertEquals(1, c.u16())
        assertEquals(0, c.u32()) // Raw
        assertArrayEquals(raw, c.bytes(raw.size))
        assertEquals(listOf(Triple(1, 10, 20), Triple(0, 11, 21)), rec.pointers)
        assertEquals(listOf(true to 0xff1b, false to 0xff1b), rec.keys)
    }

    @Test
    fun `tight jpeg is used when the viewer offers it`() {
        val jpeg = ByteArray(300) { (it % 251).toByte() }
        val video = object : RfbVideo {
            override val width = 3
            override val height = 2
            override fun jpeg(quality: Int) = jpeg
            override fun raw() = ByteArray(3 * 2 * 4)
        }
        val input = clientBytes(setEncodings(0, 7), updateRequest())
        val out = ByteArrayOutputStream()
        RfbServer(ByteArrayInputStream(input), out, video, Recorder(), desktopName = "t").run()

        val c = Cursor(out.toByteArray())
        c.ascii(12); c.u8(); c.u8(); c.u32(); c.u16(); c.u16(); c.bytes(16)
        val nameLen = c.u32(); c.ascii(nameLen)
        assertEquals(0, c.u8()); assertEquals(0, c.u8()); assertEquals(1, c.u16())
        assertEquals(0, c.u16()); assertEquals(0, c.u16())
        assertEquals(3, c.u16()); assertEquals(2, c.u16())
        assertEquals(7, c.u32()) // Tight
        assertEquals(0x90 or 7, c.u8()) // JPEG control byte, quality 7
        // compact length: 300 = 0b10_0101100 -> low 7 bits (44) with continuation, then 2
        assertEquals(0x80 or 44, c.u8())
        assertEquals(2, c.u8())
        assertArrayEquals(jpeg, c.bytes(jpeg.size))
        assertTrue(c.p == out.size())
    }
}
