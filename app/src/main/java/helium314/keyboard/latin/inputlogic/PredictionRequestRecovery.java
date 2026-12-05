// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

/** UI-thread-only, content-free ordinary request bookkeeping. Strict delivery
 * validation remains authoritative; no more than two retries per demand. */
final class PredictionRequestRecovery {
    private long generation = -1L;
    private long latestSerial = -1L;
    private boolean inFlight;
    private int retriesLeft;
    private void enter(long editor) {
        if (generation == editor) return;
        generation = editor;
        latestSerial = -1L;
        inFlight = false;
        retriesLeft = 2;
    }
    void demand(long editor) {
        enter(editor);
        retriesLeft = 2;
    }
    void started(long editor, long serial) {
        enter(editor);
        latestSerial = serial;
        inFlight = true;
    }
    void completed(long editor, long serial) {
        if (generation == editor && latestSerial == serial) inFlight = false;
    }
    boolean hasCurrent(long editor, long serial) {
        return generation == editor && latestSerial == serial && inFlight;
    }
    boolean claimReplacement(long rejectedEditor, long currentEditor, long rejectedSerial,
            long currentSerial, boolean queued, boolean eligible) {
        if (!eligible || queued || rejectedEditor != currentEditor || generation != currentEditor)
            return false;
        if (latestSerial == currentSerial && (inFlight || latestSerial > rejectedSerial)) return false;
        if (retriesLeft <= 0) return false;
        --retriesLeft;
        return true;
    }
}
