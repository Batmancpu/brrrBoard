package helium314.keyboard.latin.inputlogic
import org.junit.Assert.*
import org.junit.Test
class LiteralTextReplacementProtectedTest {
    @Test fun explicitRulesSkipStructuredTokensButStillEditProse() {
        val result = LiteralTextReplacement.replace("example example.com user@example.com", "example", "sample", true, false, true, protectStructured = true)
        assertEquals("sample example.com user@example.com", result?.text)
        assertEquals(1, result?.count)
        assertNull(LiteralTextReplacement.replace("123456", "123", "x", true, false, true, protectStructured = true))
    }
}
