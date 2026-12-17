package helium314.keyboard.latin.inputlogic;
import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.Locale;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class DeleteWordBoundaryTest {
    @Test public void exactWordsWhitespaceAndPunctuation() {
        assertEquals(6,DeleteWordBoundary.precedingStart("Hello world! ",true,Locale.ENGLISH));
        assertEquals(0,DeleteWordBoundary.precedingStart("  ",true,Locale.ENGLISH));
        assertEquals(-1,DeleteWordBoundary.precedingStart("truncated",false,Locale.ENGLISH));
    }
    @Test public void extendedGraphemesAndCaretSafety() {
        for(String cluster:new String[]{"👩‍👩‍👧‍👦","🇮🇳","👍🏽","é","1️⃣"}) {
            String text="hi "+cluster;
            int offset=DeleteWordBoundary.precedingStart(text,true,Locale.ENGLISH);
            assertEquals(cluster,text.substring(offset));
        }
        assertFalse(DeleteWordBoundary.isCaretBoundary("e","́",Locale.ENGLISH));
        assertFalse(DeleteWordBoundary.isCaretBoundary("\ud83d","\udc4d",Locale.ENGLISH));
        assertTrue(DeleteWordBoundary.isCaretBoundary("word"," suffix",Locale.ENGLISH));
    }

    @Test public void spellCheckBookkeepingDoesNotInvalidateProofButRealStylingDoes() throws Exception {
        SpannableString text = new SpannableString("alpha 👩🏽‍💻");
        assertFalse(DeleteWordBoundary.hasUnverifiableStyle(text));
        // Test the real framework marker that appeared in an Android 15
        // SurroundingText readback. Production never reflects on this type.
        Object officialMarker = Class.forName("android.text.style.SpellCheckSpan")
                .getDeclaredConstructor().newInstance();
        text.setSpan(officialMarker, 0, 5, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        assertFalse(DeleteWordBoundary.hasUnverifiableStyle(text));
        text.setSpan(new StyleSpan(Typeface.BOLD), 0, 5, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        assertTrue(DeleteWordBoundary.hasUnverifiableStyle(text));

        SpannableString arbitrary = new SpannableString("alpha");
        arbitrary.setSpan(new Object(), 0, 5, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        assertTrue(DeleteWordBoundary.hasUnverifiableStyle(arbitrary));
    }
}
