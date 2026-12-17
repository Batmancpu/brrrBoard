package helium314.keyboard.gesture;
import android.app.Activity;
import android.os.Bundle;
import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/** Test-APK-only host. All seed strings used by tests are synthetic. */
public final class GestureFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EditText editor = new EditText(this);
        editor.setInputType(getIntent().getIntExtra("type", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        editor.setContentDescription("Synthetic gesture editor");
        editor.setText(getIntent().getStringExtra("seed"));
        editor.setSelection(editor.length());
        setContentView(editor);
        editor.requestFocus();
        editor.postDelayed(() -> ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT), 250);
    }
}
