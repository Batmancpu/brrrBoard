package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class ClipboardTextCapacityTest {
    @Test fun sizesAndExactEncoding() {
        for (n in listOf(4095,4096,4097,10000,50000,100000,250000,500000)) {
            val text = "x".repeat(n)
            assertEquals(n, ClipboardTextCapacity.encodedSize(text))
            assertTrue(ClipboardTextCapacity.accepts(text))
            assertFalse(ClipboardEntityExtractor.excludeFromAutomaticHistory(text))
        }
        val sample = "\t  नमस्ते 🙂 e\u0301\r\n"
        assertEquals(sample.toByteArray(Charsets.UTF_8).size, ClipboardTextCapacity.encodedSize(sample))
        assertFalse(ClipboardTextCapacity.accepts("\uD800"))
        assertFalse(ClipboardTextCapacity.accepts("\uDC00"))
        assertFalse(ClipboardTextCapacity.accepts("x".repeat(ClipboardTextCapacity.MAX_CLIP_BYTES + 1)))
        assertTrue(ClipboardTextCapacity.accepts("界".repeat(500000)))
    }
    @Test fun terminologyDoesNotMeanASecretValue() {
        val prose = "Password policies must be tested.\nAPI key handling is documented.\nAccess token rotation is required.\nPrivate-key handling and recovery code procedures.\nCredit card data protection.\n"
        assertFalse(ClipboardEntityExtractor.excludeFromAutomaticHistory(prose.repeat(1000)))
        assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory("Password: security"))
        assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory("Password is huntertwo"))
        assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory("Recovery code: x"))
    }
    @Test fun credentialsAtEveryOffsetRemainBlocked() {
        val safe = "Ordinary engineering notes.\n".repeat(5000)
        for (secret in listOf("password: abc123", "Bearer abcdefghijk",
            "https://example.org/" + "x".repeat(600) + "?token=opaque",
            "OTP: 123456", "4111 1111 1111 1111", "-----BEGIN PRIVATE KEY-----")) {
            for (position in listOf(0, safe.length/2, safe.length)) {
                val text = safe.substring(0,position) + "\n" + secret + "\n" + safe.substring(position)
                assertTrue(ClipboardEntityExtractor.excludeFromAutomaticHistory(text))
            }
        }
    }
}