package helium314.keyboard.gesture;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import helium314.keyboard.keyboard.PopupKeysKeyboardView;
import helium314.keyboard.keyboard.internal.KeyPreviewView;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityEvent;
import android.util.Log;
import android.view.accessibility.AccessibilityWindowInfo;
import android.accessibilityservice.AccessibilityServiceInfo;
import androidx.test.platform.app.InstrumentationRegistry;
import helium314.keyboard.keyboard.Key;
import helium314.keyboard.keyboard.Keyboard;
import helium314.keyboard.keyboard.KeyboardSwitcher;
import helium314.keyboard.keyboard.MainKeyboardView;
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode;
import helium314.keyboard.latin.common.Constants;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercises actual IME touch routing and a separate EditText host on API 35. */
public final class GestureDeviceTest {
    private Instrumentation instrumentation;
    private UiAutomation ui;
    private long down;
    private final AtomicReference<MainKeyboardView> keyboard = new AtomicReference<>();
    @Before public void setup() throws Exception {
        instrumentation=InstrumentationRegistry.getInstrumentation();
        ui=instrumentation.getUiAutomation();
        AccessibilityServiceInfo info=ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
        shell("settings put secure show_ime_with_hard_keyboard 1");
    }
    private String shell(String command) throws Exception {
        try (ParcelFileDescriptor.AutoCloseInputStream stream =
                     new ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void host(String synthetic) throws Exception {
        openHost(synthetic, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, false);
    }

    private void openHost(String synthetic, int inputType, boolean isPassword) throws Exception {
        openHost(synthetic, inputType, isPassword, "ordinary");
    }

    private void openHost(String synthetic, int inputType, boolean isPassword, String fixtureMode)
            throws Exception {
        final String pkg = instrumentation.getTargetContext().getPackageName() + ".test";
        assertEquals("The fixture must run in the installed test APK", pkg,
                instrumentation.getContext().getPackageName());
        // Keep the shell pipe open to EOF. Closing the descriptor immediately can
        // discard am's status or interrupt the wrapper before the editor is ready.
        // UiAutomation uses Runtime.exec(String), not shell quote parsing.
        final String seed = Base64.encodeToString(synthetic.getBytes(StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
        final String launch = shell("am start -W -f 0x10008000 -n " + pkg
                + "/helium314.keyboard.gesture.GestureFixtureActivity --es gestureSeedBase64 " + seed
                + " --ei type " + inputType + " --es fixtureMode " + fixtureMode);
        assertTrue("Synthetic host did not launch: " + launch, launch.contains("Status: ok") &&
                !launch.contains("Error"));
        boolean hostReady = false;
        boolean tappedForKeyboard = false;
        for (int i = 0; i < 60; i++) {
            instrumentation.runOnMainSync(() -> {
                MainKeyboardView v = KeyboardSwitcher.getInstance().getMainKeyboardView();
                if (v != null && v.isShown() && v.getKeyboard() != null) keyboard.set(v);
                else keyboard.set(null);
            });
            hostReady = isPassword ? "Synthetic edits: 0".equals(hostState()) : synthetic.equals(hostText());
            if (keyboard.get() != null && hostReady) {
                awaitStableKeyboardLayout();
                return;
            }
            if (hostReady && !tappedForKeyboard && i > 3) {
                boolean browser = "browser".equals(fixtureMode);
                Point hit = fixtureEditorTap(browser);
                if (hit != null) {
                    Log.i("GestureFixture", "editor visible but IME not yet shown; focusing editor");
                    tap(hit);
                    tappedForKeyboard = true;
                }
            }
            SystemClock.sleep(250);
        }
        screenshot("fixture-readiness-failure");
        String state = shell("dumpsys input_method");
        for (String line : state.split("\\R")) {
            if (line.matches("\\s*(mCurMethodId|mShowRequested|mInputShown|mIsInputViewShown|"
                    + "mWindowVisible|mShowExplicitlyRequested|mCurFocusedWindow|mHasSurface)=.*")) {
                Log.i("GestureFixture", "IME readiness: " + line.trim());
            }
        }
        fail("Fixture after successful launch: editorReady=" + hostReady + ", keyboardReady="
                + (keyboard.get() != null));
    }

    // The IME can be shown while its window is still moving. Resolve touch coordinates
    // only after the real view geometry has settled, before any timed measurement.
    private void awaitStableKeyboardLayout() {
        final int[] previous = new int[5];
        int stable = 0;
        for (int i = 0; i < 40; i++) {
            final int[] current = new int[5];
            instrumentation.runOnMainSync(() -> {
                MainKeyboardView view = KeyboardSwitcher.getInstance().getMainKeyboardView();
                if (view == null || !view.isShown() || !view.isAttachedToWindow()
                        || view.isLayoutRequested() || view.getKeyboard() == null) return;
                int[] location = new int[2];
                view.getLocationOnScreen(location);
                current[0] = location[0]; current[1] = location[1];
                current[2] = view.getWidth(); current[3] = view.getHeight();
                current[4] = System.identityHashCode(view.getKeyboard());
                keyboard.set(view);
            });
            if (current[2] > 0 && current[3] > 0 && java.util.Arrays.equals(previous, current)) {
                if (++stable >= 3) return;
            } else stable = 0;
            System.arraycopy(current, 0, previous, 0, current.length);
            SystemClock.sleep(100);
        }
        fail("Keyboard geometry did not stabilize");
    }

    private Point fixtureEditorTap(boolean browser) {
        for (AccessibilityWindowInfo w : ui.getWindows()) {
            Point hit = fixtureEditorTap(w.getRoot(), browser);
            if (hit != null) return hit;
        }
        return null;
    }

    private Point fixtureEditorTap(AccessibilityNodeInfo node, boolean browser) {
        if (node == null) return null;
        String label = browser ? "Synthetic browser surface" : "Synthetic gesture editor";
        if (label.contentEquals(
                node.getContentDescription() == null ? "" : node.getContentDescription())) {
            android.graphics.Rect r = new android.graphics.Rect();
            node.getBoundsInScreen(r);
            if (!r.isEmpty()) {
                // Native synthetic strings fit well before this inset; place the caret at end.
                return browser ? new Point(r.centerX(), r.top + r.height() / 4)
                        : new Point(r.right - Math.max(4, r.width() / 12), r.centerY());
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            Point hit = fixtureEditorTap(node.getChild(i), browser);
            if (hit != null) return hit;
        }
        return null;
    }

    private String textIn(AccessibilityNodeInfo node, boolean state) {
        if(node==null) return null;
        if("Synthetic gesture editor".contentEquals(node.getContentDescription()==null?"":node.getContentDescription()))
            return state ? (node.getStateDescription()==null?null:node.getStateDescription().toString())
                    : (node.getText()==null?"":node.getText().toString());
        for(int i=0;i<node.getChildCount();i++){String r=textIn(node.getChild(i), state);if(r!=null)return r;}
        return null;
    }
    private String hostText() { return hostValue(false); }
    private String hostState() { return hostValue(true); }
    private String hostValue(boolean state) {
        for (AccessibilityWindowInfo w : ui.getWindows()) {
            String result = textIn(w.getRoot(), state);
            if (result != null) return result;
        }
        return null;
    }
    private void assertHost(String expected){for(int i=0;i<30;i++){if(expected.equals(hostText()))return;SystemClock.sleep(100);}assertEquals(expected,hostText());}
    private Point key(int... codes) {
        AtomicReference<Point> p=new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            MainKeyboardView v=keyboard.get(); Keyboard kb=v.getKeyboard(); int[] origin=new int[2];v.getLocationOnScreen(origin);
            for(int code:codes){Key k=kb.getKey(code);if(k!=null && k.isEnabled()){p.set(new Point(origin[0]+v.getPaddingLeft()+k.getX()+k.getWidth()/2,
                origin[1]+v.getPaddingTop()+k.getY()+k.getHeight()/2));return;}}
        });
        assertNotNull("Required visible key missing: codes=" + java.util.Arrays.toString(codes)
                + ", layer=" + layer(), p.get());
        return p.get();
    }
    private boolean alphabet(){AtomicReference<Boolean> a=new AtomicReference<>();instrumentation.runOnMainSync(()->a.set(keyboard.get().getKeyboard().mId.isAlphabetKeyboard()));return a.get();}
    private int layer(){AtomicReference<Integer> a=new AtomicReference<>();instrumentation.runOnMainSync(()->a.set(keyboard.get().getKeyboard().mId.mElementId));return a.get();}
    private void event(int action,Point p){long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)down=now;
        MotionEvent e=MotionEvent.obtain(down,now,action,p.x,p.y,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{assertTrue(ui.injectInputEvent(e,true));}finally{e.recycle();}SystemClock.sleep(70);}
    /** Quick modifier tests must not hold a key while querying layout or editor IPC. */
    private void quickPath(int terminal, Point origin, Point end, Point... waypoints) throws Exception {
        final MainKeyboardView traced = keyboard.get();
        final java.util.concurrent.CountDownLatch delivered = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.atomic.AtomicInteger receivedTerminal =
                new java.util.concurrent.atomic.AtomicInteger(-1);
        final boolean[] moves = new boolean[waypoints.length];
        final java.util.concurrent.CountDownLatch finalMove =
                new java.util.concurrent.CountDownLatch(waypoints.length == 0 ? 0 : 1);
        boolean movedBeforeCancel = true;
        final StringBuilder actions = new StringBuilder();
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, e) -> {
            final int action = e.getActionMasked();
            actions.append(action).append('@').append(e.getEventTime() - e.getDownTime()).append(' ');
            if (action == MotionEvent.ACTION_MOVE) {
                final float originX = e.getRawX() - e.getX();
                final float originY = e.getRawY() - e.getY();
                for (int i = 0; i < waypoints.length; i++) {
                    final Point p = waypoints[i];
                    if (Math.abs(e.getRawX() - p.x) <= 3 && Math.abs(e.getRawY() - p.y) <= 3) moves[i] = true;
                    for (int h = 0; h < e.getHistorySize(); h++) {
                        if (Math.abs(originX + e.getHistoricalX(h) - p.x) <= 3
                                && Math.abs(originY + e.getHistoricalY(h) - p.y) <= 3) moves[i] = true;
                    }
                }
                if (waypoints.length > 0 && moves[waypoints.length - 1]) finalMove.countDown();
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                receivedTerminal.set(action);
                delivered.countDown();
            }
            return false;
        }));
        try {
            final long start = SystemClock.uptimeMillis();
            enqueueTouch(MotionEvent.ACTION_DOWN, start, origin);
            for (Point waypoint : waypoints) {
                SystemClock.sleep(35);
                enqueueTouch(MotionEvent.ACTION_MOVE, start, waypoint);
            }
            if (terminal == MotionEvent.ACTION_CANCEL) {
                // Android may discard a batched MOVE that the view has not
                // consumed when a synthetic CANCEL is injected. Exercise the
                // active-drag cancellation, not cancellation of a stationary hold.
                movedBeforeCancel = finalMove.await(350, java.util.concurrent.TimeUnit.MILLISECONDS);
            } else {
                SystemClock.sleep(45);
            }
            enqueueTouch(terminal, start, end);
            assertTrue("Quick modifier terminal event did not reach the IME",
                    delivered.await(2, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            instrumentation.runOnMainSync(() -> {
                traced.setOnTouchListener(null);
                Log.i("GestureFixture", "quick modifier route: " + actions);
            });
        }
        assertEquals("Unexpected modifier terminal: " + actions, terminal, receivedTerminal.get());
        assertTrue("No verified modifier MOVE before cancellation: " + actions, movedBeforeCancel);
        for (boolean move : moves) assertTrue("Modifier waypoint not dispatched: " + actions, move);
    }
    private void dragToSpace(Point origin, Point space) throws Exception {
        quickPath(MotionEvent.ACTION_UP, origin, space, space);
    }
    private void screenshot(String name)throws Exception{Bitmap b=ui.takeScreenshot();assertNotNull(b);File dir=instrumentation.getTargetContext().getExternalFilesDir("gesture-evidence");assertNotNull(dir);assertTrue(dir.exists()||dir.mkdirs());try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}finally{b.recycle();}}
    @Test public void modifierCancellationAndOrdinarySpace() throws Exception {
        host("alpha");int original=layer();
        Point alphaSpace = key(Constants.CODE_SPACE);
        dragToSpace(key(KeyCode.SHIFT), alphaSpace);assertHost("alpha");assertEquals(original,layer());screenshot("shift-cancel");
        quickPath(MotionEvent.ACTION_UP, key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL),
                key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL));
        assertFalse(alphabet());
        Point symbolSpace = key(Constants.CODE_SPACE);
        Point abc = key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA);
        quickPath(MotionEvent.ACTION_UP, abc, abc);
        assertEquals(original, layer());
        dragToSpace(key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL), symbolSpace);
        assertHost("alpha"); assertFalse(alphabet()); screenshot("symbol-cancel");
        dragToSpace(key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA), alphaSpace);
        assertHost("alpha"); assertTrue(alphabet()); screenshot("alphabet-cancel");
        Point space=key(Constants.CODE_SPACE);event(MotionEvent.ACTION_DOWN,space);event(MotionEvent.ACTION_UP,space);assertHost("alpha ");
    }
    @Test public void progressiveDeleteAndReverse() throws Exception {
        host("alpha beta gamma");Point del=key(KeyCode.DELETE);int step=Math.round(10*instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN,del);Point left=new Point(del.x-step-2,del.y);event(MotionEvent.ACTION_MOVE,left);
        assertHost("alpha beta ");screenshot("delete-progress");
        event(MotionEvent.ACTION_MOVE,del);assertHost("alpha beta gamma");screenshot("delete-restored");
        event(MotionEvent.ACTION_UP,del);assertHost("alpha beta gamma");
    }

    @Test public void largeDeleteJumpReversesWithoutBacklog() throws Exception {
        host("alpha beta gamma delta");
        Point del = key(KeyCode.DELETE);
        int step = Math.round(10 * instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        Point left = new Point(del.x - 6 * step, del.y);
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, left);
        assertHost("alpha beta ");
        event(MotionEvent.ACTION_MOVE, new Point(left.x + step + 2, del.y));
        assertHost("alpha beta gamma ");
        event(MotionEvent.ACTION_MOVE, del);
        event(MotionEvent.ACTION_UP, del);
        assertHost("alpha beta gamma delta");
    }

    private void awaitRotatedKeyboard(int orientation) {
        for (int i = 0; i < 100; i++) {
            instrumentation.runOnMainSync(() -> {
                MainKeyboardView v = KeyboardSwitcher.getInstance().getMainKeyboardView();
                keyboard.set(v != null && v.isShown() && v.isAttachedToWindow()
                        && v.getKeyboard() != null && v.getWidth() > 0 && !v.isLayoutRequested()
                        && v.getResources().getConfiguration().orientation == orientation ? v : null);
            });
            if (keyboard.get() != null && "alpha".equals(hostText())) {
                // Rotation can report the target orientation before the IME window
                // finishes moving. Resolve subsequent key positions only once stable.
                awaitStableKeyboardLayout();
                return;
            }
            SystemClock.sleep(100);
        }
        fail("No usable keyboard and unchanged fixture after rotation");
    }

    @Test public void rotationAfterCancelledModifierRebindsLiveGeometry() throws Exception {
        host("alpha");
        int original = layer();
        Point shift = key(KeyCode.SHIFT);
        Point space = key(Constants.CODE_SPACE);
        quickPath(MotionEvent.ACTION_CANCEL, shift, space, space);
        assertHost("alpha");
        assertEquals(original, layer());
        try {
            assertTrue(ui.setRotation(UiAutomation.ROTATION_FREEZE_90));
            awaitRotatedKeyboard(android.content.res.Configuration.ORIENTATION_LANDSCAPE);
            assertEquals(original, layer());
            dragToSpace(key(KeyCode.SHIFT), key(Constants.CODE_SPACE));
            assertHost("alpha");
            assertEquals(original, layer());
            screenshot("landscape-cancel");
            assertTrue(ui.setRotation(UiAutomation.ROTATION_FREEZE_0));
            awaitRotatedKeyboard(android.content.res.Configuration.ORIENTATION_PORTRAIT);
            assertEquals(original, layer());
            tap(key('a'));
            assertHost("alphaa");
        } finally {
            ui.setRotation(UiAutomation.ROTATION_UNFREEZE);
        }
    }

    private void tap(Point key) {
        event(MotionEvent.ACTION_DOWN, key);
        event(MotionEvent.ACTION_UP, key);
    }

    @Test public void diagnosticIssueIntentContainsOnlyFixedPublicTemplate() {
        android.content.Intent intent;
        try {
            intent = (android.content.Intent) Class.forName("helium314.keyboard.latin.utils.DiagnosticIssueLink")
                    .getMethod("intent").invoke(null);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        assertEquals(android.content.Intent.ACTION_VIEW, intent.getAction());
        android.net.Uri uri = intent.getData();
        assertNotNull(uri);
        assertEquals("github.com", uri.getHost());
        assertEquals("/Batmancpu/brrrBoard/issues/new", uri.getPath());
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("title", "body")), uri.getQueryParameterNames());
        assertNull(intent.getExtras());
        assertTrue(uri.getQueryParameter("body").contains("Steps to reproduce"));
    }

    @Test public void diagnosticShareGrantsOnlyReadAccessToOneFile() throws Exception {
        android.content.Context app = instrumentation.getTargetContext();
        java.io.File dir = new java.io.File(app.getCacheDir(), "diagnostic-share");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        java.io.File report = java.io.File.createTempFile("synthetic-report-", ".txt", dir);
        java.io.File sibling = java.io.File.createTempFile("synthetic-sibling-", ".txt", dir);
        android.net.Uri reportUri = null;
        try {
            java.nio.file.Files.write(report.toPath(), "synthetic report".getBytes(StandardCharsets.UTF_8));
            java.nio.file.Files.write(sibling.toPath(), "synthetic sibling".getBytes(StandardCharsets.UTF_8));
            String authority = app.getPackageName() + ".diagnostic-share";
            reportUri = androidx.core.content.FileProvider.getUriForFile(app, authority, report);
            android.net.Uri siblingUri = androidx.core.content.FileProvider.getUriForFile(app, authority, sibling);
            android.content.Intent receiver = new android.content.Intent().setClassName(
                    app.getPackageName() + ".test",
                    "helium314.keyboard.latin.utils.DiagnosticShareReceiverActivity")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("report_uri", reportUri.toString())
                    .putExtra("sibling_uri", siblingUri.toString())
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            receiver.setClipData(android.content.ClipData.newUri(app.getContentResolver(), "Synthetic", reportUri));
            app.startActivity(receiver);
            awaitTransportText("Synthetic transport read_ok write_denied sibling_denied");
            app.revokeUriPermission(reportUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            receiver.setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            receiver.setClipData(null);
            app.startActivity(receiver);
            awaitTransportText("Synthetic transport read_denied write_denied sibling_denied");
        } finally {
            if (reportUri != null) app.revokeUriPermission(reportUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            report.delete();
            sibling.delete();
        }
    }

    private void awaitTransportText(String expected) {
        for (int i = 0; i < 60; i++) {
            android.view.accessibility.AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            if (root != null && !root.findAccessibilityNodeInfosByText(expected).isEmpty()) return;
            SystemClock.sleep(100);
        }
        fail("Synthetic diagnostic recipient did not confirm expected permissions");
    }

    /** Read actual enabled, clipped on-screen slots on the IME main thread.
     * A bound model alone cannot satisfy the interaction test. */
    private java.util.List<android.util.Pair<String, Point>> visibleWordSlots() {
        final java.util.List<android.util.Pair<String, Point>> slots = new java.util.ArrayList<>();
        instrumentation.runOnMainSync(() -> {
            try {
                java.lang.reflect.Field stripField = KeyboardSwitcher.class.getDeclaredField("mSuggestionStripView");
                stripField.setAccessible(true);
                Object strip = stripField.get(KeyboardSwitcher.getInstance());
                if (strip == null) return;
                java.lang.reflect.Field wordsField = strip.getClass().getDeclaredField("wordViews");
                wordsField.setAccessible(true);
                for (Object item : (java.util.List<?>) wordsField.get(strip)) {
                    android.widget.TextView word = (android.widget.TextView) item;
                    android.graphics.Rect bounds = new android.graphics.Rect();
                    if (!word.isShown() || !word.isEnabled() || !(word.getTag() instanceof Integer)
                            || !word.getLocalVisibleRect(bounds) || bounds.isEmpty()) continue;
                    // Global view coordinates are relative to the IME window root.
                    // Input injection requires physical screen coordinates.
                    int[] origin = new int[2];
                    word.getLocationOnScreen(origin);
                    bounds.offset(origin[0], origin[1]);
                    boolean visible = true;
                    for (android.view.View v = word; v != null; v = v.getParent() instanceof android.view.View
                            ? (android.view.View) v.getParent() : null) {
                        if (v.getAlpha() <= 0f || v.getVisibility() != android.view.View.VISIBLE) visible = false;
                    }
                    if (visible) slots.add(android.util.Pair.create(word.getText().toString(),
                            new Point(bounds.centerX(), bounds.centerY())));
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("Cannot inspect installed suggestion slots", e);
            }
        });
        return slots;
    }

    /** Resolve the actual accessibility window bounds when the IME surface is inset. */
    private Point visibleSuggestionPoint(String word, Point fallback) {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            android.view.accessibility.AccessibilityNodeInfo root = window.getRoot();
            if (root == null) continue;
            for (android.view.accessibility.AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(word)) {
                CharSequence label = node.getText();
                if (label == null || !word.contentEquals(label)) continue;
                android.graphics.Rect bounds = new android.graphics.Rect();
                node.getBoundsInScreen(bounds);
                if (node.isVisibleToUser() && !bounds.isEmpty()) return new Point(bounds.centerX(), bounds.centerY());
            }
        }
        return fallback;
    }

    private void tapVisibleSuggestion(String word, Point fallback) throws Exception {
        Point point = visibleSuggestionPoint(word, fallback);
        System.out.println("Synthetic suggestion tap screen=" + point + " view=" + fallback);
        try (java.io.InputStream input = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                ui.executeShellCommand("input tap " + point.x + " " + point.y))) {
            while (input.read() != -1) { }
        }
    }

    @Test public void settledWordsAreVisibleAndTappableInSyntheticEditor() throws Exception {
        // English US is explicitly selected by the synthetic editor. Each trial
        // starts with a fresh editor and types the final character through the IME.
        String[] prefixes = {"hel", "worl", "typ"};
        int trials = 0;
        long[] latency = new long[prefixes.length * 20];
        for (String prefix : prefixes) {
            String seed = prefix.substring(0, prefix.length() - 1);
            for (int trial = 0; trial < 20; trial++) {
                host(seed);
                tap(key(prefix.charAt(prefix.length() - 1)));
                assertHost(prefix);
                long start = SystemClock.uptimeMillis();
                android.util.Pair<String, Point> choice = null, previous = null;
                int stable = 0;
                while (SystemClock.uptimeMillis() - start < 8000 && choice == null) {
                    android.util.Pair<String, Point> observed = null;
                    for (android.util.Pair<String, Point> slot : visibleWordSlots()) {
                        if (!slot.first.isEmpty() && !slot.first.equalsIgnoreCase(prefix)
                                && slot.first.startsWith(prefix)) { observed = slot; break; }
                    }
                    if (observed != null && previous != null && observed.first.equals(previous.first)
                            && observed.second.equals(previous.second)) stable++;
                    else stable = 0;
                    if (stable >= 2) choice = observed;
                    previous = observed;
                    if (choice == null) SystemClock.sleep(100);
                }
                assertNotNull("No visible alternative for synthetic prefix, trial " + trial, choice);
                latency[trials++] = SystemClock.uptimeMillis() - start;
                tapVisibleSuggestion(choice.first, choice.second);
                assertHost(choice.first);
            }
        }
        java.util.Arrays.sort(latency);
        Log.i("GestureFixture", "settled word trials=" + trials + " p50_ms="
                + latency[(trials - 1) / 2] + " p95_ms=" + latency[(int)Math.ceil(trials * .95) - 1]);
    }

    @Test public void protectedEditorDoesNotShowPreviousWordSlots() throws Exception {
        for (int i = 0; i < 100; i++) {
            boolean password = (i & 1) != 0;
            openHost("hel", password ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                    : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, password);
            if (password) {
                assertTrue("Protected editor exposed word slots", visibleWordSlots().isEmpty());
            } else {
                assertHost("hel");
            }
        }
        Log.i("GestureFixture", "synthetic alternating editor switches=100");
    }

    @Test public void modifierCommitAfterPassingSpaceAndNoMoveRelease() throws Exception {
        host("alpha");
        int original = layer();
        assertTrue(alphabet());

        // Real UP alone can land on the first destination: dropping a MOVE must not
        // resolve to the origin's tap or to a key from stale pre-Shift geometry.
        final Point letter = key('a');
        final Point alphaSpace = key(Constants.CODE_SPACE);
        quickPath(MotionEvent.ACTION_UP, key(KeyCode.SHIFT), letter);
        assertHost("alphaA");
        assertEquals(original, layer());
        screenshot("modifier-single-commit");

        // Resolve both layouts before touch. During a real drag, waiting on
        // Accessibility or querying keys mid-hold can activate the mode hold.
        Point symbols = key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL);
        quickPath(MotionEvent.ACTION_UP, symbols, symbols);
        assertFalse(alphabet());
        final int symbolLayer = layer();
        final Point symbolSpace = key(Constants.CODE_SPACE);
        final Point digit = key('1');
        Point abc = key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA);
        quickPath(MotionEvent.ACTION_UP, abc, abc);
        assertEquals(original, layer());

        // Space is only terminal on UP. Both actual MOVE events must arrive.
        quickPath(MotionEvent.ACTION_UP, key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL), digit, symbolSpace, digit);
        assertHost("alphaA1");
        assertEquals(original, layer());

        symbols = key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL);
        quickPath(MotionEvent.ACTION_UP, symbols, symbols);
        assertEquals(symbolLayer, layer());
        quickPath(MotionEvent.ACTION_UP, key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA), letter, alphaSpace, letter);
        assertHost("alphaA1a");
        assertEquals(symbolLayer, layer());
        abc = key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA);
        quickPath(MotionEvent.ACTION_UP, abc, abc);
        assertTrue(alphabet());
    }

    @Test public void stationaryNumpadHoldOnlyOpensOnPhysicalRelease() throws Exception {
        host("alpha");
        Point symbols = key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL);
        event(MotionEvent.ACTION_DOWN, symbols);
        SystemClock.sleep(1500);
        assertNotEquals(helium314.keyboard.keyboard.KeyboardId.ELEMENT_NUMPAD, layer());
        assertHost("alpha");
        event(MotionEvent.ACTION_UP, symbols);
        assertEquals(helium314.keyboard.keyboard.KeyboardId.ELEMENT_NUMPAD, layer());
        assertHost("alpha");
        screenshot("stationary-numpad");
        tap(key(KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA));
        assertTrue(alphabet());
        assertHost("alpha");
    }

    @Test public void progressiveDeleteRestoresExactGraphemeAndKeepsEditsOnCancel() throws Exception {
        Log.i("GestureFixture", "unicode gesture begins");
        final String seed = "alpha, beta 👩🏽‍💻";
        host(seed);
        final Point del = key(KeyCode.DELETE);
        final int step = Math.round(10 * instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        final Point left = new Point(del.x - step - 2, del.y);
        event(MotionEvent.ACTION_DOWN, del);
        Log.i("GestureFixture", "unicode first left detent");
        event(MotionEvent.ACTION_MOVE, left);
        assertHost("alpha, beta ");
        Log.i("GestureFixture", "unicode right detent");
        event(MotionEvent.ACTION_MOVE, del);
        assertHost(seed);
        screenshot("delete-unicode-restored");
        Log.i("GestureFixture", "unicode second left detent");
        event(MotionEvent.ACTION_MOVE, left);
        assertHost("alpha, beta ");
        event(MotionEvent.ACTION_CANCEL, left);
        assertHost("alpha, beta ");
        // A fresh gesture does not inherit an earlier editor-local deletion stack.
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, new Point(del.x + step + 2, del.y));
        event(MotionEvent.ACTION_UP, del);
        assertHost("alpha, beta ");
    }
    private static PopupKeysKeyboardView findVisiblePopup(View root) {
        if (root instanceof PopupKeysKeyboardView popup && popup.isShown()) return popup;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                PopupKeysKeyboardView child = findVisiblePopup(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return null;
    }

    private record PopupTarget(Point center, String value) {}

    private static KeyPreviewView findVisibleKeyPreview(View root) {
        if (root instanceof KeyPreviewView preview
                && preview.isShown() && preview.getVisibility() == View.VISIBLE) return preview;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                KeyPreviewView child = findVisibleKeyPreview(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return null;
    }

    private void awaitPopupDismissed() {
        for (int i = 0; i < 25; i++) {
            final java.util.concurrent.atomic.AtomicBoolean shown =
                    new java.util.concurrent.atomic.AtomicBoolean();
            instrumentation.runOnMainSync(() -> shown.set(keyboard.get().isShowingPopupKeysPanel()));
            if (!shown.get()) return;
            SystemClock.sleep(80);
        }
        fail("Canceled popup did not clear its active panel");
    }

    private PopupTarget awaitPopupAlternative() {
        AtomicReference<PopupTarget> result = new AtomicReference<>();
        PopupTarget previous = null;
        for (int attempt = 0; attempt < 25; attempt++) {
            instrumentation.runOnMainSync(() -> {
                MainKeyboardView main = keyboard.get();
                if (!main.isShowingPopupKeysPanel()) return;
                int[] mainOrigin = new int[2];
                main.getLocationOnScreen(mainOrigin);
                for (View root : WindowInspector.getGlobalWindowViews()) {
                    PopupKeysKeyboardView popup = findVisiblePopup(root);
                    if (popup == null || popup.getKeyboard() == null || popup.getWidth() == 0) continue;
                    int[] xy = new int[2];
                    popup.getLocationOnScreen(xy);
                    for (Key alternative : popup.getKeyboard().getSortedKeys()) {
                        int code = alternative.getCode();
                        if (alternative.isEnabled() && code > 127 && Character.isLetter(code)) {
                            Point center = new Point(
                                    xy[0] + popup.getPaddingLeft() + alternative.getX() + alternative.getWidth()/2,
                                    xy[1] + popup.getPaddingTop() + alternative.getY() + alternative.getHeight()/2);
                            if (!popup.hasReleaseTarget(popup.translateX(center.x - mainOrigin[0]),
                                    popup.translateY(center.y - mainOrigin[1]), 0)) continue;
                            result.set(new PopupTarget(center, new String(Character.toChars(code))));
                            return;
                        }
                    }
                }
            });
            PopupTarget now = result.getAndSet(null);
            if (now != null && now.equals(previous)) return now;
            previous = now;
            SystemClock.sleep(80);
        }
        fail("The actual long-press popup did not expose an enabled accented letter");
        throw new AssertionError();
    }

    @Test public void popupCanceledAfterHighlightCannotCommitOnReentry() throws Exception {
        host("alpha");
        final Point t = key('t');
        event(MotionEvent.ACTION_DOWN, t);
        SystemClock.sleep(80);
        final AtomicReference<KeyPreviewView> previewRef = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> {
            for (View root : WindowInspector.getGlobalWindowViews()) {
                final KeyPreviewView candidate = findVisibleKeyPreview(root);
                if (candidate != null) previewRef.set(candidate);
            }
        });
        final KeyPreviewView preview = previewRef.get();
        assertNotNull("Top-row compact key preview must show on press", preview);
        final float density = instrumentation.getTargetContext().getResources().getDisplayMetrics().density;
        assertTrue("Preview width should be compact", preview.getWidth() <= Math.round(58f * density));
        assertTrue("Preview height should be compact", preview.getHeight() <= Math.round(50f * density));
        final java.util.concurrent.atomic.AtomicBoolean fullyInside = new java.util.concurrent.atomic.AtomicBoolean();
        instrumentation.runOnMainSync(() -> {
            final View content = preview.getRootView().findViewById(android.R.id.content);
            assertNotNull("Preview must have a content overlay host", content);
            final int[] contentLocation = new int[2];
            final int[] previewLocation = new int[2];
            content.getLocationOnScreen(contentLocation);
            preview.getLocationOnScreen(previewLocation);
            fullyInside.set(previewLocation[1] >= contentLocation[1]
                    && previewLocation[1] + preview.getHeight() <= contentLocation[1] + content.getHeight());
        });
        assertTrue("Top-row preview is clipped by the window content bounds", fullyInside.get());
        screenshot("top-row-preview-visible");
        // screencap takes ~500ms on software-rendered emulators, which can cross
        // the long-press timeout for 't' (alternate '5'). Cancel that preview touch
        // so the host remains untouched before testing popup cancel/commit on 'e'.
        event(MotionEvent.ACTION_CANCEL, t);
        assertHost("alpha");

        host("alpha");
        final Point e = key('e');
        final Point outside = key(Constants.CODE_SPACE);
        event(MotionEvent.ACTION_DOWN, e);
        final PopupTarget popup = awaitPopupAlternative();
        event(MotionEvent.ACTION_MOVE, popup.center());
        screenshot("popup-highlight-before-cancel");
        event(MotionEvent.ACTION_MOVE, outside);
        event(MotionEvent.ACTION_MOVE, popup.center());
        event(MotionEvent.ACTION_UP, popup.center());
        assertHost("alpha");
        screenshot("popup-after-cancel");
        awaitPopupDismissed();

        event(MotionEvent.ACTION_DOWN, key('e'));
        final PopupTarget selected = awaitPopupAlternative();
        event(MotionEvent.ACTION_MOVE, selected.center());
        screenshot("popup-fresh-tap-before-release");
        event(MotionEvent.ACTION_UP, selected.center());
        assertHost("alpha" + selected.value());
        screenshot("popup-fresh-tap-after-release");
    }

    @Test public void protectedEditorDoesNotUseProgressiveRecovery() throws Exception {
        openHost("synthetic password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, true);
        final Point del = key(KeyCode.DELETE);
        final int step = Math.round(10 * instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        final MainKeyboardView traced = keyboard.get();
        final java.util.concurrent.CountDownLatch terminal = new java.util.concurrent.CountDownLatch(1);
        final StringBuilder actions = new StringBuilder();
        final boolean[] sawPath = new boolean[3]; // DOWN, outward MOVE, real UP at origin
        final float[] origin = new float[1];
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, e) -> {
            final int action = e.getActionMasked();
            actions.append(action).append('@').append(e.getEventTime() - e.getDownTime())
                    .append("ms age=").append(SystemClock.uptimeMillis() - e.getEventTime()).append(' ');
            if (action == MotionEvent.ACTION_DOWN) {
                sawPath[0] = true;
                origin[0] = e.getX();
            } else if (action == MotionEvent.ACTION_MOVE && sawPath[0]) {
                // Android can deliver the outward MOVE as history on the return MOVE.
                if (origin[0] - e.getX() >= step) sawPath[1] = true;
                for (int i = 0; i < e.getHistorySize(); i++) {
                    if (origin[0] - e.getHistoricalX(i) >= step) sawPath[1] = true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                sawPath[2] = action == MotionEvent.ACTION_UP && Math.abs(e.getX() - origin[0]) < step;
                terminal.countDown();
            }
            return false;
        }));
        try {
            // Never wait for editor/accessibility or synchronous input dispatch with
            // Backspace held. That could turn this short drag into a valid repeat.
            final long start = SystemClock.uptimeMillis();
            enqueueTouch(MotionEvent.ACTION_DOWN, start, del);
            SystemClock.sleep(35);
            enqueueTouch(MotionEvent.ACTION_MOVE, start, new Point(del.x - step - 2, del.y));
            SystemClock.sleep(55);
            enqueueTouch(MotionEvent.ACTION_MOVE, start, del);
            SystemClock.sleep(25);
            enqueueTouch(MotionEvent.ACTION_UP, start, del);
            assertTrue("Protected Backspace drag did not reach a terminal event",
                    terminal.await(2, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            instrumentation.runOnMainSync(() -> {
                traced.setOnTouchListener(null);
                Log.i("GestureFixture", "protected Backspace drag: " + actions);
            });
        }
        assertTrue("Expected protected Backspace DOWN, outward MOVE and real UP at origin: " + actions,
                sawPath[0] && sawPath[1] && sawPath[2]);
        assertEquals("Protected drag must not edit: " + actions, "Synthetic edits: 0", hostState());
        tap(key(KeyCode.DELETE));
        for (int attempt = 0; attempt < 30; attempt++) {
            if ("Synthetic edits: 1".equals(hostState())) return;
            SystemClock.sleep(100);
        }
        screenshot("protected-delete-tap-failed");
        assertEquals("Ordinary Backspace must still work in protected input", "Synthetic edits: 1", hostState());
    }
    @Test public void gestureDeclinesWhenHostWithholdsAbsoluteProof() throws Exception {
        final String seed = "alpha beta gamma";
        openHost(seed, InputType.TYPE_CLASS_TEXT, false, "no-proof");
        final Point del = key(KeyCode.DELETE);
        final int step = Math.round(10 * instrumentation.getTargetContext()
                .getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, new Point(del.x - step - 2, del.y));
        event(MotionEvent.ACTION_MOVE, del);
        event(MotionEvent.ACTION_UP, del);
        assertHost(seed);
        assertEquals("Synthetic edits: 0", hostState());
        tap(key(KeyCode.DELETE));
        assertHost("alpha beta gamm");
    }

    @Test public void ambiguousHostEditDoesNotRetryOrSpeculativelyRestore() throws Exception {
        final String seed = "alpha beta gamma";
        openHost(seed, InputType.TYPE_CLASS_TEXT, false, "partial-delete");
        final Point del = key(KeyCode.DELETE);
        final int step = Math.round(10 * instrumentation.getTargetContext()
                .getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, new Point(del.x - step - 2, del.y));
        // The host acknowledges the operation but applies only one code unit.
        assertHost("alpha beta gamm");
        event(MotionEvent.ACTION_MOVE, new Point(del.x - 2 * step - 2, del.y));
        event(MotionEvent.ACTION_MOVE, del);
        event(MotionEvent.ACTION_UP, del);
        assertHost("alpha beta gamm");
        assertEquals("Synthetic edits: 1", hostState());
        tap(key(KeyCode.DELETE));
        assertHost("alpha beta gam");
    }

    @Test public void styledHostDeclinesWordSwipeButPreservesOrdinaryDelete() throws Exception {
        final String seed = "alpha beta gamma";
        openHost(seed, InputType.TYPE_CLASS_TEXT, false, "styled-proof");
        final Point del = key(KeyCode.DELETE);
        final int step = Math.round(10 * instrumentation.getTargetContext()
                .getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, new Point(del.x - step - 2, del.y));
        event(MotionEvent.ACTION_MOVE, del);
        event(MotionEvent.ACTION_UP, del);
        assertHost(seed);
        assertEquals("Synthetic edits: 0", hostState());
        tap(key(KeyCode.DELETE));
        assertHost("alpha beta gamm");
    }

    @Test public void webViewContentEditableKeepsRealTextAcrossModifierCancel() throws Exception {
        openHost("alpha", InputType.TYPE_CLASS_TEXT, false, "browser");
        final int original = layer();
        final Point shift = key(KeyCode.SHIFT), space = key(Constants.CODE_SPACE);
        final MainKeyboardView traced = keyboard.get();
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, e) -> {
            Log.i("GestureFixture", "browser shift event=" + e.getActionMasked() + " downMs="
                    + (e.getEventTime() - e.getDownTime()) + " dispatchAgeMs="
                    + (SystemClock.uptimeMillis() - e.getEventTime()));
            return false;
        }));
        try {
            final long start = SystemClock.uptimeMillis();
            // Resolve both stable alphabet positions first. Avoid waiting for synchronous
            // dispatch and doing cross-process inspection while Shift is physically down.
            enqueueTouch(MotionEvent.ACTION_DOWN, start, shift);
            SystemClock.sleep(28);
            enqueueTouch(MotionEvent.ACTION_MOVE, start, space);
            SystemClock.sleep(28);
            enqueueTouch(MotionEvent.ACTION_UP, start, space);
            SystemClock.sleep(100);
            screenshot("browser-shift-cancel");
            assertHost("alpha");
            assertEquals("Cancel must restore the source alphabet layer", original, layer());
        } finally {
            instrumentation.runOnMainSync(() -> traced.setOnTouchListener(null));
        }
        tap(key('a'));
        // Snapshot is from the browser DOM, not keyboard suggestions or a fake InputConnection.
        assertHost("alphaa");
        tap(key(KeyCode.DELETE));
        assertHost("alpha");
        screenshot("browser-contenteditable");
    }

    private long gestureCounter(String label) {
        String counters = helium314.keyboard.keyboard.PointerTracker.getGestureRuntimeDiagnostics();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?:^| )" + label + "=(\\d+)").matcher(counters);
        assertTrue("Missing content-free counter " + label + ": " + counters, m.find());
        return Long.parseLong(m.group(1));
    }

    @Test public void quickTapsAndModifierDragDoNotStartOrdinaryGlide() throws Exception {
        host("alpha");
        final long beforeGlide = gestureCounter("gestures_started");
        final long beforeTrail = gestureCounter("trail_dispatches");
        Point a = key('a');
        // Wait for Android to dispatch each event without querying the editor between DOWN and UP.
        // This keeps separate rapid taps from being dropped by an overloaded emulator.
        for (int i = 0; i < 6; i++) {
            final long start = SystemClock.uptimeMillis();
            injectImmediate(MotionEvent.ACTION_DOWN, start, start, a);
            SystemClock.sleep(22);
            injectImmediate(MotionEvent.ACTION_UP, start, SystemClock.uptimeMillis(), a);
            SystemClock.sleep(30);
        }
        assertHost("alphaaaaaaa");
        final Point shift = key(KeyCode.SHIFT);
        final int original = layer();
        final MainKeyboardView traced = keyboard.get();
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, e) -> {
            Log.i("GestureFixture", "rapid shift event=" + e.getActionMasked() + " downMs="
                    + (e.getEventTime() - e.getDownTime()));
            return false;
        }));
        try {
            final long start = SystemClock.uptimeMillis();
            // Alphabet Shift does not move the letter hitboxes. Resolve the location from
            // the rendered base layout and deliver a physical UP without a blocking query.
            injectImmediate(MotionEvent.ACTION_DOWN, start, start, shift);
            SystemClock.sleep(44);
            injectImmediate(MotionEvent.ACTION_UP, start, SystemClock.uptimeMillis(), a);
            assertHost("alphaaaaaaaA");
            assertEquals(original, layer());
        } finally {
            instrumentation.runOnMainSync(() -> traced.setOnTouchListener(null));
        }
        assertEquals(beforeGlide, gestureCounter("gestures_started"));
        assertEquals(beforeTrail, gestureCounter("trail_dispatches"));
        screenshot("rapid-taps-and-functional-drag");
    }

    private void enqueueTouch(int action, long start, Point point) {
        MotionEvent e = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, point.x, point.y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { assertTrue(ui.injectInputEvent(e, false)); } finally { e.recycle(); }
    }

    private boolean hasTrailStroke(MainKeyboardView view) throws Exception {
        java.lang.reflect.Field preview = MainKeyboardView.class.getDeclaredField("mGestureTrailsDrawingPreview");
        preview.setAccessible(true);
        Object renderer = preview.get(view);
        java.lang.reflect.Field strokes = renderer.getClass().getDeclaredField("mGestureTrails");
        strokes.setAccessible(true);
        android.util.SparseArray<?> data = (android.util.SparseArray<?>) strokes.get(renderer);
        synchronized (data) { return data.size() > 0; }
    }

    @Test public void ordinaryLetterGlideStillUsesDecoderAndTrailRouting() throws Exception {
        Log.i("GestureFixture", "glide fixture begin");
        final android.content.SharedPreferences prefs = helium314.keyboard.latin.utils.KtxKt.prefs(
                instrumentation.getTargetContext());
        final String gesture = helium314.keyboard.latin.settings.Settings.PREF_GESTURE_INPUT;
        final String trail = helium314.keyboard.latin.settings.Settings.PREF_GESTURE_PREVIEW_TRAIL;
        final boolean hadGesture = prefs.contains(gesture), hadTrail = prefs.contains(trail);
        final boolean wasGesture = prefs.getBoolean(gesture, false), wasTrail = prefs.getBoolean(trail, false);
        try {
            // Use a fresh IME process for the disabled case before any trail exists.
            for (boolean enabled : new boolean[]{false, true}) {
                instrumentation.runOnMainSync(() -> prefs.edit().putBoolean(gesture, true)
                        .putBoolean(trail, enabled).apply());
                Log.i("GestureFixture", "glide preferences applied");
                host("alpha ");
                Log.i("GestureFixture", "glide editor and keyboard ready");
                String diagnostics = "";
                for (int i = 0; i < 35; i++) {
                    diagnostics = helium314.keyboard.keyboard.PointerTracker.getGestureRuntimeDiagnostics();
                    if (diagnostics.contains(" effective=true")) break;
                    SystemClock.sleep(100);
                }
                assertTrue("Expected live English gesture gate: " + diagnostics,
                        diagnostics.contains(" effective=true"));
                Log.i("GestureFixture", "glide gate open trail=" + enabled + " decoder="
                        + helium314.keyboard.latin.brain.SwipeEngineStatus.INSTANCE.getFutoState());
                if (enabled) {
                    // Exercise the first stroke during startup, then verify the warm decoder separately.
                    for (int i = 0; i < 1200 && !"ready".equals(
                            helium314.keyboard.latin.brain.SwipeEngineStatus.INSTANCE.getFutoState()); i++)
                        SystemClock.sleep(100);
                    assertEquals("ready", helium314.keyboard.latin.brain.SwipeEngineStatus.INSTANCE.getFutoState());
                }
                final long started = gestureCounter("gestures_started");
                final long ended = gestureCounter("batch_ends");
                final long trails = gestureCounter("trail_dispatches");
                // Start with a fast, long alphabetical stroke. Eight separate
                // injections per leg can take >1 s on a recording CI emulator, turning
                // the intended flick into a slow drag. Leave recognition unchanged.
                final Point[] points = {key('w'), key('o'), key('r'), key('d')};
                final MainKeyboardView traced = keyboard.get();
                Log.i("GestureFixture", "glide before: "
                        + helium314.keyboard.keyboard.PointerTracker.getGestureRuntimeDiagnostics());
                final StringBuilder dispatched = new StringBuilder();
                final java.util.concurrent.atomic.AtomicBoolean terminalSeen =
                        new java.util.concurrent.atomic.AtomicBoolean();
                instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, e) -> {
                    if (dispatched.length() < 800) {
                        dispatched.append(e.getActionMasked()).append('@')
                                .append(e.getEventTime() - e.getDownTime()).append("ms+h")
                                .append(e.getHistorySize()).append(' ');
                    }
                    if (e.getActionMasked() == MotionEvent.ACTION_UP
                            || e.getActionMasked() == MotionEvent.ACTION_CANCEL) terminalSeen.set(true);
                    return false;
                }));
                try {
                    final long start = SystemClock.uptimeMillis();
                    enqueueTouch(MotionEvent.ACTION_DOWN, start, points[0]);
                    for (int i = 1; i < points.length; i++) {
                        Point from = points[i - 1], to = points[i];
                        SystemClock.sleep(22);
                        enqueueTouch(MotionEvent.ACTION_MOVE, start,
                                new Point((from.x + to.x) / 2, (from.y + to.y) / 2));
                        SystemClock.sleep(22);
                        enqueueTouch(MotionEvent.ACTION_MOVE, start, to);
                    }
                    enqueueTouch(MotionEvent.ACTION_UP, start, points[points.length - 1]);
                    Log.i("GestureFixture", "glide physical events queued in "
                            + (SystemClock.uptimeMillis() - start) + "ms");
                    for (int i = 0; i < 20 && !terminalSeen.get(); i++) SystemClock.sleep(50);
                } finally {
                    instrumentation.runOnMainSync(() -> {
                        traced.setOnTouchListener(null);
                        Log.i("GestureFixture", "glide view events: " + dispatched);
                    });
                }
                final long readStart = SystemClock.uptimeMillis();
                String observed = null;
                for (int i = 0; i < 45; i++) {
                    observed = hostText();
                    if (observed != null && observed.matches("alpha \\p{L}{2,} ?")
                            && gestureCounter("batch_ends") == ended + 1) break;
                    SystemClock.sleep(100);
                }
                Log.i("GestureFixture", "glide result wait=" + (SystemClock.uptimeMillis()-readStart)
                        + " decoder=" + helium314.keyboard.latin.brain.SwipeEngineStatus.INSTANCE.getFutoState()
                        + " contribution=" + helium314.keyboard.latin.brain.SwipeEngineStatus.INSTANCE.getLastContribution());
                Log.i("GestureFixture", "glide after: "
                        + helium314.keyboard.keyboard.PointerTracker.getGestureRuntimeDiagnostics());
                // Validate actual decoder output as one word, not a model-specific winning candidate.
                assertTrue("Expected one decoded letter word, got " + observed,
                        observed != null && observed.matches("alpha \\p{L}{2,} ?"));
                assertEquals(started + 1, gestureCounter("gestures_started"));
                assertEquals(ended + 1, gestureCounter("batch_ends"));
                assertTrue(gestureCounter("trail_dispatches") > trails);
                assertEquals("Trail stroke storage must follow the preference", enabled, hasTrailStroke(traced));
                screenshot(enabled ? "ordinary-word-glide" : "ordinary-word-glide-hidden");
            }
        } finally {
            instrumentation.runOnMainSync(() -> {
                android.content.SharedPreferences.Editor edit = prefs.edit();
                if (hadGesture) edit.putBoolean(gesture, wasGesture); else edit.remove(gesture);
                if (hadTrail) edit.putBoolean(trail, wasTrail); else edit.remove(trail);
                edit.apply();
            });
        }
    }

    /** Synthetic readback timing, not physical-display or OPPO latency. */
    @androidx.test.filters.LargeTest
    @Test public void measureLiteralTapReadbackAndLayoutReady() throws Exception {
        final String seed = "alpha";
        host(seed);
        String expected = seed;
        long[] initialReadback = new long[8];
        long[] readback = new long[400];
        long[] switches = new long[32];
        final long[] toIme = new long[400];
        final long[] fromImeToEditor = new long[400];
        final java.util.concurrent.atomic.AtomicLong handledUp =
                new java.util.concurrent.atomic.AtomicLong(-1);
        final java.util.concurrent.atomic.AtomicInteger upCount =
                new java.util.concurrent.atomic.AtomicInteger();
        final MainKeyboardView traced = keyboard.get();
        final String targetPackage = instrumentation.getTargetContext().getPackageName();
        final String hostPackage = targetPackage + ".test";
        shell("dumpsys gfxinfo " + targetPackage + " reset");
        long warmCpu = -1, warmAllocated = -1;
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                handledUp.set(SystemClock.uptimeMillis());
                upCount.incrementAndGet();
            }
            return false;
        }));
        try {
            for (int i = 0; i < 408; i++) {
                if (i == 8) {
                    warmCpu = android.os.Process.getElapsedCpuTime();
                    warmAllocated = allocatedArtBytes();
                }
                handledUp.set(-1);
                expected += 'a';
                final String goal = expected;
                final Point a = key('a');
                final long[] sentUp = new long[1];
                AccessibilityEvent event = ui.executeAndWaitForEvent(() -> {
                    final long start = SystemClock.uptimeMillis();
                    injectImmediate(MotionEvent.ACTION_DOWN, start, start, a);
                    SystemClock.sleep(16);
                    sentUp[0] = SystemClock.uptimeMillis();
                    injectImmediate(MotionEvent.ACTION_UP, start, sentUp[0], a);
                }, ev -> ev.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                        && hostPackage.contentEquals(ev.getPackageName() == null ? "" : ev.getPackageName())
                        && ev.getText().stream().anyMatch(goal::contentEquals), 2000);
                try {
                    final long latency = event.getEventTime() - sentUp[0];
                    assertTrue("The editor event must follow the physical release", latency >= 0);
                    if (i < 8) initialReadback[i] = latency;
                    else {
                        final long atIme = handledUp.get();
                        assertTrue("Expected this UP to reach the keyboard before the editor",
                                atIme >= sentUp[0] && atIme <= event.getEventTime());
                        readback[i - 8] = latency;
                        toIme[i - 8] = atIme - sentUp[0];
                        fromImeToEditor[i - 8] = event.getEventTime() - atIme;
                    }
                } finally {
                    event.recycle();
                }
                // Keep the editor workload bounded and exercise real deletion.
                if ((i + 1) % 8 == 0) {
                    for (int d = 0; d < 8; d++) {
                        final String shortened = expected.substring(0, expected.length() - 1);
                        final Point delete = key(KeyCode.DELETE);
                        AccessibilityEvent removed = ui.executeAndWaitForEvent(() -> {
                            long down = SystemClock.uptimeMillis();
                            injectImmediate(MotionEvent.ACTION_DOWN, down, down, delete);
                            SystemClock.sleep(16);
                            injectImmediate(MotionEvent.ACTION_UP, down, SystemClock.uptimeMillis(), delete);
                        }, ev -> ev.getEventType() == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
                                && hostPackage.contentEquals(ev.getPackageName() == null ? "" : ev.getPackageName())
                                && ev.getText().stream().anyMatch(shortened::contentEquals), 2000);
                        removed.recycle();
                        expected = shortened;
                    }
                }
            }
        } finally {
            instrumentation.runOnMainSync(() -> traced.setOnTouchListener(null));
        }
        assertEquals("Expected exactly one real IME UP per typed character", 816, upCount.get());
        final long tapCpu = android.os.Process.getElapsedCpuTime() - warmCpu;
        final long tapAllocated = allocatedArtBytes() - warmAllocated;
        assertTrue(warmCpu >= 0 && warmAllocated >= 0 && tapCpu >= 0 && tapAllocated >= 0);
        assertHost(expected);
        for (int i = 0; i < switches.length; i++) {
            final boolean before = alphabet();
            final Point key = key(KeyCode.SYMBOL_ALPHA, before ? KeyCode.SYMBOL : KeyCode.ALPHA);
            final long start = SystemClock.uptimeMillis();
            injectImmediate(MotionEvent.ACTION_DOWN, start, start, key);
            SystemClock.sleep(16);
            final long up = SystemClock.uptimeMillis();
            injectImmediate(MotionEvent.ACTION_UP, start, up, key);
            final long limit = up + 2000;
            while (alphabet() == before && SystemClock.uptimeMillis() < limit) SystemClock.sleep(8);
            assertNotEquals("Keyboard geometry must expose a different ready layer", before, alphabet());
            switches[i] = SystemClock.uptimeMillis() - up;
        }
        assertHost(expected);
        File dir = instrumentation.getTargetContext().getExternalFilesDir("gesture-evidence");
        assertNotNull(dir);
        assertTrue(dir.exists() || dir.mkdirs());
        try (java.io.PrintWriter out = new java.io.PrintWriter(new java.io.File(dir, "gesture-performance.tsv"),
                StandardCharsets.UTF_8)) {
            out.println("operation\tcount\tp50_ms\tp95_ms\tp99_ms");
            writePercentiles(out, "first_eight_touch_up_to_test_editor_event", initialReadback);
            writePercentiles(out, "warm_touch_up_to_test_editor_event", readback);
            writePercentiles(out, "warm_touch_up_to_ime_dispatch", toIme);
            writePercentiles(out, "warm_ime_dispatch_to_test_editor_event", fromImeToEditor);
            writePercentiles(out, "touch_up_to_ready_layout_sample", switches);
        }
        writeEvidence(new File(dir, "gesture-runtime-budget.tsv"),
                "metric\tcount\tvalue\n"
                + "warm_tap_process_cpu_ms\t400\t" + tapCpu + "\n"
                + "warm_tap_process_art_allocated_bytes\t400\t" + tapAllocated + "\n");
        // Android stops the instrumented process when am instrument exits.
        // Capture process measurements here, while the actual tested IME is alive.
        final String graphics = shell("dumpsys gfxinfo " + targetPackage + " framestats");
        final String memory = shell("dumpsys meminfo " + targetPackage);
        assertTrue("Frame history must belong to a live IME", graphics.contains("PROFILEDATA"));
        assertTrue("Memory output must belong to a live IME", memory.contains("TOTAL PSS"));
        writeEvidence(new File(dir, "gesture-framestats.txt"), graphics);
        writeEvidence(new File(dir, "gesture-meminfo.txt"), memory);
    }

    private static long allocatedArtBytes() {
        final String value = android.os.Debug.getRuntimeStat("art.gc.bytes-allocated");
        assertNotNull("Expected the Android 15 ART allocation counter", value);
        return Long.parseLong(value);
    }

    private static void writeEvidence(File file, String contents) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(contents.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void traceChordStage(String stage) {
        final String text = hostText();
        Log.i("GestureFixture", "chord step=" + stage + ", layer=" + layer()
                + ", editorLength=" + (text == null ? -1 : text.length()));
    }

    private void injectImmediate(int action, long downTime, long eventTime, Point p) {
        MotionEvent e = MotionEvent.obtain(downTime, eventTime, action, p.x, p.y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { assertTrue(ui.injectInputEvent(e, true)); } finally { e.recycle(); }
    }

    private static void writePercentiles(java.io.PrintWriter out, String metric, long[] values) {
        java.util.Arrays.sort(values);
        out.printf(java.util.Locale.ROOT, "%s\t%d\t%d\t%d\t%d%n", metric, values.length,
                values[(int) Math.ceil(values.length * .50) - 1],
                values[(int) Math.ceil(values.length * .95) - 1],
                values[(int) Math.ceil(values.length * .99) - 1]);
    }
    private void chordEvent(int action, Point ... positions) {
        final long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) down = now;
        MotionEvent.PointerProperties[] pointers = new MotionEvent.PointerProperties[positions.length];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[positions.length];
        for (int i = 0; i < positions.length; i++) {
            pointers[i] = new MotionEvent.PointerProperties();
            pointers[i].id = i;
            pointers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = positions[i].x;
            points[i].y = positions[i].y;
            points[i].pressure = 1f;
            points[i].size = 1f;
        }
        final MotionEvent touch = MotionEvent.obtain(down, now, action, positions.length, pointers, points,
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try { assertTrue(ui.injectInputEvent(touch, true)); } finally { touch.recycle(); }
    }

    @Test public void modifierChordUsesRealPointerUpWithoutDuplicateOrModeLeak() throws Exception {
        host("alpha");
        final MainKeyboardView traced = keyboard.get();
        final boolean distinct = instrumentation.getTargetContext().getPackageManager()
                .hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT);
        Log.i("GestureFixture", "chord distinctFeature=" + distinct);
        instrumentation.runOnMainSync(() -> traced.setOnTouchListener((view, event) -> {
            Log.i("GestureFixture", "chord delivered action=" + event.getActionMasked()
                    + ", index=" + event.getActionIndex() + ", pointers=" + event.getPointerCount());
            return false;
        }));
        try {
            int original = layer();
            Point shift = key(KeyCode.SHIFT);
            chordEvent(MotionEvent.ACTION_DOWN, shift);
            // Inspect current key geometry on the main thread, but do not query the external
            // editor via accessibility between DOWN and UP. That can trigger a real long press.
            Point letter = key('A');
            final int secondDown = MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            final int secondUp = MotionEvent.ACTION_POINTER_UP | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
            long letterStart = SystemClock.uptimeMillis();
            chordEvent(secondDown, shift, letter);
            chordEvent(secondUp, shift, letter);
            chordEvent(MotionEvent.ACTION_UP, shift);
            Log.i("GestureFixture", "shift chord injections ms=" + (SystemClock.uptimeMillis() - letterStart));
            traceChordStage("shift-finished");
            assertHost("alphaA");
            assertEquals(original, layer());
            Point symbols = key(KeyCode.SYMBOL_ALPHA, KeyCode.SYMBOL);
            chordEvent(MotionEvent.ACTION_DOWN, symbols);
            Point digit = key('1');
            chordEvent(secondDown, symbols, digit);
            chordEvent(secondUp, symbols, digit);
            chordEvent(MotionEvent.ACTION_UP, symbols);
            traceChordStage("symbols-finished");
            assertHost("alphaA1");
            assertEquals(original, layer());
        } finally {
            instrumentation.runOnMainSync(() -> traced.setOnTouchListener(null));
        }
    }

    @Test public void editorRelaunchCannotRestorePriorGestureText() throws Exception {
        host("alpha beta gamma");
        Point del = key(KeyCode.DELETE);
        int step = Math.round(10 * instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN, del);
        event(MotionEvent.ACTION_MOVE, new Point(del.x - step - 2, del.y));
        assertHost("alpha beta ");
        host("new editor");
        // Android may drop events for a pointer already canceled by the window
        // transition. Whether delivered or rejected, it must not restore text.
        for (int action : new int[]{MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            MotionEvent stale = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, del.x, del.y, 0);
            stale.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try {
                Log.i("GestureFixture", "stale pointer injected=" + ui.injectInputEvent(stale, true));
            } finally { stale.recycle(); }
        }
        assertHost("new editor");
        tap(key('a'));
        assertHost("new editora");
    }
}
