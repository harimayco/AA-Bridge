package dev.caraalink.mml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MmlCommandTest {

    @Test
    fun `parses listen command`() {
        val c = MmlCommand.parse("vnccmd:v=1;t=L;p=5900")!!
        assertEquals("L", c.type)
        assertEquals("5900", c.fields["p"])
        assertEquals("vnccmd:v=1;t=L;p=5900", c.format())
    }

    @Test
    fun `formats connect and accessory commands`() {
        assertEquals("vnccmd:v=1;t=C;a=192.168.1.2;p=5900", MmlCommand.connect("192.168.1.2", 5900).format())
        assertEquals("vnccmd:v=1;t=AAP", MmlCommand.accessory().format())
        assertEquals("vnccmd:v=1;t=USB", MmlCommand.usbTether().format())
    }

    @Test
    fun `rejects malformed command strings`() {
        assertNull(MmlCommand.parse("not-a-command"))
        assertNull(MmlCommand.parse("vnccmd:"))
        assertNull(MmlCommand.parse("vnccmd:t=L;p=5900")) // missing v
        assertNull(MmlCommand.parse("vnccmd:v=2;t=L"))
        assertNull(MmlCommand.parse("vnccmd:v=1;t=lower"))
        assertNull(MmlCommand.parse("vnccmd:v=1;t=L;p=1;p=2"))
        assertNull(MmlCommand.parse("vnccmd:v=1"))
    }
}
