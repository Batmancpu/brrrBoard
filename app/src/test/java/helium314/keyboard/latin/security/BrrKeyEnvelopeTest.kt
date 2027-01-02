// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BrrKeyEnvelopeTest {
    @Test
    fun hkdfDerivesDistinctPurposeSeparatedSubkeys() {
        val ikm = ByteArray(32) { (it * 7 + 3).toByte() }
        val k1 = BrrKeyEnvelope.hkdfSha256(ikm, BrrKeyEnvelope.Store.CLIPBOARD_TEXT.info.toByteArray())
        val k2 = BrrKeyEnvelope.hkdfSha256(ikm, BrrKeyEnvelope.Store.SMART_SNIPPETS.info.toByteArray())
        val k3 = BrrKeyEnvelope.hkdfSha256(ikm, BrrKeyEnvelope.Store.KNN_LM.info.toByteArray())
        assertFalse(k1.contentEquals(k2))
        assertFalse(k2.contentEquals(k3))
        assertFalse(k1.contentEquals(k3))
        val k1Again = BrrKeyEnvelope.hkdfSha256(ikm, BrrKeyEnvelope.Store.CLIPBOARD_TEXT.info.toByteArray())
        assertArrayEquals(k1, k1Again)
    }

    @Test
    fun zeroizeSafeWhenAlreadyLocked() {
        BrrKeyEnvelope.zeroize()
        BrrKeyEnvelope.zeroize()
    }
}
