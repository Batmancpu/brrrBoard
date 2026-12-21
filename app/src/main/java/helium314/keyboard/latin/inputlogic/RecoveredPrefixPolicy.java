// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic;

/** Conservative validation for a bounded, read-only prefix from the current editor. */
final class RecoveredPrefixPolicy {
    private RecoveredPrefixPolicy() {}

    static boolean validToken(String word) {
        if (word == null || word.isEmpty() || word.length() >= 40
                || !Character.isLetter(word.codePointAt(0))) return false;
        for (int i = 0; i < word.length();) {
            int cp = word.codePointAt(i);
            int type = Character.getType(cp);
            if (!Character.isLetter(cp) && cp != '\'' && cp != 0x2019
                    && type != Character.NON_SPACING_MARK
                    && type != Character.COMBINING_SPACING_MARK) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    static boolean knownBoundary(String word, CharSequence left, int cursor) {
        if (!validToken(word) || left == null || cursor < word.length()
                || !left.toString().endsWith(word)) return false;
        if (cursor == word.length()) return left.length() == word.length();
        return left.length() == word.length() + 1 && Character.isWhitespace(left.charAt(0));
    }
}
