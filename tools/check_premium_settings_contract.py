#!/usr/bin/env python3
"""Source-level smoke checks; Android compilation and signer validation run in CI."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SETTINGS = ROOT / "app/src/main/java/helium314/keyboard/settings"
NAV = (SETTINGS / "SettingsNavHost.kt").read_text()
HOME = (SETTINGS / "screens/MainSettingsScreen.kt").read_text()
THEME = (SETTINGS / "SettingsBrandTheme.kt").read_text()
GLASS = (SETTINGS / "dialogs/FrostedGlassAdjustDialog.kt").read_text()
FOCUSED = (SETTINGS / "screens/FocusedSettingsScreens.kt").read_text()
SEARCH = (SETTINGS / "SettingsContainer.kt").read_text()
ABOUT = (SETTINGS / "screens/AboutScreen.kt").read_text()
RESOURCES = ROOT / "app/src/main/res/values/strings.xml"

ET.parse(RESOURCES)
for name in ("Keys", "Sound", "Clipboard", "Privacy", "Backup", "Voice"):
    assert re.search(rf'const val {name} = "', NAV), f"Missing destination: {name}"
    assert f"SettingsDestination.{name}) {{" in NAV, f"Missing navigation: {name}"
    assert f"onClick{name} = " in NAV, f"Missing home callback: {name}"
    assert f"onClick{name}: () -> Unit" in HOME, f"Missing home parameter: {name}"

assert "SettingsBrandTheme {" in (SETTINGS / "SettingsActivity.kt").read_text()
assert "dynamicLightColorScheme" not in THEME
assert "Color(0xFF2863DA)" in THEME and "Color(0xFF89ACED)" in THEME
assert "Color(0xFF0C1527)" in THEME and "Color(0xFFF7F9FC)" in THEME
assert "if (!isImeReady)" in HOME and "isThisImeCurrent" in HOME
assert not re.search(r"(?m)^\s*QuickSetupCard\(", HOME), "Finished-setup card still invoked"
assert "brandIcon = true" in HOME and "mangoloads_brand_small" in HOME
assert "SettingsWithoutKey.SETUP_WIZARD" in ABOUT
assert "Settings.PREF_SECURE_APPS" in FOCUSED and "Settings.PREF_ENABLE_CLIPBOARD_HISTORY" in FOCUSED
ADAPTERS = (SETTINGS / "screens/FunctionalControlAdapters.kt").read_text()
assert "Settings.PREF_SOUND_ON" in ADAPTERS and "Settings.PREF_VIBRATE_ON" in ADAPTERS
assert "SettingsWithoutKey.BACKUP_RESTORE" in FOCUSED
for name in ("KeyboardHub", "InteractionsHub", "ToolsHub", "GlassEditor", "Size", "Correction", "Suggestions", "Writing", "TextTools", "Reset", "Diagnostics", "Compatibility"):
    assert f"composable(SettingsDestination.{name})" in NAV, name
# Original Lift is now the sole renderer; the retired preview UI must not return.
FRAME = (SETTINGS.parent / "latin/RoundedKeyboardFrameView.kt").read_text()
HIGHLIGHT = FRAME.split("private fun drawTopGlassHighlight", 1)[1].split("\n    private fun ", 1)[0]
assert "livePreviewHighlightStyle" not in GLASS and "startAtHighlight" not in GLASS
assert "PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE" not in HIGHLIGHT
assert "opticalHostBlurActive" not in HIGHLIGHT
assert "if (isDark) 0x52 else 0x62" in HIGHLIGHT
assert "reflectionInk = if (isDark) Color.WHITE else 0xff343a44.toInt()" in HIGHLIGHT
assert "quadTo" in HIGHLIGHT and "0.04f" in HIGHLIGHT and "0.96f" in HIGHLIGHT
assert "keyboard_glass_highlight_dialog" not in (SETTINGS / "screens/AppearanceScreen.kt").read_text()
assert "GlassProfileRecovery.lightResetBaseline" in GLASS
assert "glassBrowseSource()" in (SETTINGS.parent / "latin/InputView.java").read_text()
assert "glassKeyboardSurface()" in (SETTINGS.parent / "latin/BoardGlassLighting.kt").read_text()
assert "WorkspaceSettings.destination(key, originalRouteFor(key))" in SEARCH
assert "fun breadcrumbFor" in SEARCH and "fun routeFor" in SEARCH
assert "import helium314.keyboard.latin.R" in SEARCH, "Resource ID use requires generated R import"
assert "inJustDecodeBounds = true" in GLASS and "inSampleSize = sample" in GLASS
assert "if (previewTouched || isSaved) requestFinalFrostedSync()" in GLASS
assert "writeSnapshotToPrefs(initialSnapshot)" not in GLASS
SCREEN = (SETTINGS / "SearchScreen.kt").read_text()
assert "private val searchIndex by lazy" in SEARCH
assert "settingsSearchRank(" in SEARCH
assert "withContext(Dispatchers.Default) { filter(requested) }" in SCREEN
assert "query == requested" in SCREEN and "vaultDeadline?.value ?: 0L" in SCREEN
assert "if (useHaze)" in SCREEN and "imeInsets.getBottom(density) > 0" in SCREEN
assert "itemKey = { it.key }" in SCREEN
VISUAL = (SETTINGS / "SettingsVisuals.kt").read_text()
ROW = (SETTINGS / "preferences/Preference.kt").read_text()
SWITCH = (SETTINGS / "preferences/SettingsSwitch.kt").read_text()
SWITCH_PREF = (SETTINGS / "preferences/SwitchPreference.kt").read_text()
SLIDER = (SETTINGS / "preferences/SettingsSlider.kt").read_text()
CHOICE = (SETTINGS / "preferences/SettingsChoiceControls.kt").read_text()
TRYOUT = (SETTINGS / "screens/KeyboardTryoutCard.kt").read_text()
PICKER = (SETTINGS / "dialogs/ListPickerDialog.kt").read_text()
MULTI = (SETTINGS / "dialogs/MultiListPickerDialog.kt").read_text()
for source in (HOME, SCREEN, ROW, THEME, TRYOUT):
    assert "SettingsVisuals.groupRadius" in source, "Shared group geometry required"
assert "val controlTarget = 48.dp" in VISUAL
assert "val rowHeight = 52.dp" in VISUAL
assert "Brush.verticalGradient" not in HOME.split("private fun QuickSetupCard")[0]
assert 'listOf("QWERTYUIOP"' not in TRYOUT
assert "NO_PERSONALIZED_LEARNING" in TRYOUT and "NO_MICROPHONE" in TRYOUT
assert "Role.Switch" in ROW and "toggleState = value" in SWITCH_PREF
assert "interactionSource = interaction" in SWITCH_PREF and "onCheckedChange = null" in SWITCH_PREF
assert "Role.Switch" in SWITCH and "getTransitionAnimationScale" in SWITCH
assert "Modifier.size(width = 36.dp, height = 32.dp)" in SLIDER
assert "Slider(value = value" in SLIDER and "LayoutDirection.Rtl" in SLIDER
assert "getTransitionAnimationScale" in SLIDER and "steps = steps" in SLIDER
assert "selectableGroup()" in CHOICE and "Role.Tab" in CHOICE
assert "SettingsChoiceMark" in PICKER and "Role.RadioButton" in PICKER
assert "Role.Checkbox" in MULTI and "Checkbox(checked = item in selected" in MULTI
assert "SettingsSegments" in GLASS
# GL-T01/09/15: prevent the weighted intrinsic measurement crash path.
assert "FlowRow(" not in GLASS, "Weighted flow intrinsic measurement crashes Glass Studio"
assert "val actions: @Composable (Modifier) -> Unit" in GLASS
assert "actions(Modifier.fillMaxWidth())" in GLASS and "actions(Modifier.weight(1f))" in GLASS
assert "glassRailStacks(maxWidth.value, fontScale)" in GLASS
assert GLASS.count("modifier = actionModifier") == 3
assert "glassPrefs.repair(prefs)" in GLASS and "hasBackdropSource = false" in NAV

# Batch 7 candidate guardrails.
APPEARANCE = (SETTINGS / "screens/AppearanceScreen.kt").read_text()
HUBS = (SETTINGS / "screens/SettingsHubs.kt").read_text()
LATIN = SETTINGS.parent / "latin/settings"
assert "Settings.PREF_SPACE_BAR_TEXT" not in APPEARANCE
assert "Settings.PREF_MOTION_PROFILE" not in APPEARANCE
assert 'SPACE_BAR_BRANDING = "brr"' in (LATIN / "Defaults.kt").read_text()
assert "mSpaceBarText = Defaults.SPACE_BAR_BRANDING;" in (LATIN / "SettingsValues.java").read_text()
assert 'Md3ePreference("mic", "Voice"' not in HOME
assert "offlineVoiceReady" not in HOME
assert 'WorkspaceEntry("animation", "Motion"' not in HUBS
assert "kotlinx.coroutines.delay(2000)" not in ABOUT
assert "VaultSearchWindow.acceptsVerification" in SCREEN

PERMISSIONS = (SETTINGS / "NecessaryPermissions.kt").read_text()
assert "ContextCompat.checkSelfPermission" in PERMISSIONS
assert "Manifest.permission.RECORD_AUDIO" in PERMISSIONS
assert "Manifest.permission.READ_CONTACTS" not in PERMISSIONS
assert "Settings.ACTION_APPLICATION_DETAILS_SETTINGS" in PERMISSIONS
assert "vaultDeadline.value == 0L" in SCREEN
assert "searchRevision = microphoneGranted" in SCREEN
assert "NecessaryPermissionAccess.microphoneGranted(permissionContext)" in SEARCH

ART = (SETTINGS / "screens/SettingsBrandArtwork.kt").read_text()
assert "drawWithCache" in ART and "Lifecycle.State.RESUMED" in ART
assert "infiniteRepeatable" not in ART and "rememberInfiniteTransition" not in ART
assert 'phase.animateTo(2f, tween(650))' in ART
assert "target.value !in privateRoutes" in NAV
assert "SettingsDestination.ProtectedPrivacy, SettingsDestination.ProtectedBrain" in NAV
assert "SettingsResetScope" in (SETTINGS / "SettingsResetManager.kt").read_text()
assert "SettingsDataBoundary.isNonPortable" in (SETTINGS / "preferences/BackupRestorePreference.kt").read_text()
print("Premium Settings source contract: PASS")

# Retirement contract: the obsolete names may survive only in migration or historical docs.
MAIN = SETTINGS.parent
for path in list(MAIN.rglob("*.kt")) + list(MAIN.rglob("*.java")) + list((MAIN.parents[2] / "res").rglob("*.xml")):
    source = path.read_text()
    for obsolete in ("OpticalGlassPolicy", "OpticalScrimDrawable", "OpticalGlassPreferences", "GlassDiagnostics",
                     "opticalHostBlurActive", "Reset Optical Defaults", "Blur & Bleed Spread", "Copy Glass Diagnostic Report", "Bleed Depth"):
        assert obsolete not in source, (str(path), obsolete)
    if path.name != "GlassProfileRecovery.kt":
        assert "pref_frosted_bleed_" not in source, str(path)
assert "PREF_FROSTED_BLUR_RADIUS" in GLASS and "Frost Opacity" in GLASS
print("Retired optical experiment source contract: PASS")

# Repository-wide lifecycle inventory (not a proof that each matching call is a leak).
runtime_sources = list(MAIN.parents[2].rglob("*.kt")) + list(MAIN.parents[2].rglob("*.java"))
for term in ("WakeLock", "AlarmManager", "WorkManager", "ScheduledExecutorService", "Timer(",
             "while (true)", "delay(", "postDelayed(", "registerReceiver(", "AudioRecord",
             "FrameCallback", "ValueAnimator", "ObjectAnimator", "SpringAnimation", "addOnPreDrawListener",
             "addOnGlobalLayoutListener", "addOnDrawListener", "addCrossWindowBlurEnabledListener"):
    matches = [(str(p.relative_to(MAIN.parents[2])), p.read_text().count(term)) for p in runtime_sources if term in p.read_text()]
    print(f"Lifecycle inventory {term}: {sum(n for _, n in matches)} occurrences in {len(matches)} files")
    if term in ("WakeLock", "AlarmManager", "WorkManager", "ScheduledExecutorService"):
        print(matches)
