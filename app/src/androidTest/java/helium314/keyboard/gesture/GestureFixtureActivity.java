package helium314.keyboard.gesture;
import android.app.Activity;
import android.os.Bundle;
import android.os.LocaleList;
import java.util.Locale;
import android.content.Context;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** Test-APK-only host. All seed strings used by tests are synthetic. */
public final class GestureFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EditText editor = new EditText(this);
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
}
