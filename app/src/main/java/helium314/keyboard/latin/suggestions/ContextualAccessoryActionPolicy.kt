// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

/** Keeps a labeled primary action from being rendered twice in the compact strip. */
internal object ContextualAccessoryActionPolicy {
    fun showTrailingAction(showPrimaryLabel: Boolean, hasDistinctSecondaryAction: Boolean): Boolean =
        !showPrimaryLabel || hasDistinctSecondaryAction
}
