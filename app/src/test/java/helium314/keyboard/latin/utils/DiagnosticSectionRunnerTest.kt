// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class DiagnosticSectionRunnerTest {
    @Test fun failuresAndTimeoutsDoNotHideOtherSections() {
        val executor = ThreadPoolExecutor(1, 2, 1, TimeUnit.SECONDS, ArrayBlockingQueue(2))
        val release = CountDownLatch(1)
        try {
            val runner = DiagnosticSectionRunner(500, 5000, executor)
            assertEquals("broken=unavailable", runner.collect("broken") { error("private canary") })
            assertEquals("invalid=invalid", runner.collect("invalid") { "" })
            assertEquals("slow=timed_out", runner.collect("slow") { release.await(); "late" })
            assertEquals("healthy=ok", runner.collect("healthy") { "healthy=ok" })
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun oversizedUtf8SectionIsRejectedAndLaterSectionsStillRun() {
        val executor = ThreadPoolExecutor(1, 2, 1, TimeUnit.SECONDS, ArrayBlockingQueue(2))
        try {
            val runner = DiagnosticSectionRunner(500, 5000, executor)
            assertEquals("oversized=invalid", runner.collect("oversized") { "\uD83D\uDE00".repeat(4097) })
            assertEquals("healthy=ok", runner.collect("healthy") { "healthy=ok" })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun exactUtf8ByteLimitIsAccepted() {
        val executor = ThreadPoolExecutor(1, 2, 1, TimeUnit.SECONDS, ArrayBlockingQueue(2))
        try {
            val runner = DiagnosticSectionRunner(500, 5000, executor)
            val boundary = "\uD83D\uDE00".repeat(4096)
            assertEquals(boundary, runner.collect("boundary") { boundary })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun exhaustedBudgetDoesNotRunContributors() {
        val runner = DiagnosticSectionRunner(totalTimeoutMs = 0)
        assertEquals("expired=timed_out", runner.collect("expired") { error("must not run") })
    }

    @Test fun oversizedSectionIsRejectedAndLaterSectionsStillRun() {
        val executor = ThreadPoolExecutor(1, 2, 1, TimeUnit.SECONDS, ArrayBlockingQueue(2))
        try {
            val runner = DiagnosticSectionRunner(500, 5000, executor)
            assertEquals("oversized=invalid", runner.collect("oversized") { "x".repeat(16_385) })
            assertEquals("healthy=ok", runner.collect("healthy") { "healthy=ok" })
        } finally {
            executor.shutdownNow()
        }
    }
}
