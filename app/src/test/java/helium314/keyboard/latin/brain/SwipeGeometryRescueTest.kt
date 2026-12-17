// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeGeometryRescueTest {
    @Test fun builtInDecoderIsAvailableWithoutImportedNativeLibrary() {
        assertTrue(SwipeGeometryRescue.isStandaloneDecoderAvailable())
    }
    @Test fun sparseReversingStrokeRecoversExactMainLexiconSeed() {
        val centers = mapOf('w' to SwipeGeometryRescue.Point(1.0, 0.0),
            'o' to SwipeGeometryRescue.Point(8.0, 0.0),
            'r' to SwipeGeometryRescue.Point(3.0, 0.0),
            'd' to SwipeGeometryRescue.Point(2.5, 1.0))
        val trace = listOf(centers.getValue('w'), SwipeGeometryRescue.Point(4.5, 0.0),
            centers.getValue('o'), SwipeGeometryRescue.Point(5.5, 0.0),
            centers.getValue('r'), SwipeGeometryRescue.Point(2.75, 0.5), centers.getValue('d'))
        val hints = SwipeGeometryRescue.hints(trace, centers, 1.0)
        assertEquals("word", SwipeGeometryRescue.recallCandidates(hints) { null }.first().second)
    }

    private val keys = mapOf(
        'h' to SwipeGeometryRescue.Point(5.0, 10.0),
        'a' to SwipeGeometryRescue.Point(0.0, 10.0),
        'p' to SwipeGeometryRescue.Point(9.0, 0.0),
        'y' to SwipeGeometryRescue.Point(5.0, 0.0),
        'q' to SwipeGeometryRescue.Point(0.0, 0.0)
    )

    private fun segment(a: SwipeGeometryRescue.Point, b: SwipeGeometryRescue.Point) =
        (0..10).map { fraction ->
            val portion = fraction / 10.0
            SwipeGeometryRescue.Point(a.x + (b.x - a.x) * portion,
                a.y + (b.y - a.y) * portion)
        }

    @Test fun cornersRecoverWordShapeMissedByExistingNativeCandidates() {
        val trace = listOf('h', 'a', 'p', 'y').zipWithNext().flatMap { (a, b) ->
            segment(keys.getValue(a), keys.getValue(b))
        }
        val hints = SwipeGeometryRescue.hints(trace, keys, 2.0)
        assertTrue("expected hapy spelling seed, got $hints", hints.contains("hapy"))
    }

    @Test fun denseTouchSamplingRetainsCornersWithoutDiscardingTheStroke() {
        val trace = listOf('h', 'a', 'p', 'y').zipWithNext().flatMap { (a, b) ->
            val from = keys.getValue(a); val to = keys.getValue(b)
            (0..120).map { i -> val t = i / 120.0
                SwipeGeometryRescue.Point(from.x + (to.x - from.x) * t,
                    from.y + (to.y - from.y) * t)
            }
        }
        assertTrue(trace.size > 256)
        assertTrue(SwipeGeometryRescue.acceptsPointerCount(trace.size))
        assertTrue(SwipeGeometryRescue.hints(trace, keys, 2.0).contains("hapy"))
        assertTrue(!SwipeGeometryRescue.acceptsPointerCount(1025))
    }

    @Test fun rejectsTapJitterAndUnboundedGesture() {
        assertEquals(emptyList<String>(), SwipeGeometryRescue.hints(
            listOf(keys.getValue('h')), keys, 2.0))
        assertEquals(emptyList<String>(), SwipeGeometryRescue.hints(
            listOf(keys.getValue('h'), keys.getValue('h'), keys.getValue('h')), keys, 2.0))
        assertEquals(emptyList<String>(), SwipeGeometryRescue.hints(
            listOf(keys.getValue('h'), SwipeGeometryRescue.Point(1000.0, 1000.0),
                keys.getValue('p')), keys, 2.0))
    }

    @Test fun typedLexicalRescueIsBoundedWithoutNativeDecoderReentry() {
        val variants = SwipeGeometryRescue.lexicalVariants("hapy")
        assertTrue(variants.contains("happy"))
        assertTrue(SwipeGeometryRescue.lexicalVariants("hap").contains("happy"))
        assertTrue(variants.size <= 14)
        assertTrue(SwipeGeometryRescue.lexicalVariants("ha!").isEmpty())
    }

    @Test fun additionalSeedSharesExistingDictionaryWorkBudget() {
        val candidates = SwipeGeometryRescue.recallCandidates(listOf("hapy", "hap", "hapt")) { null }.toList()
        assertTrue(candidates.size <= 28)
        assertEquals(candidates.size, candidates.map { it.second }.distinct().size)
        assertTrue(candidates.any { it.first == "hapt" })
        assertTrue(candidates.any { it.second == "happy" })
    }

    @Test fun unambiguousPrimaryIsTriedBeforeAdditionalSeedsAndGenerationIsLazy() {
        val visited = mutableListOf<String>()
        val first = SwipeGeometryRescue.recallCandidates(listOf("hapy", "hap", "hapt")) {
            visited.add(it)
            null
        }.first()
        assertEquals("hapy" to "hapy", first)
        assertEquals(listOf("hapy"), visited)
    }

    @Test fun ambiguousEndpointAllowsOneNearbyAlternative() {
        val trace = listOf(keys.getValue('h'), keys.getValue('a'),
            keys.getValue('p'), SwipeGeometryRescue.Point(7.1, 0.0))
            .zipWithNext().flatMap { (a, b) -> segment(a, b) }
        val hints = SwipeGeometryRescue.hints(trace, keys, 4.0)
        assertTrue("expected hapy alternative, got $hints", hints.contains("hapy"))
        assertTrue(hints.size <= 3)
    }

    @Test fun independentLexicalRescueMayRecoverMissingHappy() {
        assertTrue(SwipeGeometryRescue.couldMatchSeed("hapy", "happy"))
        assertTrue(SwipeGeometryRescue.couldMatchSeed("hap", "happy"))
        assertTrue(!SwipeGeometryRescue.couldMatchSeed("hap", "zapt"))
        assertTrue(!SwipeGeometryRescue.couldMatchSeed("hapy", "birthday"))
    }
}
