package helium314.keyboard.latin

import org.junit.Assert.*
import org.junit.Test

class ClipboardPasteTransactionTest {
    private class Host : ClipboardPasteTransaction.Host {
        val inserted = StringBuilder()
        var live = true
        var receipts = true
        var commits = 0
        var failAt = -1
        var loseAt = -1
        var batches = 0
        override fun current() = live
        override fun receipt(before: Int) = if (receipts) ClipboardPasteTransaction.Receipt(
            inserted.length, inserted.length, inserted.takeLast(before).toString()) else null
        override fun beginBatch(): Boolean { batches++; return true }
        override fun endBatch() { batches-- }
        override fun commit(text: String): Boolean {
            commits++
            if (commits == failAt) return false
            inserted.append(text)
            if (commits == loseAt) live = false
            return true
        }
    }
    @Test fun smallExactAndLongReceiptAreDistinct() {
        val small = Host()
        assertEquals(ClipboardPasteTransaction.Outcome.CONFIRMED,ClipboardPasteTransaction.execute("hello 🙂",small))
        val long = Host()
        val text = "\t界🙂e\u0301\r\n".repeat(60000)
        assertEquals(ClipboardPasteTransaction.Outcome.RECEIPT_VERIFIED,ClipboardPasteTransaction.execute(text,long))
        assertEquals(text,long.inserted.toString())
        assertTrue(long.commits > 1)
        assertEquals(0,long.batches)
    }
    @Test fun missingReceiptDoesNotStartMultiPartPaste() {
        val host = Host().apply { receipts = false }
        assertEquals(ClipboardPasteTransaction.Outcome.REJECTED,ClipboardPasteTransaction.execute("x".repeat(500000),host))
        assertEquals(0,host.commits)
    }
    @Test fun stopAfterFailureOrEditorChange() {
        for (host in listOf(Host().apply { failAt=2 },Host().apply { loseAt=1 })) {
            assertEquals(ClipboardPasteTransaction.Outcome.PARTIAL,ClipboardPasteTransaction.execute("x".repeat(500000),host))
            assertTrue(host.commits <= 2)
            assertEquals(0,host.batches)
        }
    }
    @Test fun noBlindRetryAfterAcceptedDispatch() {
        val host=Host().apply { receipts=false }
        assertEquals(ClipboardPasteTransaction.Outcome.ACCEPTED_UNVERIFIED,ClipboardPasteTransaction.execute("hello",host))
        assertEquals(1,host.commits)
    }
    @Test fun directAndChunkBoundariesPreserveExactUnicode() {
        for (length in listOf(4096, 4097, 399999, 400000, 400001)) {
            val host = Host()
            val text = "x".repeat(length)
            val outcome = ClipboardPasteTransaction.execute(text, host)
            assertTrue("length=$length", outcome.verified)
            assertEquals(text, host.inserted.toString())
            assertEquals(0, host.batches)
        }
        val text = ("a👨‍👩‍👧‍👦e\u0301\r\n").repeat(40000)
        val host = Host()
        assertTrue(ClipboardPasteTransaction.execute(text, host).verified)
        assertEquals(text, host.inserted.toString())
    }
}