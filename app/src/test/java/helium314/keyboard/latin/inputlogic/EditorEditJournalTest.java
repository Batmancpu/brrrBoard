package helium314.keyboard.latin.inputlogic;
import org.junit.Test;
import static org.junit.Assert.*;
public class EditorEditJournalTest {
    @Test public void exactExpiryUndoRedo(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        assertTrue(j.remember(3,"abc","","pre","post",100,2,c));
        assertEquals("abc",j.next(false,30099,2,c).before());
        j.applied(false);assertEquals("",j.next(true,30099,2,c).after());
        j.applied(true);assertNull(j.next(false,30100,2,c));
    }
    @Test public void typedEditRetainsKindAndOriginalDeadlineAcrossRedo(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        assertTrue(j.remember(3,"abc","","pre","post",100,2,c,InputLogic.ContextEditKind.CUT));
        assertEquals(InputLogic.ContextEditKind.CUT,j.next(false,120,2,c).kind);
        j.applied(false);
        assertEquals(100,j.next(true,30099,2,c).created);
        assertNull(j.next(true,30100,2,c));
    }
    @Test public void originalSelectionIntentAndOperationArePreserved(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        assertTrue(j.remember(5,"selected","pasted","x","y",50,3,c,InputLogic.ContextEditKind.PASTE,true));
        EditorEditJournal.Entry e=j.next(false,60,3,c);
        assertTrue(e.restoreSelection);assertEquals(InputLogic.ContextEditKind.PASTE,e.kind);
        j.applied(false);
        assertSame(e,j.next(true,29999,3,c));assertEquals(50,e.created);
        assertNull(j.next(true,30050,3,c));
        assertEquals("\0".repeat("selected".length()),e.before());
    }
    @Test public void boundedLargeExplicitTransactionAndNoTruncation(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        String large="x".repeat(EditorEditJournal.MAX_EDIT_CHARS);
        assertTrue(j.remember(0,"",large,"","",100,2,c,InputLogic.ContextEditKind.PASTE));
        assertEquals(large,j.next(false,101,2,c).after());
        assertFalse(j.remember(0,"",large+"x","","",110,2,c,InputLogic.ContextEditKind.PASTE));
        assertNull(j.next(false,111,2,c));
    }
    @Test public void separateReceiptsCannotShareIdentityEvenAtSameClockTick(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        assertTrue(j.remember(0,"a","b","","",100,1,c));
        long old=j.next(false,100,1,c).id;
        j.clear();
        assertTrue(j.remember(0,"a","b","","",100,1,c));
        assertNotEquals(old,j.next(false,100,1,c).id);
    }
    @Test public void newEditInvalidatesRedoAndEditorIsolation(){
        EditorEditJournal j=new EditorEditJournal();Object c=new Object();
        assertTrue(j.remember(0,"a","b","","",100,1,c));
        j.applied(false);
        assertTrue(j.remember(0,"a","c","","",110,1,c));
        assertNull(j.next(true,120,1,c));
        assertEquals("c",j.next(false,120,1,c).after());
        assertNull(j.next(false,120,2,c));
    }
}
