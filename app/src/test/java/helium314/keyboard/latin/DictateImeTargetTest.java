// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import org.junit.Test;
import static org.junit.Assert.*;

public class DictateImeTargetTest {
    @Test public void selectsOnlyExactVoiceService() {
        String voice = "dev.patrickgold.florisboard.dictate.recognition.DictateVoiceInputMethodService";
        assertTrue(DictateImeTarget.matches("net.devemperor.dictate", voice));
        assertFalse(DictateImeTarget.matches("net.devemperor.dictate", "dev.patrickgold.florisboard.FlorisImeService"));
        assertFalse(DictateImeTarget.matches("com.example.other", voice));
        assertFalse(DictateImeTarget.matches(null, voice));
        assertFalse(DictateImeTarget.matches("net.devemperor.dictate", null));
        assertTrue(DictateImeTarget.isVoiceMode("voice"));
        assertFalse(DictateImeTarget.isVoiceMode("keyboard"));
        assertFalse(DictateImeTarget.isVoiceMode(null));
    }
}
