package helium314.keyboard.latin.settings

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.Gravity
import helium314.keyboard.keyboard.KeyboardActionListener
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.common.Constants.Separators
import helium314.keyboard.latin.utils.LayoutType
import helium314.keyboard.latin.utils.POPUP_KEYS_LABEL_DEFAULT
import helium314.keyboard.latin.utils.POPUP_KEYS_ORDER_DEFAULT
import helium314.keyboard.latin.utils.defaultPersistentToolbarKey
import helium314.keyboard.latin.utils.defaultPinnedToolbarPref
import helium314.keyboard.latin.utils.defaultToolbarPref

object Defaults {
    fun initDynamicDefaults(context: Context) {
        PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM = getTransitionAnimationScale(context) != 0.0f
    }

    // must correspond to a file name
    val LayoutType.default get() = when (this) {
        LayoutType.MAIN -> "qwerty"
        LayoutType.SYMBOLS -> "symbols"
        LayoutType.MORE_SYMBOLS -> "symbols_shifted"
        LayoutType.FUNCTIONAL -> if (Settings.getInstance().isTablet) "functional_keys_tablet" else "functional_keys"
        LayoutType.NUMBER -> "number"
        LayoutType.NUMBER_ROW -> "number_row"
        LayoutType.NUMPAD -> "numpad"
        LayoutType.NUMPAD_LANDSCAPE -> "numpad_landscape"
        LayoutType.PHONE -> "phone"
        LayoutType.PHONE_SYMBOLS -> "phone_symbols"
        LayoutType.EMOJI_BOTTOM -> "emoji_bottom_row"
        LayoutType.CLIPBOARD_BOTTOM -> "clip_bottom_row"
    }

    private const val DEFAULT_SIZE_SCALE = 1.0f // 100%
    const val PREF_THEME_STYLE = KeyboardTheme.STYLE_MATERIAL
    // B07V: original rounded 24-grid glyphs across all three frosted themes.
    const val PREF_ICON_STYLE = KeyboardTheme.STYLE_ROUNDED
    const val PREF_THEME_COLORS = KeyboardTheme.THEME_FROSTED_GLASS
    const val PREF_THEME_COLORS_NIGHT = KeyboardTheme.THEME_FROSTED_GLASS
    const val PREF_MOTION_PROFILE = "ios27"
    const val PREF_THEME_ACTION_TINT = true
    const val PREF_THEME_KEY_BORDERS = true
    @JvmField
    val PREF_THEME_DAY_NIGHT = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    // No legacy Material/Holo overrides for new users. Saved custom values
    // continue to win, including user-imported icon configuration.
    const val PREF_CUSTOM_ICON_NAMES = "{}"
    const val PREF_TOOLBAR_CUSTOM_KEY_CODES = ""
    const val PREF_AUTO_CAP = true
    const val PREF_VIBRATE_ON = true
    // DND suppresses ordinary key/gesture feedback; privacy and confirmed
    // destructive actions may still use a quiet confirmation pulse.
    const val PREF_VIBRATE_IN_DND_MODE = true
    const val PREF_IMPORTANT_HAPTICS_IN_DND = PREF_VIBRATE_IN_DND_MODE
    const val PREF_SOUND_ON = false
    const val PREF_SUGGEST_EMOJIS = true
    const val PREF_LEARN_SWIPE_CORRECTIONS = true
    const val PREF_INLINE_EMOJI_SEARCH = false
    const val PREF_SHOW_EMOJI_DESCRIPTIONS = true
    const val PREF_PERSISTENT_EMOJI_ROW = false
    const val PREF_POPUP_ON = false
    const val PREF_AUTO_CORRECTION = true
    const val PREF_MORE_AUTO_CORRECTION = false
    const val PREF_AUTO_CORRECT_THRESHOLD = 0.185f
    const val PREF_AUTOCORRECT_SHORTCUTS = true
    const val PREF_BACKSPACE_REVERTS_AUTOCORRECT = true
    const val PREF_CENTER_SUGGESTION_TEXT_TO_ENTER = true
    const val PREF_CONFIDENT_SUGGESTION_MATCH_TINT = false
    const val PREF_SHOW_SUGGESTIONS = true
    const val PREF_ALWAYS_SHOW_SUGGESTIONS = true
    const val PREF_ALWAYS_SHOW_SUGGESTIONS_EXCEPT_WEB_TEXT = false
    const val PREF_KEY_USE_PERSONALIZED_DICTS = true
    const val PREF_KEY_USE_DOUBLE_SPACE_PERIOD = true
    const val PREF_BLOCK_POTENTIALLY_OFFENSIVE = true
    const val PREF_SHOW_LANGUAGE_SWITCH_KEY = true
    const val PREF_LANGUAGE_SWITCH_KEY = "input_method"
    const val PREF_SHOW_EMOJI_KEY = false
    const val PREF_VARIABLE_TOOLBAR_DIRECTION = false
    const val PREF_ADDITIONAL_SUBTYPES = ""
    const val PREF_ENABLE_SPLIT_KEYBOARD = false
    @JvmField
    val PREF_SPLIT_SPACER_SCALE = Array(4) { DEFAULT_SIZE_SCALE }
    @JvmField
    val PREF_KEYBOARD_HEIGHT_SCALE = Array(4) { DEFAULT_SIZE_SCALE }
    @JvmField
    val PREF_BOTTOM_ROW_SCALE = Array(4) { DEFAULT_SIZE_SCALE }
    @JvmField
    // DEFAULT_SIZE_SCALE for portrait, 0 for landscape (normal and folded)
    val PREF_BOTTOM_PADDING_SCALE = arrayOf(DEFAULT_SIZE_SCALE, 0f, DEFAULT_SIZE_SCALE, 0f)
    @JvmField
    val PREF_SIDE_PADDING_SCALE = Array(8) { 0f }
    const val PREF_KEYBOARD_CORNER_RADIUS = 32
    /** 0 = owner-approved floating top highlight; 1–3 are optional alternatives. */
    const val PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE = 0
    const val PREF_FONT_SCALE = DEFAULT_SIZE_SCALE
    // Dense emoji cells target eight columns on a phone while retaining useful tap width.
    const val PREF_EMOJI_FONT_SCALE = 0.95f
    const val PREF_EMOJI_KEY_FIT = true
    const val PREF_EMOJI_SKIN_TONE = ""
    @JvmField
    val PREF_SPACE_HORIZONTAL_SWIPE = KeyboardActionListener.SwipeAction.MOVE_CURSOR.name
    @JvmField
    val PREF_SPACE_VERTICAL_SWIPE = KeyboardActionListener.SwipeAction.TOUCHPAD_MODE.name
    const val PREF_DELETE_SWIPE = true
    const val PREF_AUTOSPACE_AFTER_PUNCTUATION = true
    const val PREF_AUTOSPACE_AFTER_SUGGESTION = true
    const val PREF_AUTOSPACE_AFTER_GESTURE_TYPING = true
    const val PREF_AUTOSPACE_BEFORE_GESTURE_TYPING = true
    const val PREF_SHIFT_REMOVES_AUTOSPACE = false
    const val PREF_ALWAYS_INCOGNITO_MODE = false
    const val PREF_OFFLINE_CONTEXT = true
    const val PREF_BIGRAM_PREDICTIONS = true
    const val PREF_SUGGEST_PUNCTUATION = false
    const val PREF_SUGGEST_CLIPBOARD_CONTENT = true
    const val PREF_GESTURE_INPUT = true
    const val PREF_VIBRATION_DURATION_SETTINGS = -1
    const val PREF_KEYPRESS_SOUND_VOLUME = -0.01f
    const val PREF_KEY_LONGPRESS_TIMEOUT = 300
    const val PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY = true
    const val PREF_GESTURE_PREVIEW_TRAIL = true
    const val PREF_GESTURE_FLOATING_PREVIEW_TEXT = true
    const val PREF_GESTURE_FLOATING_PREVIEW_DYNAMIC = true
    @JvmField
    var PREF_GESTURE_DYNAMIC_PREVIEW_FOLLOW_SYSTEM = true
    const val PREF_GESTURE_SPACE_AWARE = true
    const val PREF_GESTURE_FAST_TYPING_COOLDOWN = 500
    const val PREF_GESTURE_TRAIL_FADEOUT_DURATION = 240
    const val PREF_SHOW_SETUP_WIZARD_ICON = true
    const val PREF_USE_CONTACTS = false
    const val PREF_USE_APPS = false
    const val PREF_ONE_HANDED_MODE = false
    @SuppressLint("RtlHardcoded")
    const val PREF_ONE_HANDED_GRAVITY = Gravity.LEFT
    const val PREF_ONE_HANDED_SCALE = 1f
    const val PREF_SHOW_NUMBER_ROW = false
    const val PREF_SHOW_NUMBER_ROW_IN_SYMBOLS = true
    const val PREF_LOCALIZED_NUMBER_ROW = true
    const val PREF_SHOW_NUMBER_ROW_HINTS = false
    const val PREF_CUSTOM_CURRENCY_KEY = "₹"
    const val PREF_SHOW_HINTS = false
    const val PREF_POPUP_KEYS_ORDER = POPUP_KEYS_ORDER_DEFAULT
    const val PREF_POPUP_KEYS_HINT_ORDER = "number:true|language_priority:false|layout:false|symbols:false|language:false"
    const val PREF_SHOW_POPUP_HINTS = false
    const val PREF_SHOW_TLD_POPUP_KEYS = true
    const val PREF_MORE_POPUP_KEYS = "main"
    const val PREF_SPACE_TO_CHANGE_LANG = true
    const val PREF_LANGUAGE_SWIPE_DISTANCE = 5
    const val PREF_TOUCHPAD_SENSITIVITY = 50
    const val PREF_TOUCHPAD_EDGE_SCROLL = true
    const val PREF_ENABLE_CLIPBOARD_HISTORY = true
    const val PREF_SHOW_SCREENSHOTS_IN_CLIPBOARD = false
    const val PREF_CLIPBOARD_HISTORY_RETENTION_TIME = 10 // minutes
    const val PREF_CLIPBOARD_HISTORY_PINNED_FIRST = true
    const val PREF_ADD_TO_PERSONAL_DICTIONARY = false
    @JvmField
    val PREF_NAVBAR_COLOR = true
    const val PREF_NARROW_KEY_GAPS = true
    const val PREF_ENABLED_SUBTYPES = "en-GB${Separators.SET}${Separators.SETS}" +
            "en-US${Separators.SET}${Separators.SETS}hi-Latn${Separators.SET}"
    const val PREF_SELECTED_SUBTYPE = "hi-Latn${Separators.SET}"
    const val PREF_URL_DETECTION = true
    const val PREF_DONT_SHOW_MISSING_DICTIONARY_DIALOG = false
    const val PREF_TOOLBAR_MODE = "EXPANDABLE"
    const val PREF_TOOLBAR_HIDING_GLOBAL = true
    const val PREF_TOOLBAR_SWIPE_DOWN_TO_HIDE = true
    const val PREF_QUICK_PIN_TOOLBAR_KEYS = false
    val PREF_PINNED_TOOLBAR_KEYS = defaultPinnedToolbarPref
    val PREF_PERSISTENT_TOOLBAR_KEY = defaultPersistentToolbarKey
    val PREF_TOOLBAR_KEYS = defaultToolbarPref
    const val PREF_AUTO_SHOW_TOOLBAR = false
    const val PREF_AUTO_HIDE_TOOLBAR = false
    const val PREF_ABC_AFTER_EMOJI = false
    const val PREF_ABC_AFTER_CLIP = false
    const val PREF_ABC_AFTER_SYMBOL_SPACE = true
    const val PREF_ABC_AFTER_NUMPAD_SPACE = false
    const val PREF_REMOVE_REDUNDANT_POPUPS = true
    const val SPACE_BAR_BRANDING = "brr"
    // Legacy preference default retained for source compatibility only.
    const val PREF_SPACE_BAR_TEXT = SPACE_BAR_BRANDING
    const val PREF_TIMESTAMP_FORMAT = "yyyy-MM-dd HH:mm:ss"
    const val PREF_SEND_GIFS_AS_STICKERS = false
    const val PREF_USE_5_WORD_SUGGESTION_CHIPS = false
    const val PREF_EMOJI_RECENT_KEYS = ""
    const val PREF_LAST_SHOWN_EMOJI_CATEGORY_PAGE_ID = 0
    const val PREF_SHOW_DEBUG_SETTINGS = false
    val PREF_DEBUG_MODE = BuildConfig.DEBUG
    const val PREF_SHOW_SUGGESTION_INFOS = false
    const val PREF_FORCE_NON_DISTINCT_MULTITOUCH = false
    const val PREF_SLIDING_KEY_INPUT_PREVIEW = true
    const val PREF_USER_COLORS = "[]"
    const val PREF_USER_MORE_COLORS = 0
    const val PREF_USER_ALL_COLORS = ""
    const val PREF_SAVE_SUBTYPE_PER_APP = true
    const val PREF_SPELLCHECK_SUGGEST = true

    const val PREF_FROSTED_BLEED_INTENSITY = 25
    const val PREF_FROSTED_BLEED_DEPTH_DP = 16
    const val PREF_FROSTED_BLEED_SPREAD_DP = 22
    // Legacy px keys retained for compatibility; native optics use the dp preference.
    const val PREF_FROSTED_BLUR_RADIUS = 80
    const val PREF_FROSTED_KEY_TRANSPARENCY = 36
    const val PREF_FROSTED_COLOR_BLEND = 12
    const val PREF_FROSTED_SATURATION = 100
    const val PREF_FROSTED_BG_TRANSPARENCY = 83
    const val PREF_FROSTED_SPECIAL_VIBRANCY = 125
    const val PREF_FROSTED_ALPHABET_VIBRANCY = 100

    const val PREF_FROSTED_BLUR_RADIUS_NIGHT = 150
    const val PREF_FROSTED_KEY_TRANSPARENCY_NIGHT = 123
    const val PREF_FROSTED_COLOR_BLEND_NIGHT = 100
    const val PREF_FROSTED_SATURATION_NIGHT = 100
    const val PREF_FROSTED_BG_TRANSPARENCY_NIGHT = 174
    const val PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT = 100
    const val PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT = 100

    const val PREF_FROSTED_DUST_ENABLED = false
    const val PREF_FROSTED_DUST_ALPHA = 5.0f
    const val PREF_FROSTED_DUST_ALPHA_NIGHT = 5.0f

    const val LIMIT_EXPENSIVE_RENDERING = false
    const val PREF_BLUR_RENDER_OVERRIDE = "auto"
    const val PREF_NATIVE_BACKGROUND_BLUR_ONLY = false
    const val PREF_EMOJI_GLASS_TONE = true
}
