// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain

/** Read-only RAM snapshot for About. Never stores words, gestures or editor identity. */
internal object SwipeEngineStatus {
    @Volatile var futoState: String = "not initialized"
        private set
    @Volatile var lastContribution: String = "No completed swipe in this process"
        private set

    fun recordFutoState(state: String) { futoState = state }

    fun recordTail(nativeCore: String, nativeMain: Boolean, futoAdded: Boolean) {
        lastContribution = describeContribution(nativeCore, nativeMain, futoAdded)
    }

    fun describeContribution(nativeCore: String, nativeMain: Boolean, futoAdded: Boolean): String {
        val native = if (nativeCore.startsWith("google_")) "Google-compatible native" else "Bundled native"
        return when {
            nativeMain && futoAdded -> "$native + FUTO candidates"
            nativeMain -> "$native candidates"
            futoAdded -> "FUTO candidates"
            else -> "No primary decoder candidate (fallback may apply)"
        }
    }
}
