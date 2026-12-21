// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import java.util.ArrayDeque;

/** Bounded process-local summaries. No editor identity or text is accepted. */
public final class PredictionTrace {
    public enum Stage { POLICY, DEMAND, QUEUED, COMPUTED, EMPTY, STALE, OWNER_BLOCKED,
        BOUND, PRE_DRAW_READY, PRE_DRAW_ALTERNATIVE, PRE_DRAW_HIDDEN, WAIT_LAYOUT, CLEARED,
        BATCH_ACTIVE, ORIGIN_SUPPRESSED, POLICY_OFF, NO_DEMAND, DICTIONARY_WAIT,
        QUERY_FAILED, PREFIX_ONLY, ALTERNATIVES, DELIVERED, CANCELLED }
    private static final int SESSIONS = 8;
    private static final long TTL = 600_000L;
    private static final class Session {
        final long created, editorGeneration;
        final boolean hostAllows, override, noLearning, restart;
        final int field;
        final int[] counts = new int[Stage.values().length];
        Stage last, outcome;
        int boundaries = 1, demandOrdinal, lateCallbacks;
        long activeSerial = -1, demandStarted;
        boolean queryFailed;
        Session(long now, long generation, int field, boolean host, boolean override, boolean noLearning, boolean restart) {
            created = now; editorGeneration = generation; this.field = field; hostAllows = host; this.override = override;
            this.noLearning = noLearning; this.restart = restart;
        }
    }
    private static final ArrayDeque<Session> sessions = new ArrayDeque<>();
    private static Session current;
    private record Failure(long at, int demand, Stage reason, String duration) {}
    private static final ArrayDeque<Failure> failures = new ArrayDeque<>();
    private static final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private static Runnable settle;
    private static void cancelSettle() {
        if (settle != null) main.removeCallbacks(settle);
        settle = null;
    }
    private PredictionTrace() {}
    public static synchronized void begin(long generation, boolean eligible, int field, boolean host, boolean override,
            boolean noLearning, boolean restart) {
        cancelSettle();
        current = null;
        if (noLearning) { clear(); return; }
        if (!eligible) return;
        long now = android.os.SystemClock.elapsedRealtime();
        prune(now);
        Session previous = sessions.peekLast();
        if (restart && previous != null && previous.editorGeneration == generation
                && previous.last == null && previous.restart
                && previous.field == field && previous.hostAllows == host && previous.override == override) {
            previous.boundaries = Math.min(10000, previous.boundaries + 1);
            current = previous;
            return;
        }
        if (sessions.size() == SESSIONS) sessions.removeFirst();
        current = new Session(now, generation, field, host, override, false, restart);
        sessions.addLast(current);
    }
    private static void prune(long now) {
        while (!sessions.isEmpty() && (now < sessions.peekFirst().created || now - sessions.peekFirst().created >= TTL))
            sessions.removeFirst();
        if (current != null && !sessions.contains(current)) current = null;
        while (!failures.isEmpty() && (now < failures.peekFirst().at || now - failures.peekFirst().at >= TTL))
            failures.removeFirst();
    }
    public static synchronized void clear() {
        cancelSettle(); current = null; sessions.clear(); failures.clear();
    }
    public static synchronized void started(long generation, long serial) {
        if (current == null || current.editorGeneration != generation) return;
        cancelSettle();
        current.activeSerial = serial;
        current.queryFailed = false;
        current.demandStarted = android.os.SystemClock.elapsedRealtime();
        current.demandOrdinal = Math.min(10000, current.demandOrdinal + 1);
        stage(Stage.QUEUED);
    }
    private static void remember(Failure failure) {
        if (failures.size() == 4) failures.removeFirst();
        failures.addLast(failure);
    }
    public static synchronized void finished(long generation, long serial, Stage outcome) {
        if (current == null || current.editorGeneration != generation) return;
        if (current.activeSerial != serial) {
            current.lateCallbacks = Math.min(10000, current.lateCallbacks + 1);
            return;
        }
        if (current.queryFailed) outcome = Stage.QUERY_FAILED;
        stage(outcome);
        if (outcome == Stage.PREFIX_ONLY || outcome == Stage.QUERY_FAILED) {
            long now = android.os.SystemClock.elapsedRealtime();
            long elapsed = Math.max(0, now - current.demandStarted);
            String bucket = elapsed < 50 ? "under_50ms" : elapsed < 150 ? "50_to_149ms"
                    : elapsed < 500 ? "150_to_499ms" : elapsed < 1500 ? "500_to_1499ms" : "1500ms_or_more";
            Failure failure = new Failure(now, current.demandOrdinal, outcome, bucket);
            if (outcome == Stage.QUERY_FAILED) remember(failure);
            else {
                Session owner = current;
                int ordinal = current.demandOrdinal;
                cancelSettle();
                settle = () -> {
                    synchronized (PredictionTrace.class) {
                        if (current == owner && current.demandOrdinal == ordinal) remember(failure);
                        settle = null;
                    }
                };
                main.postDelayed(settle, 250);
            }
        }
        current.activeSerial = -1;
    }
    public static synchronized void stage(Stage stage) {
        if (current == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now < current.created || now - current.created >= TTL) { clear(); return; }
        current.last = stage;
        switch (stage) {
            case BATCH_ACTIVE: case ORIGIN_SUPPRESSED: case POLICY_OFF: case NO_DEMAND:
            case DICTIONARY_WAIT: case QUERY_FAILED: case PREFIX_ONLY: case ALTERNATIVES:
            case STALE: case CANCELLED: case PRE_DRAW_ALTERNATIVE: case PRE_DRAW_HIDDEN:
            case OWNER_BLOCKED:
                current.outcome = stage;
                break;
            default: break;
        }
        if (current.counts[stage.ordinal()] < 10000) current.counts[stage.ordinal()]++;
    }
    /** Reject late decoder callbacks from an earlier editor. */
    public static synchronized void failed(long generation, long serial) {
        if (current != null && current.editorGeneration == generation && current.activeSerial == serial) {
            current.queryFailed = true;
            stage(Stage.QUERY_FAILED);
        }
    }
    public static synchronized void stageFor(long generation, Stage stage) {
        if (current != null && current.editorGeneration == generation) stage(stage);
    }
    /** Describes observations only. No host identity or inferred cause is retained. */
    public static synchronized String summary() {
        prune(android.os.SystemClock.elapsedRealtime());
        Session latest = sessions.peekLast();
        Stage outcome = latest == null ? null : latest.outcome;
        String next = outcome == null ? "capture_next_typing_problem" : switch (outcome) {
            case PRE_DRAW_ALTERNATIVE -> "verify_tap_in_editor";
            case POLICY_OFF, ORIGIN_SUPPRESSED, OWNER_BLOCKED, PRE_DRAW_HIDDEN -> "check_settings_and_active_owner";
            case DICTIONARY_WAIT -> "check_dictionary_readiness";
            case QUERY_FAILED, PREFIX_ONLY -> "check_dictionary_and_query";
            case STALE, CANCELLED, BATCH_ACTIVE -> "capture_after_typing_settles";
            default -> "capture_next_typing_problem";
        };
        return "prediction_observation=" + (outcome == null ? "no_eligible_outcome" : outcome.name())
                + "\nprediction_session_count=" + sessions.size() + "\nprediction_next_action=" + next + "\n";
    }
    public static synchronized String report() {
        prune(android.os.SystemClock.elapsedRealtime());
        StringBuilder out = new StringBuilder("--- prediction decision summaries (RAM, ordinary sessions) ---\n");
        int slot = 0;
        for (Session session : sessions) {
            out.append("slot=").append(++slot).append(" field_class=").append(session.field)
                .append(" host_words=").append(session.hostAllows).append(" override=").append(session.override)
                .append(" restart=").append(session.restart).append(" last=")
                .append(session.last == null ? "NONE" : session.last.name())
                .append(" outcome=").append(session.outcome == null ? "NONE" : session.outcome.name())
                .append(" boundaries=").append(session.boundaries)
                .append(" demands=").append(session.demandOrdinal)
                .append(" late_callbacks=").append(session.lateCallbacks).append('\n');
            for (Stage stage : Stage.values()) if (session.counts[stage.ordinal()] != 0)
                out.append(stage.name()).append('=').append(session.counts[stage.ordinal()]).append('\n');
        }
        for (Failure failure : failures) {
            out.append("failed_demand=").append(failure.demand).append(" reason=")
                .append(failure.reason.name()).append(" duration=").append(failure.duration).append('\n');
        }
        return out.toString();
    }
}
