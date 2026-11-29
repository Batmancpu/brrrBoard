// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard.clipboard;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.Region;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import helium314.keyboard.latin.R;

/**
 * Render Clipboard rows sharply only above its fixed action-row underlay.
 * The existing PanelGlassOverlayView independently records the LIVE list and
 * feeds the blurred action row and the common ABC/microphone footer.
 *
 * This prevents sharp-thumbnail ghosting beneath those two pieces of glass,
 * without changing their blur radius, appearance, positions or capture source.
 */
public final class ClipboardGlassFrameLayout extends FrameLayout {
    public ClipboardGlassFrameLayout(Context context) { super(context); }
    public ClipboardGlassFrameLayout(Context context, AttributeSet attrs) { super(context, attrs); }
    public ClipboardGlassFrameLayout(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
    }

    static int searchViewportBottom(int hostHeight, int keyboardTop, int keyboardHeight) {
        final int fallback = hostHeight - Math.max(0, keyboardHeight);
        return Math.max(0, Math.min(hostHeight, keyboardTop > 0 ? keyboardTop : fallback));
    }

    static int sharpViewportBottom(int overlayTop, int hostHeight) {
        return overlayTop > 0 ? Math.min(hostHeight, overlayTop) : hostHeight;
    }

    private View snippetScene;
    private Path snippetOcclusion;

    /** The source list remains live for the RenderNode but sharp pixels are
     * excluded wherever the scene paints its blurred replacement. */
    public void setSnippetScene(View scene, Path occlusion) {
        snippetScene = scene;
        snippetOcclusion = occlusion;
        invalidate();
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (snippetScene != null && child != snippetScene && snippetOcclusion != null
                && !snippetOcclusion.isEmpty()) {
            final int saved = canvas.save();
            try {
                canvas.clipRect(0, 0, getWidth(), getHeight());
                if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(snippetOcclusion);
                else canvas.clipPath(snippetOcclusion, Region.Op.DIFFERENCE);
                return super.drawChild(canvas, child, drawingTime);
            } finally { canvas.restoreToCount(saved); }
        }
        if (child.getId() != R.id.clipboard_list) {
            return super.drawChild(canvas, child, drawingTime);
        }
        // Search moves the real alphabet into the lower portion of this panel.
        // The old implementation disabled bottom glass in Search, which also
        // disabled its ONLY sharp-list clip and let long clips paint onto keys.
        // Protect the alphabet on every Android version; it is not glass.
        final View searchKeyboard = findViewById(R.id.clipboard_search_keyboard_host);
        if (searchKeyboard != null && searchKeyboard.getVisibility() == VISIBLE) {
            final int bottom = searchViewportBottom(getHeight(),
                    searchKeyboard.getTop(), searchKeyboard.getMeasuredHeight());
            final int saved = canvas.save();
            try {
                canvas.clipRect(0, 0, getWidth(), bottom);
                return super.drawChild(canvas, child, drawingTime);
            } finally {
                canvas.restoreToCount(saved);
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || !canvas.isHardwareAccelerated()) {
            return super.drawChild(canvas, child, drawingTime);
        }
        final View glass = findViewById(R.id.clipboard_bottom_glass);
        if (glass == null || glass.getVisibility() != VISIBLE) {
            return super.drawChild(canvas, child, drawingTime);
        }
        final int cropBottom = sharpViewportBottom(
                glass.getTop() + Math.round(glass.getTranslationY()), getHeight());
        if (cropBottom >= getHeight()) return super.drawChild(canvas, child, drawingTime);
        final int saved = canvas.save();
        try {
            canvas.clipRect(0, 0, getWidth(), cropBottom);
            return super.drawChild(canvas, child, drawingTime);
        } finally {
            canvas.restoreToCount(saved);
        }
    }
}
