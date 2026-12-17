package helium314.keyboard.gesture;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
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
        try (ParcelFileDescriptor ignored=ui.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")) {}
    }
    private void host(String synthetic) throws Exception {
        String pkg=instrumentation.getContext().getPackageName();
        try (ParcelFileDescriptor ignored=ui.executeShellCommand("am start -W --activity-clear-task --activity-new-task -n "+pkg+"/helium314.keyboard.gesture.GestureFixtureActivity --es seed '"+synthetic+"'")) {}
        for(int i=0;i<60;i++) {
            instrumentation.runOnMainSync(() -> {
                MainKeyboardView v=KeyboardSwitcher.getInstance().getMainKeyboardView();
                if(v!=null && v.isShown() && v.getKeyboard()!=null) keyboard.set(v); else keyboard.set(null);
            });
            if(keyboard.get()!=null && synthetic.equals(hostText())) return;
            SystemClock.sleep(250);
        }
        fail("Synthetic host or actual keyboard not ready");
    }
    private String textIn(AccessibilityNodeInfo node) {
        if(node==null) return null;
        if("Synthetic gesture editor".contentEquals(node.getContentDescription()==null?"":node.getContentDescription()))
            return node.getText()==null?"":node.getText().toString();
        for(int i=0;i<node.getChildCount();i++){String r=textIn(node.getChild(i));if(r!=null)return r;}
        return null;
    }
    private String hostText() {
        for(AccessibilityWindowInfo w:ui.getWindows()){String result=textIn(w.getRoot());if(result!=null)return result;}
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
        assertNotNull("Required visible key missing",p.get());return p.get();
    }
    private boolean alphabet(){AtomicReference<Boolean> a=new AtomicReference<>();instrumentation.runOnMainSync(()->a.set(keyboard.get().getKeyboard().mId.isAlphabetKeyboard()));return a.get();}
    private int layer(){AtomicReference<Integer> a=new AtomicReference<>();instrumentation.runOnMainSync(()->a.set(keyboard.get().getKeyboard().mId.mElementId));return a.get();}
    private void event(int action,Point p){long now=SystemClock.uptimeMillis();if(action==MotionEvent.ACTION_DOWN)down=now;
        MotionEvent e=MotionEvent.obtain(down,now,action,p.x,p.y,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{assertTrue(ui.injectInputEvent(e,true));}finally{e.recycle();}SystemClock.sleep(70);}
    private void dragToSpace(Point origin){event(MotionEvent.ACTION_DOWN,origin);Point space=key(Constants.CODE_SPACE);event(MotionEvent.ACTION_MOVE,space);event(MotionEvent.ACTION_UP,space);}
    private void screenshot(String name)throws Exception{Bitmap b=ui.takeScreenshot();assertNotNull(b);File dir=instrumentation.getTargetContext().getExternalFilesDir("gesture-evidence");assertNotNull(dir);assertTrue(dir.exists()||dir.mkdirs());try(FileOutputStream out=new FileOutputStream(new File(dir,name+".png"))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}finally{b.recycle();}}
    @Test public void modifierCancellationAndOrdinarySpace() throws Exception {
        host("alpha");int original=layer();
        dragToSpace(key(KeyCode.SHIFT));assertHost("alpha");assertEquals(original,layer());screenshot("shift-cancel");
        dragToSpace(key(KeyCode.SYMBOL_ALPHA,KeyCode.SYMBOL));assertHost("alpha");assertFalse(alphabet());screenshot("symbol-cancel");
        dragToSpace(key(KeyCode.SYMBOL_ALPHA,KeyCode.ALPHA));assertHost("alpha");assertTrue(alphabet());screenshot("alphabet-cancel");
        Point space=key(Constants.CODE_SPACE);event(MotionEvent.ACTION_DOWN,space);event(MotionEvent.ACTION_UP,space);assertHost("alpha ");
    }
    @Test public void progressiveDeleteAndReverse() throws Exception {
        host("alpha beta gamma");Point del=key(KeyCode.DELETE);int step=Math.round(10*instrumentation.getTargetContext().getResources().getDisplayMetrics().density);
        event(MotionEvent.ACTION_DOWN,del);Point left=new Point(del.x-step-2,del.y);event(MotionEvent.ACTION_MOVE,left);
        assertHost("alpha beta ");screenshot("delete-progress");
        event(MotionEvent.ACTION_MOVE,del);assertHost("alpha beta gamma");screenshot("delete-restored");
        event(MotionEvent.ACTION_UP,del);assertHost("alpha beta gamma");
    }
}
