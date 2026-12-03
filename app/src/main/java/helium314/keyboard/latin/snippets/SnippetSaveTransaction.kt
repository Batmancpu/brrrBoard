// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.snippets

internal enum class SnippetSaveResult { INVALID_DRAFT, INVALID_SOURCE, PIN_FAILED, STORE_FAILED, SAVED }

/** Commit only a validated reference. A failed rule write keeps the user's original clip pinned.
 * Success means the caller's persistence operation verified the encrypted file, not merely a tap.
 */
internal object SnippetSaveTransaction {
    fun run(validateDraft: () -> Boolean, validateSource: () -> Boolean,
            pinSource: () -> Boolean, persist: () -> Boolean): SnippetSaveResult {
        if (!runCatching(validateDraft).getOrDefault(false)) return SnippetSaveResult.INVALID_DRAFT
        if (!runCatching(validateSource).getOrDefault(false)) return SnippetSaveResult.INVALID_SOURCE
        if (!runCatching(pinSource).getOrDefault(false)) return SnippetSaveResult.PIN_FAILED
        if (!runCatching(validateSource).getOrDefault(false)) return SnippetSaveResult.INVALID_SOURCE
        if (!runCatching(persist).getOrDefault(false)) return SnippetSaveResult.STORE_FAILED
        return SnippetSaveResult.SAVED
    }
}
