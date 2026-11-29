// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BrContextActionsTest {
    @Test fun arithmeticIsDecimalBoundedAndPrecedenceAware() {
        assertEquals("14", BrContextActions.calculation("2 + 3 × 4")?.insertion)
        assertEquals("20", BrContextActions.calculation("(2 + 3) × 4")?.insertion)
        assertEquals("0.3", BrContextActions.calculation("0.1 + 0.2")?.insertion)
        assertEquals("-2", BrContextActions.calculation("2 - 4")?.insertion)
        assertEquals("-2", BrContextActions.calculation("2 − 4")?.insertion)
        assertEquals("= 5", BrContextActions.calculation("2 + 3=")?.label)
        assertEquals(" 5", BrContextActions.calculationInsertion("2 + 3 ="))
        listOf("2/0", "2 +", "123456789012345678901 * 2", "(1 + 2", "2 3", "2026-11-29", "9876543210", "123-456-789").forEach {
            assertNull("$it", BrContextActions.calculation(it))
        }
        assertNull(BrContextActions.calculation("(((((((((1))))))))) + 1"))
    }

    @Test fun conversionIsLocalDimensionSafeAndTemperatureAware() {
        assertEquals("5000 m", BrContextActions.unitConversion("5 km to m")?.insertion)
        assertEquals("182.88 cm", BrContextActions.unitConversion("6 ft in cm")?.insertion)
        assertEquals("154.324 lb", BrContextActions.unitConversion("70 kg to lb")?.insertion)
        assertEquals("32 °F", BrContextActions.unitConversion("0 C to F")?.insertion)
        assertEquals("273.15 K", BrContextActions.unitConversion("0 C to K")?.insertion)
        assertEquals("32 °F", BrContextActions.unitConversion("0 Celsius to Fahrenheit")?.insertion)
        assertEquals("120 min", BrContextActions.unitConversion("2 hours to minutes")?.insertion)
        assertNull(BrContextActions.unitConversion("2 kg to km"))
        assertNull(BrContextActions.unitConversion("-300 C to F"))
        assertNull(BrContextActions.unitConversion("2 dollars to euros"))
    }

    @Test fun domainsDatesListsAndBracketsStayExplicit() {
        assertEquals("om", BrContextActions.domainCompletions("example.c").first().insertion)
        assertEquals("n", BrContextActions.domainCompletions("example.co.i").first().insertion)
        assertEquals(".co.in", BrContextActions.domainCompletions("example.co.i").first().label)
        assertEquals("ail.com", BrContextActions.emailDomainCompletions("person@gm").first().insertion)
        assertTrue(BrContextActions.emailDomainCompletions("person@custom.org").isEmpty())
        assertTrue(BrContextActions.domainCompletions("example.com/path").isEmpty())
        assertEquals("Dec 31, 2026", BrContextActions.dateCompletion("tomorrow", LocalDate.of(2026, 12, 30), java.util.Locale.US)?.insertion)
        assertEquals("Jan 1, 2027", BrContextActions.explicitDateCompletion("date: tomorrow", LocalDate.of(2026, 12, 31), java.util.Locale.US)?.insertion)
        assertNull(BrContextActions.explicitDateCompletion("tomorrow", LocalDate.of(2026, 12, 31), java.util.Locale.US))
        assertEquals("2. ", BrContextActions.listContinuation("1. Milk", false, false, false)?.marker)
        assertEquals("(3) ", BrContextActions.listContinuation("(2) Item", false, false, false)?.marker)
        assertEquals("4) ", BrContextActions.listContinuation("3) Item", false, false, false)?.marker)
        assertNull(BrContextActions.listContinuation("1. Milk", true, false, false))
        assertNull(BrContextActions.listContinuation("1. Milk", false, false, true))
        assertEquals("- ", BrContextActions.listContinuation("- Milk", false, false, false)?.marker)
        assertEquals(")", BrContextActions.bracketPair('(', null, false, false, false)?.insertion)
        assertNull(BrContextActions.bracketPair('(', ')', false, false, false))
        assertNull(BrContextActions.bracketPair('(', null, false, true, false))
    }
}
