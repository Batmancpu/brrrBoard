// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

import org.junit.Assert.*
import org.junit.Test

class SnippetSaveTransactionTest {
    @Test fun successfulSaveValidatesBeforeAndAfterPin() {
        val calls = mutableListOf<String>()
        val result = SnippetSaveTransaction.run(
            { calls.add("draft"); true }, { calls.add("source"); true },
            { calls.add("pin"); true }, { calls.add("persist"); true })
        assertEquals(SnippetSaveResult.SAVED, result)
        assertEquals(listOf("draft","source","pin","source","persist"), calls)
    }
    @Test fun invalidDraftAndSourceDoNotPinOrPersist() {
        assertEquals(SnippetSaveResult.INVALID_DRAFT, SnippetSaveTransaction.run({false},{error("source")},{error("pin")},{error("persist")}))
        assertEquals(SnippetSaveResult.INVALID_SOURCE, SnippetSaveTransaction.run({true},{false},{error("pin")},{error("persist")}))
    }
    @Test fun pinFailureDoesNotPersist() {
        var writes = 0
        assertEquals(SnippetSaveResult.PIN_FAILED, SnippetSaveTransaction.run({true},{true},{false},{writes++; true}))
        assertEquals(0,writes)
    }
    @Test fun changedSourceAfterPinCannotPersist() {
        var validations = 0
        var writes = 0
        assertEquals(SnippetSaveResult.INVALID_SOURCE, SnippetSaveTransaction.run({true},{++validations == 1},{true},{writes++; true}))
        assertEquals(0,writes)
    }
    @Test fun storeFailureAndExceptionCannotReportSuccess() {
        assertEquals(SnippetSaveResult.STORE_FAILED, SnippetSaveTransaction.run({true},{true},{true},{false}))
        assertEquals(SnippetSaveResult.STORE_FAILED, SnippetSaveTransaction.run({true},{true},{true},{throw IllegalStateException()}))
    }
}
