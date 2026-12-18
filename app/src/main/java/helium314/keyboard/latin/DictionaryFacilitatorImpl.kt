/*
 * Copyright (C) 2013 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin

import android.Manifest
import android.content.Context
import android.provider.UserDictionary
import android.util.LruCache
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.DictionaryFacilitator.DictionaryInitializationListener
import helium314.keyboard.latin.NgramContext.WordInfo
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ComposedData
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.common.decapitalize
import helium314.keyboard.latin.common.mightBeEmoji
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.dictionary.AppsBinaryDictionary
import helium314.keyboard.latin.dictionary.BrrPersonalDictionary
import helium314.keyboard.latin.brain.SwipeGeometryRescue
import helium314.keyboard.latin.brain.FutoSwipeRuntime
import helium314.keyboard.latin.brain.SwipeFallbackPolicy
import helium314.keyboard.latin.brain.BrSuggestionBrain
import helium314.keyboard.latin.dictionary.ContactsBinaryDictionary
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryCollection
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.SwipeLexiconPolicy
import helium314.keyboard.latin.dictionary.DictionaryStats
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import helium314.keyboard.latin.dictionary.UserBinaryDictionary
import helium314.keyboard.latin.permissions.PermissionsUtil
import helium314.keyboard.latin.personalization.UserHistoryDictionary
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SwipeDiagnostics
import helium314.keyboard.latin.utils.SwipeTestSession
import android.os.SystemClock
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.SuggestionResults
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.locale
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantReadWriteLock

/**
 * Facilitates interaction with different kinds of dictionaries. Provides APIs
 * to instantiate and select the correct dictionaries (based on language and settings),
 * update entries and fetch suggestions.
 *
 *
 * Currently AndroidSpellCheckerService and LatinIME both use DictionaryFacilitator as
 * a client for interacting with dictionaries.
 */
class DictionaryFacilitatorImpl : DictionaryFacilitator {
    @Volatile
    private var dictionaryGroups = listOf(DictionaryGroup())
    /** Serializes reset, close and asynchronous reload without reversing the lifecycle-lock order. */
    private val dictionaryResetLock = Any()
    /** Suggestion readers finish before reload/close touches their native dictionary objects. */
    private val dictionaryLifecycleLock = ReentrantReadWriteLock()

    private inline fun <T> withDictionaryReadLock(action: () -> T): T {
        val lock = dictionaryLifecycleLock.readLock()
        lock.lock()
        try { return action() } finally { lock.unlock() }
    }

    private inline fun <T> withDictionaryWriteLock(action: () -> T): T {
        val lock = dictionaryLifecycleLock.writeLock()
        lock.lock()
        try { return action() } finally { lock.unlock() }
    }

    private inline fun <T> withDictionaryResetLock(action: () -> T): T =
        synchronized(dictionaryResetLock, action)

    private fun awaitDictionaryQueries(latch: CountDownLatch?) {
        if (latch == null) return
        var interrupted = false
        while (true) {
            try {
                latch.await()
                break
            } catch (_: InterruptedException) {
                // Keep the lifecycle read lock until native workers finish, then restore status.
                interrupted = true
            }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }

    @Volatile
    private var mLatchForWaitingLoadingMainDictionaries = CountDownLatch(0)
    private var lastMainDictionaryRetryMs = -10_000L

    /** Retry missing groups without replacing the live groups or learned dictionaries. */
    fun retryMissingMainDictionaries(context: Context, listener: DictionaryInitializationListener?, userRequested: Boolean) =
        withDictionaryResetLock {
            if (mLatchForWaitingLoadingMainDictionaries.count != 0L ||
                hasAtLeastOneInitializedMainDictionary()) return@withDictionaryResetLock
            val locales = dictionaryGroups.map { it.locale }.filter { it.language.isNotEmpty() }
            if (locales.isEmpty()) return@withDictionaryResetLock
            val now = SystemClock.elapsedRealtime()
            if (!userRequested && now - lastMainDictionaryRetryMs < 10_000L) return@withDictionaryResetLock
            lastMainDictionaryRetryMs = now
            asyncReloadUninitializedMainDictionaries(context, locales, listener)
        }

    // The library does not deal well with ngram history for auto-capitalized words, so we adjust
    // the ngram context to store next word suggestions for such cases.
    // todo: this is awful, find a better solution / workaround
    //  or remove completely? not sure if it's actually an improvement
    //  should be fixed in the library, but that's not feasible with current user-provides-library approach
    //  added in 12cbd43bda7d0f0cd73925e9cf836de751c32ed0 / https://github.com/HeliBorg/HeliBoard/issues/135
    private var tryChangingWords = false
    private var changeFrom = ""
    private var changeTo = ""

    // todo: write cache never set, and never read (only written)
    //  tried to use read cache for a while, but small performance improvements are not worth the work,
    //  see https://github.com/HeliBorg/HeliBoard/issues/307
    private var mValidSpellingWordReadCache: LruCache<String, Boolean>? = null
    private var mValidSpellingWordWriteCache: LruCache<String, Boolean>? = null

    private val scope = CoroutineScope(Dispatchers.Default)
    private val futoSwipeRuntime = FutoSwipeRuntime()

    override fun setValidSpellingWordReadCache(cache: LruCache<String, Boolean>) {
        mValidSpellingWordReadCache = cache
    }

    override fun setValidSpellingWordWriteCache(cache: LruCache<String, Boolean>) {
        mValidSpellingWordWriteCache = cache
    }

    // judging by usage before adding multilingual typing, this should check primary group locale only
    override fun isForLocale(locale: Locale?): Boolean {
        return withDictionaryReadLock { locale != null && locale == dictionaryGroups.firstOrNull()?.locale }
    }

    override fun onStartInput() {
    }

    override fun onFinishInput() = withDictionaryWriteLock {
        for (dictGroup in dictionaryGroups) {
            DictionaryFacilitator.ALL_DICTIONARY_TYPES.forEach { dictGroup.getDict(it)?.onFinishInput() }
        }
    }

    override fun isActive(): Boolean = withDictionaryReadLock {
        dictionaryGroups[0].locale.language.isNotEmpty()
    }

    override fun getMainLocale(): Locale = withDictionaryReadLock { dictionaryGroups[0].locale }

    override fun getCurrentLocale(): Locale = withDictionaryReadLock { currentlyPreferredDictionaryGroup.locale }

    override fun usesSameSettings(locales: List<Locale>, contacts: Boolean, apps: Boolean, personalization: Boolean): Boolean = withDictionaryReadLock {
        val dictGroup = dictionaryGroups[0] // settings are the same for all groups
        contacts == dictGroup.hasDict(Dictionary.TYPE_CONTACTS)
                && apps == dictGroup.hasDict(Dictionary.TYPE_APPS)
                && personalization == dictGroup.hasDict(Dictionary.TYPE_USER_HISTORY)
                && locales.size == dictionaryGroups.size
                && locales.none { findDictionaryGroupWithLocale(dictionaryGroups, it) == null }
    }

    // -------------- managing (loading & closing) dictionaries ------------

    override fun resetDictionaries(
        context: Context,
        newLocale: Locale,
        useContactsDict: Boolean,
        useAppsDict: Boolean,
        usePersonalizedDicts: Boolean,
        forceReloadMainDictionary: Boolean,
        dictNamePrefix: String,
        listener: DictionaryInitializationListener?
    ) = withDictionaryResetLock {
        Log.i(TAG, "resetDictionaries, force reloading main dictionary: $forceReloadMainDictionary")

        val locales = getUsedLocales(newLocale, context)

        val subDictTypesToUse = listOfNotNull(
            Dictionary.TYPE_USER,
            if (useAppsDict) Dictionary.TYPE_APPS else null,
            if (usePersonalizedDicts) Dictionary.TYPE_USER_HISTORY else null,
            if (newLocale.language == "en" || (newLocale.language == "hi" && newLocale.script == "Latn"))
                Dictionary.TYPE_BRR_PERSONAL else null,
            if (useContactsDict && PermissionsUtil.checkAllPermissionsGranted(context, Manifest.permission.READ_CONTACTS))
                Dictionary.TYPE_CONTACTS else null
        )

        val (newDictionaryGroups, existingDictsToCleanup) = getNewDictGroupsAndDictsToCleanup(
            locales, subDictTypesToUse, forceReloadMainDictionary, dictNamePrefix, context
        )

        withDictionaryWriteLock {
            // Replace Dictionaries only after all suggestion requests using the old natives finish.
            val oldDictionaryGroups = dictionaryGroups
            synchronized(this) {
                futoSwipeRuntime.reset()
                dictionaryGroups = newDictionaryGroups
                if (hasAtLeastOneUninitializedMainDictionary()) {
                    asyncReloadUninitializedMainDictionaries(context, locales, listener)
                }
            }

            // Clean up old dictionaries after the swap, while no suggestion reader can use them.
            existingDictsToCleanup.forEach { (locale, dictTypes) ->
                val dictGroupToCleanup = findDictionaryGroupWithLocale(oldDictionaryGroups, locale) ?: return@forEach
                for (dictType in dictTypes) {
                    dictGroupToCleanup.closeDict(dictType)
                }
            }
            mValidSpellingWordWriteCache?.evictAll()
            mValidSpellingWordReadCache?.evictAll()
        }

        listener?.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary())
        scheduleFutoSwipePreparation(context, newDictionaryGroups)
        Unit
    }

    /** creates dictionaryGroups for [newLocales] with given [newSubDictTypes], trying to re-use existing dictionaries.
     * returns the new dictionaryGroups and unused dictionary types by locale */
    private fun getNewDictGroupsAndDictsToCleanup(
        newLocales: Collection<Locale>,
        newSubDictTypes: Collection<String>,
        forceReload: Boolean,
        dictNamePrefix: String,
        context: Context
    ): Pair<List<DictionaryGroup>, Map<Locale, List<String>>> {
        // Gather all dictionaries by locale. We may remove some from the list later.
        val existingDictsToCleanup = HashMap<Locale, MutableList<String>>()
        for (dictGroup in dictionaryGroups) {
            existingDictsToCleanup[dictGroup.locale] = DictionaryFacilitator.ALL_DICTIONARY_TYPES
                .filterTo(mutableListOf()) { dictGroup.hasDict(it) }
        }

        // create new dictionary groups and remove dictionaries to re-use from existingDictsToCleanup
        val newDictionaryGroups = mutableListOf<DictionaryGroup>()
        var isPrimary = true
        for (locale in newLocales) {
            // get existing dictionary group for new locale
            val oldDictGroupForLocale = findDictionaryGroupWithLocale(dictionaryGroups, locale)
            val dictTypesToCleanupForLocale = existingDictsToCleanup[locale]

            // create new or re-use already loaded main dict
            val mainDict: Dictionary?
            if (forceReload || oldDictGroupForLocale == null
                || !oldDictGroupForLocale.hasDict(Dictionary.TYPE_MAIN)
            ) {
                mainDict = null // null main dicts will be loaded later in asyncReloadUninitializedMainDictionaries
            } else {
                mainDict = oldDictGroupForLocale.getDict(Dictionary.TYPE_MAIN)
                dictTypesToCleanupForLocale?.remove(Dictionary.TYPE_MAIN)
            }

            // create new or re-use already loaded sub-dicts
            val subDicts: MutableMap<String, ExpandableBinaryDictionary> = HashMap()
            for (subDictType in newSubDictTypes) {
                if (!isPrimary && (subDictType == Dictionary.TYPE_CONTACTS || subDictType == Dictionary.TYPE_APPS
                    || subDictType == Dictionary.TYPE_BRR_PERSONAL)) {
                    continue
                }
                val subDict: ExpandableBinaryDictionary
                if (forceReload || oldDictGroupForLocale == null
                    || !oldDictGroupForLocale.hasDict(subDictType)
                ) {
                    // Create a new dictionary.
                    subDict = createSubDict(subDictType, context, locale, null, dictNamePrefix) ?: continue
                } else {
                    // Reuse the existing dictionary.
                    subDict = oldDictGroupForLocale.getSubDict(subDictType) ?: continue
                    dictTypesToCleanupForLocale?.remove(subDictType)
                }
                subDicts[subDictType] = subDict
            }
            val newDictGroup = DictionaryGroup(locale, mainDict, subDicts, context)
            newDictionaryGroups.add(newDictGroup)
            isPrimary = false
        }
        return newDictionaryGroups to existingDictsToCleanup
    }

    private fun asyncReloadUninitializedMainDictionaries(
        context: Context, locales: Collection<Locale>, listener: DictionaryInitializationListener?
    ) {
        val targetGroups = dictionaryGroups
        if (listener is LatinIME) SwipeDiagnostics.recordDictionaryState(context, "loading", null)
        val latchForWaitingLoadingMainDictionary = CountDownLatch(1)
        mLatchForWaitingLoadingMainDictionaries = latchForWaitingLoadingMainDictionary
        scope.launch {
            val loadedMainDictionaries = mutableListOf<Pair<DictionaryGroup, Dictionary>>()
            var installed = false
            try {
                if (dictionaryGroups !== targetGroups) return@launch
                val useEmojiDict = Settings.getValues()?.mSuggestEmojis ?: true
                val groupsToLoad = withDictionaryReadLock {
                    locales.mapNotNull { locale ->
                        val group = findDictionaryGroupWithLocale(targetGroups, locale)
                        if (group == null) {
                            Log.w(TAG, "Expected a dictionary group for $locale but none found")
                            null
                        } else if (group.getDict(Dictionary.TYPE_MAIN)?.isInitialized == true) {
                            null
                        } else {
                            locale to group
                        }
                    }
                }
                var loadFailure: Throwable? = null
                for ((locale, group) in groupsToLoad) {
                    try {
                        loadedMainDictionaries.add(
                            group to DictionaryFactory.createMainDictionaryCollection(context, locale, useEmojiDict)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        loadFailure = e
                    } catch (e: LinkageError) {
                        loadFailure = e
                    }
                }
                val wasInstalled = withDictionaryResetLock {
                    withDictionaryWriteLock {
                        if (dictionaryGroups !== targetGroups) {
                            loadedMainDictionaries.forEach { (_, mainDict) -> mainDict.close() }
                            false
                        } else {
                            synchronized(this) {
                                loadedMainDictionaries.forEach { (group, mainDict) -> group.setMainDict(mainDict) }
                            }
                            true
                        }
                    }
                }
                if (!wasInstalled) return@launch
                installed = true

                val ready = hasAtLeastOneInitializedMainDictionary()
                if (listener is LatinIME) SwipeDiagnostics.recordDictionaryState(context,
                    if (ready) "ready" else if (loadFailure != null) "load_failed" else "no_initialized_dictionary", loadFailure)
                listener?.onUpdateMainDictionaryAvailability(ready)
                scheduleFutoSwipePreparation(context, targetGroups)
            } catch (e: CancellationException) {
                if (!installed) loadedMainDictionaries.forEach { (_, mainDict) -> mainDict.close() }
                throw e
            } catch (e: Throwable) {
                if (!installed) loadedMainDictionaries.forEach { (_, mainDict) -> mainDict.close() }
                if (dictionaryGroups === targetGroups && listener is LatinIME) {
                    SwipeDiagnostics.recordDictionaryState(context, "load_failed", e)
                    listener.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary())
                }
                Log.e(TAG, "could not initialize main dictionaries for $locales", e)
            } finally {
                latchForWaitingLoadingMainDictionary.countDown()
            }
        }
    }

    override fun closeDictionaries() = withDictionaryResetLock {
        withDictionaryWriteLock {
            onFinishInput() // the dictionaries will save updates to file
            val dictionaryGroupsToClose = dictionaryGroups
            synchronized(this) { dictionaryGroups = listOf(DictionaryGroup()) }
            for (dictionaryGroup in dictionaryGroupsToClose) {
                for (dictType in DictionaryFacilitator.ALL_DICTIONARY_TYPES) {
                    dictionaryGroup.closeDict(dictType)
                }
            }
        }
    }

    // The main dictionaries are loaded asynchronously. Don't cache the return value of these methods.
    override fun hasAtLeastOneInitializedMainDictionary(): Boolean = withDictionaryReadLock {
        dictionaryGroups.any { it.getDict(Dictionary.TYPE_MAIN)?.isInitialized == true }
    }

    override fun hasAtLeastOneUninitializedMainDictionary(): Boolean = withDictionaryReadLock {
        dictionaryGroups.any { it.getDict(Dictionary.TYPE_MAIN)?.isInitialized != true }
    }

    @Throws(InterruptedException::class)
    override fun waitForLoadingMainDictionaries(timeout: Long, unit: TimeUnit) {
        mLatchForWaitingLoadingMainDictionaries.await(timeout, unit)
    }

    // -------------- actual dictionary stuff like getting suggestions ------------

    override fun addToUserHistory(
        suggestion: String, wasAutoCapitalized: Boolean, ngramContext: NgramContext,
        timeStampInSeconds: Long, blockPotentiallyOffensive: Boolean
    ) = addToUserHistory(
        suggestion, wasAutoCapitalized, ngramContext, timeStampInSeconds,
        blockPotentiallyOffensive, true
    )

    override fun addToUserHistory(
        suggestion: String, wasAutoCapitalized: Boolean, ngramContext: NgramContext,
        timeStampInSeconds: Long, blockPotentiallyOffensive: Boolean,
        updateLanguageConfidence: Boolean
    ) { withDictionaryWriteLock {
        if (suggestion.isBlank() || !UpstreamTypingPolicy.mayLearnCapitalization(
                wasAutoCapitalized, ngramContext.isBeginningOfSentenceContext)) return
        // Update the spelling cache before learning. Words that are not yet added to user history
        // and appear in no other language model are not considered valid.
        putWordIntoValidSpellingWordCache("addToUserHistory", suggestion)

        val words = suggestion.splitOnWhitespace().dropLastWhile { it.isEmpty() }

        // increase / decrease confidence
        if (updateLanguageConfidence && words.size == 1) // ignore if more than a single word, which only happens with (badly working) spaceAwareGesture
            adjustConfidences(suggestion, wasAutoCapitalized)

        // Add word to user dictionary if it is in no other dictionary except user history dictionary (i.e. typed again).
        val sv = Settings.getValues() ?: return
        if (sv.mAddToPersonalDictionary // require the opt-in
            && sv.mAutoCorrectEnabled == sv.mAutoCorrectionEnabledPerUserSettings // don't add if user wants autocorrect but input field does not, see https://github.com/HeliBorg/HeliBoard/issues/427#issuecomment-1905438000
            && dictionaryGroups[0].hasDict(Dictionary.TYPE_USER_HISTORY) // require personalized suggestions
            && !wasAutoCapitalized // we can't be 100% sure about what the user intended to type, so better don't add it
            && words.size == 1 // only single words
        ) {
            addToPersonalDictionaryIfInvalidButInHistory(suggestion)
        }

        var ngramContextForCurrentWord = ngramContext
        val preferredGroup = currentlyPreferredDictionaryGroup
        for (i in words.indices) {
            val currentWord = words[i]
            val wasCurrentWordAutoCapitalized = (i == 0) && wasAutoCapitalized
            // add to history for preferred dictionary group, to avoid mixing languages in history
            addWordToUserHistory(
                preferredGroup, ngramContextForCurrentWord, currentWord,
                wasCurrentWordAutoCapitalized, timeStampInSeconds.toInt(), blockPotentiallyOffensive
            )
            ngramContextForCurrentWord = ngramContextForCurrentWord.getNextNgramContext(WordInfo(currentWord))

            // remove manually entered blacklisted words from blacklist for likely matching languages
            dictionaryGroups.filter { it.confidence == preferredGroup.confidence }.forEach {
                it.removeFromBlacklist(currentWord)
            }
        }
    }
    }

    private fun addWordToUserHistory(
        dictionaryGroup: DictionaryGroup, ngramContext: NgramContext, word: String, wasAutoCapitalized: Boolean,
        timeStampInSeconds: Int, blockPotentiallyOffensive: Boolean
    ) {
        val userHistoryDictionary = dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY) ?: return

        val mainFreq = dictionaryGroup.getDict(Dictionary.TYPE_MAIN)?.getFrequency(word) ?: Dictionary.NOT_A_PROBABILITY
        if (mainFreq == 0 && blockPotentiallyOffensive)
            return
        if (tryChangingWords)
            tryChangingWords = ngramContext.changeWordIfAfterBeginningOfSentence(changeFrom, changeTo)

        val wordToUse: String
        // Check for isBeginningOfSentenceContext too, because not all text fields auto-capitalize in this case.
        // Even if the user capitalizes manually, they most likely don't want the capitalized form suggested.
        if (wasAutoCapitalized || ngramContext.isBeginningOfSentenceContext) {
            val decapitalizedWord = word.decapitalize(dictionaryGroup.locale) // try undoing auto-capitalization
            if (isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroup)
                && !isValidWord(decapitalizedWord, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroup)
            ) {
                // If the word was auto-capitalized and exists only as a capitalized word in the
                // dictionary, then we must not downcase it before registering it. For example,
                // the name of the contacts in start-of-sentence position would come here with the
                // wasAutoCapitalized flag: if we downcase it, we'd register a lower-case version
                // of that contact's name which would end up popping in suggestions.
                wordToUse = word
            } else {
                // If however the word is not in the dictionary, or exists as a de-capitalized word
                // only, then we consider that was a lower-case word that had been auto-capitalized.
                wordToUse = decapitalizedWord
                tryChangingWords = true
                changeFrom = word
                changeTo = wordToUse
            }
        } else {
            // HACK: We'd like to avoid adding the capitalized form of common words to the User
            // History dictionary in order to avoid suggesting them until the dictionary
            // consolidation is done.
            // TODO: Remove this hack when ready.
            val lowerCasedWord = word.lowercase(dictionaryGroup.locale)
            val lowerCaseFreqInMainDict = dictionaryGroup.getDict(Dictionary.TYPE_MAIN)?.getFrequency(lowerCasedWord)
                ?: Dictionary.NOT_A_PROBABILITY
            wordToUse = if (mainFreq < lowerCaseFreqInMainDict
                && lowerCaseFreqInMainDict >= CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT
            ) {
                // Use lower cased word as the word can be a distracter of the popular word.
                lowerCasedWord
            } else {
                word
            }
        }
        // We demote unrecognized words (frequency <= 0) by specifying them as "invalid".
        // We don't add words with 0-frequency (assuming they would be profanity etc.).
        val isValid = mainFreq > 0
        UserHistoryDictionary.addToDictionary(userHistoryDictionary, ngramContext, wordToUse, isValid, timeStampInSeconds)
    }

    private fun addToPersonalDictionaryIfInvalidButInHistory(word: String) {
        if (word.length <= 1) return
        val dictionaryGroup = clearlyPreferredDictionaryGroup ?: return
        val userDict = dictionaryGroup.getSubDict(Dictionary.TYPE_USER) ?: return
        val userHistoryDict = dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY) ?: return
        if (isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroup))
            return // valid word, no reason to auto-add it to personal dict
        if (userDict.isInDictionary(word))
            return // should never happen, but better be safe

        // User history always reports words as invalid, so we check the frequency instead.
        // Testing shows that after 2 times adding, the frequency is 111, and then rises slowly with usage (values vary slightly).
        // 120 is after 3 uses of the word, so we simply require more than that. todo: Could be made configurable.
        // Words added to dictionaries (user and history) seem to be found only after some delay.
        // This is not too bad, but it delays adding in case a user wants to fill a dictionary using this functionality
        if (userHistoryDict.getFrequency(word) > 120) {
            scope.launch {
                // adding can throw IllegalArgumentException: Unknown URL content://user_dictionary/words
                // https://stackoverflow.com/q/41474623 https://github.com/AnySoftKeyboard/AnySoftKeyboard/issues/490
                // apparently some devices don't have a dictionary? or it's just sporadic hiccups?
                runCatching { UserDictionary.Words.addWord(userDict.mContext, word, 250, null, dictionaryGroup.locale) }
            }
        }
    }

    private fun putWordIntoValidSpellingWordCache(caller: String, originalWord: String) {
        if (mValidSpellingWordWriteCache == null)
            return

        val lowerCaseWord = originalWord.lowercase(currentLocale)
        val lowerCaseValid = isValidSpellingWord(lowerCaseWord)
        mValidSpellingWordWriteCache?.put(lowerCaseWord, lowerCaseValid)

        val capitalWord = StringUtils.capitalizeFirstAndDowncaseRest(originalWord, currentLocale)
        val capitalValid = if (lowerCaseValid) {
            true // The lower case form of the word is valid, so the upper case must be valid.
        } else {
            isValidSpellingWord(capitalWord)
        }
        mValidSpellingWordWriteCache?.put(capitalWord, capitalValid)
    }

    override fun adjustConfidences(word: String, wasAutoCapitalized: Boolean) { withDictionaryWriteLock {
        val groups = dictionaryGroups
        if (groups.size == 1 || word.contains(Constants.WORD_SEPARATOR))
            return

        // Only production main dictionaries provide language evidence. Shared words, unknown
        // words, personal vocabularies and user history must not push the language confidence.
        val validInMainDictionaries = BooleanArray(groups.size)
        groups.forEachIndexed { index, group ->
            val mainDictionary = group.getDict(Dictionary.TYPE_MAIN)
            validInMainDictionaries[index] = mainDictionary?.isValidWord(word) == true
                    || (wasAutoCapitalized && mainDictionary?.isValidWord(word.decapitalize(group.locale)) == true)
        }
        val uniqueLanguageIndex = MultilingualConfidencePolicy.uniqueLanguageIndex(validInMainDictionaries)
        if (uniqueLanguageIndex < 0) return

        groups.forEachIndexed { index, group ->
            if (index == uniqueLanguageIndex) {
                group.increaseConfidence()
            } else {
                group.decreaseConfidence()
                group.decreaseConfidence()
            }
        }
    }
    }

    /** the dictionaryGroup with most confidence, first group when tied  */
    private val currentlyPreferredDictionaryGroup: DictionaryGroup get() = dictionaryGroups.maxBy { it.confidence }

    /** the only dictionary group, or the dictionaryGroup confidence >= DictionaryGroup.MAX_CONFIDENCE if all others have 0 */
    private val clearlyPreferredDictionaryGroup: DictionaryGroup? get() {
        if (dictionaryGroups.size == 1) return dictionaryGroups.first() // confidence not used if we only have a single group

        val preferred = currentlyPreferredDictionaryGroup
        if (preferred.confidence < DictionaryGroup.MAX_CONFIDENCE) return null
        if (dictionaryGroups.any { it.confidence > 0 && it !== preferred })
            return null
        return preferred
    }

    override fun unlearnFromUserHistory(word: String, ngramContext: NgramContext, timeStampInSeconds: Long, eventType: Int) = withDictionaryWriteLock {
        // Ordinary editing and reversal do not establish that a word is invalid.
        // Explicit Forget uses removeWord, which owns intentional dictionary removal.
        if (eventType == Constants.EVENT_BACKSPACE || eventType == Constants.EVENT_REJECTION
            || eventType == Constants.EVENT_REVERT) return@withDictionaryWriteLock
        currentlyPreferredDictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY)?.removeUnigramEntryDynamically(word)
        putWordIntoValidSpellingWordCache("unlearnFromUserHistory", word.lowercase(Locale.getDefault()))
    }

    // TODO: Revise the way to fusion suggestion results.
    private fun scheduleFutoSwipePreparation(context: Context, targetGroups: List<DictionaryGroup>) {
        val primary = targetGroups.firstOrNull() ?: return
        if (!SwipeLexiconPolicy.supportsFuto(primary.locale)) return
        val ticket = futoSwipeRuntime.beginPreparation() ?: return
        val preparation = scope.launch(Dispatchers.IO) {
            try {
                val snapshot = withDictionaryReadLock {
                    if (dictionaryGroups !== targetGroups) return@withDictionaryReadLock null
                    val main = primary.getDict(Dictionary.TYPE_MAIN) as? DictionaryCollection
                        ?: return@withDictionaryReadLock null
                    if (!main.isInitialized) return@withDictionaryReadLock null
                    val words = ArrayList<String>()
                    val frequencies = ArrayList<Int>()
                    main.appendSwipeWords(words, frequencies)
                    words.toTypedArray() to IntArray(frequencies.size) { frequencies[it] }
                } ?: return@launch
                futoSwipeRuntime.prepare(context.applicationContext, snapshot.first, snapshot.second, ticket)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "FUTO Swipe preparation failed; existing gesture path remains active", e)
            } catch (e: LinkageError) {
                Log.e(TAG, "FUTO Swipe library unavailable; existing gesture path remains active", e)
            }
        }
        preparation.invokeOnCompletion { futoSwipeRuntime.finishPreparation(ticket) }
    }

    override fun getSuggestionResults(
        composedData: ComposedData, ngramContext: NgramContext, keyboard: Keyboard,
        settingsValuesForSuggestion: SettingsValuesForSuggestion, sessionId: Int, inputStyle: Int
    ): SuggestionResults = withDictionaryReadLock {
        val groups = dictionaryGroups
        val proximityInfoHandle = keyboard.proximityInfo.nativeProximityInfo
        // Native calls may update this out parameter. Keep the primary query's existing
        // one-array path; parallel locale queries each get their own independent array.
        val primaryWeights = floatArrayOf(Dictionary.NOT_A_WEIGHT_OF_LANG_MODEL_VS_SPATIAL_MODEL)

        val waitForOtherDicts = if (groups.size == 1) null else CountDownLatch(groups.size - 1)
        val suggestionsArray = Array<List<SuggestedWordInfo>?>(groups.size) { null }
        for (i in 1..groups.lastIndex) {
            val latch = waitForOtherDicts!!
            val localeWeights = floatArrayOf(Dictionary.NOT_A_WEIGHT_OF_LANG_MODEL_VS_SPATIAL_MODEL)
            val completionSignalled = AtomicBoolean(false)
            val signalCompletion = { if (completionSignalled.compareAndSet(false, true)) latch.countDown() }
            val query = scope.launch {
                try {
                    suggestionsArray[i] = runDictionarySuggestionQuery(
                        query = {
                            getSuggestions(composedData, ngramContext, settingsValuesForSuggestion, sessionId,
                                proximityInfoHandle, localeWeights, groups[i], groups)
                        },
                        onFailure = { Log.e(TAG, "Suggestion query failed for ${groups[i].locale}", it) },
                        onComplete = signalCompletion
                    )
                } catch (e: CancellationException) {
                    throw e
                } finally {
                    signalCompletion()
                }
            }
            // Covers a coroutine cancelled before its body starts; the atomic signal
            // prevents the normal finally path and completion callback double-counting.
            query.invokeOnCompletion { signalCompletion() }
        }
        try {
            suggestionsArray[0] = runDictionarySuggestionQuery(
                query = {
                    val futoEligible = SwipeFallbackPolicy.isEligible(
                        composedData.mIsBatchMode,
                        inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH,
                        groups.size,
                        groups.firstOrNull()?.locale
                    )
                    val googleSelected = Settings.useGoogleSwipeEngine()
                    if (composedData.mIsBatchMode && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH)
                        SwipeTestSession.keyboardEvent("tail_decode", "futo_eligible=$futoEligible google_selected=$googleSelected")
                    val settings = Settings.getValues()
                    val allowContext = settings != null && !settings.mIncognitoModeEnabled &&
                        settings.mInputAttributes.mBrContext.shouldLearnPersonalizedText &&
                        !settings.mInputAttributes.mVaultPrivateEditor
                    // Use FUTO as primary when selected. For Google-compatible mode, avoid
                    // a second decode unless the native gesture library produced no main result.
                    var futoWords = if (futoEligible && !googleSelected) futoSwipeRuntime.decode(
                        composedData.mInputPointers, keyboard, ngramContext, allowContext
                    ) else null
                    val mainDictionary = groups[0].getDict(Dictionary.TYPE_MAIN)
                    // An engine result must be present in the active lexicon and unblocked.
                    // If every result is rejected, keep the native main route available.
                    futoWords = futoWords?.filter { word ->
                        mainDictionary != null && mainDictionary.getFrequency(word) > 0 &&
                            !isBlacklisted(word, groups) && !isBlacklisted(word.lowercase(Locale.ROOT), groups)
                    }
                    val useFutoResults = !futoWords.isNullOrEmpty() && mainDictionary != null
                    val suggestions = getSuggestions(composedData, ngramContext, settingsValuesForSuggestion,
                        sessionId, proximityInfoHandle, primaryWeights, groups[0], groups,
                        skipMainDictionary = useFutoResults).toMutableList()
                    val nativeMainResultPresent = suggestions.any {
                        it.mSourceDict.mDictType == Dictionary.TYPE_MAIN
                    }
                    if (futoEligible && SwipeFallbackPolicy.shouldAttemptGoogleFallback(
                        googleSelected, if (nativeMainResultPresent) 1 else 0
                    )) {
                        futoWords = futoSwipeRuntime.decode(
                            composedData.mInputPointers, keyboard, ngramContext, allowContext
                        )?.filter { word ->
                            mainDictionary != null && mainDictionary.getFrequency(word) > 0 &&
                                !isBlacklisted(word, groups) && !isBlacklisted(word.lowercase(Locale.ROOT), groups)
                        }
                    }
                    if (composedData.mIsBatchMode && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH)
                        SwipeTestSession.keyboardEvent("decoder_candidates", "native_main=$nativeMainResultPresent futo_count=" + (futoWords?.size ?: 0) + " count=" + suggestions.size)
                    val futoFallbackReady = !futoWords.isNullOrEmpty() && mainDictionary != null
                    var futoAdded = false
                    if (futoFallbackReady && (!googleSelected || !nativeMainResultPresent)) {
                        val existingWords = suggestions.mapTo(HashSet()) { it.mWord.lowercase(Locale.ROOT) }
                        futoWords!!.forEachIndexed { index, word ->
                            if (existingWords.add(word.lowercase(Locale.ROOT))) {
                                futoAdded = true
                                val displayWord = if (ngramContext.isBeginningOfSentenceContext)
                                    StringUtils.capitalizeFirstAndDowncaseRest(word, groups[0].locale)
                                else word
                                suggestions.add(SuggestedWordInfo(displayWord, "", 999_999 - index,
                                    SuggestedWordInfo.KIND_CORRECTION or SuggestedWordInfo.KIND_FLAG_ORDINAL_SWIPE, mainDictionary!!,
                                    SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
                            }
                        }
                    }
                    if (composedData.mIsBatchMode && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH &&
                        settings != null && !settings.mIncognitoModeEnabled && !settings.mInputAttributes.mVaultPrivateEditor) {
                        helium314.keyboard.latin.brain.SwipeEngineStatus.recordTail(
                            helium314.keyboard.latin.utils.JniUtils.sLoadedNativeCore, nativeMainResultPresent, futoAdded)
                    }
                    suggestions
                },
                onFailure = { Log.e(TAG, "Suggestion query failed for ${groups[0].locale}", it) },
                onComplete = {}
            )
        } finally {
            // Do not release the lifecycle read lock while any native query can still use
            // the captured dictionary groups, even if the primary query throws.
            awaitDictionaryQueries(waitForOtherDicts)
        }
        val suggestionResults = SuggestionResults(
            SuggestedWords.MAX_SUGGESTIONS, ngramContext.isBeginningOfSentenceContext, false
        )

        suggestionsArray.forEach {
            if (it == null) return@forEach
            suggestionResults.addAll(it)
            suggestionResults.mRawSuggestions?.addAll(it)
        }

        if (composedData.mIsBatchMode && inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH) {
            addGeometricRecallCandidates(suggestionResults, composedData, ngramContext,
                keyboard, settingsValuesForSuggestion, sessionId, proximityInfoHandle, groups)
        }

        // For a typed word, keep a text candidate in the center and let contextual Emoji use
        // either side slot. Empty-token predictions and swipe decoding retain the two-word
        // preference so their first visible choices remain useful text candidates.
        val minimumTextSuggestionCount = if (!composedData.mIsBatchMode && composedData.mTypedWord.isNotEmpty()) {
            1
        } else {
            2
        }
        includeMinimumTextSuggestions(
            suggestionResults, suggestionsArray, composedData.mTypedWord, minimumTextSuggestionCount
        )

        suggestionResults
    }

    /**
     * Final-swipe-only candidate recovery. The imported gesture library may
     * omit a word entirely, while the *typed-mode* dictionary can still recover
     * it from a corner-derived key sequence (e.g. hapy -> happy). We preserve
     * the native top result; at most one verified lexical rescue enters the
     * visible alternatives. No duplicate dictionary or packaged neural runtime.
     */
    private fun addGeometricRecallCandidates(
        results: SuggestionResults, composedData: ComposedData, ngramContext: NgramContext,
        keyboard: Keyboard, settings: SettingsValuesForSuggestion, sessionId: Int,
        proximityInfoHandle: Long, groups: List<DictionaryGroup>
    ) {
        val seeds = SwipeGeometryRescue.hints(composedData.mInputPointers, keyboard)
        if (seeds.isEmpty()) return
        val existing = results.map { it.mWord.lowercase(Locale.ROOT) }.toHashSet()
        val topScore = results.firstOrNull()?.mScore ?: 0
        val thirdScore = results.elementAtOrNull(2)?.mScore ?: 0
        val rescueScore = if (results.isEmpty()) 1 else minOf(topScore - 1, maxOf(0, thirdScore + 1))
        if (rescueScore <= 0 && results.isNotEmpty()) return

        // A zero-pointer ComposedData with a nonempty typed word must NEVER be
        // re-entered into a native dictionary from the gesture pipeline.
        // Keep Glide's native top-1 and verify only finite lexical alternatives.
        val activeIme = LatinIME.getInstance()
        val sv = Settings.getValues()
        val learner = BrSuggestionBrain.swipeLearnerIfAllowed(
            activeIme, activeIme?.currentInputEditorInfo, sv
        )
        val types = arrayOf(Dictionary.TYPE_MAIN, Dictionary.TYPE_BRR_PERSONAL, Dictionary.TYPE_USER)
        for ((_, word) in SwipeGeometryRescue.recallCandidates(seeds) { learner?.suggest(it) }) {
            if (word.lowercase(Locale.ROOT) in existing
                || BrrPersonalDictionary.isNoSuggestionWord(word)) continue
            for (group in groups) {
                for (type in types) {
                    // Main dictionaries are stored outside subDicts. A cold decoder
                    // must still be able to verify a shape against the main lexicon.
                    val dictionary = group.getDict(type) ?: continue
                    if (type == Dictionary.TYPE_MAIN) {
                        // Exclude absent and zero-frequency (blocked) candidates.
                        if (dictionary.getFrequency(word) <= 0) continue
                    } else if (!dictionary.isInDictionary(word)) continue
                    results.add(SuggestedWordInfo(word, "", rescueScore,
                        SuggestedWordInfo.KIND_CORRECTION, dictionary,
                        SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE))
                    return
                }
            }
        }
    }

    private fun getSuggestions(
        composedData: ComposedData, ngramContext: NgramContext,
        settingsValuesForSuggestion: SettingsValuesForSuggestion, sessionId: Int,
        proximityInfoHandle: Long, weightOfLangModelVsSpatialModel: FloatArray,
        dictGroup: DictionaryGroup, groups: List<DictionaryGroup>,
        skipMainDictionary: Boolean = false
    ): List<SuggestedWordInfo> {
        val suggestions = ArrayList<SuggestedWordInfo>()
        val weightForLocale = dictGroup.getWeightForLocale(groups, composedData.mIsBatchMode)
        for (dictType in DictionaryFacilitator.ALL_DICTIONARY_TYPES) {
            if (skipMainDictionary && dictType == Dictionary.TYPE_MAIN) continue
            val dictionary = dictGroup.getDict(dictType) ?: continue
            val dictionarySuggestions = dictionary.getSuggestions(composedData, ngramContext, proximityInfoHandle,
                settingsValuesForSuggestion, sessionId, weightForLocale, weightOfLangModelVsSpatialModel
            ) ?: continue

            // For some reason "garbage" words are produced when glide typing. For user history
            // and main dictionaries we can filter them out by checking whether the dictionary
            // actually contains the word. But personal and addon dictionaries may contain shortcuts,
            // which do not pass an isInDictionary check (e.g. emojis).
            // (if the main dict contains shortcuts to non-words, this will break!)
            val checkForGarbage = composedData.mIsBatchMode && (dictType == Dictionary.TYPE_USER_HISTORY || dictType == Dictionary.TYPE_MAIN)

            for (info in dictionarySuggestions) {
                val word = info.word
                if (isBlacklisted(word, groups) || SupportedEmojis.isUnsupported(word)) // don't add blacklisted words and unsupported emojis
                    continue
                // Keep curated slang/profanity out of unsolicited completions and predictions.
                // Deliberate swipe gestures may still resolve to these valid words.
                if (!composedData.mIsBatchMode && !info.isEmoji
                    && word.splitOnWhitespace().any { BrrPersonalDictionary.isNoSuggestionWord(it) })
                    continue
                if (!composedData.mIsBatchMode && dictType == Dictionary.TYPE_BRR_PERSONAL
                    && BrrPersonalDictionary.requiresPrefix(word)
                    && (composedData.mTypedWord.length < 2 ||
                        !word.startsWith(composedData.mTypedWord, ignoreCase = true))) continue
                if (checkForGarbage
                    // consider the user might use custom main dictionary containing shortcuts
                    //  assume this is unlikely to happen, and take care about common shortcuts that are not actual words (emoji, symbols)
                    && word.length > 2 // should exclude most symbol shortcuts
                    && info.mSourceDict.mDictType == dictType // dictType is always main, but info.mSourceDict.mDictType contains the actual dict (main dict is a dictionary group)
                    && !mightBeEmoji(word) // simplified check for performance reasons
                    && !dictionary.isInDictionary(word)
                )
                    continue

                if (word.length == 1 && info.mSourceDict.mDictType == Dictionary.TYPE_EMOJI && !StringUtils.mightBeEmoji(word[0].code))
                    continue

                suggestions.add(info)
            }
        }
        return suggestions
    }

    // Spell checker is using this, and has its own instance of DictionaryFacilitatorImpl,
    // meaning that it always has default mConfidence. So we cannot choose to only check preferred
    // locale, and instead simply return true if word is in any of the available dictionaries
    override fun isValidSpellingWord(word: String): Boolean {
        return withDictionaryReadLock {
            if (BrrPersonalDictionary.isNoSuggestionWord(word)) return@withDictionaryReadLock true
            mValidSpellingWordReadCache?.get(word)?.let { return@withDictionaryReadLock it }
            val result = dictionaryGroups.any { isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, it) }
            mValidSpellingWordReadCache?.put(word, result)
            result
        }
    }

    // this is unused, so leave it for now (redirecting to isValidWord seems to defeat the purpose...)
    override fun isValidSuggestionWord(word: String): Boolean = withDictionaryReadLock {
        if (BrrPersonalDictionary.isNoSuggestionWord(word)) return@withDictionaryReadLock false
        isValidWord(word, DictionaryFacilitator.ALL_DICTIONARY_TYPES, dictionaryGroups[0])
    }

    // todo: move into dictionaryGroup?
    private fun isValidWord(word: String, dictionariesToCheck: Array<String>, dictionaryGroup: DictionaryGroup): Boolean {
        if (word.isEmpty() || dictionaryGroup.isBlacklisted(word)) return false
        return dictionariesToCheck.any { dictionaryGroup.getDict(it)?.isValidWord(word) == true }
    }

    private fun isBlacklisted(word: String, groups: List<DictionaryGroup> = dictionaryGroups): Boolean =
        groups.any { it.isBlacklisted(word) }

    override fun allowsContextPrediction(word: String): Boolean {
        val lock = dictionaryLifecycleLock.readLock()
        if (!lock.tryLock()) return false
        return try {
            val normalized = word.lowercase(Locale.ROOT)
            !isBlacklisted(word) && !isBlacklisted(normalized) &&
                !BrrPersonalDictionary.isNoSuggestionWord(word) &&
                dictionaryGroups.any { group ->
                    listOf(Dictionary.TYPE_MAIN, Dictionary.TYPE_BRR_PERSONAL).any { type ->
                        val dictionary = group.getDict(type)
                        dictionary?.isValidWord(word) == true ||
                            (normalized != word && dictionary?.isValidWord(normalized) == true)
                    }
                }
        } finally {
            lock.unlock()
        }
    }

    override fun removeWord(word: String) = withDictionaryWriteLock {
        for (dictionaryGroup in dictionaryGroups) {
            dictionaryGroup.removeWord(word)
        }
    }

    override fun clearUserHistoryDictionary(context: Context) = withDictionaryWriteLock {
        for (dictionaryGroup in dictionaryGroups) {
            dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY)?.clear()
        }
    }

    override fun localesAndConfidences(): String? {
        if (dictionaryGroups.size < 2) return null
        return withDictionaryReadLock {
            dictionaryGroups.joinToString(", ") { "${it.locale} ${it.confidence}" }
        }
    }

    override fun dumpDictionaryForDebug(dictName: String) = withDictionaryReadLock {
        val dictToDump = dictionaryGroups[0].getSubDict(dictName)
        if (dictToDump == null) {
            Log.e(TAG, ("Cannot dump $dictName. The dictionary is not being used for suggestion or cannot be dumped."))
            return@withDictionaryReadLock
        }
        dictToDump.dumpAllWordsForDebug()
    }

    override fun getDictionaryStats(context: Context): List<DictionaryStats> = withDictionaryReadLock {
        DictionaryFacilitator.DYNAMIC_DICTIONARY_TYPES.flatMap { dictType ->
            dictionaryGroups.mapNotNull { it.getSubDict(dictType)?.dictionaryStats }
        }
    }

    override fun dump(context: Context) = getDictionaryStats(context).joinToString("\n")

    companion object {
        private val TAG = DictionaryFacilitatorImpl::class.java.simpleName

        // HACK: This threshold is being used when adding a capitalized entry in the User History dictionary.
        private const val CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT = 140

        private fun createSubDict(
            dictType: String, context: Context, locale: Locale, dictFile: File?, dictNamePrefix: String
        ): ExpandableBinaryDictionary? {
            try {
                return when (dictType) {
                    Dictionary.TYPE_USER_HISTORY -> UserHistoryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_USER -> UserBinaryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_BRR_PERSONAL -> BrrPersonalDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_CONTACTS -> ContactsBinaryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    Dictionary.TYPE_APPS -> AppsBinaryDictionary.getDictionary(context, locale, dictFile, dictNamePrefix)
                    else -> throw IllegalArgumentException("unknown dictionary type $dictType")
                }
            } catch (e: SecurityException) {
                Log.e(TAG, "Cannot create dictionary: $dictType", e)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "Cannot create dictionary: $dictType", e)
            }
            return null
        }

        private fun findDictionaryGroupWithLocale(dictGroups: List<DictionaryGroup>?, locale: Locale): DictionaryGroup? {
            return dictGroups?.firstOrNull { it.locale == locale }
        }

        private fun getUsedLocales(mainLocale: Locale, context: Context): Collection<Locale> {
            val locales = linkedSetOf(mainLocale)
            // adding secondary locales is a bit tricky since they depend on the subtype
            // but usually this is called with the selected subtype locale
            val selectedSubtype = SubtypeSettings.getSelectedSubtype(context.prefs())
            if (selectedSubtype.locale() == mainLocale) {
                locales.addAll(getSecondaryLocales(selectedSubtype.extraValue))
            } else {
                // probably we're called from the spell checker when using a different app as keyboard
                // so best bet is adding all secondary locales for matching main locale
                SubtypeSettings.getEnabledSubtypes(false).forEach {
                    if (it.locale() == mainLocale)
                        locales.addAll(getSecondaryLocales(it.extraValue))
                }
            }
            return locales
        }

        /** Keep the requested number of non-emoji, non-typed words near the front when available. */
        private fun includeMinimumTextSuggestions(
            suggestionResults: SuggestionResults,
            suggestionsArray: Array<List<SuggestedWordInfo>?>,
            typedWord: String,
            minimumTextSuggestionCount: Int
        ) {
            if (suggestionResults.size <= minimumTextSuggestionCount) return
            var nonEmojiNonTypedWordCount = 0
            suggestionResults.forEach {
                if (isEmojiOrTypedWord(it, typedWord)) return@forEach
                ++nonEmojiNonTypedWordCount
                if (nonEmojiNonTypedWordCount >= minimumTextSuggestionCount) return
            }
            if (nonEmojiNonTypedWordCount >= minimumTextSuggestionCount) return
            val allResults = SuggestionResults(Int.MAX_VALUE, false, false)
            suggestionsArray.forEach {
                if (it == null) return@forEach
                allResults.addAll(it)
            }
            var addedWord: String? = null
            for (i in 0 until minimumTextSuggestionCount - nonEmojiNonTypedWordCount) {
                val firstNonEmojiNonTypedWord = allResults.firstOrNull {
                    !suggestionResults.contains(it) && !isEmojiOrTypedWord(it, typedWord)
                        && addedWord?.compareTo(it.word, true) != 0
                } ?: continue
                // The conditions above guarantee that there are at least two EmojiOrTypedWord items
                val lastEmojiOrTypedWord = suggestionResults.last { isEmojiOrTypedWord(it, typedWord) }
                suggestionResults.remove(lastEmojiOrTypedWord)
                suggestionResults.add(firstNonEmojiNonTypedWord)
                addedWord = firstNonEmojiNonTypedWord.word
            }
        }

        private fun isEmojiOrTypedWord(info: SuggestedWordInfo, typedWord: String): Boolean =
            info.isEmoji || info.word.compareTo(typedWord, true) == 0
    }
}

/** A group of dictionaries that work together for a single language. */
private class DictionaryGroup(
    val locale: Locale = Locale(""),
    private var mainDict: Dictionary? = null,
    subDicts: Map<String, ExpandableBinaryDictionary> = emptyMap(),
    context: Context? = null
) {
    private val subDicts: ConcurrentHashMap<String, ExpandableBinaryDictionary> = ConcurrentHashMap(subDicts)

    /** Removes a word from all dictionaries in this group. If the word is in a read-only dictionary, it is blacklisted. */
    fun removeWord(word: String) {
        // remove from user history
        getSubDict(Dictionary.TYPE_USER_HISTORY)?.removeUnigramEntryDynamically(word)

        // and from personal dictionary
        getSubDict(Dictionary.TYPE_USER)?.removeUnigramEntryDynamically(word)

        val contactsDict = getSubDict(Dictionary.TYPE_CONTACTS)
        if (contactsDict != null && contactsDict.isInDictionary(word)) {
            contactsDict.removeUnigramEntryDynamically(word) // will be gone until next reload of dict
            addToBlacklist(word)
            return
        }

        val appsDict = getSubDict(Dictionary.TYPE_APPS)
        if (appsDict != null && appsDict.isInDictionary(word)) {
            appsDict.removeUnigramEntryDynamically(word) // will be gone until next reload of dict
            addToBlacklist(word)
            return
        }

        val personalDict = getSubDict(Dictionary.TYPE_BRR_PERSONAL)
        if (personalDict?.isValidWord(word) == true) {
            addToBlacklist(word)
            return
        }

        val mainDict = mainDict ?: return
        if (mainDict.isValidWord(word)) {
            addToBlacklist(word)
            return
        }

        val lowercase = word.lowercase(locale)
        if (getDict(Dictionary.TYPE_MAIN)!!.isValidWord(lowercase)) {
            addToBlacklist(lowercase)
        }
    }

    // --------------- Confidence for multilingual typing -------------------

    // Confidence that the most probable language is actually the language the user is
    // typing in. For now, this is simply the number of times a word from this language
    // has been committed in a row, with an exception when typing a single word not contained
    // in this language.
    var confidence = 1

    // allow to go above max confidence, for better determination of currently preferred language
    // when decreasing confidence or getting weight factor, limit to maximum
    fun increaseConfidence() {
        confidence += 1
    }

    // If confidence is above max, drop to max confidence. This does not change weights and
    // allows conveniently typing single words not in the dictionary without affecting suggestions
    // however, when the word is valid in a different active language, this is called twice to allow for better switching
    fun decreaseConfidence() {
        if (confidence > MAX_CONFIDENCE) confidence = MAX_CONFIDENCE
        else if (confidence > 0) {
            confidence -= 1
        }
    }

    fun getWeightForLocale(groups: List<DictionaryGroup>, isGesturing: Boolean) =
        getWeightForLocale(groups, if (isGesturing) 0.05f else 0.15f)

    // might need some more tuning
    fun getWeightForLocale(groups: List<DictionaryGroup>, step: Float): Float {
        if (groups.size == 1) return 1f
        if (confidence < 2) return 1f - step * (MAX_CONFIDENCE - confidence)
        for (group in groups) {
            if (group !== this && group.confidence >= confidence) return 1f - step / 2f
        }
        return 1f
    }

    // --------------- Blacklist -------------------

    private val scope = CoroutineScope(Dispatchers.IO)

    // words cannot be (permanently) removed from some dictionaries, so we use a blacklist for "removing" words
    private val blacklistFile = if (context?.filesDir == null) null
    else {
        val file = File(context.filesDir.absolutePath + File.separator + "blacklists" + File.separator + locale.toLanguageTag() + ".txt")
        if (file.isDirectory) file.delete() // this apparently was an issue in some versions
        if (file.parentFile?.exists() == true || file.parentFile?.mkdirs() == true) file
        else null
    }

    private val blacklist = hashSetOf<String>().apply {
        if (blacklistFile?.isFile != true) return@apply
        scope.launch {
            synchronized(this) {
                try {
                    addAll(blacklistFile.readLines())
                } catch (e: IOException) {
                    Log.e(TAG, "Exception while trying to read blacklist from ${blacklistFile.name}", e)
                }
            }
        }
    }

    fun isBlacklisted(word: String) = blacklist.contains(word)

    fun addToBlacklist(word: String) {
        if (!blacklist.add(word) || blacklistFile == null) return
        scope.launch {
            synchronized(this) {
                try {
                    if (blacklistFile.isDirectory) blacklistFile.delete()
                    blacklistFile.appendText("$word\n")
                } catch (e: IOException) {
                    Log.e(TAG, "Unable to update private blacklist (${e.javaClass.simpleName})")
                }
            }
        }
    }

    fun removeFromBlacklist(word: String) {
        if (!blacklist.remove(word) || blacklistFile == null) return
        scope.launch {
            synchronized(this) {
                try {
                    val newLines = blacklistFile.readLines().filterNot { it == word }
                    blacklistFile.writeText(newLines.joinToString("\n"))
                } catch (e: IOException) {
                    Log.e(TAG, "Unable to update private blacklist (${e.javaClass.simpleName})")
                }
            }
        }
    }

    // --------------- Dictionary handling -------------------

    fun setMainDict(newMainDict: Dictionary?) {
        // Close old dictionary if exists. Main dictionary can be assigned multiple times.
        val oldDict = mainDict
        mainDict = newMainDict
        if (oldDict != null && newMainDict !== oldDict)
            oldDict.close()
    }

    fun getDict(dictType: String): Dictionary? {
        if (dictType == Dictionary.TYPE_MAIN) {
            return mainDict
        }
        return getSubDict(dictType)
    }

    fun getSubDict(dictType: String): ExpandableBinaryDictionary? {
        return subDicts[dictType]
    }

    fun hasDict(dictType: String): Boolean {
        if (dictType == Dictionary.TYPE_MAIN) {
            return mainDict != null
        }
        return subDicts.containsKey(dictType)
    }

    fun closeDict(dictType: String) {
        val dict = if (Dictionary.TYPE_MAIN == dictType) {
            mainDict
        } else {
            subDicts.remove(dictType)
        }
        dict?.close()
    }

    companion object {
        private val TAG = DictionaryGroup::class.java.simpleName
        const val MAX_CONFIDENCE = 2
    }
}
