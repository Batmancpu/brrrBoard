// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;

/** Test APK only. All text and web content is synthetic and local. */
public final class SyntheticEditorActivity extends Activity {
    private EditText editor;
    private int mode;
    private boolean rejectReads, removeComposition;
    public int commits;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        editor = new EditText(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection base = super.onCreateInputConnection(info);
                if (base == null) return null;
                return new InputConnectionWrapper(base, false) {
                    @Override public CharSequence getTextBeforeCursor(int n, int flags) {
                        return rejectReads ? null : super.getTextBeforeCursor(n, flags);
                    }
                    @Override public boolean setComposingText(CharSequence text, int cursor) {
                        return removeComposition ? super.commitText(text, cursor) : super.setComposingText(text, cursor);
                    }
                    @Override public boolean commitText(CharSequence text, int cursor) {
                        commits++;
                        return super.commitText(text, cursor);
                    }
                };
            }
        };
        root.addView(editor);
        Button flags = new Button(this);
        flags.setText("Cycle editor flags");
        flags.setOnClickListener(v -> {
            int[] types = { InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_FILTER };
            editor.setInputType(types[++mode % types.length]);
            editor.requestFocus();
        });
        root.addView(flags);
        Button reads = new Button(this);
        reads.setText("Toggle unavailable reads");
        reads.setOnClickListener(v -> rejectReads = !rejectReads);
        root.addView(reads);
        Button spans = new Button(this);
        spans.setText("Toggle removed composing spans");
        spans.setOnClickListener(v -> removeComposition = !removeComposition);
        root.addView(spans);
        WebView web = new WebView(this);
        web.getSettings().setBlockNetworkLoads(true);
        web.getSettings().setJavaScriptEnabled(false);
        web.loadDataWithBaseURL(null, "<html><body><textarea aria-label='Message'></textarea></body></html>",
                "text/html", "UTF-8", null);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }
}
