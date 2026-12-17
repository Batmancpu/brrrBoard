// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

import android.icu.text.BreakIterator;
import java.util.Locale;

/** Finds a complete preceding word or symbol in a bounded plain-text window. */
public final class DeleteWordBoundary {
    private DeleteWordBoundary() {}

    /** A host cursor may be inside a surrogate pair or an extended grapheme. */
    public static boolean isCaretBoundary(String left, String right, Locale locale) {
        if (right.isEmpty()) return left.isEmpty() || !Character.isHighSurrogate(left.charAt(left.length()-1));
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(left + right);
        return chars.isBoundary(left.length());
    }

    // Returns a UTF-16 offset, or -1 when the left edge may be truncated.
    public static int precedingStart(String left, boolean startsAtDocumentStart, Locale locale) {
        if (left == null || left.isEmpty()) return -1;
        BreakIterator chars = BreakIterator.getCharacterInstance(locale);
        chars.setText(left);
        int end = left.length();
        int start = chars.preceding(end);
        if (start == BreakIterator.DONE) return -1;
        // A trailing pictograph is a unit of its own, including its modifiers and ZWJ.
        if (isSymbol(left, start, end)) return start == 0 && !startsAtDocumentStart ? -1 : start;
        // Include trailing spaces and punctuation with the preceding word.
        while (start > 0 && !isWord(left, start, end)) {
            end = start;
            start = chars.preceding(end);
            if (start == BreakIterator.DONE) return -1;
            if (isSymbol(left, start, end)) return start == 0 && !startsAtDocumentStart ? -1 : start;
        }
        if (!isWord(left, start, end)) return startsAtDocumentStart ? 0 : -1;
        BreakIterator words = BreakIterator.getWordInstance(locale);
        words.setText(left);
        int wordStart = words.preceding(end);
        if (wordStart == BreakIterator.DONE) return -1;
        // ICU word boundaries can fall inside an extended grapheme on older releases.
        if (!chars.isBoundary(wordStart)) return -1;
        if (wordStart == 0 && !startsAtDocumentStart) return -1;
        return wordStart;
    }

    private static boolean isWord(String s, int start, int end) {
        for (int i = start; i < end;) {
            int cp = s.codePointAt(i);
            int type = Character.getType(cp);
            if (Character.isLetterOrDigit(cp) || type == Character.NON_SPACING_MARK
                    || type == Character.COMBINING_SPACING_MARK) return true;
            i += Character.charCount(cp);
        }
        return false;
    }
    private static boolean isSymbol(String s, int start, int end) {
        for (int i = start; i < end;) {
            int cp = s.codePointAt(i);
            int type = Character.getType(cp);
            if (type == Character.OTHER_SYMBOL || type == Character.MODIFIER_SYMBOL
                    || cp == 0x20e3) return true;
            i += Character.charCount(cp);
        }
        return false;
    }
}
