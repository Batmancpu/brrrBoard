// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Reviewed contemporary conversational meanings, not a general language model.
 * Context is bounded and remains transient. */
public final class EmojiStripPolicy {
    static final int DEFAULT_THRESHOLD = 540;
    private static final Pattern NON_WORD = Pattern.compile("[^\\p{L}\\p{M}]+");
    private static final Pattern DISCUSSION = Pattern.compile(
            "(?:^| )(?:emoji|emojis|unicode|emoticon|meaning|definition|define|explain|translate|"
            + "algorithm|syntax|compiler|source code|test case|diagnosis|anatomy|wildfire|"
            + "accident|fatal|injury|funeral|hospital|emergency|burning|building)(?: |$)");
    private static final Pattern NEGATION = Pattern.compile(
            "(?:^| )(?:not|never|no|wasn t|isn t|don t|didn t|nahi|nahin|nhi|mat)(?: |$)");
    // These idioms contain negative words with a positive conversational meaning.
    private static final Pattern POSITIVE_IDIOM = Pattern.compile(
            "(?:^| )(?:can t stop laughing|hasi nahi ruk rahi|ate and left no crumbs|no cap)(?= |$)");
    private static final class Intent {
        final Pattern pattern;
        final String[] emojis;
        final int[] scores;
        Intent(String suffix, String[] emojis, int[] scores) {
            this.pattern = Pattern.compile("(?:^| )(?:" + suffix + ")$");
            this.emojis = emojis;
            this.scores = scores;
        }
    }
    static final class Choice {
        final String emoji;
        final int score;
        Choice(String emoji, int score) { this.emoji = emoji; this.score = score; }
    }
    private static Intent intent(String suffix, String[] emojis, int... scores) {
        return new Intent(suffix, emojis, scores);
    }
    private static final List<Intent> INTENTS = List.of(
        intent("(?:ha){2,}h?|hahaha+|lmao|lmfao|rofl|so funny|too funny|(?:was|is) hilarious|"
                + "can t stop laughing|laughing so hard|hasi nahi ruk rahi|hansi nahi ruk rahi|has has ke pagal ho gaya|bahut funny",
                new String[]{"😂","😭","💀"}, 735, 695, 665),
        intent("lol|that cracked me up|this cracked me up", new String[]{"😂","💀"}, 680, 640),
        intent("(?:performance|song|beat|track|edit|outfit|dance|show|movie|game|"
                + "video|fit|verse|design|food|that|this|it) (?:was|is) fire|"
                + "you (?:are|re) on fire|absolutely fire|straight fire|kya mast performance",
                new String[]{"🔥"}, 750),
        intent("happy birthday|many happy returns|janamdin mubarak", new String[]{"🎂","🎉","🥳"}, 735, 700, 665),
        intent("happy new year", new String[]{"🎆","🎉"}, 715, 650),
        intent("congratulations|congrats|well deserved", new String[]{"🎉","👏","🥳"}, 705, 655, 625),
        intent("thank you|thanks|thanks a lot|shukriya|bahut shukriya", new String[]{"🙏","❤️"}, 680, 610),
        intent("i love you|love you|love u", new String[]{"❤️","🥰"}, 740, 665),
        intent("miss you|miss u|sending hugs|yaad aa rahi hai", new String[]{"🥺","❤️"}, 665, 610),
        intent("pizza|order pizza|want pizza", new String[]{"🍕"}, 650),
        intent("coffee time|want coffee|grab coffee", new String[]{"☕"}, 645),
        intent("so cute|too cute|adorable", new String[]{"🥹","🥰"}, 685, 640),
        intent("so awkward|so embarrassing|i can t deal|i m exhausted", new String[]{"🫠"}, 685),
        intent("played myself|made a fool of myself", new String[]{"🤡","🫠"}, 685, 615),
        intent("yeah right|of course that happened|just my luck", new String[]{"🙃"}, 655),
        intent("roger that|on it|understood|yes sir|yes ma am", new String[]{"🫡"}, 645),
        intent("spill the tea|tell me more|what happened next", new String[]{"👀","🍿"}, 685, 620),
        intent("watching the drama|here for the drama", new String[]{"🍿","👀"}, 690, 635),
        intent("that s cap|that is cap|you re capping|stop capping", new String[]{"🧢"}, 700),
        intent("no cap|for real for real|fr fr", new String[]{"💯"}, 670),
        intent("is the goat|you re the goat|you are the goat|the greatest of all time", new String[]{"🐐","🔥"}, 710, 650),
        intent("periodt|you slayed|she slayed|ate and left no crumbs", new String[]{"💅","🔥"}, 700, 635),
        intent("glow up|main character energy|so aesthetic", new String[]{"✨"}, 680),
        intent("bruh moment|what even was that", new String[]{"🗿","💀"}, 670, 620),
        intent("kya baat|bahut badhiya|bohot badhiya", new String[]{"👏","🔥"}, 670, 615)
    );

    // IDs are the one-based positions in the shipped table. Append only. Changing
    // existing IDs or emoji positions requires a new sequence storage version.
    static int intentId(String normalized) {
        if (!isAllowed(normalized)) return 0;
        int id = 0;
        for (int i = 0; i < INTENTS.size(); i++) {
            if (!INTENTS.get(i).pattern.matcher(normalized).find()) continue;
            if (id != 0) return 0;
            id = i + 1;
        }
        return id;
    }

    static int emojiIndex(int id, String emoji) {
        if (id <= 0 || id > INTENTS.size() || emoji == null) return -1;
        final String[] choices = INTENTS.get(id - 1).emojis;
        for (int i = 0; i < choices.length; i++) if (choices[i].equals(emoji)) return i;
        return -1;
    }

    static String choiceAt(int id, int index) {
        return validChoice(id, index) ? INTENTS.get(id - 1).emojis[index] : null;
    }

    static boolean validChoice(int id, int index) {
        return id > 0 && id <= INTENTS.size() && index >= 0
                && index < INTENTS.get(id - 1).emojis.length;
    }

    private EmojiStripPolicy() {}

    static String normalize(CharSequence context) {
        if (context == null || context.length() == 0) return "";
        String raw = context.subSequence(Math.max(0, context.length() - 160),
                context.length()).toString().trim().toLowerCase(Locale.ROOT);
        if (raw.isEmpty() || raw.indexOf('@') >= 0 || raw.indexOf('/') >= 0
                || raw.indexOf('\\') >= 0 || raw.indexOf('=') >= 0
                || raw.indexOf(':') >= 0 || raw.codePoints().anyMatch(Character::isDigit)) return "";
        final int last = raw.codePointBefore(raw.length());
        if (Character.getType(last) == Character.OTHER_SYMBOL || last == 0xfe0f
                || last == 0x20e3 || (last >= 0x1f3fb && last <= 0x1f3ff)) return "";
        return NON_WORD.matcher(raw).replaceAll(" ").trim();
    }

    static boolean isAllowed(String normalized) {
        if (normalized.isEmpty() || DISCUSSION.matcher(normalized).find()) return false;
        // Only remove the exact idiom. Other negation in the clause still wins.
        final String polarity = POSITIVE_IDIOM.matcher(normalized).replaceFirst(" ").trim();
        return !NEGATION.matcher(polarity).find();
    }

    static Map<String, Choice> reviewed(String normalized) {
        final Map<String, Choice> result = new LinkedHashMap<>();
        if (!isAllowed(normalized)) return result;
        for (Intent intent : INTENTS) {
            if (!intent.pattern.matcher(normalized).find()) continue;
            for (int i = 0; i < intent.emojis.length; i++) {
                offer(result, intent.emojis[i], intent.scores[i]);
            }
        }
        return result;
    }

    static void offer(Map<String, Choice> choices, String emoji, int score) {
        final Choice previous = choices.get(emoji);
        if (previous == null || previous.score < score) choices.put(emoji, new Choice(emoji, score));
    }

    static boolean allowLegacy(String normalized, String trigger, String emoji, boolean learned,
            boolean modernMatch) {
        if (!isAllowed(normalized)) return false;
        if ("🔥".equals(emoji) || "🐐".equals(emoji) || "💀".equals(emoji) || "🧢".equals(emoji)) {
            return modernMatch || learned && !normalized.endsWith("on fire");
        }
        if (!learned && ("happy".equals(trigger) || "bhai".equals(trigger)
                || "mast".equals(trigger) || "birthday".equals(trigger)))
            return normalized.equals(trigger);
        return true;
    }

    static List<String> select(Map<String, Choice> choices, int threshold) {
        if (choices.isEmpty()) return List.of();
        final ArrayList<Choice> ordered = new ArrayList<>(choices.values());
        ordered.sort(Comparator.comparingInt((Choice c) -> c.score).reversed().thenComparing(c -> c.emoji));
        final ArrayList<String> result = new ArrayList<>(3);
        final int top = ordered.get(0).score;
        for (Choice choice : ordered) {
            final int count = result.size();
            final int floor = Math.max(threshold + count * 25, count == 2 ? 610 : count == 1 ? 575 : DEFAULT_THRESHOLD);
            if (choice.score < floor || (count > 0 && top - choice.score > 115)) break;
            result.add(choice.emoji);
            if (result.size() == 3) break;
        }
        return List.copyOf(result);
    }

    /** Preserve the original three regions, with fewer cells on narrow layouts. */
    public static int visibleCount(int count, int regionWidthPx, float density, float fontScale,
            boolean touchExploration) {
        if (count <= 0 || regionWidthPx <= 0 || density <= 0 || fontScale <= 0) return 0;
        final int cell = Math.max(1, (int) Math.ceil(density *
                (touchExploration ? 48f : 32f) * Math.max(1f, Math.min(1.5f, fontScale))));
        final int divider = Math.max(1, Math.round(density));
        return Math.min(Math.min(3, count), (regionWidthPx + divider) / (cell + divider));
    }
}
