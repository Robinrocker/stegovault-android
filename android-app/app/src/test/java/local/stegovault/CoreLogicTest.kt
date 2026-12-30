package local.stegovault

import local.stegovault.engine.DemoCore
import local.stegovault.engine.ERR_BAD_RESPONSE
import local.stegovault.engine.ERR_NO_HEADER
import local.stegovault.engine.ERR_WRONG_PASSPHRASE
import local.stegovault.engine.EngineJson
import local.stegovault.util.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test
    fun parsesCarrierJson() {
        val info = EngineJson.carrier(
            """{"ok":true,"width":1200,"height":900,"maxPayloadBytes":404940,
               "hasStegoHeader":false,"headerVersion":0,"embeddedBytes":0,"error":""}"""
        )
        assertTrue(info.ok)
        assertEquals(1200, info.width)
        assertEquals(900, info.height)
        assertEquals(404940L, info.maxPayloadBytes)
        assertFalse(info.hasStegoHeader)
    }

    @Test
    fun parsesExtractAndFidelityJson() {
        val extract = EngineJson.extract(
            """{"ok":true,"secretText":"秘密🔐","payloadBytes":54,"bitsPerChannel":1,"elapsedMs":112.5,"error":""}"""
        )
        assertEquals("秘密🔐", extract.secretText)
        assertEquals(112.5, extract.elapsedMs, 0.0)

        val fidelity = EngineJson.fidelity("""{"ok":true,"psnrDb":54.82,"maxChannelDiff":1,"modifiedChannelsPct":4.2}""")
        assertEquals(54.82, fidelity.psnrDb, 0.0)
        assertEquals(1, fidelity.maxChannelDiff)
        assertEquals(4.2, fidelity.modifiedChannelsPct, 0.0)
    }

    @Test
    fun malformedJsonNeverThrows() {
        assertEquals(ERR_BAD_RESPONSE, EngineJson.carrier("").error)
        assertEquals(ERR_BAD_RESPONSE, EngineJson.extract("not json").error)
        assertFalse(EngineJson.fidelity("{}").ok)
    }

    @Test
    fun formatsCapacity() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("395.4 KB", formatBytes(404940))
        assertEquals("1.00 MB", formatBytes(1024 * 1024))
    }

    @Test
    fun demoCoreRoundTrip() {
        for (bits in 1..2) {
            val original = IntArray(64 * 64) { (0xFF shl 24) or (it * 2654435761L.toInt() and 0xFFFFFF) }
            val stego = original.copyOf()
            val secret = "Hello 中文 🔐"
            assertTrue(DemoCore.embed(stego, secret, "pass", bits))
            assertEquals(secret, DemoCore.extract(stego, "pass").secretText)
            assertEquals(ERR_WRONG_PASSPHRASE, DemoCore.extract(stego, "nope").error)
            assertEquals(ERR_NO_HEADER, DemoCore.extract(original, "pass").error)
            val fidelity = DemoCore.fidelity(original, stego)
            assertTrue(fidelity.maxChannelDiff <= (1 shl bits) - 1)
            assertTrue(fidelity.psnrDb > 44)
        }
    }

    @Test
    fun demoCoreRespectsCapacity() {
        val pixels = IntArray(32 * 32) { 0xFF shl 24 }
        val max = DemoCore.maxSecretBytes(pixels.size, 1).toInt()
        assertTrue(DemoCore.embed(pixels.copyOf(), "a".repeat(max), "p", 1))
        assertFalse(DemoCore.embed(pixels.copyOf(), "a".repeat(max + 1), "p", 1))
        assertFalse(DemoCore.embed(pixels.copyOf(), "a", "", 1))
    }
}
