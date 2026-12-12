// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

/** Identify the upstream Dictate voice service, not its regular typing keyboard. */
final class DictateImeTarget {
    private DictateImeTarget() {}
    static boolean matches(String packageName, String serviceName) {
        return "net.devemperor.dictate".equals(packageName)
                && "dev.patrickgold.florisboard.dictate.recognition.DictateVoiceInputMethodService".equals(serviceName);
    }
    static boolean isVoiceMode(String mode) {
        return "voice".equals(mode);
    }
}
