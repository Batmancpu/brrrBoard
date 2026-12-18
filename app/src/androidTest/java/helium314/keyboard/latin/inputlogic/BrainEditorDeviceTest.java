// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import android.content.Context;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

/** Synthetic Android editor connections exercise the rejection policy against real Editable writes. */
public final class BrainEditorDeviceTest {
    private interface Probe { void run(Context context); }

    // Instrumentation and the target may use different class loaders.
    private static final class PolicyProbe {
        private final Object policy;
        private final Class<?> type;
        PolicyProbe() {
            try {
                type = Class.forName("helium314.keyboard.latin.inputlogic.CorrectionRejectionPolicy");
                var constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                policy = constructor.newInstance();
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        private Object call(String name, Class<?>[] types, Object... args) {
            try {
                var method = type.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method.invoke(policy, args);
            } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        }
        void reject(String a, String b, Object e, Object c, long t) {
            call("reject", new Class<?>[]{String.class, String.class, Object.class, Object.class, long.class}, a,b,e,c,t);
        }
        boolean matches(String a, String b, Object e, Object c, long t) {
            return (boolean) call("matches", new Class<?>[]{String.class, String.class, Object.class, Object.class, long.class}, a,b,e,c,t);
        }
        boolean hasReceipt() { return (boolean) call("hasReceipt", new Class<?>[]{}); }
    }

    private void onMain(Probe probe) {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            try { probe.run(instrumentation.getTargetContext()); }
            catch (Throwable t) { failure.set(t); }
        });
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    private EditText editor(Context context) {
        EditText view = new EditText(new ContextThemeWrapper(context, android.R.style.Theme_Material_Light));
        view.setText("");
        view.setSelection(0);
        return view;
    }

    @Test public void verifiedReversalProtectsRepeatedLiteral() {
        onMain(context -> {
            EditText view = editor(context);
            InputConnection ic = view.onCreateInputConnection(new EditorInfo());
            assertNotNull(ic);
            Object identity = new Object();
            PolicyProbe policy = new PolicyProbe();
            assertTrue(ic.commitText("for ", 1));
            assertTrue(ic.setSelection(0, 3));
            assertTrue(ic.commitText("fir", 1));
            assertEquals("fir ", view.getText().toString());
            policy.reject("fir", "for", identity, ic, SystemClock.elapsedRealtime());
            for (int i = 0; i < 2; i++) {
                assertTrue(policy.matches("fir", "for", identity, ic, SystemClock.elapsedRealtime()));
            }
            assertEquals("fir ", view.getText().toString());
        });
    }

    @Test public void acknowledgementWithoutWriteCannotCreateReceipt() {
        onMain(context -> {
            EditText view = editor(context);
            InputConnection real = view.onCreateInputConnection(new EditorInfo());
            InputConnection refuses = new InputConnectionWrapper(real, false) {
                @Override public boolean commitText(CharSequence text, int cursor) { return true; }
            };
            PolicyProbe policy = new PolicyProbe();
            assertTrue(refuses.commitText("fir", 1));
            if ("fir".contentEquals(view.getText())) {
                policy.reject("fir", "for", view, refuses, SystemClock.elapsedRealtime());
            }
            assertFalse(policy.hasReceipt());
            assertEquals("", view.getText().toString());
        });
    }

    @Test public void differentConnectionCannotReuseReceipt() {
        onMain(context -> {
            EditText first = editor(context), second = editor(context);
            InputConnection a = first.onCreateInputConnection(new EditorInfo());
            InputConnection b = second.onCreateInputConnection(new EditorInfo());
            PolicyProbe policy = new PolicyProbe();
            policy.reject("fir", "for", first, a, SystemClock.elapsedRealtime());
            assertFalse(policy.matches("fir", "for", second, b, SystemClock.elapsedRealtime()));
            assertFalse(policy.hasReceipt());
        });
    }
}
