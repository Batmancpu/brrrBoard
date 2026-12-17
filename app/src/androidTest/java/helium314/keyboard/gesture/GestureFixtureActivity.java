package helium314.keyboard.gesture;
import android.app.Activity;
import android.os.Bundle;
import android.os.LocaleList;
import java.util.Locale;
import android.content.Context;
import android.text.InputType;
import android.text.Editable;
import android.text.Spanned;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.SurroundingText;
import android.text.TextWatcher;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** Test-APK-only host. All seed strings used by tests are synthetic. */
public final class GestureFixtureActivity extends Activity {
    private EditText nativeEditor;

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && nativeEditor != null) {
            nativeEditor.post(() -> showEditorKeyboard(nativeEditor));
        }
    }

    private void showEditorKeyboard(EditText editor) {
        if (editor == null || !editor.hasWindowFocus()) return;
        editor.requestFocus();
        android.view.WindowInsetsController insets = editor.getWindowInsetsController();
        if (insets != null) insets.show(android.view.WindowInsets.Type.ime());
        ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE))
                .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        Log.i("GestureFixture", "native editor focused=" + editor.isFocused());
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String mode = getIntent().getStringExtra("fixtureMode");
        if ("browser".equals(mode)) {
            openBrowserEditor();
            return;
        }
        EditText editor = diagnosticEditor(this, mode);
        nativeEditor = editor;
        editor.setInputType(getIntent().getIntExtra("type", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        editor.setImeHintLocales(new LocaleList(Locale.US));
        editor.setContentDescription("Synthetic gesture editor");
        String encoded = getIntent().getStringExtra("gestureSeedBase64");
        String seed = encoded == null ? "" : new String(Base64.decode(encoded, Base64.URL_SAFE),
                StandardCharsets.UTF_8);
        if ("styled-proof".equals(mode) && seed.length() >= 5) {
            android.text.SpannableString styled = new android.text.SpannableString(seed);
            styled.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    seed.length() - 5, seed.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            editor.setText(styled);
        } else {
            editor.setText(seed);
        }
        editor.setSelection(editor.length());
        editor.setStateDescription("Synthetic edits: 0");
        editor.addTextChangedListener(new TextWatcher() {
            private int edits;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                editor.setStateDescription("Synthetic edits: " + ++edits);
            }
        });
        setContentView(editor);
        editor.requestFocus();
        editor.postDelayed(() -> showEditorKeyboard(editor), 250);
    }
    private android.webkit.WebView browser;
    private android.widget.TextView browserMirror;
    private final Runnable readBrowserText = new Runnable() {
        @Override public void run() {
            final android.webkit.WebView live = browser;
            if (live == null) return;
            live.evaluateJavascript("document.getElementById('editor').textContent", result -> {
                if (browser != live || result == null || "null".equals(result)) return;
                try {
                    String value = new org.json.JSONArray("[" + result + "]").getString(0);
                    android.widget.TextView mirror = browserMirror;
                    if (mirror != null && !value.contentEquals(mirror.getText())) mirror.setText(value);
                } catch (org.json.JSONException ignored) {
                    // Leave the previous exact readback; instrumentation fails if no valid update arrives.
                }
            });
            live.postDelayed(this, 125);
        }
    };

    private void openBrowserEditor() {
        android.widget.LinearLayout column = new android.widget.LinearLayout(this);
        column.setOrientation(android.widget.LinearLayout.VERTICAL);
        final android.webkit.WebView web = new android.webkit.WebView(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo info) {
                InputConnection connection = super.onCreateInputConnection(info);
                if (connection != null) info.hintLocales = new LocaleList(Locale.US);
                return connection;
            }
        };
        browser = web;
        web.setContentDescription("Synthetic browser surface");
        web.getSettings().setBlockNetworkLoads(true);
        web.getSettings().setAllowFileAccess(false);
        web.getSettings().setAllowContentAccess(false);
        web.getSettings().setJavaScriptEnabled(true); // Only the fixed, synthetic inline document below.
        android.widget.TextView mirror = new android.widget.TextView(this);
        browserMirror = mirror;
        mirror.setContentDescription("Synthetic gesture editor");
        column.addView(web, new android.widget.LinearLayout.LayoutParams(-1, 0, 1f));
        column.addView(mirror, new android.widget.LinearLayout.LayoutParams(-1, -2));
        setContentView(column);
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onPageFinished(android.webkit.WebView view, String url) {
                if (browser != view) return;
                final String focus = "(function(){const e=document.getElementById('editor');"
                        + "e.focus();const r=document.createRange();r.selectNodeContents(e);"
                        + "r.collapse(false);const s=getSelection();s.removeAllRanges();s.addRange(r);})();";
                view.requestFocus();
                view.evaluateJavascript(focus, unused -> {
                    if (browser != view) return;
                    ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE))
                            .showSoftInput(view, InputMethodManager.SHOW_IMPLICIT);
                    view.removeCallbacks(readBrowserText);
                    view.post(readBrowserText);
                });
            }
        });
        web.loadDataWithBaseURL(null,
                "<!doctype html><meta name='viewport' content='width=device-width,initial-scale=1'>"
                        + "<style>body{margin:0;font:24px sans-serif}#editor{min-height:75vh;"
                        + "padding:12px;white-space:pre-wrap}</style>"
                        + "<div id='editor' contenteditable='true' spellcheck='false'>alpha</div>",
                "text/html", "UTF-8", null);
    }

    @Override protected void onDestroy() {
        nativeEditor = null;
        final android.webkit.WebView live = browser;
        browser = null;
        browserMirror = null;
        if (live != null) {
            live.removeCallbacks(readBrowserText);
            if (live.getParent() instanceof android.view.ViewGroup group) group.removeView(live);
            live.destroy();
        }
        super.onDestroy();
    }

    private static EditText diagnosticEditor(Context context, String mode) {
        return new EditText(context) {
            @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
                InputConnection target = super.onCreateInputConnection(outAttrs);
                if (target == null) return null;
                return new InputConnectionWrapper(target, false) {
                    @Override public SurroundingText getSurroundingText(int before, int after, int flags) {
                        if (before >= 2000 && "no-proof".equals(mode)) {
                            Log.i("GestureFixture", "fixture refused absolute proof");
                            return null;
                        }
                        SurroundingText result = super.getSurroundingText(before, after, flags);
                        if (before >= 2000) {
                            final CharSequence spanText = result == null ? null : result.getText();
                            final Object[] spans = spanText instanceof Spanned styled
                                    ? styled.getSpans(0, styled.length(), Object.class) : new Object[0];
                            String names = java.util.Arrays.stream(spans)
                                    .map(span -> span.getClass().getSimpleName()).distinct()
                                    .collect(java.util.stream.Collectors.joining(","));
                            Log.i("GestureFixture", "proof available=" + (result != null)
                                    + " spanTypes=" + names);
                        }
                        return result;
                    }

                    @Override public boolean commitText(CharSequence text, int newCursorPosition) {
                        boolean accepted = super.commitText(text, newCursorPosition);
                        Log.i("GestureFixture", "commit accepted=" + accepted);
                        return accepted;
                    }

                    @Override public boolean deleteSurroundingText(int before, int after) {
                        if (before > 1 && after == 0 && "partial-delete".equals(mode)) {
                            final boolean applied = super.deleteSurroundingText(1, 0);
                            Log.i("GestureFixture", "fixture acknowledged partial delete=" + applied);
                            return applied;
                        }
                        boolean accepted = super.deleteSurroundingText(before, after);
                        Log.i("GestureFixture", "delete accepted=" + accepted);
                        return accepted;
                    }
                };
            }
        };
    }
}
