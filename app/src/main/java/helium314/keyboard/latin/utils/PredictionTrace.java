// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Bounded process-local summaries. No editor identity or text is accepted. */
public final class PredictionTrace {
    public enum Stage { POLICY, DEMAND, QUEUED, COMPUTED, EMPTY, STALE, OWNER_BLOCKED,
        BOUND, PRE_DRAW_READY, PRE_DRAW_ALTERNATIVE, PRE_DRAW_HIDDEN, WAIT_LAYOUT, CLEARED }
    private static final int SESSIONS = 8;
    private static final long TTL = 600_000L;
    private static final class Session {
        final long created;
        final boolean hostAllows, override, noLearning, restart;
        final int field;
        final int[] counts = new int[Stage.values().length];
        Stage last;
        int boundaries = 1;
        Session(long now, int field, boolean host, boolean override, boolean noLearning, boolean restart) {
            created = now; this.field = field; hostAllows = host; this.override = override;
            this.noLearning = noLearning; this.restart = restart;
        }
    }
    private static final ArrayDeque<Session> sessions = new ArrayDeque<>();
    private static Session current;
    private PredictionTrace() {}
    public static synchronized void begin(boolean eligible, int field, boolean host, boolean override,
            boolean noLearning, boolean restart) {
        current = null;
        if (noLearning) { clear(); return; }
        if (!eligible) return;
        long now = android.os.SystemClock.elapsedRealtime();
        prune(now);
        if (sessions.size() == SESSIONS) sessions.removeFirst();
        Session previous = sessions.peekLast();
        if (restart && previous != null && previous.last == null && previous.restart
                && previous.field == field && previous.hostAllows == host && previous.override == override) {
            previous.boundaries = Math.min(10000, previous.boundaries + 1);
            current = previous;
            return;
        }
        current = new Session(now, field, host, override, false, restart);
        sessions.addLast(current);
    }
    private static void prune(long now) {
        while (!sessions.isEmpty() && (now < sessions.peekFirst().created || now - sessions.peekFirst().created >= TTL))
            sessions.removeFirst();
        if (current != null && !sessions.contains(current)) current = null;
    }
    public static synchronized void clear() { current = null; sessions.clear(); }
    public static synchronized void stage(Stage stage) {
        if (current == null) return;
        long now = android.os.SystemClock.elapsedRealtime();
        if (now < current.created || now - current.created >= TTL) { clear(); return; }
        current.last = stage;
        if (current.counts[stage.ordinal()] < 10000) current.counts[stage.ordinal()]++;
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
                .append(" boundaries=").append(session.boundaries).append('\n');
            for (Stage stage : Stage.values()) if (session.counts[stage.ordinal()] != 0)
                out.append(stage.name()).append('=').append(session.counts[stage.ordinal()]).append('\n');
        }
        return out.toString();
    }
}
