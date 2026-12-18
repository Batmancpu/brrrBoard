// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded aggregate of verified completed sequences. Contains only shipped IDs. */
final class EmojiSequencePreferences {
    static final int MAX_RECORDS = 64;
    static final long PERIOD = 14L * 86400000L;
    static final long EXPIRY = 45L * 86400000L;
    enum Mode { NEUTRAL, STOP, REPEAT, MIX }

    private static final class Counts {
        int stop, repeat, mix, shortRun, longRun, next;
        long last;
        Counts(long now) { last = now; }
        void age(long now) {
            int periods = (int) Math.min(5, Math.max(0, (now - last) / PERIOD));
            if (periods == 0) return;
            stop >>= periods; repeat >>= periods; mix >>= periods;
            shortRun >>= periods; longRun >>= periods; next = 0;
            last += periods * PERIOD;
        }
        void halve() {
            stop >>= 1; repeat >>= 1; mix >>= 1; shortRun >>= 1; longRun >>= 1;
        }
    }
    private final LinkedHashMap<String, Counts> records = new LinkedHashMap<>();
    private static String key(int intent, int choice) { return intent + "." + choice; }

    void note(int intent, int first, int next, int length, long now) {
        if (!EmojiStripPolicy.validChoice(intent, first) || now <= 0 || length < 1
                || (length > 1 && !EmojiStripPolicy.validChoice(intent, next))) return;
        String key = key(intent, first);
        Counts c = records.remove(key);
        if (c == null || now < c.last || now - c.last > EXPIRY) c = new Counts(now);
        c.age(now);
        if (c.stop + c.repeat + c.mix >= 31) c.halve();
        if (length == 1) c.stop++;
        else if (first == next) {
            c.repeat++;
            if (length == 2) c.shortRun++; else c.longRun++;
        } else {
            c.mix++;
            c.next = next + 1;
        }
        c.last = now;
        records.put(key, c);
        while (records.size() > MAX_RECORDS) records.remove(records.keySet().iterator().next());
    }

    Mode mode(int intent, int first, long now) {
        Counts original = records.get(key(intent, first));
        if (original == null || now < original.last || now - original.last > EXPIRY) return Mode.NEUTRAL;
        int periods = (int) Math.min(5, (now - original.last) / PERIOD);
        int stop = original.stop >> periods, repeat = original.repeat >> periods, mix = original.mix >> periods;
        int total = stop + repeat + mix;
        if (total < 3) return Mode.NEUTRAL;
        int best = Math.max(stop, Math.max(repeat, mix));
        int second = stop == best ? Math.max(repeat, mix) : repeat == best ? Math.max(stop, mix) : Math.max(stop, repeat);
        if (best - second < 2 || (best + 1) * 100 < (total + 3) * 60) return Mode.NEUTRAL;
        return best == stop ? Mode.STOP : best == repeat ? Mode.REPEAT : Mode.MIX;
    }

    String preferredNext(int intent, int first, long now) {
        if (mode(intent, first, now) != Mode.MIX) return null;
        Counts c = records.get(key(intent, first));
        return c == null ? null : EmojiStripPolicy.choiceAt(intent, c.next - 1);
    }

    void clear() { records.clear(); }
    void appendTo(StringBuilder out) {
        for (Map.Entry<String, Counts> entry : records.entrySet()) {
            Counts c = entry.getValue();
            out.append("s.").append(entry.getKey()).append('\t').append(c.stop).append('\t')
                    .append(c.repeat).append('\t').append(c.mix).append('\t').append(c.shortRun)
                    .append('\t').append(c.longRun).append('\t').append(c.next).append('\t')
                    .append(c.last).append('\n');
        }
    }
    void readLine(String line, long now) {
        String[] p = line.split("\\t", -1);
        if (p.length != 8 || !p[0].matches("s\\.[0-9]{1,2}\\.[0-9]")) return;
        try {
            String[] id = p[0].split("\\.");
            int intent = Integer.parseInt(id[1]), choice = Integer.parseInt(id[2]);
            if (!EmojiStripPolicy.validChoice(intent, choice)) return;
            Counts c = new Counts(Long.parseLong(p[7]));
            c.stop = Integer.parseInt(p[1]); c.repeat = Integer.parseInt(p[2]); c.mix = Integer.parseInt(p[3]);
            c.shortRun = Integer.parseInt(p[4]); c.longRun = Integer.parseInt(p[5]); c.next = Integer.parseInt(p[6]);
            if (c.stop < 0 || c.repeat < 0 || c.mix < 0 || c.stop + c.repeat + c.mix > 31
                    || c.stop > 31 || c.repeat > 31 || c.mix > 31 || c.shortRun < 0 || c.longRun < 0
                    || c.shortRun > 31 || c.longRun > 31 || c.next < 0 || c.next > 3
                    || c.last <= 0 || c.last > now || now - c.last > EXPIRY
                    || records.size() >= MAX_RECORDS) return;
            records.put(key(intent, choice), c);
        } catch (IllegalArgumentException ignored) { }
    }
}
