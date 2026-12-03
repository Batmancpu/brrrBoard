package helium314.keyboard.latin.inputlogic;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.Files;
import helium314.keyboard.latin.common.InputPointers;
import java.nio.file.Path;

/** Regression contract for the two queues and editor-bound delivery. */
public class SwipeBatchDeliverySourceTest {
    private String source(String file) throws Exception {
        Path relative = Path.of("src/main/java/helium314/keyboard/latin", file);
        if (!Files.exists(relative)) relative = Path.of("app").resolve(relative);
        return Files.readString(relative);
    }

    @Test public void ordinaryQueueCannotReplaceGestureTail() throws Exception {
        String handler = source("inputlogic/InputLogicHandler.java");
        assertTrue(handler.contains("obtainMessage(MSG_GET_BATCH_WORDS"));
        assertTrue(handler.contains("removeMessages(MSG_GET_SUGGESTED_WORDS)"));
        assertTrue(handler.contains("mTailRequested = isTailBatchInput"));
        assertTrue(handler.contains("snapshot.copy(batchPointers)"));
        assertFalse(handler.contains("suggestedWordsToShowSuggestions = mInputLogic.mSuggestedWords"));
    }

    @Test public void queuedTraceOwnsItsCoordinates() {
        InputPointers live = new InputPointers(4);
        live.addPointer(10, 20, 0, 100);
        InputPointers snapshot = new InputPointers(4);
        snapshot.copy(live);
        live.getXCoordinates()[0] = 99;
        live.getYCoordinates()[0] = 88;
        live.getTimes()[0] = 77;
        assertEquals(1, snapshot.getPointerSize());
        assertEquals(10, snapshot.getXCoordinates()[0]);
        assertEquals(20, snapshot.getYCoordinates()[0]);
        assertEquals(100, snapshot.getTimes()[0]);
    }

    @Test public void deliveryRechecksEditorAndGesture() throws Exception {
        String handler = source("inputlogic/InputLogicHandler.java");
        String ime = source("LatinIME.java");
        assertTrue(handler.contains("serial == mBatchSerial"));
        assertTrue(handler.contains("if (!isCurrentBatch(generation, serial)) return false"));
        assertTrue(ime.contains("!ime.mEditorSessionGeneration.accepts(generation)"));
        assertTrue(ime.contains("!accept.getAsBoolean()"));
    }
}
