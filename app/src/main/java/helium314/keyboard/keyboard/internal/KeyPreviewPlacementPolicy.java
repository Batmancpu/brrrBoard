// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.internal;

/** Keeps the active-key preview fully within its overlay without clipping. */
public final class KeyPreviewPlacementPolicy {
    private KeyPreviewPlacementPolicy() {}

    /**
     * Uses the preferred position above the key when it fits. If the top edge is
     * unavailable, tries immediately below the pressed key; otherwise clamps to
     * the closest legal position in the overlay.
     */
    public static int resolveVerticalTop(
            final int preferredTop,
            final int keyTop,
            final int keyHeight,
            final int previewHeight,
            final int containerHeight,
            final int gap) {
        final int safePreviewHeight = Math.max(0, previewHeight);
        final int safeContainerHeight = Math.max(0, containerHeight);
        if (safeContainerHeight == 0) {
            return Math.max(0, preferredTop);
        }
        final int latestTop = Math.max(0, safeContainerHeight - safePreviewHeight);
        if (preferredTop >= 0 && preferredTop <= latestTop) {
            return preferredTop;
        }
        if (preferredTop < 0) {
            if (keyTop >= Math.round(safePreviewHeight * 0.65f)) {
                return 0;
            }
            final int belowTop = Math.max(0, keyTop + Math.max(0, keyHeight) + Math.max(0, gap));
            if (belowTop <= latestTop) {
                return belowTop;
            }
        }
        return Math.max(0, Math.min(preferredTop, latestTop));
    }
}
