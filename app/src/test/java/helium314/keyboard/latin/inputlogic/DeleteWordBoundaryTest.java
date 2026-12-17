package helium314.keyboard.latin.inputlogic;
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
}
