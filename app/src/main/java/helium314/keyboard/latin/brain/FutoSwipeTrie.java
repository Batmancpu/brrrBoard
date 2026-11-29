/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.brain;

/** Native compact trie bridge for the GPL FUTO Swipe ITrie ABI. */
public final class FutoSwipeTrie {
    static { System.loadLibrary("brrfutotrie"); }
    private FutoSwipeTrie() {}
    public static native long create(String[] words, int[] frequencies, String alphabet);
    public static native void destroy(long handle);
}
