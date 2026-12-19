// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain;

import android.os.Build;
import android.os.Trace;
import helium314.keyboard.latin.BuildConfig;

/** Debug-only system trace spans. Names contain fixed numeric categories only. */
public final class BoardPerfTrace {
    public static final int KEY_DISPATCH = 1, EDITOR_IPC = 2, SUGGESTIONS = 3,
            CLIPBOARD_BIND = 4, HAPTIC = 5, LAYOUT = 6;
    private BoardPerfTrace() {}
    public static boolean begin(int category) {
        if (!BuildConfig.DEBUG || Build.VERSION.SDK_INT < 29 || !Trace.isEnabled()
                || category < 1 || category > 6) return false;
        Trace.beginSection(NAMES[category]);
        return true;
    }
    private static final String[] NAMES = {"", "board.1", "board.2", "board.3",
            "board.4", "board.5", "board.6"};
    public static void end(boolean started) { if (started) Trace.endSection(); }
}
