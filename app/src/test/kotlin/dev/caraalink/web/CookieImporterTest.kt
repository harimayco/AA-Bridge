package dev.caraalink.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parser behind "Import cookies". The jar itself cannot be exercised off-device, so what is
 * covered here is the part that actually goes wrong: which entries are kept, how a domain becomes
 * the URL the jar needs, and whether the header carries the flags the owner pasted.
 */
class CookieImporterTest {

    private val netflix = """
        [
          {"name":"NetflixId","value":"abc123","domain":".netflix.com","path":"/","secure":true,
           "httpOnly":true,"expirationDate":1893456000},
          {"name":"flwssn","value":"x","domain":".netflix.com","path":"/browse","secure":true}
        ]
    """.trimIndent()

    @Test
    fun `an array is read, and each cookie keeps its flags`() {
        val cookies = CookieImporter.parseCookies(netflix)
        assertEquals(2, cookies.size)
        val first = cookies[0]
        assertEquals("NetflixId", first.name)
        assertEquals("abc123", first.value)
        assertTrue(first.httpOnly)
        assertEquals("https://netflix.com/", first.url())
        val header = first.header()
        assertTrue(header.startsWith("NetflixId=abc123"))
        assertTrue(header.contains("Domain=.netflix.com"))
        assertTrue(header.contains("Path=/;"))
        assertTrue(header.contains("Secure"))
        assertTrue(header.contains("HttpOnly"))
        assertTrue(header.contains("Expires="))
        assertTrue(header.contains("GMT"))
    }

    @Test
    fun `the path ends up in the url the jar is handed`() {
        val second = CookieImporter.parseCookies(netflix)[1]
        assertEquals("https://netflix.com/browse", second.url())
    }

    @Test
    fun `an object wrapper is accepted`() {
        val wrapped = """{"cookies":[{"name":"a","value":"1","domain":"vidio.com"}]}"""
        val cookies = CookieImporter.parseCookies(wrapped)
        assertEquals(1, cookies.size)
        assertEquals("a", cookies[0].name)
        // No path given: "/" is the only sane default.
        assertEquals("https://vidio.com/", cookies[0].url())
    }

    @Test
    fun `a single cookie object is accepted`() {
        val one = """{"name":"SID","value":"v","domain":"www.netflix.com","path":"/"}"""
        assertEquals(1, CookieImporter.parseCookies(one).size)
    }

    @Test
    fun `a session cookie has no expiry attribute`() {
        val one = """[{"name":"SID","value":"v","domain":"vidio.com"}]"""
        val header = CookieImporter.parseCookies(one).first().header()
        assertFalse(header.contains("Expires="))
    }

    @Test
    fun `milliseconds and seconds are told apart by magnitude`() {
        val millis = """[{"name":"a","value":"1","domain":"v.com","expirationDate":1893456000000}]"""
        val seconds = """[{"name":"a","value":"1","domain":"v.com","expirationDate":1893456000}]"""
        assertEquals(
            CookieImporter.parseCookies(seconds).first().expiresAtSeconds,
            CookieImporter.parseCookies(millis).first().expiresAtSeconds,
        )
    }

    @Test
    fun `entries without a name or a domain are dropped`() {
        val junk = """
            [
              {"value":"no name","domain":"a.com"},
              {"name":"no domain","value":"v"},
              {"name":"ok","value":"v","domain":"a.com"}
            ]
        """.trimIndent()
        val cookies = CookieImporter.parseCookies(junk)
        assertEquals(1, cookies.size)
        assertEquals("ok", cookies[0].name)
    }

    @Test
    fun `an expired cookie is dropped, not imported as dead weight`() {
        val expired = """[{"name":"gone","value":"v","domain":"a.com","expirationDate":946684800}]"""
        assertTrue(CookieImporter.parseCookies(expired).isEmpty())
    }

    @Test
    fun `anything that is not json yields nothing instead of throwing`() {
        assertTrue(CookieImporter.parseCookies("").isEmpty())
        assertTrue(CookieImporter.parseCookies("not json at all").isEmpty())
        assertTrue(CookieImporter.parseCookies("{\"unrelated\":1}").isEmpty())
    }
}
