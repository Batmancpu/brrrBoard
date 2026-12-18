// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bounded, local Emoji-to-context associations. No sentence or app name is stored.
 * The caller encrypts serialized records; fingerprints are not anonymous by themselves.
 */
final class BrrEmojiPatternModel {
    static final int MAX_RECORDS = 144;
    static final long MAX_AGE_MS = 45L * 24L * 60L * 60L * 1000L;
    private static final Pattern WORDS = Pattern.compile("[\\p{L}][\\p{L}\\p{M}'’]*");
    private static final int MAX_INPUT_CHARS = 160;
    final EmojiSequencePreferences sequences = new EmojiSequencePreferences();
    private final LinkedHashMap<String, Record> records = new LinkedHashMap<>();
    private static final int MAX_APP_PROFILES = 48;
    private static final long DECAY_PERIOD_MS = 14L * 86400000L;
    private final LinkedHashMap<String, AppProfile> appProfiles = new LinkedHashMap<>();

    private static final class AppProfile {
        final int selected, declined;
        final long lastUsed;
        AppProfile(int selected, int declined, long lastUsed) {
            this.selected = selected;
            this.declined = declined;
            this.lastUsed = lastUsed;
        }
    }

    /** Local aggregated preferences, not a history of typed content or events. */
    void noteAppChoice(String app, boolean selected, long now) {
        if (app == null || !app.matches("a[0-9a-f]{20}f0") || now <= 0) return;
        prune(now);
        final AppProfile old = appProfiles.remove(app);
        final int age = old == null ? 0 : (int) ((now - old.lastUsed) / DECAY_PERIOD_MS);
        int yes = old == null ? 0 : Math.max(0, old.selected - age);
        int no = old == null ? 0 : Math.max(0, old.declined - age);
        if (selected) {
            yes = Math.min(24, yes + 2);
            no = Math.max(0, no - 2);
        } else {
            no = Math.min(24, no + 1);
            if (no % 4 == 0) yes = Math.max(0, yes - 1);
        }
        appProfiles.put(app, new AppProfile(yes, no, now));
        while (appProfiles.size() > MAX_APP_PROFILES)
            appProfiles.remove(appProfiles.keySet().iterator().next());
    }

    int stripThreshold(String app, long now) {
        final AppProfile p = appProfiles.get(app);
        if (p == null || now < p.lastUsed || now - p.lastUsed > MAX_AGE_MS)
            return EmojiStripPolicy.DEFAULT_THRESHOLD;
        final int age = (int) ((now - p.lastUsed) / DECAY_PERIOD_MS);
        final int yes = Math.max(0, p.selected - age);
        final int no = Math.max(0, p.declined - age);
        return EmojiStripPolicy.DEFAULT_THRESHOLD
                + Math.min(250, Math.max(0, no - yes - 3) * 16);
    }

    int appProfileCount() { return appProfiles.size(); }

    static final class Prediction {
        final String emoji;
        final int confidence;
        Prediction(final String emoji, final int confidence) {
            this.emoji = emoji;
            this.confidence = confidence;
        }
    }

    private static final class Record {
        String emoji;
        int count;
        long lastUsed;
        Record(final String emoji, final int count, final long lastUsed) {
            this.emoji = emoji;
            this.count = count;
            this.lastUsed = lastUsed;
        }
    }

    private static List<String> suffixes(final CharSequence context) {
        if (context == null || context.length() == 0) return List.of();
        final String text = context.subSequence(Math.max(0, context.length() - MAX_INPUT_CHARS),
                context.length()).toString().toLowerCase(Locale.ROOT);
        if (text.indexOf('@') >= 0 || text.indexOf('/') >= 0
                || text.indexOf('\\') >= 0 || text.indexOf('=') >= 0
                || text.indexOf(':') >= 0) return List.of();
        final Matcher matcher = WORDS.matcher(text);
        final ArrayList<String> tokens = new ArrayList<>();
        while (matcher.find()) {
            final String word = matcher.group();
            if (word.length() > 30 || word.length() < 2) continue;
            tokens.add(word);
            if (tokens.size() > 18) tokens.remove(0);
        }
        final ArrayList<String> suffixes = new ArrayList<>();
        final int size = tokens.size();
        for (int n = 1; n <= 3 && n <= size; ++n) {
            suffixes.add(String.join(" ", tokens.subList(size - n, size)));
        }
        return suffixes;
    }

    private static String fingerprint(final String phrase) {
        try {
            final byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(phrase.getBytes(StandardCharsets.UTF_8));
            final StringBuilder out = new StringBuilder(20);
            for (int i = 0; i < 10; ++i) {
                out.append(Character.forDigit((digest[i] >>> 4) & 0xf, 16));
                out.append(Character.forDigit(digest[i] & 0xf, 16));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String appScope(final String packageName, final int inputVariation) {
        if (packageName == null || packageName.isEmpty()) return "";
        return "a" + fingerprint(packageName) + "f" + inputVariation;
    }

    void learn(final String appScope, final CharSequence context, final String emoji,
            final long now) {
        learn(appScope, "", context, emoji, now);
    }

    void learn(final String fieldScope, final String appScope, final CharSequence context,
            final String emoji, final long now) {
        if (emoji == null || emoji.isEmpty() || emoji.length() > 32 || now <= 0
                || emoji.indexOf('\t') >= 0 || emoji.indexOf('\n') >= 0) return;
        final List<String> suffixes = suffixes(context);
        if (suffixes.isEmpty()) return;
        prune(now);
        for (int n = 0; n < suffixes.size(); ++n) {
            final String digest = fingerprint(suffixes.get(n));
            increment("g", digest, emoji, now);
            if (fieldScope != null && !fieldScope.isEmpty()) increment(fieldScope, digest, emoji, now);
            if (appScope != null && !appScope.isEmpty() && !appScope.equals(fieldScope))
                increment(appScope, digest, emoji, now);
        }
        trim();
    }

    private void increment(final String scope, final String digest, final String emoji, final long now) {
        final String key = scope + "." + digest + "." + emoji;
        final Record previous = records.remove(key);
        final int count = previous == null ? 1 : Math.min(32, previous.count + 1);
        records.put(key, new Record(emoji, count, now));
    }

    List<Prediction> predict(final String appScope, final CharSequence context, final long now) {
        return predict(appScope, "", context, now);
    }

    List<Prediction> predict(final String fieldScope, final String appScope,
            final CharSequence context, final long now) {
        final List<String> suffixes = suffixes(context);
        if (suffixes.isEmpty()) return List.of();
        final HashMap<String, Integer> scores = new HashMap<>();
        for (int n = 0; n < suffixes.size(); ++n) {
            final int wordCount = n + 1;
            final String digest = fingerprint(suffixes.get(n));
            addScores(scores, "g." + digest + ".", wordCount, false, now);
            if (fieldScope != null && !fieldScope.isEmpty())
                addScores(scores, fieldScope + "." + digest + ".", wordCount, true, now);
            if (appScope != null && !appScope.isEmpty() && !appScope.equals(fieldScope))
                addScores(scores, appScope + "." + digest + ".", wordCount, true, now);
        }
        final ArrayList<Prediction> ranked = new ArrayList<>();
        for (final Map.Entry<String, Integer> entry : scores.entrySet()) {
            ranked.add(new Prediction(entry.getKey(), entry.getValue()));
        }
        ranked.sort(Comparator.comparingInt((Prediction p) -> p.confidence)
                .reversed().thenComparing(p -> p.emoji));
        return ranked;
    }

    private void addScores(final Map<String, Integer> output, final String prefix,
            final int words, final boolean scoped, final long now) {
        for (final Map.Entry<String, Record> entry : records.entrySet()) {
            if (!entry.getKey().startsWith(prefix)) continue;
            final Record record = entry.getValue();
            final long age = now - record.lastUsed;
            if (age < 0 || age > MAX_AGE_MS) continue;
            final int effectiveCount = Math.max(0, record.count - (int) (age / (14L * 86400000L)));
            if (effectiveCount == 0) continue;
            final int confidence = 165 + 85 * words + 36 * Math.min(8, effectiveCount)
                    + (scoped ? 45 : 0);
            output.merge(record.emoji, confidence, Math::max);
        }
    }

    String serialize(final long now) {
        prune(now);
        final StringBuilder result = new StringBuilder("v2\n");
        for (final Map.Entry<String, Record> entry : records.entrySet()) {
            final Record record = entry.getValue();
            result.append(entry.getKey()).append('\t').append(record.count)
                    .append('\t').append(record.lastUsed).append('\n');
        }
        for (final Map.Entry<String, AppProfile> entry : appProfiles.entrySet()) {
            final AppProfile profile = entry.getValue();
            result.append("p.").append(entry.getKey()).append('\t').append(profile.selected)
                    .append('\t').append(profile.declined).append('\t').append(profile.lastUsed).append('\n');
        }
        sequences.appendTo(result);
        return result.toString();
    }

    void deserialize(final String serialized, final long now) {
        records.clear();
        appProfiles.clear();
        sequences.clear();
        if (serialized == null || !(serialized.startsWith("v1\n") || serialized.startsWith("v2\n"))
                || serialized.length() > 24000) return;
        final String[] lines = serialized.split("\n");
        for (int i = 1; i < lines.length && i <= MAX_RECORDS + MAX_APP_PROFILES + EmojiSequencePreferences.MAX_RECORDS; ++i) {
            if (lines[i].startsWith("s.")) { sequences.readLine(lines[i], now); continue; }
            final String[] pieces = lines[i].split("\\t", -1);
            if (pieces.length == 4 && pieces[0].matches("p\\.a[0-9a-f]{20}f0")) {
                try {
                    final int yes = Integer.parseInt(pieces[1]);
                    final int no = Integer.parseInt(pieces[2]);
                    final long last = Long.parseLong(pieces[3]);
                    if (yes >= 0 && yes <= 24 && no >= 0 && no <= 24 && last > 0
                            && last <= now && now - last <= MAX_AGE_MS && appProfiles.size() < MAX_APP_PROFILES)
                        appProfiles.put(pieces[0].substring(2), new AppProfile(yes, no, last));
                } catch (IllegalArgumentException ignored) { }
                continue;
            }
            if (pieces.length != 3 || records.size() >= MAX_RECORDS) continue;
            final String key = pieces[0];
            final String[] split = key.split("\\.", 3);
            if (split.length != 3 || !split[1].matches("[0-9a-f]{20}")
                    || !(split[0].equals("g") || split[0].matches("a[0-9a-f]{20}f[0-9]+"))) continue;
            try {
                final String emoji = split[2];
                final int count = Integer.parseInt(pieces[1]);
                final long lastUsed = Long.parseLong(pieces[2]);
                if (emoji.isEmpty() || emoji.length() > 32 || count < 1 || count > 32
                        || lastUsed > now || now - lastUsed > MAX_AGE_MS) continue;
                records.put(key, new Record(emoji, count, lastUsed));
            } catch (IllegalArgumentException ignored) { // Corrupt individual record is skipped.
            }
        }
        trim();
    }

    int size() { return records.size(); }

    private void prune(final long now) {
        appProfiles.entrySet().removeIf(entry -> entry.getValue().lastUsed > now
                || now - entry.getValue().lastUsed > MAX_AGE_MS);
        final Iterator<Map.Entry<String, Record>> iterator = records.entrySet().iterator();
        while (iterator.hasNext()) {
            final Record record = iterator.next().getValue();
            if (record.lastUsed > now || now - record.lastUsed > MAX_AGE_MS) iterator.remove();
        }
    }

    private void trim() {
        while (records.size() > MAX_RECORDS) records.remove(records.keySet().iterator().next());
    }
}
