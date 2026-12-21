// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.SystemClock
import java.security.MessageDigest

/** Prevent automatic history admission of a report copied by Settings.
 * The explicit Save to history action remains separate. No report text is retained. */
internal object DiagnosticClipboardGuard {
    private var digest: ByteArray? = null
    private var expires = 0L
    private fun hash(text: CharSequence) = MessageDigest.getInstance("SHA-256")
        .digest(text.toString().toByteArray(Charsets.UTF_8))
    @Synchronized fun mark(text: CharSequence) {
        digest?.fill(0)
        digest = hash(text)
        expires = SystemClock.elapsedRealtime() + 15 * 60_000L
    }
    @Synchronized fun matches(text: CharSequence): Boolean {
        val expected = digest ?: return false
        if (SystemClock.elapsedRealtime() >= expires) { clear(); return false }
        return MessageDigest.isEqual(expected, hash(text))
    }
    @Synchronized fun clear() { digest?.fill(0); digest = null; expires = 0 }
}
