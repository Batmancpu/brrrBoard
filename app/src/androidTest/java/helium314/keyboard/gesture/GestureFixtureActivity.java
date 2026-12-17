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
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EditText editor = diagnosticEditor(this, getIntent().getStringExtra("fixtureMode"));
        editor.setInputType(getIntent().getIntExtra("type", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        editor.setImeHintLocales(new LocaleList(Locale.US));
        editor.setContentDescription("Synthetic gesture editor");
        String encoded = getIntent().getStringExtra("gestureSeedBase64");
        editor.setText(encoded == null ? "" : new String(Base64.decode(encoded, Base64.URL_SAFE),
                StandardCharsets.UTF_8));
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
        editor.postDelayed(() -> ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT), 250);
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
