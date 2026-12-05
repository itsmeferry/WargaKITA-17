package id.kebonagung.rt17.wargakita

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NativeMessageProtocolTest {
    private val trustedOrigin = "https://appassets.androidplatform.net"

    @Test
    fun acceptsKnownMethodWithExactEnvelope() {
        val request = NativeMessageProtocol.parse(
            """{"id":"wk-1","method":"getVersionCode","args":{}}""",
            trustedOrigin,
            true
        )
        assertEquals("wk-1", request.id)
        assertEquals("getVersionCode", request.method)
        assertEquals(0, request.args.length())
    }

    @Test
    fun rejectsMalformedJsonAndUnexpectedEnvelopeKeys() {
        assertThrows(IllegalArgumentException::class.java) {
            NativeMessageProtocol.parse("{broken", trustedOrigin, true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            NativeMessageProtocol.parse(
                """{"id":"wk-1","method":"getVersionCode","args":{},"extra":true}""",
                trustedOrigin,
                true
            )
        }
    }

    @Test
    fun rejectsInvalidIdsMethodsAndArgumentTypes() {
        val invalid = listOf(
            """{"id":"","method":"getVersionCode","args":{}}""",
            """{"id":7,"method":"getVersionCode","args":{}}""",
            """{"id":"wk-1","method":7,"args":{}}""",
            """{"id":"wk-1","method":"unknownNativeMethod","args":{}}""",
            """{"id":"wk-1","method":"getVersionCode","args":[]}"""
        )
        invalid.forEach { raw ->
            assertThrows("Must reject: $raw", Exception::class.java) {
                NativeMessageProtocol.parse(raw, trustedOrigin, true)
            }
        }
    }

    @Test
    fun rejectsUntrustedOriginsAndSubframesBeforeDispatch() {
        assertThrows(SecurityException::class.java) {
            NativeMessageProtocol.parse(
                """{"id":"wk-1","method":"getVersionCode","args":{}}""",
                "https://evil.example",
                true
            )
        }
        assertThrows(SecurityException::class.java) {
            NativeMessageProtocol.parse(
                """{"id":"wk-1","method":"getVersionCode","args":{}}""",
                trustedOrigin,
                false
            )
        }
    }

    @Test
    fun rejectsOversizedMessages() {
        val oversized = " ".repeat(NativeMessageProtocol.MAX_MESSAGE_CHARS + 1)
        assertThrows(IllegalArgumentException::class.java) {
            NativeMessageProtocol.parse(oversized, trustedOrigin, true)
        }
    }
}
