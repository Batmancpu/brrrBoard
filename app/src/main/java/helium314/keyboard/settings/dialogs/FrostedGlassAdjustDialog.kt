// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import helium314.keyboard.settings.preferences.SettingsSwitch
import helium314.keyboard.settings.preferences.SettingsSlider
import helium314.keyboard.settings.preferences.SettingsSegments
import helium314.keyboard.settings.SettingsVisuals
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import java.util.function.Consumer
import helium314.keyboard.latin.FrostedGlassHelper
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.common.Constants
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import helium314.keyboard.keyboard.FrostedLiveValues
import helium314.keyboard.keyboard.OpticalGlassOptions
import helium314.keyboard.keyboard.OpticalGlassPolicy
import helium314.keyboard.keyboard.OpticalGlassPreferences
import kotlin.math.roundToInt
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.latin.R
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max



private data class FrostedProfileSnapshot(
    val optics: OpticalGlassOptions,
    val keyTransparency: Int,
    val bgTransparency: Int,
    val colorBlend: Int,
    val saturation: Int,
    val specialVibrancy: Int,
    val alphabetVibrancy: Int,
    val dustAlpha: Float
)

private data class FrostedSettingsSnapshot(
    val light: FrostedProfileSnapshot,
    val dark: FrostedProfileSnapshot,
    val dustEnabled: Boolean
)

@Composable
fun FrostedGlassAdjustDialog(
    hazeState: HazeState,
    onDismissRequest: () -> Unit,
    startAtHighlight: Boolean = false,
    hasBackdropSource: Boolean = true
) {
    val context = LocalContext.current
    val prefs = context.prefs()
    val coroutineScope = rememberCoroutineScope()
    val contentScrollState = rememberScrollState()
    val density = LocalDensity.current

    // The previous reflection deep link opens the Surface tab directly.
    var editorSection by remember { mutableIntStateOf(0) }

    var activeProfile by remember { mutableStateOf(if (helium314.keyboard.latin.utils.ResourceUtils.isNight(context.resources)) "dark" else "light") }


    val glassPrefs = remember(prefs) { GlassStudioPreferences(prefs.all) }
    // 1. Snapshot the initial state when the dialog opens
    val initialSnapshot = remember {
        val legacyDustAlpha = glassPrefs.float(Settings.PREF_FROSTED_DUST_ALPHA, Defaults.PREF_FROSTED_DUST_ALPHA, 1f, 10f)
        FrostedSettingsSnapshot(
            light = FrostedProfileSnapshot(
                optics = OpticalGlassPreferences.saved(prefs.all, false),
                keyTransparency = glassPrefs.int(Settings.PREF_FROSTED_KEY_TRANSPARENCY, Defaults.PREF_FROSTED_KEY_TRANSPARENCY, 0, 255),
                bgTransparency = glassPrefs.int(Settings.PREF_FROSTED_BG_TRANSPARENCY, Defaults.PREF_FROSTED_BG_TRANSPARENCY, 0, 255),
                colorBlend = glassPrefs.int(Settings.PREF_FROSTED_COLOR_BLEND, Defaults.PREF_FROSTED_COLOR_BLEND, 0, 100),
                saturation = glassPrefs.int(Settings.PREF_FROSTED_SATURATION, Defaults.PREF_FROSTED_SATURATION, 50, 250),
                specialVibrancy = glassPrefs.int(Settings.PREF_FROSTED_SPECIAL_VIBRANCY, Defaults.PREF_FROSTED_SPECIAL_VIBRANCY, 0, 500),
                alphabetVibrancy = glassPrefs.int(Settings.PREF_FROSTED_ALPHABET_VIBRANCY, Defaults.PREF_FROSTED_ALPHABET_VIBRANCY, 0, 500),
                dustAlpha = legacyDustAlpha.coerceIn(1f, 10f)
            ),
            dark = FrostedProfileSnapshot(
                optics = OpticalGlassPreferences.saved(prefs.all, true),
                keyTransparency = glassPrefs.int(Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT, Defaults.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT, 0, 255),
                bgTransparency = glassPrefs.int(Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT, Defaults.PREF_FROSTED_BG_TRANSPARENCY_NIGHT, 0, 255),
                colorBlend = glassPrefs.int(Settings.PREF_FROSTED_COLOR_BLEND_NIGHT, Defaults.PREF_FROSTED_COLOR_BLEND_NIGHT, 0, 100),
                saturation = glassPrefs.int(Settings.PREF_FROSTED_SATURATION_NIGHT, Defaults.PREF_FROSTED_SATURATION_NIGHT, 50, 250),
                specialVibrancy = glassPrefs.int(Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT, Defaults.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT, 0, 500),
                alphabetVibrancy = glassPrefs.int(Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT, Defaults.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT, 0, 500),
                dustAlpha = glassPrefs.float(
                    Settings.PREF_FROSTED_DUST_ALPHA_NIGHT,
                    legacyDustAlpha, 1f, 10f
                ).coerceIn(1f, 10f)
            ),
            dustEnabled = glassPrefs.boolean(Settings.PREF_FROSTED_DUST_ENABLED, Defaults.PREF_FROSTED_DUST_ENABLED)
        )
    }

    // 2. The temporary live state for the sliders
    var snapshot by remember { mutableStateOf(initialSnapshot) }
    var lighting by remember { mutableStateOf(helium314.keyboard.latin.GlassLightingOptions(
        glassPrefs.boolean("pref_glass_accent_bleed", true),
        glassPrefs.int("pref_glass_accent_intensity", 45, 0, 100),
        glassPrefs.boolean("pref_glass_ruby_harmony", false),
        glassPrefs.boolean("pref_glass_mic_bleed", true))) }
    var isSaved by remember { mutableStateOf(false) }
    var previewTouched by remember { mutableStateOf(false) }
    // Edge reflection uses a transient renderer override; Cancel/process death writes nothing.
    val initialHighlightStyle = remember {
        glassPrefs.int(Settings.PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE,
            Defaults.PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE, 0, 3)
    }
    var selectedHighlightStyle by remember { mutableIntStateOf(initialHighlightStyle) }

    fun previewHighlightStyle(style: Int) {
        selectedHighlightStyle = style.coerceIn(0, 3)
        if (selectedHighlightStyle == initialHighlightStyle && !previewTouched) return
        previewTouched = true
        KeyboardTheme.livePreviewHighlightStyle = selectedHighlightStyle
        LatinIME.getInstance()?.requestFrostedLivePreviewRefresh()
    }


    fun previewLighting(next: helium314.keyboard.latin.GlassLightingOptions) {
        lighting=next
        previewTouched=true
        helium314.keyboard.latin.GlassLightingOptions.preview=next
        LatinIME.getInstance()?.requestFrostedLivePreviewRefresh()
    }

    fun applyLivePreview(
        profile: FrostedProfileSnapshot,
        dustEnabled: Boolean = snapshot.dustEnabled
    ) {
        previewTouched = true
        OpticalGlassPreferences.preview = profile.optics
        KeyboardTheme.livePreviewValues = FrostedLiveValues(
            blurRadius = OpticalGlassPolicy.radiusPx(profile.optics.spreadDp, context.resources.displayMetrics.density),
            keyTransparency = profile.keyTransparency,
            bgTransparency = profile.bgTransparency,
            colorBlend = profile.colorBlend,
            saturation = profile.saturation,
            specialVibrancy = profile.specialVibrancy,
            alphabetVibrancy = profile.alphabetVibrancy,
            dustEnabled = dustEnabled,
            dustAlpha = profile.dustAlpha.coerceIn(1f, 10f)
        )
        LatinIME.getInstance()?.requestFrostedLivePreviewRefresh()
    }

    fun writeSnapshotToPrefs(values: FrostedSettingsSnapshot, wallpaperUri: String?) {
        prefs.edit()
            .also { OpticalGlassPreferences.persist(it, false, values.light.optics) }
            .putInt(Settings.PREF_FROSTED_KEY_TRANSPARENCY, values.light.keyTransparency)
            .putInt(Settings.PREF_FROSTED_BG_TRANSPARENCY, values.light.bgTransparency)
            .putInt(Settings.PREF_FROSTED_COLOR_BLEND, values.light.colorBlend)
            .putInt(Settings.PREF_FROSTED_SATURATION, values.light.saturation)
            .putInt(Settings.PREF_FROSTED_SPECIAL_VIBRANCY, values.light.specialVibrancy)
            .putInt(Settings.PREF_FROSTED_ALPHABET_VIBRANCY, values.light.alphabetVibrancy)
            .putFloat(Settings.PREF_FROSTED_DUST_ALPHA, values.light.dustAlpha.coerceIn(1f, 10f))
            .also { OpticalGlassPreferences.persist(it, true, values.dark.optics) }
            .putInt(Settings.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT, values.dark.keyTransparency)
            .putInt(Settings.PREF_FROSTED_BG_TRANSPARENCY_NIGHT, values.dark.bgTransparency)
            .putInt(Settings.PREF_FROSTED_COLOR_BLEND_NIGHT, values.dark.colorBlend)
            .putInt(Settings.PREF_FROSTED_SATURATION_NIGHT, values.dark.saturation)
            .putInt(Settings.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT, values.dark.specialVibrancy)
            .putInt(Settings.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT, values.dark.alphabetVibrancy)
            .putFloat(Settings.PREF_FROSTED_DUST_ALPHA_NIGHT, values.dark.dustAlpha.coerceIn(1f, 10f))
            .putBoolean(Settings.PREF_FROSTED_DUST_ENABLED, values.dustEnabled)
            .putInt(Settings.PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE, selectedHighlightStyle)
            .also { lighting.persist(it) }
            .also { editor -> if (wallpaperUri == null) editor.remove("pref_frosted_preview_wallpaper_uri") else editor.putString("pref_frosted_preview_wallpaper_uri", wallpaperUri) }
            .apply()
    }

    fun requestFinalFrostedSync() {
        LatinIME.getInstance()?.requestFrostedHardThemeReset()
            ?: prefs.edit().putLong(Settings.PREF_FROSTED_GLASS_TRIGGER, System.currentTimeMillis()).apply()
    }

    // Helper to update current profile in snapshot and redraw the keyboard from staged values.
    fun updateCurrentProfile(update: (FrostedProfileSnapshot) -> FrostedProfileSnapshot) {
        val oldProfile = if (activeProfile == "light") snapshot.light else snapshot.dark
        val newProfile = update(oldProfile)
        
        snapshot = if (activeProfile == "light") {
            snapshot.copy(light = newProfile)
        } else {
            snapshot.copy(dark = newProfile)
        }

        applyLivePreview(newProfile)
    }

    fun updateSparklesEnabled(enabled: Boolean) {
        val newSnapshot = snapshot.copy(dustEnabled = enabled)
        snapshot = newSnapshot
        val profile = if (activeProfile == "light") newSnapshot.light else newSnapshot.dark
        applyLivePreview(profile, enabled)
    }

    // Current profile view for easier slider binding
    val currentValues = if (activeProfile == "light") snapshot.light else snapshot.dark

    // 3. The Tab Switch Effect is now handled explicitly in the Tab onClick to prevent "redraw floods"
    // during the unmounting process.

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                KeyboardTheme.livePreviewHighlightStyle = null
                KeyboardTheme.themeOverride = null
                KeyboardTheme.livePreviewValues = null
                OpticalGlassPreferences.preview = null
                helium314.keyboard.latin.GlassLightingOptions.preview = null
                if (previewTouched) requestFinalFrostedSync()
            } else if (event == Lifecycle.Event.ON_RESUME && previewTouched && !isSaved) {
                KeyboardTheme.themeOverride = activeProfile
                KeyboardTheme.livePreviewHighlightStyle = selectedHighlightStyle
                helium314.keyboard.latin.GlassLightingOptions.preview=lighting
                applyLivePreview(if (activeProfile == "light") snapshot.light else snapshot.dark)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            helium314.keyboard.settings.SettingsActivity.isTopBarHidden = false
            // Nothing was persisted by a preview, including reflections.
            KeyboardTheme.livePreviewHighlightStyle = null

            // Clear spoofing state
            KeyboardTheme.themeOverride = null
            KeyboardTheme.livePreviewValues = null
                OpticalGlassPreferences.preview = null
                helium314.keyboard.latin.GlassLightingOptions.preview = null
            
            // Avoid a destructive keyboard-theme rebuild when the sheet was only opened.
            if (previewTouched || isSaved) requestFinalFrostedSync()
        }
    }

    val testFieldState = rememberTextFieldState("", TextRange(0))

    val initialImageUriString = remember { glassPrefs.string("pref_frosted_preview_wallpaper_uri") }
    var selectedImageUri by remember {
        mutableStateOf(
            initialImageUriString?.let {
                try { android.net.Uri.parse(it) } catch (e: Throwable) { null }
            }
        ) 
    }
    var wallpaperBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(wallpaperBitmap) {
        helium314.keyboard.settings.SettingsActivity.isTopBarHidden = (wallpaperBitmap != null)
    }

    LaunchedEffect(selectedImageUri) {
        val uri = selectedImageUri
        if (uri != null) {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    // Two bounded passes prevent a 50 MP wallpaper from allocating
                    // hundreds of megabytes just to fill a small live-preview sheet.
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (max(bounds.outWidth / sample, bounds.outHeight / sample) > 1440) sample *= 2
                    val options = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options)?.asImageBitmap() }
                } catch (e: Throwable) {
                    null
                }
            }
            if (bitmap != null) {
                wallpaperBitmap = bitmap
            } else {
                selectedImageUri = null
                wallpaperBitmap = null
            }
        } else {
            wallpaperBitmap = null
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedImageUri = uri
        }
    }

    BackHandler {
        onDismissRequest()
    }

    val panelShape = MaterialTheme.shapes.extraLarge
    val surfaceColor = MaterialTheme.colorScheme.surface
    val panelTint = remember(surfaceColor) { surfaceColor.copy(alpha = 0.78f) }
    val dialogHazeStyle = remember(panelTint) {
        HazeStyle(blurRadius = 22.dp, tint = panelTint)
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        // Transparent scrim background capturing clicks outside the panel (no background dimming)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismissRequest() }
        )

        // Full screen background image behind dialog and keyboard
        if (wallpaperBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            Modifier
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .haze(state = hazeState)
                        } else Modifier
                    )
            ) {
                Image(
                    bitmap = wallpaperBitmap!!,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }

        // Dialog content container
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .systemBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(8.dp)
                    .clip(panelShape)
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && (hasBackdropSource || wallpaperBitmap != null)) {
                            Modifier.hazeChild(
                                state = hazeState,
                                shape = panelShape,
                                style = dialogHazeStyle
                            )
                        } else {
                            Modifier.background(surfaceColor)
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(contentScrollState)
                            .padding(16.dp)
                            .padding(bottom=16.dp)
                    ) {
                        Text("Glass Studio", style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface)
                        Text("Fine-tune the keyboard against a real background. Changes stay in preview until you save.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 5.dp, bottom = 18.dp))

                        GlassBlurStatus(Modifier.padding(bottom = 12.dp))

                        // Both selectors use the same settings-only segmented control.
                        SettingsSegments(listOf("Light", "Dark"), if (activeProfile == "light") 0 else 1,
                            onSelected = { index ->
                                val profile = if (index == 0) "light" else "dark"
                                if (activeProfile != profile) {
                                    activeProfile = profile
                                    KeyboardTheme.themeOverride = profile
                                    applyLivePreview(if (index == 0) snapshot.light else snapshot.dark)
                                }
                            }, modifier = Modifier.padding(bottom = 12.dp))

                        val focusRequester = remember { FocusRequester() }
                        // Keep the actual keyboard onscreen while comparing reflections.
                        LaunchedEffect(focusRequester) {
                            glassPrefs.repair(prefs)
                            kotlinx.coroutines.delay(180)
                            focusRequester.requestFocus()
                        }
                        OutlinedTextField(
                            state = testFieldState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .padding(bottom = 12.dp),
                            placeholder = { Text(stringResource(R.string.frosted_glass_test_input_title)) },
                            shape = RoundedCornerShape(SettingsVisuals.fieldRadius),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(platformImeOptions = PlatformImeOptions(
                                privateImeOptions = "${context.packageName}.${Constants.ImeOption.NO_PERSONALIZED_LEARNING}")),
                        )

                        SettingsSegments(listOf("Surface", "Keys", "Accent"), editorSection,
                            onSelected = { editorSection = it })
                        when (editorSection) {
                            0 -> {
                        Text("Light & reflection", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.keyboard_highlight_style_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.keyboard_highlight_style_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
                            )
                            val highlightStyles = listOf(
                                Triple(0, stringResource(R.string.keyboard_highlight_classic),
                                    stringResource(R.string.keyboard_highlight_classic_detail)),
                                Triple(1, stringResource(R.string.keyboard_highlight_soft),
                                    stringResource(R.string.keyboard_highlight_soft_detail)),
                                Triple(2, stringResource(R.string.keyboard_highlight_studio),
                                    stringResource(R.string.keyboard_highlight_studio_detail)),
                                Triple(3, stringResource(R.string.keyboard_highlight_quiet),
                                    stringResource(R.string.keyboard_highlight_quiet_detail))
                            )
                            highlightStyles.chunked(2).forEach { rowStyles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowStyles.forEach { style ->
                                        val chosen = selectedHighlightStyle == style.first
                                        OutlinedButton(
                                            onClick = {
                                                previewHighlightStyle(style.first)
                                                focusRequester.requestFocus()
                                            },
                                            modifier = Modifier.weight(1f).height(74.dp),
                                            shape = RoundedCornerShape(SettingsVisuals.groupRadius),
                                            border = androidx.compose.foundation.BorderStroke(
                                                if (chosen) 2.dp else 1.dp,
                                                if (chosen) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                containerColor = if (chosen)
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                                else Color.Transparent
                                            ),
                                            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 7.dp)
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Text(
                                                    text = style.second,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = style.third,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 1. Wallpaper Picker Row (styled like a slider row, placed first)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), shape = MaterialTheme.shapes.medium)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Start
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("wallpaper", fontFamily = helium314.keyboard.settings.materialSymbols,
                                        style = MaterialTheme.typography.titleMedium)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = if (selectedImageUri == null) "Test with your wallpaper" else "Change wallpaper",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (selectedImageUri != null && wallpaperBitmap != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    Image(
                                        bitmap = wallpaperBitmap!!,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(MaterialTheme.shapes.small)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = {
                                            selectedImageUri = null
                                            wallpaperBitmap = null
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Text(
                                            text = "✕",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }

                        Text("Clarity", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                        // The three controls share one native compositor blur request.
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text("Bleed Intensity: ${currentValues.optics.intensity}%",
                                style = MaterialTheme.typography.bodyMedium)
                            SettingsSlider(value = currentValues.optics.intensity.toFloat(),
                                onValueChange = { value -> updateCurrentProfile {
                                    it.copy(optics = it.optics.copy(intensity = OpticalGlassPolicy.intensity(value.roundToInt())))
                                } }, valueRange = 0f..100f, steps = 19)
                            Text("Bleed Depth: ${currentValues.optics.depthDp} dp",
                                style = MaterialTheme.typography.bodyMedium)
                            SettingsSlider(value = currentValues.optics.depthDp.toFloat(),
                                onValueChange = { value -> updateCurrentProfile {
                                    it.copy(optics = it.optics.copy(depthDp = OpticalGlassPolicy.depth(value.roundToInt())))
                                } }, valueRange = 6f..44f, steps = 18)
                            Text("Blur & Bleed Spread: ${currentValues.optics.spreadDp} dp",
                                style = MaterialTheme.typography.bodyMedium)
                            SettingsSlider(value = currentValues.optics.spreadDp.toFloat(),
                                onValueChange = { value -> updateCurrentProfile {
                                    it.copy(optics = it.optics.copy(spreadDp = OpticalGlassPolicy.spread(value.roundToInt())))
                                } }, valueRange = 10f..36f, steps = 12)
                            TextButton(onClick = { updateCurrentProfile { it.copy(optics = OpticalGlassOptions()) } }) {
                                Text("Reset Optical Defaults")
                            }
                            Text("Applies to the selected light or dark profile. Changes are saved with Apply.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        // Slider 3: Background Transparency
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_bg_transparency_title)}: ${(100 * currentValues.bgTransparency / 255)}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.bgTransparency.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(bgTransparency = newValue.toInt()) }
                                },
                                valueRange = 0f..255f
                            )
                        }

                        Text("Color & contrast", style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                        // Slider 4: Wallpaper Color Blend
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_color_blend_title)}: ${currentValues.colorBlend}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.colorBlend.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(colorBlend = newValue.toInt()) }
                                },
                                valueRange = 0f..100f
                            )
                        }

                        // Slider 5: Saturation Boost
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_saturation_title)}: ${currentValues.saturation}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.saturation.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(saturation = newValue.toInt()) }
                                },
                                valueRange = 50f..250f
                            )
                        }

                        if (!Defaults.LIMIT_EXPENSIVE_RENDERING) {
                            Text("Surface detail", style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.pref_frosted_dust_enabled_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                SettingsSwitch(
                                    checked = snapshot.dustEnabled,
                                    onCheckedChange = { checked ->
                                        updateSparklesEnabled(checked)
                                    }
                                )
                            }

                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                Text(
                                    text = "${stringResource(R.string.pref_frosted_dust_alpha_title)}: ${
                                        String.format(java.util.Locale.US, "%.1f", currentValues.dustAlpha)
                                    }",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                SettingsSlider(
                                    value = currentValues.dustAlpha,
                                    onValueChange = { newValue ->
                                        updateCurrentProfile { it.copy(dustAlpha = newValue.coerceIn(1f, 10f)) }
                                    },
                                    valueRange = 1f..10f,
                                    enabled = snapshot.dustEnabled
                                )
                            }
                        }
                            }
                            1 -> {
                        // Slider 2: Key Transparency
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_key_transparency_title)}: ${(100 * currentValues.keyTransparency / 255)}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.keyTransparency.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(keyTransparency = newValue.toInt()) }
                                },
                                valueRange = 0f..255f
                            )
                        }

                        // Slider 7: Alphabet Key Vibrance
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_alphabet_vibrancy_title)}: ${currentValues.alphabetVibrancy}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.alphabetVibrancy.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(alphabetVibrancy = newValue.toInt()) }
                                },
                                valueRange = 0f..500f
                            )
                        }


                            }
                            2 -> {
                        // Optical settings are staged until Apply, just like the glass profile.
                        Text("Accent key bleed", style=MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                            Text("Accent key bleed",Modifier.weight(1f))
                            androidx.compose.material3.Switch(checked=lighting.accent,onCheckedChange={previewLighting(lighting.copy(accent=it))})
                        }
                        Text("Action-key glow intensity: "+lighting.intensity+"%")
                        SettingsSlider(value=lighting.intensity.toFloat(),onValueChange={previewLighting(lighting.copy(intensity=it.toInt()))},valueRange=0f..100f,enabled=lighting.accent)
                        Text("Voice mic glow",style=MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick={previewLighting(lighting.copy(harmony=false))},modifier=Modifier.weight(1f),contentPadding=PaddingValues(4.dp)) { Text(if(!lighting.harmony) "Ruby ✓" else "Ruby",maxLines=1) }
                            OutlinedButton(onClick={previewLighting(lighting.copy(harmony=true))},modifier=Modifier.weight(1f),contentPadding=PaddingValues(4.dp)) { Text(if(lighting.harmony) "Red Harmony ✓" else "Red Harmony",maxLines=1) }
                        }
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Text("Mic key bleed",Modifier.weight(1f))
                            androidx.compose.material3.Switch(checked=lighting.micBleed,onCheckedChange={previewLighting(lighting.copy(micBleed=it))})
                        }
                        // Slider 6: Special Key Vibrance
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = "${stringResource(R.string.pref_frosted_special_vibrancy_title)}: ${currentValues.specialVibrancy}%",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            SettingsSlider(
                                value = currentValues.specialVibrancy.toFloat(),
                                onValueChange = { newValue ->
                                    updateCurrentProfile { it.copy(specialVibrancy = newValue.toInt()) }
                                },
                                valueRange = 0f..500f
                            )
                        }


                            }
                        }
                    }

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        thickness = 1.dp
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val fontScale=LocalDensity.current.fontScale
                            // Weighted FlowRow requests intrinsics; BoxWithConstraints labels reject them.
                            val actions: @Composable (Modifier) -> Unit = { actionModifier ->
                            OutlinedButton(
                                onClick = {
                                    val resetProfile = if (activeProfile == "light") {
                                        FrostedProfileSnapshot(
                                            optics = OpticalGlassOptions(),
                                            keyTransparency = Defaults.PREF_FROSTED_KEY_TRANSPARENCY,
                                            bgTransparency = Defaults.PREF_FROSTED_BG_TRANSPARENCY,
                                            colorBlend = Defaults.PREF_FROSTED_COLOR_BLEND,
                                            saturation = Defaults.PREF_FROSTED_SATURATION,
                                            specialVibrancy = Defaults.PREF_FROSTED_SPECIAL_VIBRANCY,
                                            alphabetVibrancy = Defaults.PREF_FROSTED_ALPHABET_VIBRANCY,
                                            dustAlpha = Defaults.PREF_FROSTED_DUST_ALPHA
                                        )
                                    } else {
                                        FrostedProfileSnapshot(
                                            optics = OpticalGlassOptions(),
                                            keyTransparency = Defaults.PREF_FROSTED_KEY_TRANSPARENCY_NIGHT,
                                            bgTransparency = Defaults.PREF_FROSTED_BG_TRANSPARENCY_NIGHT,
                                            colorBlend = Defaults.PREF_FROSTED_COLOR_BLEND_NIGHT,
                                            saturation = Defaults.PREF_FROSTED_SATURATION_NIGHT,
                                            specialVibrancy = Defaults.PREF_FROSTED_SPECIAL_VIBRANCY_NIGHT,
                                            alphabetVibrancy = Defaults.PREF_FROSTED_ALPHABET_VIBRANCY_NIGHT,
                                            dustAlpha = Defaults.PREF_FROSTED_DUST_ALPHA_NIGHT
                                        )
                                    }
                                    snapshot = if (activeProfile == "light") {
                                        snapshot.copy(
                                            light = resetProfile,
                                            dustEnabled = Defaults.PREF_FROSTED_DUST_ENABLED
                                        )
                                    } else {
                                        snapshot.copy(
                                            dark = resetProfile,
                                            dustEnabled = Defaults.PREF_FROSTED_DUST_ENABLED
                                        )
                                    }
                                    applyLivePreview(
                                        resetProfile,
                                        Defaults.PREF_FROSTED_DUST_ENABLED
                                    )
                                    previewHighlightStyle(Defaults.PREF_KEYBOARD_TOP_HIGHLIGHT_STYLE)
                                    previewLighting(helium314.keyboard.latin.GlassLightingOptions())
                                },
                                modifier = actionModifier
                                    .heightIn(min=48.dp),
                                contentPadding=PaddingValues(horizontal=4.dp,vertical=8.dp),
                                shape = SettingsVisuals.actionShape,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            ) {
                                GlassRailLabel(stringResource(R.string.button_reset),FontWeight.Medium)
                            }

                            FilledTonalButton(
                                onClick = onDismissRequest,
                                modifier = actionModifier
                                    .heightIn(min=48.dp),
                                contentPadding=PaddingValues(horizontal=4.dp,vertical=8.dp),
                                shape = SettingsVisuals.actionShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                GlassRailLabel(stringResource(android.R.string.cancel),FontWeight.Medium)
                            }

                            Button(
                                onClick = {
                                    writeSnapshotToPrefs(snapshot, selectedImageUri?.toString())
                                    isSaved = true
                                    onDismissRequest()
                                },
                                modifier = actionModifier
                                    .heightIn(min=48.dp),
                                contentPadding=PaddingValues(horizontal=4.dp,vertical=8.dp),
                                shape = SettingsVisuals.actionShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                GlassRailLabel("Apply",FontWeight.Bold)
                            }
                            }
                            if (glassRailStacks(maxWidth.value, fontScale)) {
                                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    actions(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    actions(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun GlassBlurStatus(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val renderer by FrostedGlassHelper.rendererState.collectAsState()
    var crossWindowBlur by remember(context) { mutableStateOf<Boolean?>(null) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        DisposableEffect(context) {
            val manager = context.getSystemService(WindowManager::class.java)
            val listener = Consumer<Boolean> { crossWindowBlur = it }
            val registered = runCatching {
                manager?.addCrossWindowBlurEnabledListener(context.mainExecutor, listener)
                manager != null
            }.getOrDefault(false)
            onDispose {
                if (registered) runCatching { manager?.removeCrossWindowBlurEnabledListener(listener) }
            }
        }
    }
    val platform = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> R.string.glass_blur_platform_unsupported
        crossWindowBlur == true -> R.string.glass_blur_platform_enabled
        crossWindowBlur == false -> R.string.glass_blur_platform_disabled
        else -> R.string.glass_blur_platform_unknown
    }
    val path = when (renderer) {
        "native_request_applied" -> R.string.glass_blur_path_native
        "manufacturer_request_applied", "manufacturer_legacy_request_applied" -> R.string.glass_blur_path_manufacturer
        "native_requested", "manufacturer_renderer_requested" -> R.string.glass_blur_path_pending
        "not_requested" -> R.string.glass_blur_path_inactive
        else -> R.string.glass_blur_path_fallback
    }
    Column(modifier = modifier) {
        Text(
            stringResource(R.string.glass_blur_status, stringResource(platform), stringResource(path)),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = {
            val report = FrostedGlassHelper.blurDiagnostics(context)
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("brrBoard blur diagnostics", report))
                Toast.makeText(context, "Glass diagnostic report copied", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Could not access clipboard", Toast.LENGTH_LONG).show()
            }
        }) {
            Text("Copy Glass Diagnostic Report")
        }
    }
}

@Composable
private fun GlassRailLabel(label:String,weight:FontWeight) {
    val style=MaterialTheme.typography.labelLarge.copy(fontWeight=weight)
    val measurer=rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
        val available=with(LocalDensity.current){maxWidth.toPx()}
        val measured=measurer.measure(AnnotatedString(label),style=style).size.width
        val size=if(style.fontSize.value.isFinite()) style.fontSize.value else 14f
        val scale=(available/maxOf(1,measured)).coerceIn(.45f,1f)
        Text(label,style=style.copy(fontSize=(size*scale).sp),maxLines=1,softWrap=false)
    }
}
