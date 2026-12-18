// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.emoji;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.os.UserManager;
import android.text.InputType;
import android.util.AtomicFile;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import helium314.keyboard.latin.brain.BrainLearningVault;
import helium314.keyboard.latin.brain.BrainPerformanceMetrics;
import helium314.keyboard.latin.settings.Settings;
import helium314.keyboard.latin.utils.KtxKt;
import helium314.keyboard.latin.utils.NoBackupStorageMigration;

/**
 * The single offline Emoji recommender feeding typing, Smart/Recent and idle Search.
 * Reviewed semantic phrases + encrypted per-app/field selection patterns + Recents.
 * Never stores the typed text, app package or field identifiers; never inserts itself.
 */
public final class BrrSmartEmojiEngine {
    private static final String FILE_NAME = "br_brain_emoji_patterns_v1.bin";
    private static final Object LOCK = new Object();
    private static final BrrEmojiPatternModel MODEL = new BrrEmojiPatternModel();
    private static final AtomicBoolean WARMED = new AtomicBoolean();
    private static volatile boolean loaded;
    private static volatile boolean storageWritable;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        final Thread thread = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, "brr-smart-emoji");
        thread.setDaemon(true);
        return thread;
    });

    public static final class Pick {
        public final String emoji;
        public final String explanation;
        public final int confidence;
        Pick(final String emoji, final String explanation, final int confidence) {
            this.emoji = emoji;
            this.explanation = explanation;
            this.confidence = confidence;
        }
    }

    private BrrSmartEmojiEngine() { }

    /** Rebuilds display-only labels from the immutable candidate snapshot, without reranking. */
    public static List<Pick> picksFromSnapshot(final List<String> ranked, final int max) {
        if (ranked == null || max <= 0 || ranked.isEmpty()) return List.of();
        final ArrayList<Pick> picks = new ArrayList<>(Math.min(max, ranked.size()));
        for (final String emoji : ranked) {
            if (emoji == null || emoji.isEmpty()) continue;
            picks.add(new Pick(emoji, "smart suggestion", Math.max(1, 1000 - picks.size())));
            if (picks.size() >= max) break;
        }
        return List.copyOf(picks);
    }

    public static void warm(@NonNull final Context context) {
        if (!userUnlocked(context)) return;
        if (!WARMED.compareAndSet(false, true)) return;
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!NoBackupStorageMigration.migrateEncryptedRecord(app, FILE_NAME)) {
                WARMED.set(false);
                return;
            }
            loadOnce(app);
        });
    }

    private static boolean userUnlocked(@NonNull final Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true;
        final UserManager manager = context.getSystemService(UserManager.class);
        return manager != null && manager.isUserUnlocked();
    }

    private static void loadOnce(final Context app) {
        synchronized (LOCK) {
            if (loaded) return;
            try {
                final AtomicFile file = new AtomicFile(new File(app.getNoBackupFilesDir(), FILE_NAME));
                if (file.getBaseFile().isFile()) {
                    final byte[] encrypted = file.readFully();
                    final byte[] data = BrainLearningVault.open(encrypted);
                    final String serialized = new String(data, StandardCharsets.UTF_8);
                    if (!(serialized.startsWith("v1\n") || serialized.startsWith("v2\n"))
                            || serialized.length() > 24000) throw new IllegalStateException("Invalid Emoji store");
                    MODEL.deserialize(serialized, System.currentTimeMillis());
                }
                storageWritable = true;
            } catch (Exception ignored) {
                // Do not overwrite unreadable authenticated storage.
                storageWritable = false;
            }
            loaded = true;
        }
    }

    private static String scope(final EditorInfo editor) {
        if (editor == null) return "";
        // fieldId is hashed with the package: no raw app name or field ID on disk.
        final String app = editor.packageName == null ? "" : editor.packageName;
        if (app.isEmpty()) return "";
        return BrrEmojiPatternModel.appScope(app + "#" + editor.fieldId,
                editor.inputType & InputType.TYPE_MASK_VARIATION);
    }

    private static String appScope(final EditorInfo editor) {
        return editor == null ? "" : BrrEmojiPatternModel.appScope(editor.packageName, 0);
    }

    private static boolean personalizationAllowed(final Context context) {
        return KtxKt.prefs(context).getBoolean(Settings.PREF_KEY_USE_PERSONALIZED_DICTS, true);
    }

    /** Called exactly once after the user actually selects an Emoji in an eligible host field. */
    public static void learn(@NonNull final Context context, final EditorInfo editor,
            final CharSequence previousContext, final String emoji) {
        if (!EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !personalizationAllowed(context)
                || emoji == null || emoji.isEmpty() || !userUnlocked(context)) return;
        final String fieldScope = scope(editor);
        final String appScope = appScope(editor);
        // Only the bounded ephemeral suffix reaches the worker. It is hashed before persistence.
        final String suffix = previousContext == null ? "" : previousContext.subSequence(
                Math.max(0, previousContext.length() - 160), previousContext.length()).toString();
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!NoBackupStorageMigration.migrateEncryptedRecord(app, FILE_NAME)) return;
            loadOnce(app);
            if (!storageWritable || !personalizationAllowed(app) || !userUnlocked(app)) return;
            final String serialized;
            synchronized (LOCK) {
                final long now = System.currentTimeMillis();
                MODEL.learn(fieldScope, appScope, suffix, emoji, now);
                MODEL.noteAppChoice(appScope, true, now);
                serialized = MODEL.serialize(now);
            }
            persist(app, serialized);
        });
    }

    /** One eligible, visibly passed opportunity, not a decoder refresh. */
    public static void noteDeclinedOpportunity(@NonNull final Context context, final EditorInfo editor) {
        if (!EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !personalizationAllowed(context) || !userUnlocked(context)) return;
        final String scope = appScope(editor);
        if (scope.isEmpty()) return;
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!NoBackupStorageMigration.migrateEncryptedRecord(app, FILE_NAME)) return;
            loadOnce(app);
            if (!storageWritable || !personalizationAllowed(app) || !userUnlocked(app)) return;
            final String serialized;
            synchronized (LOCK) {
                final long now = System.currentTimeMillis();
                MODEL.noteAppChoice(scope, false, now);
                serialized = MODEL.serialize(now);
            }
            persist(app, serialized);
        });
    }

    /** Credit only a completed, host-verified sequence. IDs refer to shipped choices. */
    public static void noteSequence(@NonNull final Context context, final EditorInfo editor,
            final int intent, final int first, final int next, final int length) {
        if (!EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !personalizationAllowed(context) || !userUnlocked(context)) return;
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!NoBackupStorageMigration.migrateEncryptedRecord(app, FILE_NAME)) return;
            loadOnce(app);
            if (!storageWritable || !personalizationAllowed(app) || !userUnlocked(app)) return;
            final String serialized;
            synchronized (LOCK) {
                final long now = System.currentTimeMillis();
                MODEL.sequences.note(intent, first, next, length, now);
                serialized = MODEL.serialize(now);
            }
            persist(app, serialized);
        });
    }

    public static int sequenceIntent(final CharSequence context) {
        return EmojiStripPolicy.intentId(EmojiStripPolicy.normalize(context));
    }

    public static int sequenceChoice(final int intent, final String emoji) {
        return EmojiStripPolicy.emojiIndex(intent, emoji);
    }

    public static boolean prefersStop(@NonNull final Context context, final EditorInfo editor,
            final int intent, final int first) {
        if (!loaded || !EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !personalizationAllowed(context)) return false;
        synchronized (LOCK) {
            return MODEL.sequences.mode(intent, first, System.currentTimeMillis())
                    == EmojiSequencePreferences.Mode.STOP;
        }
    }

    @Nullable
    public static String preferredSequenceNext(@NonNull final Context context, final EditorInfo editor,
            final int intent, final int first) {
        if (!loaded || !EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !personalizationAllowed(context)) return null;
        synchronized (LOCK) {
            return MODEL.sequences.preferredNext(intent, first, System.currentTimeMillis());
        }
    }

    private static void persist(final Context app, final String serialized) {
        final AtomicFile file = new AtomicFile(new File(app.getNoBackupFilesDir(), FILE_NAME));
        FileOutputStream out = null;
        try {
            final byte[] plain = serialized.getBytes(StandardCharsets.UTF_8);
            final byte[] sealed = BrainLearningVault.seal(plain);
            out = file.startWrite();
            out.write(sealed);
            file.finishWrite(out);
        } catch (Exception ignored) {
            if (out != null) file.failWrite(out);
            // Never write a plaintext fallback or leak the context to logs.
        }
    }

    /**
     * Shared ranking. stripOnly never returns a generic/frequency-only Emoji;
     * Smart/idle Search additionally receive personal Recents and safe defaults.
     */
    public static List<Pick> suggest(@NonNull final Context context, final EditorInfo editor,
            final CharSequence previousContext, final int max, final boolean stripOnly) {
        if (max <= 0 || !EmojiContextEligibility.isEligible(editor,
                Settings.getValues().mIncognitoModeEnabled)) return List.of();
        final long started = BrainPerformanceMetrics.begin();
        try {
        final String text = previousContext == null ? "" : previousContext.toString();
        final Map<String, Pick> choices = new HashMap<>();

        for (final EmojiContextScorer.Candidate candidate : EmojiContextScorer.rank(text, false)) {
            final int confidence = candidate.confidence;
            if (!stripOnly || confidence >= 520) {
                choices.put(candidate.emoji, new Pick(candidate.emoji,
                        candidate.matchedTrigger, confidence));
            }
        }
        final boolean personal = personalizationAllowed(context);
        if (personal && loaded) {
            final List<BrrEmojiPatternModel.Prediction> learned;
            synchronized (LOCK) {
                learned = MODEL.predict(scope(editor), appScope(editor), text, System.currentTimeMillis());
            }
            for (final BrrEmojiPatternModel.Prediction candidate : learned) {
                if (stripOnly && candidate.confidence < 500) continue;
                final Pick previous = choices.get(candidate.emoji);
                // Prioritize clear phrase cues over a merely frequent but unrelated Emoji.
                final int confidence = candidate.confidence;
                if (previous == null || confidence > previous.confidence)
                    choices.put(candidate.emoji, new Pick(candidate.emoji, "your recent phrasing", confidence));
            }
        }
        if (!stripOnly && personal) {
            final List<String> recentEmojis = EmojiPalettesView.AdaptiveEmojiEngine
                    .getFastRowEmojis(context, Math.max(max, 10));
            for (int i = 0; i < recentEmojis.size(); ++i) {
                final String emoji = recentEmojis.get(i);
                choices.putIfAbsent(emoji, new Pick(emoji, "recently used", 90 - i));
            }
        }
        final ArrayList<Pick> ordered = new ArrayList<>(choices.values());
        ordered.sort(Comparator.comparingInt((Pick p) -> p.confidence)
                .reversed().thenComparing(p -> p.emoji));
        return List.copyOf(ordered.subList(0, Math.min(max, ordered.size())));
        } finally {
            BrainPerformanceMetrics.end(BrainPerformanceMetrics.Stage.SMART_EMOJI, started);
        }
    }

    /** Strict typing strip ranking, independent of the broader Smart panel snapshot. */
    public static List<String> stripPicks(@NonNull final Context context, final EditorInfo editor,
            final CharSequence previousContext, final List<Pick> ranked) {
        if (!EmojiContextEligibility.isEligible(editor, Settings.getValues().mIncognitoModeEnabled)
                || !userUnlocked(context)) return List.of();
        final long started = BrainPerformanceMetrics.begin();
        try {
            final String normalized = EmojiStripPolicy.normalize(previousContext);
            if (!EmojiStripPolicy.isAllowed(normalized)) return List.of();
            final Map<String, EmojiStripPolicy.Choice> choices = EmojiStripPolicy.reviewed(normalized);
            final boolean personal = personalizationAllowed(context);
            int threshold = EmojiStripPolicy.DEFAULT_THRESHOLD;
            if (personal && loaded) {
                synchronized (LOCK) {
                    threshold = MODEL.stripThreshold(appScope(editor), System.currentTimeMillis());
                }
            }
            for (Pick pick : ranked) {
                final boolean learned = personal && "your recent phrasing".equals(pick.explanation);
                final EmojiStripPolicy.Choice modern = choices.get(pick.emoji);
                if (!EmojiStripPolicy.allowLegacy(normalized, pick.explanation, pick.emoji,
                        learned, modern != null)) continue;
                if (learned && modern != null) {
                    EmojiStripPolicy.offer(choices, pick.emoji, modern.score
                            + Math.min(150, Math.max(0, pick.confidence - 320) * 3 / 5));
                } else if (pick.confidence >= (learned ? 500 : 520)) {
                    EmojiStripPolicy.offer(choices, pick.emoji, pick.confidence + (learned ? 35 : 0));
                }
            }
            return EmojiStripPolicy.select(choices, threshold);
        } finally {
            BrainPerformanceMetrics.end(BrainPerformanceMetrics.Stage.EMOJI_STRIP, started);
        }
    }

    /** Local erase for a future BR Brain dashboard control; no text data ever returns. */
    public static int learnedPatternCount() {
        if (!loaded) return 0;
        synchronized (LOCK) { return MODEL.size(); }
    }

    /** A zero count is not evidence of an empty store until its async load completes. */
    public static boolean isLoaded() { return loaded; }

    /** Erases only contextual associations, preserving actual Emoji Recents. */
    public static void forgetLearnedPatterns(@NonNull final Context context) {
        forgetLearnedPatterns(context, null);
    }

    /** Completion is posted only AFTER queued writes and erase finish, on the main thread. */
    public static void forgetLearnedPatterns(@NonNull final Context context,
            @Nullable final Runnable onCompleted) {
        final Context app = context.getApplicationContext();
        IO.execute(() -> {
            synchronized (LOCK) {
                MODEL.deserialize("v1\n", System.currentTimeMillis());
                loaded = true;
                storageWritable = false;
            }
            new AtomicFile(new File(app.getNoBackupFilesDir(), FILE_NAME)).delete();
            new AtomicFile(new File(app.createDeviceProtectedStorageContext()
                    .getNoBackupFilesDir(), FILE_NAME)).delete();
            storageWritable = userUnlocked(app);
            if (onCompleted != null) new Handler(Looper.getMainLooper()).post(onCompleted);
        });
    }
}
