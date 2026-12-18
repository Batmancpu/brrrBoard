// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.brain;

/** Independent capabilities for optional Brain work. Baseline input remains separately owned. */
public final class BrainDecisionPolicy {
    private BrainDecisionPolicy() {}

    public static final class Rights {
        public final boolean ordinary, context, correct, personalize, emoji, recall, explicitFix;
        private Rights(boolean ordinary, boolean context, boolean correct, boolean personalize,
                boolean emoji, boolean recall, boolean explicitFix) {
            this.ordinary = ordinary;
            this.context = context;
            this.correct = correct;
            this.personalize = personalize;
            this.emoji = emoji;
            this.recall = recall;
            this.explicitFix = explicitFix;
        }
    }

    public static Rights evaluate(boolean showSuggestions, boolean privateEligible,
            boolean transientAllowed, boolean personalized, boolean autocorrect,
            boolean suggestEmoji, boolean providerOwned) {
        boolean ordinary = showSuggestions && !providerOwned;
        boolean context = ordinary && privateEligible && transientAllowed;
        return new Rights(ordinary, context, context && autocorrect,
                context && personalized, context && suggestEmoji, context, context);
    }
}
