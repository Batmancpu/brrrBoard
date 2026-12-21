// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions;

/** Editor-local, content-free prediction policy. Host dictation is inferred, never observed directly. */
public final class ChatGptVoiceSuggestionStability {
    public enum Origin { NONE, MANUAL, SWIPE, CLIPBOARD, CURSOR, HOST_EDIT, EXTERNAL_DICTATION, BOARD_DICTATION }
    public static final long SETTLE_MS = 500L;
    public static final long STREAM_GAP_MS = 1200L;
    private static final long LOCAL_ECHO_MS = 250L;
    private Origin origin = Origin.NONE;
    private boolean boardActive;
    private int caret = -1;
    private boolean atEnd;
    private boolean hostComposition;
    private long lastLocal = -1L, lastHost = -1L, holdUntil;
    private int hostBurst;
    private static final java.util.concurrent.atomic.AtomicLong hostEdits = new java.util.concurrent.atomic.AtomicLong();
    private static final java.util.concurrent.atomic.AtomicLong deferred = new java.util.concurrent.atomic.AtomicLong();

    public void resetEditor() {
        origin = Origin.NONE; boardActive = false; caret = -1; atEnd = false; hostComposition = false;
        lastLocal = -1L; lastHost = -1L; holdUntil = 0L; hostBurst = 0;
    }
    public Origin origin() { return origin; }
    public boolean isBoardActive() { return boardActive; }
    public boolean hasHostComposition() { return hostComposition; }
    public void anchor(int start, int end, boolean verifiedEnd) {
        caret = start >= 0 && start == end ? end : -1;
        atEnd = caret >= 0 && verifiedEnd;
    }
    public void noteLocal(Origin local, long now) {
        if (local != Origin.MANUAL && local != Origin.SWIPE && local != Origin.CLIPBOARD
                && local != Origin.CURSOR) throw new IllegalArgumentException("local origin");
        // Explicit board dictation owns suppression until its lifecycle ends.
        // Manual input may release inferred host speech, but cannot end a live
        // microphone session by changing the current origin.
        if (boardActive) return;
        origin = local; lastLocal = now; lastHost = -1L; holdUntil = 0L; hostComposition = false; hostBurst = 0;
        if (local == Origin.CURSOR) atEnd = false;
    }
    public void noteExpectedSelection(int oldStart, int oldEnd, int newStart, int newEnd) {
        if (oldStart == oldEnd && oldEnd == caret && atEnd && newStart == newEnd
                && newEnd >= 0 && origin != Origin.CURSOR) anchor(newStart,newEnd,true);
        else if (newStart != caret || newEnd != caret) anchor(newStart,newEnd,false);
    }
    public void beginBoardDictation() { boardActive = true; noteBoardText(); }
    public void noteBoardText() { hostComposition = false; origin = Origin.BOARD_DICTATION; lastHost = -1L; holdUntil = 0L; }
    public boolean endBoardDictation() {
        if (!boardActive) return false;
        boardActive = false;
        if (origin != Origin.BOARD_DICTATION) return false;
        origin = Origin.NONE;
        return true;
    }
    public Origin noteUnexpectedSelection(int oldStart,int oldEnd,int newStart,int newEnd,
            boolean verifiedEnd,boolean hostComposing,long now) {
        return noteUnexpectedSelection(oldStart, oldEnd, newStart, newEnd, verifiedEnd, hostComposing, false, now);
    }
    public Origin noteUnexpectedSelection(int oldStart,int oldEnd,int newStart,int newEnd,
            boolean verifiedEnd,boolean hostComposing,boolean matchesExpectedCaret,long now) {
        boolean oldAtEnd = atEnd && caret == oldEnd && oldStart == oldEnd;
        anchor(newStart,newEnd,verifiedEnd);
        if (boardActive && origin == Origin.BOARD_DICTATION) return origin;
        if (lastLocal >= 0 && now >= lastLocal && now-lastLocal < LOCAL_ECHO_MS) return origin;
        // A delayed local caret acknowledgement with a shortened composing
        // span is synchronization, not positive evidence of host speech.
        final boolean localMutation = origin == Origin.MANUAL || origin == Origin.SWIPE || origin == Origin.CLIPBOARD;
        if (localMutation && matchesExpectedCaret && lastLocal >= 0 && now >= lastLocal
                && now-lastLocal <= SETTLE_MS) return origin;
        boolean append = oldAtEnd && verifiedEnd && oldEnd >= 0 && newStart == newEnd && newEnd > oldEnd;
        boolean replacement = origin == Origin.EXTERNAL_DICTATION && now < holdUntil && oldAtEnd && verifiedEnd
                && hostComposing && newStart == newEnd && newEnd >= 0;
        if (!append && !replacement) {
            origin = Origin.CURSOR; holdUntil = 0L; lastHost = -1L; hostComposition = false; hostBurst = 0; return origin;
        }
        boolean repeated = lastHost >= 0 && now >= lastHost && now-lastHost <= STREAM_GAP_MS;
        // Repeated composing updates are only evidence, not proof of speech.
        // An idle gap always releases inferred ownership, including replacements.
        hostBurst = repeated ? Math.min(8, hostBurst + 1) : 1;
        origin = repeated && (hostComposing || hostComposition || hostBurst >= 3)
                ? Origin.EXTERNAL_DICTATION : Origin.HOST_EDIT;
        hostComposition = hostComposing;
        lastHost = now; holdUntil = now + recoveryDelayMillis(); hostEdits.incrementAndGet();
        return origin;
    }
    public boolean shouldSuppress(long now) {
        return origin == Origin.BOARD_DICTATION
                || ((origin == Origin.EXTERNAL_DICTATION || origin == Origin.HOST_EDIT) && now < holdUntil);
    }
    public long recoveryDelayMillis() {
        // A host without composing spans needs three consecutive end edits.
        // The bounded quiet period can cover short speech pauses.
        if (origin == Origin.EXTERNAL_DICTATION && !hostComposition && hostBurst >= 3) return 2400L;
        return origin == Origin.EXTERNAL_DICTATION ? STREAM_GAP_MS : SETTLE_MS;
    }
    public boolean settleHostEdit(long now) {
        if ((origin != Origin.HOST_EDIT && origin != Origin.EXTERNAL_DICTATION) || now < holdUntil) return false;
        origin = Origin.NONE; hostComposition = false; lastHost = -1L; holdUntil = 0L; hostBurst = 0; return true;
    }
    public static void recordDeferredSuggestion() { deferred.incrementAndGet(); }
    public static Snapshot snapshot() { return new Snapshot(hostEdits.get(), deferred.get()); }
    public static void reset() { hostEdits.set(0); deferred.set(0); }
    public static final class Snapshot {
        public final long hostEditCount, deferredSuggestionCount;
        private Snapshot(long a,long b) { hostEditCount=a; deferredSuggestionCount=b; }
    }
}
