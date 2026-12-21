// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Process-local bounded diagnostics. Only fixed policy labels, flags, counts and geometry.
 * Never accepts editor text, identifiers, package names, provider payloads or exception messages. */
public final class PredictionDiagnostics {
    public enum Owner { EMPTY, WORDS, TOOLBAR, CLIPBOARD, EDITOR, NATIVE_PROVIDER }
    public enum InlineEvent { REQUEST, REQUEST_BLOCKED, REQUEST_FAILED, REQUEST_CREATED,
        RESPONSE_BLOCKED, RESPONSE_EMPTY, RESPONSE_ACCEPTED, WAIT_VIEW, WAIT_PANEL,
        INFLATE_STARTED, INFLATE_OK, INFLATE_NULL, INFLATE_FAILED, INFLATE_UNAVAILABLE, CLOSED }
    public enum Delivery { REQUESTED, NOT_ELIGIBLE, SUPPRESSED, STALE, EMPTY, DELIVERED,
        COMPUTED, QUERY_FAILED, RECOVERY_REQUESTED, OWNER_BLOCKED, WORDS_BOUND, WINDOW_NOT_READY }
    public enum Boundary { START, RESTART, VIEW_REPLACED, HIDE, FINISH, PROFILE_CHANGE }
    private static final int LIMIT = 48;
    private static final ArrayDeque<String> events = new ArrayDeque<>(LIMIT);
    private static final Map<String,String> last = new HashMap<>();
    private static boolean privateSession;
    private static boolean lastEventWasBoundary;
    private static Boundary lastBoundary;
    private static int boundaryCount;
    private PredictionDiagnostics() {}
    private static synchronized void record(String category, String value) {
        lastEventWasBoundary = false;
        if (privateSession || value.equals(last.put(category, value))) return;
        if (events.size() >= LIMIT) events.removeFirst();
        events.addLast(category + " " + value);
    }
    public static synchronized void newEditor() { newEditor(false); }

    public static synchronized void newEditor(boolean restarting) {
        privateSession = false;
        last.remove("editor"); last.remove("prediction"); last.remove("delivery"); last.remove("geometry");
        last.remove("inline");
        boundary(restarting ? Boundary.RESTART : Boundary.START);
    }

    /** Coalesce only adjacent identical lifecycle boundaries in the bounded report. */
    public static synchronized void boundary(Boundary boundary) {
        if (privateSession || boundary == null) return;
        if (lastEventWasBoundary && lastBoundary == boundary && !events.isEmpty()) {
            events.removeLast();
            boundaryCount = Math.min(1000, boundaryCount + 1);
        } else {
            boundaryCount = 1;
            lastBoundary = boundary;
        }
        if (events.size() >= LIMIT) events.removeFirst();
        final String label = switch (boundary) {
            case START -> "editor_session";
            case RESTART -> "restart";
            case VIEW_REPLACED -> "view_replaced";
            case HIDE -> "hide";
            case FINISH -> "finish";
            case PROFILE_CHANGE -> "profile_change";
        };
        events.addLast("boundary " + label + " count=" + boundaryCount);
        lastEventWasBoundary = true;
    }
    /** Purge prior observations and suppress all events until the next editor. */
    public static synchronized void privateBoundary() {
        privateSession = true;
        events.clear();
        last.clear();
        lastEventWasBoundary = false;
        lastBoundary = null;
        boundaryCount = 0;
        emojiTaps = 0;
        emojiPasses = 0;
    }
    public static void editor(helium314.keyboard.latin.brain.BrContextPolicy.Field field,
            int inputClass, int variation, int flags, boolean noLearning, boolean hostAllows,
            boolean overrideAllowed, boolean overrideActive, boolean dictionaryEligible, boolean wordsVisible, boolean reserved) {
        record("editor", "class=" + field.name() + " input_class=" + inputClass + " variation=" + variation
                + " flags=0x" + Integer.toHexString(flags) + " no_learning=" + noLearning
                + " host_words=" + hostAllows + " override_eligible=" + overrideAllowed
                + " override_active=" + overrideActive + " dictionary_eligible=" + dictionaryEligible + " words_visible=" + wordsVisible
                + " reserved=" + reserved);
    }
    public static void prediction(String reason, boolean dictionaryReady, boolean suppressed, boolean provider) {
        String safe = switch (reason) {
            case "PRIVACY_RESTRICTION", "PER_APP_OVERRIDE", "USER_DISABLED", "EDITOR_RESTRICTION",
                 "TOOLBAR_MODE", "WORDS", "DICTIONARY_UNAVAILABLE", "PREDICTION_PENDING_OR_EMPTY",
                 "RENDER_NOT_VISIBLE", "DICTATION_SUPPRESSION", "NATIVE_AUTOFILL",
                 "PROVIDER_RENDER_UNAVAILABLE", "CONTEXTUAL_ACCESSORY" -> reason;
            default -> "OTHER";
        };
        record("prediction", "reason=" + safe + " dictionary_ready=" + dictionaryReady
                + " origin_suppressed=" + suppressed + " native_owner=" + provider);
    }
    public static void delivery(Delivery event) {
        record("delivery", event.name()); TypingCapture.event(event);

    }
    public static void inline(InlineEvent event, int count) {
        record("inline", event.name() + " count=" + Math.max(0, Math.min(100, count)));
    }
    public static void geometry(int width, int height, int containerHeight, int rowWidth,
            int rowHeight, Owner owner, boolean compact) {
        record("geometry", "strip=" + width + "x" + height + " container_h=" + containerHeight
                + " row=" + rowWidth + "x" + rowHeight + " owner=" + owner.name() + " compact=" + compact);
    }
    private static long emojiTaps, emojiPasses;
    public static void emojiStrip(int count, int width, int leadingMargin) {
        record("emoji_strip", "cells=" + Math.max(0, Math.min(3, count))
                + " width_px=" + Math.max(0, width) + " leading_margin_px=" + Math.max(0, leadingMargin));
    }
    public static synchronized void emojiOpportunity(boolean selected) {
        if (privateSession) return;
        if (selected) emojiTaps++; else emojiPasses++;
    }
    public static synchronized String report() {
        final StringBuilder out = new StringBuilder("--- prediction / native autofill (content-free, last ")
                .append(LIMIT).append(" transitions) --- emoji_opportunities taps=")
                .append(emojiTaps).append(" passes=").append(emojiPasses).append('\n');
        for (String event : events) out.append(event).append('\n');
        return out.toString();
    }
}
