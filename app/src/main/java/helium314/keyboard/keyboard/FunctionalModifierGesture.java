// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard;

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.Constants;

/** Per-pointer, content-free functional gesture state. No editor text or MotionEvents retained. */
public final class FunctionalModifierGesture {
    public enum Outcome { DISCARD, RESTORE_SOURCE, KEEP_DESTINATION, COMMIT }
    public final int origin;
    public final long token;
    private final boolean fromAlphabet;
    private final int slop;
    private int downX, downY;
    private boolean travelled, dragging, numpadArmed, chorded;

    public FunctionalModifierGesture(int origin, long token, boolean fromAlphabet,
            int slop, int x, int y) {
        this.origin = origin;
        this.token = token;
        this.fromAlphabet = fromAlphabet;
        this.slop = Math.max(1, slop);
        rebase(x, y);
    }

    public static boolean isOrigin(int code) {
        return code == KeyCode.SHIFT || code == KeyCode.SYMBOL_ALPHA
                || code == KeyCode.SYMBOL || code == KeyCode.ALPHA;
    }

    public static boolean isModeKey(int code) {
        return code == KeyCode.SYMBOL_ALPHA || code == KeyCode.SYMBOL || code == KeyCode.ALPHA;
    }

    public static boolean isTextTarget(int code) {
        return code == KeyCode.MULTIPLE_CODE_POINTS ||
                (Character.isValidCodePoint(code) && !Character.isISOControl(code) && !(code >= 0xd800 && code <= 0xdfff)
                 && code != Constants.CODE_SPACE);
    }

    public void rebase(int x, int y) { downX = x; downY = y; }

    public void updateTravel(int x, int y) {
        long dx = (long) x - downX, dy = (long) y - downY;
        if (Math.abs(dx) >= slop || Math.abs(dy) >= slop) {
            travelled = true;
            numpadArmed = false;
        }
    }

    public boolean hasTravelled() { return travelled; }
    public boolean isChorded() { return chorded; }
    public void markChord() { chorded = true; numpadArmed = false; }
    public boolean isDragging() { return dragging; }
    public void startDrag() { dragging = true; numpadArmed = false; }

    public boolean armNumpad() {
        if (fromAlphabet && (origin == KeyCode.SYMBOL_ALPHA || origin == KeyCode.SYMBOL) && !travelled && !dragging && !chorded) {
            numpadArmed = true;
        }
        return numpadArmed;
    }

    public boolean shouldOpenNumpad() { return numpadArmed && !travelled && !dragging && !chorded; }

    public Outcome releaseOutcome(boolean realUp, boolean ownerCurrent, boolean enabled, int code) {
        if (!realUp || !ownerCurrent) return Outcome.RESTORE_SOURCE;
        if (enabled && code == Constants.CODE_SPACE)
            return isModeKey(origin) ? Outcome.KEEP_DESTINATION : Outcome.RESTORE_SOURCE;
        return enabled && isTextTarget(code) ? Outcome.COMMIT : Outcome.RESTORE_SOURCE;
    }
}
