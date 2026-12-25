# iOS 27 Visual Alignment, Popup Unification, Mic Glow Fix & Per-Release Version History — Implementation Plan

**Target Repository:** `Batmancpu/brrrBoard` (`main` branch only)  
**Baseline Commit:** `862f114` (`v1.0.616` published signed release)  
**Target Executor:** Gemini Helium Low (follow every step **literally, in order, without skipping any verification step**)  
**Completion Rule:** **DO NOT STOP** until every single item in Steps 1–10 is implemented, pushed to `main`, GitHub Actions `brrBoard Obtainium Release` finishes with `conclusion: success`, and a newly signed APK asset is **published in GitHub Releases**.

---

## 0. Non-Negotiable Ground Rules (Read Before Touching Any File)

1. **Branch rule:** Work **only on `main`**. Do NOT create a new branch, do NOT force-push, do NOT merge stale branches. Before pushing, verify `git fetch origin main` and ensure your commit is a direct fast-forward on top of `origin/main`.
2. **Release workflow rule:** Do NOT modify `.github/workflows/obtainium-release.yml`. Default push releases MUST stay `bundle_fluid_pro=false` (unbundled ~81.7 MB ARM64 APK). Never add `INTERNET` permission.
3. **Do NOT undo earlier work:**
   - Keep the `.?123` key label (from commit `61d169d`).
   - Keep `sym_keyboard_shift_outline`, `sym_keyboard_shift_filled`, `sym_keyboard_shift_caps`, `ic_brr_delete`, `ic_brr_search`, `ic_board_emoji`, `ic_board_mic` resource **names** unchanged (required by `IconDefaultPreferenceTest`).
   - Keep the existing ruby recording lighting and cyan transcription envelope colors in `RubyMicAura.kt` — only fix the **top clipping**!
   - Keep `FooterIncognitoEmojiDrawable` incognito **sunglasses morph animation** and **danger-red privacy accent** working!
   - Keep **dark mode footer emoji filled** (the user explicitly requested the outlined emoji change for **light mode ONLY**).
   - Keep existing `Select All → Copy` flow, smart clipboard, Fluid Pro model, and signing configuration completely untouched.
4. **Offline fingerprint trap (VERY IMPORTANT):** If you modify `VersionHistoryCatalog.kt` or any file tracked by `tools/offline-consumers.json` / `tools/offline-model-graph.json`, you **MUST** run both refresh commands before committing (Step 9), or CI will fail.
5. **Public APK privacy:** Never embed personal device names, emails, local paths, or test screenshots in source code, comments, or `docs/releases/notes.json`.
6. **What the 5 reference screenshots specify:**
   - **User's current keyboard (light mode, red star):**
     - `photo-20261225-111050-caimx1.jpg` (full keyboard)
     - `photo-20261225-111050-r0d4r8.jpg` (lower keyboard showing filled black emoji, black arrow on blue Return, and red mic glow **cut off flat at the top**)
   - **Official iOS 27 references:**
     - `photo-20261225-111050-r088ir.jpg` (keyboard rounded outer corners, key roundedness, filled Shift, thin rounded Backspace)
     - `photo-20261225-111050-bupi6p.jpg` (**`iOS 27` popup reference**: key `c` gets darker, floating white rounded-rect popup `C` with **no stem/tail**, slight overlap over adjacent keys, soft shadow; outlined Shift; rounded Backspace; **outlined emoji icon**)
     - `photo-20261225-111050-pqkd5n.jpg` (**Search key reference**: bright blue `#007AFF` background with **pure WHITE magnifying glass icon**; outlined Shift; rounded Backspace; outlined emoji icon; rounded keycaps)

---

## Quick Checklist of All Changes

| # | Change | Scope | Exact Files |
|---|--------|-------|-------------|
| 1 | Keyboard outer corner radius default (`32dp` → `36dp`) + uniform rounded keycaps (`8dp` / `0.17f` → `11.5dp`) | Universal (Light & Dark, new default) | `Defaults.kt`, `FrostAccentRoles.kt`, `KeyboardView.java`, `FrostAccentRolesTest.kt` |
| 2 | Single universal iOS 27 floating rounded-rect key popup (remove circular & teardrop/LXX/KLP styles) + darker pressed base key | Universal (Light & Dark, adapts black/white) | `keyboard_key_feedback_ios_motion.xml`, `KeyPreviewView.java`, `KeyPreviewChoreographer.java`, `KeyPreviewLens.kt` (disable lens refraction for crisp solid card), `KeyboardView.java` (pressed key darkening check) |
| 3 | Outlined emoji icon in live footer | **Light mode ONLY** (Dark mode stays filled) | `FooterIncognitoEmojiDrawable.kt` |
| 4 | Fix microphone glow clipped flat at the top | Universal (Light & Dark, Recording & Processing) | `main_keyboard_frame.xml`, `RubyMicAura.kt` |
| 5 | Exact iOS 27-style Shift (outline, filled, caps) and Backspace icons | Universal (Light & Dark) | `res/drawable/` & `res/drawable-night/`: `sym_keyboard_shift_outline.xml`, `sym_keyboard_shift_filled.xml`, `sym_keyboard_shift_caps.xml`, `ic_brr_delete.xml` |
| 6 | White Search icon (and Return arrow) on blue background | Universal (Light & Dark) | `Colors.kt` |
| 7 | Per-release Version History (stop showing 5–7 past updates inside every update) | App Settings + Release pipeline | `docs/releases/notes.json`, `tools/generate_version_history.py`, `VersionHistoryCatalog.kt`, `VersionHistoryCatalogTest.kt` |

---

## Step 1 — Update Outer Keyboard & Keycap Roundedness (Universal Default)

### 1A. `app/src/main/java/helium314/keyboard/latin/settings/Defaults.kt`
- Locate line 97:
  ```kotlin
  const val PREF_KEYBOARD_CORNER_RADIUS = 32
  ```
- Change `32` to **`36`**:
  ```kotlin
  const val PREF_KEYBOARD_CORNER_RADIUS = 36
  ```
- **Why:** Matches the softer, more generous outer corner rounding on the official iOS 27 keyboard panel (`r088ir.jpg`, `bupi6p.jpg`, `pqkd5n.jpg`).

### 1B. `app/src/main/java/helium314/keyboard/keyboard/FrostAccentRoles.kt`
- Locate lines 51–55:
  ```kotlin
  /** Keep the default 8dp visual rounding inside tiny resized or landscape keys. */
  @JvmStatic
  fun keyCornerRadius(width: Float, height: Float, density: Float): Float =
      minOf(8f * density.coerceAtLeast(0f), width.coerceAtLeast(0f) / 2f,
          height.coerceAtLeast(0f) / 2f)
  ```
- Replace with **`11.5f`** dp visual rounding (matching iOS 27 keycaps):
  ```kotlin
  /** Keep the default 11.5dp iOS 27 visual rounding inside tiny resized or landscape keys. */
  @JvmStatic
  fun keyCornerRadius(width: Float, height: Float, density: Float): Float =
      minOf(11.5f * density.coerceAtLeast(0f), width.coerceAtLeast(0f) / 2f,
          height.coerceAtLeast(0f) / 2f)
  ```

### 1C. `app/src/main/java/helium314/keyboard/keyboard/KeyboardView.java`
- Locate lines 628–631 (`usesIosGlass()` branch):
  ```java
  mBackgroundPaint.setColor(fill);
  final float radius = Math.min(bgWidth, bgHeight) * 0.17f;
  canvas.drawRoundRect(bgX, bgY, bgX + bgWidth, bgY + bgHeight, radius, radius, mBackgroundPaint);
  return;
  ```
- Change line 629 to use `FrostAccentRoles.keyCornerRadius`:
  ```java
  final float radius = FrostAccentRoles.keyCornerRadius(bgWidth, bgHeight, getResources().getDisplayMetrics().density);
  ```
- Locate lines 639–640 (`isOgFrostTintedControlKey` fallback branch):
  ```java
  final float radius = Math.min(bgWidth, bgHeight) * 0.17f;
  ```
- Change line 639 to use `FrostAccentRoles.keyCornerRadius`:
  ```java
  final float radius = FrostAccentRoles.keyCornerRadius(bgWidth, bgHeight, getResources().getDisplayMetrics().density);
  ```
- **Why:** Previously those two branches used `0.17f` (~6.5–7dp), making keys noticeably sharper than iOS 27. Now ALL keycap branches share the exact same `11.5dp` roundedness in both light and dark modes.

### 1D. Update `app/src/test/java/helium314/keyboard/keyboard/FrostAccentRolesTest.kt`
- Locate lines 71–75:
  ```kotlin
  @Test fun cornerRadiusFitsSmallLandscapeOrResizedKeys() {
      assertEquals(16f, FrostAccentRoles.keyCornerRadius(50f, 60f, 2f), 0.001f)
      assertEquals(6f, FrostAccentRoles.keyCornerRadius(12f, 60f, 2f), 0.001f)
      assertEquals(0f, FrostAccentRoles.keyCornerRadius(0f, 60f, 2f), 0.001f)
  }
  ```
- Change `16f` to **`23f`** (`11.5f * 2f = 23f`):
  ```kotlin
  @Test fun cornerRadiusFitsSmallLandscapeOrResizedKeys() {
      assertEquals(23f, FrostAccentRoles.keyCornerRadius(50f, 60f, 2f), 0.001f)
      assertEquals(6f, FrostAccentRoles.keyCornerRadius(12f, 60f, 2f), 0.001f)
      assertEquals(0f, FrostAccentRoles.keyCornerRadius(0f, 60f, 2f), 0.001f)
  }
  ```

---

## Step 2 — Unify ALL Key Pop-ups Into ONE Universal iOS 27 Style (Light & Dark)

**Goal from `bupi6p.jpg`:**
- Remove the circular popup style and legacy teardrop/LXX/KLP popup style completely from runtime selection.
- Every popup in both light mode and dark mode uses the **exact same floating rounded-rectangle card** (no stem, no oval/circle, crisp solid light-white or dark-charcoal card with soft elevation shadow, large clear glyph, positioned directly above the pressed key and overlapping adjacent columns slightly just like `C` in `bupi6p.jpg`).
- When a key is pressed/held, the base key underneath **visibly darkens** (light gray in light mode, visibly darkened/shifted in dark mode) while its lowercase label stays visible.

### 2A. `app/src/main/res/drawable/keyboard_key_feedback_ios_motion.xml`
Replace the entire file contents with:
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Universal iOS 27-style detached floating rounded-rectangle key preview. -->
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="@android:color/white" />
    <corners android:radius="14dp" />
    <size android:width="56dp" android:height="60dp" />
    <padding android:left="6dp" android:top="4dp"
        android:right="6dp" android:bottom="4dp" />
</shape>
```

### 2B. `app/src/main/java/helium314/keyboard/keyboard/internal/KeyPreviewView.java`
1. Update `IOS_OUTLINE_PROVIDER` (around line 55–63) so the outline corner radius matches `14dp`:
   ```java
   private static final android.view.ViewOutlineProvider IOS_OUTLINE_PROVIDER =
           new android.view.ViewOutlineProvider() {
               @Override
               public void getOutline(final android.view.View view,
                       final android.graphics.Outline outline) {
                   final float radius = 14f * view.getResources().getDisplayMetrics().density;
                   outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
               }
           };
   ```
2. Update `onMeasure(int widthMeasureSpec, int heightMeasureSpec)` (lines 202–228) so **EVERY** popup unconditionally uses the universal iOS 27 floating rounded-rect geometry — delete the `else if (isCircularPreviewStyle())` and `else` branches:
   ```java
   @Override
   protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
       super.onMeasure(widthMeasureSpec, heightMeasureSpec);
       final float density = getResources().getDisplayMetrics().density;
       setMeasuredDimension(Math.max(getMeasuredWidth(), (int) (56f * density)),
               Math.max(getMeasuredHeight(), (int) (60f * density)));
       setOutlineProvider(IOS_OUTLINE_PROVIDER);
       setClipToOutline(false);
       updateCircularPreviewShadow(false);
       setElevation(5f * density);
       setTranslationZ(0f);
       if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
           setOutlineAmbientShadowColor(0x1A000000);
           setOutlineSpotShadowColor(0x28000000);
       }
   }
   ```
3. Update `isFloatingPreviewStyle()` (lines 288–290) to ALWAYS return `true`:
   ```java
   private boolean isFloatingPreviewStyle() {
       return true;
   }
   ```
4. Update `setCircularPreviewBackgroundColor(final int backgroundColor)` (lines 190–200) so light mode has crisp pure `#FFFFFF` with dark `#1C1C1E` text and dark mode has elevated `#2C2C2E` with crisp `#FFFFFF` text:
   ```java
   public void setCircularPreviewBackgroundColor(final int backgroundColor) {
       final boolean isDark = KeyboardTheme.isDarkThemeActive(getContext());
       final int resolvedBg = isDark ? 0xFF2C2C2E : 0xFFFFFFFF;
       final int resolvedFg = isDark ? 0xFFFFFFFF : 0xFF1C1C1E;
       final Drawable background = getBackground();
       if (background != null) {
           background.setColorFilter(new PorterDuffColorFilter(resolvedBg, PorterDuff.Mode.SRC_IN));
       }
       setTextColor(resolvedFg);
   }
   ```
5. In `onDraw(Canvas canvas)` (lines 236–239), do NOT draw the distorted glass refraction shader over the popup card — just draw the crisp solid popup + label (`super.onDraw(canvas)`):
   ```java
   @Override
   protected void onDraw(Canvas canvas) {
       super.onDraw(canvas);
   }
   ```
   (Leave `prepareGlassLens` / `clearGlassLens` methods present as no-ops calling `mGlassLens.clear()` so callers don't break.)
6. Update `updateCircularPreviewPadding()` (lines 307–316) to match the clean iOS 27 centered glyph padding (`6dp` horizontal, `4dp` vertical).

### 2C. `app/src/main/java/helium314/keyboard/keyboard/internal/KeyPreviewChoreographer.java`
1. In `getPreviewBackgroundResId(...)` (lines 224–229), **ALWAYS** return `R.drawable.keyboard_key_feedback_ios_motion`:
   ```java
   private int getPreviewBackgroundResId(final Colors colors, final Context context) {
       return R.drawable.keyboard_key_feedback_ios_motion;
   }
   ```
2. In `isCircularPreviewStyle(final Colors colors)` (lines 231–236), return `false` (no longer used), and in `placeKeyPreview(...)` (lines 202–221), replace `final boolean isFloatingPreview = ...;` with:
   ```java
   final boolean isFloatingPreview = true;
   ```
   And set the popup's background/text color via:
   ```java
   keyPreviewView.setCircularPreviewBackgroundColor(colors.get(ColorType.KEY_PREVIEW_BACKGROUND));
   ```
   And set the vertical placement slightly tighter above the key (matching `bupi6p.jpg` where `C` floats ~`6dp` above the pressed `c` keycap):
   ```java
   final int previewY = key.getY() - previewHeight - (int) (6 * keyPreviewView.getResources().getDisplayMetrics().density)
           + CoordinateUtils.y(originCoords);
   ```
   And pass `null` to `keyPreviewView.prepareGlassLens(null, ...)` so the popup stays a crisp, clean solid rounded card.
3. Also make `previewWidth` scale nicely when the key is narrow/wide: right after `keyPreviewView.measure(...)`, keep width at least `Math.max(keyPreviewView.getMeasuredWidth(), Math.round(keyDrawWidth * 1.38f))` (capped at `Math.round(72f * density)`), and clamp `previewX` to `[0, fullKeyboardViewWidth - previewWidth]` so edge keys (`q`, `p`, `a`, `l`) never clip off-screen!

### 2D. Verify Pressed Base Key Darkens Clearly (`KeyboardView.java`)
In `KeyboardView.java` lines 609 and 626:
```java
final boolean pressed = key.isPressed() || key.isLocked();
```
When `pressed == true` and **not** a highlighted Search/Action key (`!isIosHighlightedSearchKey(key, getKeyboard())`):
- In **light mode** (`!KeyboardTheme.isDarkThemeActive(getContext())`), explicitly blend the key fill toward dark gray so it is unmistakably darker like the `c` key in `bupi6p.jpg`:
  ```java
  if (pressed && !isIosHighlightedSearchKey(key, getKeyboard()) && !KeyboardTheme.isDarkThemeActive(getContext())) {
      fill = FrostAccentRoles.withBaseAlpha(ColorUtils.blendARGB(fill, 0xFF8E8E93, 0.28f), fill);
  }
  ```
- Apply the same darkening blend right after line 609 (`mColors.getRoundedBoardKeycaps()` branch) before `mBackgroundPaint.setColor(fill)`.
- Keep the lowercase/current key label visible on top of the darkened key!

---

## Step 3 — Outlined Emoji Icon in Footer (LIGHT MODE ONLY)

**Why previous commit `61d169d` didn't fix this on the user's phone:**
Commit `61d169d` only updated `res/drawable/ic_board_emoji.xml`, **but the live footer ignores that XML drawable** and renders `FooterIncognitoEmojiDrawable` (wired in `BoardFooterView.kt` lines 89, 540, 912). `FooterIncognitoEmojiDrawable.kt` hardcoded the **filled** smiley path for both modes.

### File: `app/src/main/java/helium314/keyboard/latin/FooterIncognitoEmojiDrawable.kt`
1. Add import at top:
   ```kotlin
   import helium314.keyboard.keyboard.KeyboardTheme
   ```
2. Keep the existing filled `smile` path for **dark mode** untouched!
3. Right after line 30 (`private val eyes = ...`), add the **outlined** iOS 27 smiley paths for **light mode** (matching `bupi6p.jpg` and `pqkd5n.jpg` — clean circular outline, two small dot eyes, open smiling mouth outline):
   ```kotlin
   // Outlined iOS 27 smiley for light mode only (dark mode keeps filled smile above).
   private val lightSmileRing = requireNotNull(PathParser.createPathFromPathData(
       "M12 2.5a9.5 9.5 0 1 0 0 19 9.5 9.5 0 0 0 0-19Z"
   ))
   private val lightSmileMouth = requireNotNull(PathParser.createPathFromPathData(
       "M7.1 13.0Q12 14.3 16.9 13.0A5.2 5.2 0 0 1 7.1 13.0Z"
   ))
   ```
4. Update `drawSmile(canvas: Canvas, frame: FooterIncognitoMotion.Frame)` (lines 128–156):
   ```kotlin
   private fun drawSmile(canvas: Canvas, frame: FooterIncognitoMotion.Frame) {
       val tint = if (denialFraction > .01f) ColorUtils.blendARGB(
           themeInk, 0xFFFF7378.toInt(), .25f * denialFraction
       ) else themeInk
       val isLightMode = !KeyboardTheme.isDarkThemeActive(context)
       fill.colorFilter = suppliedFilter
       fill.color = ColorUtils.setAlphaComponent(tint, alphaValue)
       if (isLightMode) {
           // Light mode: crisp outlined iOS 27 smiley face.
           fill.style = Paint.Style.STROKE
           fill.strokeWidth = 1.45f
           fill.strokeCap = Paint.Cap.ROUND
           fill.strokeJoin = Paint.Join.ROUND
           canvas.drawPath(lightSmileRing, fill)
           canvas.drawPath(lightSmileMouth, fill)
           fill.style = Paint.Style.FILL
           canvas.drawPath(eyes, fill)
       } else {
           // Dark mode: unchanged original filled smiley face.
           fill.style = Paint.Style.FILL
           canvas.drawPath(smile, fill)
       }
       val progress = frame.shield.coerceIn(0f, 1f)
       if (progress > .001f) {
           if (!isLightMode) {
               // Close the original eye cutouts while the sunglasses resolve into place.
               fill.style = Paint.Style.FILL
               fill.color = ColorUtils.setAlphaComponent(tint, (alphaValue * progress).roundToInt())
               canvas.drawPath(eyes, fill)
           } else {
               // Light mode: mask the dot eyes cleanly with a small white circle? No, just draw
               // the danger-red sunglasses directly over the eye dots at full opacity.
           }
           fill.style = Paint.Style.FILL
           fill.colorFilter = null
           val accent = if (ColorUtils.calculateContrast(FooterPrivacyPalette.DANGER_RED, tint or 0xff000000.toInt()) >= 3.0)
               FooterPrivacyPalette.DANGER_RED
           else if (ColorUtils.calculateLuminance(tint) > .18) 0xFFB00029.toInt() else 0xFFFF788D.toInt()
           fill.color = ColorUtils.setAlphaComponent(accent, (alphaValue * progress).roundToInt())
           canvas.drawPath(glasses, fill)
       }
       if (frame.glow > .001f) {
           fill.colorFilter = null
           fill.style = Paint.Style.STROKE
           fill.strokeWidth = .75f
           fill.color = ColorUtils.setAlphaComponent(FooterPrivacyPalette.HIGHLIGHT,
               (70f * frame.glow * alphaValue / 255f).roundToInt())
           canvas.drawCircle(12f, 12f, 10.1f, fill)
       }
   }
   ```
   *(Clean up the comment inside the `else` branch before committing.)*

---

## Step 4 — Fix Clipped Microphone Glow at the Top (Universal Light & Dark)

**Exact root cause:**
- In `app/src/main/res/layout/main_keyboard_frame.xml` lines 162–171, `FooterMicUnderlightView` is ONLY `48dp` wide × `match_parent` (footer height ≈ 48dp).
- In `app/src/main/java/helium314/keyboard/latin/RubyMicAura.kt` lines 85, 91–92, 127, the glow shader center is shifted UP by `10dp` (`(h - 10f*d)/2f`), and `draw()` clips strictly to `canvas.drawRect(0f, 0f, w, h)`!
- That slices the ruby/cyan radial glow off in a hard flat horizontal line at `y = 0` right above the mic icon!

### 4A. `app/src/main/res/layout/main_keyboard_frame.xml`
- Locate lines 161–171:
  ```xml
  <!-- Cached, mic-shaped glow on the Frosted Glass surface, below the icon. -->
  <helium314.keyboard.latin.FooterMicUnderlightView
      android:id="@+id/board_footer_mic_underlight"
      android:layout_width="48dp"
      android:layout_height="match_parent"
      android:layout_gravity="end|center_vertical"
      android:layout_marginEnd="12dp"
      android:clickable="false"
      android:focusable="false"
      android:enabled="false"
      android:importantForAccessibility="no" />
  ```
- Replace with a **120dp × 120dp** non-interactive bleed canvas centered over the exact same `48dp` mic button position (since `48dp` button has `marginEnd="12dp"`, its center X is `36dp` from the end edge; a `120dp` view centered there needs `marginEnd="-24dp"` because `120/2 - 36 = 24dp`! Wait: check `FrameLayout` margin math: right edge of `120dp` view sits at `-24dp` past parent right edge → its center sits at `-24 + 60 = 36dp` from parent right edge = **exact center of the mic button!**):
  ```xml
  <!-- Cached, mic-shaped glow on the Frosted Glass surface, below the icon.
       Enlarged bounds prevent the top/side halo from being clipped flat at y=0. -->
  <helium314.keyboard.latin.FooterMicUnderlightView
      android:id="@+id/board_footer_mic_underlight"
      android:layout_width="120dp"
      android:layout_height="120dp"
      android:layout_gravity="end|center_vertical"
      android:layout_marginEnd="-24dp"
      android:clickable="false"
      android:focusable="false"
      android:enabled="false"
      android:importantForAccessibility="no" />
  ```
  - **CRITICAL:** Keep `clickable="false"`, `focusable="false"`, `enabled="false"`, `importantForAccessibility="no"` untouched so mic touch target & accessibility stay identical!
  - Double-check `BoardFooterView` and `main_keyboard_frame` already have `android:clipChildren="false"` and `android:clipToPadding="false"` (they do — lines 15–16 and 112–113 of `main_keyboard_frame.xml`!).

### 4B. `app/src/main/java/helium314/keyboard/latin/RubyMicAura.kt`
- Locate line 85:
  ```kotlin
  matrix.postTranslate(w/2f,(h-10f*d)/2f)
  ```
  Change to center on the exact middle of the enlarged canvas, shifted only slightly for the optical bottom padding of the mic icon (~`4dp`):
  ```kotlin
  matrix.postTranslate(w/2f, h/2f - 4f*d)
  ```
- Locate line 127 (inside `Api33.create`):
  ```kotlin
  setFloatUniform("center",w/2f,(h-10f*d)/2f)
  ```
  Change to match:
  ```kotlin
  setFloatUniform("center", w/2f, h/2f - 4f*d)
  ```
- Add a **smooth radial edge fade** right before `return half4(...)` at line 123–124 in `Api33.create` so even on compact footers the glow fades strictly to `0.0` before touching the view boundary:
  ```glsl
  float edge = 1.0 - smoothstep(18.0, 44.0, length(p));
  float a = (halo*(0.10+0.13*energy)+core*0.18) * edge;
  return half4(half3(rgb*a), half(a));
  ```
- Also preserve **both** ruby recording lighting and cyan transcription lighting colors identically!

---

## Step 5 — Update Shift & Backspace Icons to Match iOS 27 (Universal Light & Dark)

**IMPORTANT:** Update **BOTH** `app/src/main/res/drawable/` **AND** `app/src/main/res/drawable-night/` with identical geometry! Do NOT rename any file (`IconDefaultPreferenceTest` verifies exact names).

### 5A. `sym_keyboard_shift_outline.xml` (both `drawable/` and `drawable-night/`)
Clean rounded-vertex iOS 27 outlined up-arrow (matches `bupi6p.jpg` & `pqkd5n.jpg`):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Original brrBoard iOS 27-inspired vector; SPDX-License-Identifier: GPL-3.0-only -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/textColorPrimary">
    <path
        android:pathData="M10.95 3.6a1.5 1.5 0 0 1 2.1 0l7.55 7.45a1.1 1.1 0 0 1-.77 1.88H16v6.07a1.5 1.5 0 0 1-1.5 1.5h-5A1.5 1.5 0 0 1 8 19v-6.07H4.17a1.1 1.1 0 0 1-.77-1.88Z"
        android:fillColor="#00000000"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="1.75"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
</vector>
```

### 5B. `sym_keyboard_shift_filled.xml` (both `drawable/` and `drawable-night/`)
Clean rounded-vertex iOS 27 solid filled up-arrow (matches `r088ir.jpg`):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Original brrBoard iOS 27-inspired vector; SPDX-License-Identifier: GPL-3.0-only -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/textColorPrimary">
    <path
        android:pathData="M10.95 3.6a1.5 1.5 0 0 1 2.1 0l7.55 7.45a1.1 1.1 0 0 1-.77 1.88H16v6.07a1.5 1.5 0 0 1-1.5 1.5h-5A1.5 1.5 0 0 1 8 19v-6.07H4.17a1.1 1.1 0 0 1-.77-1.88Z"
        android:fillColor="#FFFFFFFF" />
</vector>
```

### 5C. `sym_keyboard_shift_caps.xml` (both `drawable/` and `drawable-night/`)
Clean rounded-vertex iOS 27 solid filled up-arrow + rounded underline bar (properly tinted via `android:tint` so it adapts cleanly in light and dark modes):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Original brrBoard iOS 27-inspired vector; SPDX-License-Identifier: GPL-3.0-only -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/textColorPrimary">
    <path
        android:pathData="M10.95 2.7a1.5 1.5 0 0 1 2.1 0l7.55 7.35a1.1 1.1 0 0 1-.77 1.88H16v3.17a1.4 1.4 0 0 1-1.4 1.4H9.4A1.4 1.4 0 0 1 8 15.1v-3.17H4.17a1.1 1.1 0 0 1-.77-1.88Z M8.75 18.7h6.5a1.15 1.15 0 0 1 0 2.3h-6.5a1.15 1.15 0 0 1 0-2.3Z"
        android:fillColor="#FFFFFFFF" />
</vector>
```

### 5D. `ic_brr_delete.xml` (both `drawable/` and `drawable-night/`)
Clean rounded-vertex iOS 27 outlined pentagon/tag with centered `X` (matches `bupi6p.jpg`, `pqkd5n.jpg`, `r088ir.jpg`):
```xml
<?xml version="1.0" encoding="utf-8"?>
<!-- Original brrBoard iOS 27-inspired vector; SPDX-License-Identifier: GPL-3.0-only -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24"
    android:tint="?android:attr/textColorPrimary">
    <path
        android:pathData="M8.9 5.0h10.7a2.4 2.4 0 0 1 2.4 2.4v9.2a2.4 2.4 0 0 1-2.4 2.4H8.9a2.2 2.2 0 0 1-1.65-.75L2.5 12.8a1.2 1.2 0 0 1 0-1.6l4.75-5.45A2.2 2.2 0 0 1 8.9 5.0Z M11.6 9.1l5.8 5.8m0-5.8-5.8 5.8"
        android:fillColor="#00000000"
        android:strokeColor="#FFFFFFFF"
        android:strokeWidth="1.65"
        android:strokeLineCap="round"
        android:strokeLineJoin="round" />
</vector>
```

---

## Step 6 — White Search & Action Icon on Blue Background (Universal Light & Dark)

**Exact root cause found:**
In `app/src/main/java/helium314/keyboard/latin/common/Colors.kt` lines 435–436:
```kotlin
override val iosSearchKeyForeground = if (iosSearchKeyAccent != 0 &&
    ColorUtils.calculateContrast(Color.WHITE, iosSearchKeyAccent) >= 4.5) Color.WHITE else Color.BLACK
```
White (`#FFFFFF`) against iOS blue (`#007AFF`) has contrast ratio **4.02:1**, which is `< 4.5`, so the code **forced BLACK ink on the blue Search and Return keys**! That's literally why the user's screenshots show a black arrow on blue instead of a crisp white icon like `pqkd5n.jpg`.

### File: `app/src/main/java/helium314/keyboard/latin/common/Colors.kt`
- Locate lines 435–436:
  ```kotlin
  override val iosSearchKeyForeground = if (iosSearchKeyAccent != 0 &&
      ColorUtils.calculateContrast(Color.WHITE, iosSearchKeyAccent) >= 4.5) Color.WHITE else Color.BLACK
  ```
- Change `>= 4.5` to **`>= 3.0`** (standard WCAG AA non-text UI icon contrast threshold — iOS blue `#007AFF` is `4.02:1` with white, so both Search magnifying glass and Return/Enter arrow render crisp pure `#FFFFFF` on blue, while very bright yellow/light accents still safely use dark ink):
  ```kotlin
  override val iosSearchKeyForeground = if (iosSearchKeyAccent != 0 &&
      ColorUtils.calculateContrast(Color.WHITE, iosSearchKeyAccent) >= 3.0) Color.WHITE else Color.BLACK
  ```
- Also check if `ogFrostKeyAccentForeground` in `Colors.kt` uses `>= 4.5` — if present, update that threshold to `>= 3.0` as well so fallback themes stay consistent.

---

## Step 7 — Fix Version History Showing 5–7 Past Updates Inside Each Update

**Exact root cause found:**
1. `docs/releases/notes.json` currently contains **29 cumulative entries** from 7+ past releases, so `tools/generate_version_history.py` stamps ALL 29 bullets into every new release!
2. Previously published GitHub releases (`v1.0.616`, `v1.0.614`, etc.) already have bloated cumulative bullet lists baked into their GitHub release bodies, so `VersionHistoryCatalog.kt` displays all old bullets under every release entry.

### 7A. Replace `docs/releases/notes.json` with ONLY THIS Release's Specific Changes
Replace the entire file contents of `docs/releases/notes.json` with:
```json
{
  "schema": 1,
  "summary": "iOS 27 rounded geometry, single universal key popup, light-mode outlined emoji, unclipped mic glow, white blue-key icons, and per-release Version History",
  "changes": [
    {
      "title": "iOS 27 keyboard & key roundedness",
      "detail": "Increased the default outer keyboard corner radius to 36dp and unified all keycap corners to 11.5dp in both light and dark modes.\nHow to check: Open the keyboard in light and dark modes and compare the outer corners and keycap rounding."
    },
    {
      "title": "Single universal floating key popup",
      "detail": "Replaced all circular and teardrop popup styles with one universal iOS 27-style floating rounded-rectangle popup that adapts to light and dark modes while darkening the pressed key underneath.\nHow to check: Press and hold any letter key in both light and dark modes."
    },
    {
      "title": "Light-mode outlined emoji icon",
      "detail": "Updated the live footer emoji button to the outlined iOS 27 smiley in light mode only while keeping dark mode filled and preserving the incognito sunglasses animation.\nHow to check: Switch to light mode and inspect the bottom-left emoji icon; toggle privacy mode to verify the sunglasses morph."
    },
    {
      "title": "Unclipped microphone glow",
      "detail": "Expanded the non-interactive microphone glow canvas and added a smooth radial edge fade so the ruby recording and cyan transcription glows are no longer cut off flat at the top.\nHow to check: Tap the microphone in light and dark modes and confirm the glow fades smoothly on all sides."
    },
    {
      "title": "iOS 27 Shift & Backspace icons",
      "detail": "Updated Shift (outline, filled, Caps Lock) and Backspace vectors in both light and dark modes to match the rounded iOS 27 keyboard style.\nHow to check: Check the Shift states and Backspace key in both themes."
    },
    {
      "title": "White Search & action icon on blue",
      "detail": "Adjusted icon contrast threshold so Search and action icons render pure white on the blue accent key instead of black.\nHow to check: Open a search field or look at the blue Return/Search key in light mode."
    },
    {
      "title": "Per-release Version History",
      "detail": "Version History now shows only the specific changes introduced in each update instead of repeating older updates inside newer entries.\nHow to check: Open brrBoard Settings -> About -> Version History and inspect each release."
    }
  ]
}
```

### 7B. `app/src/main/java/helium314/keyboard/settings/screens/VersionHistoryCatalog.kt`
To make even **previously published** bloated releases (`v1.0.616`, `v1.0.614`, etc.) show only what was **new** in that release, deduplicate change titles against older releases right before `.take(MAX_VISIBLE_RELEASES)` (around line 77):
```kotlin
val sorted = results.sortedByDescending { it.version.substringAfterLast('.').toIntOrNull() ?: -1 }
val deduped = ArrayList<VersionHistoryEntry>(sorted.size)
// Walk oldest -> newest so each release keeps only titles that were not already in older releases.
val seenTitles = HashSet<String>()
for (entry in sorted.asReversed()) {
    val uniqueChanges = entry.changes.filter { change ->
        seenTitles.add(change.title.trim().lowercase(Locale.ROOT))
    }
    deduped.add(if (uniqueChanges.isNotEmpty()) entry.copy(changes = uniqueChanges) else entry)
}
return deduped.asReversed().take(MAX_VISIBLE_RELEASES)
```
**Safety guarantee:** If a historical release had only overlapping titles (like the existing `VersionHistoryCatalogTest` fixture where every release uses `"Change"`), `uniqueChanges.isNotEmpty()` is `false`, so it safely falls back to keeping `entry.changes` instead of dropping the release!

### 7C. Add Unit Test in `app/src/test/java/helium314/keyboard/settings/screens/VersionHistoryCatalogTest.kt`
Add one new `@Test` method at the bottom of `VersionHistoryCatalogTest`:
```kotlin
@Test fun newerReleaseOmitsChangesAlreadyListedInOlderRelease() {
    val fixture = """
        {"schema":1,"releases":[
          {"version":"1.0.610","releaseTimeUtc":"2026-12-20T09:00:00Z",
           "timeSource":"github_published","summary":"Older update",
           "changes":[{"title":"Shared old fix","detail":"From 610."}]},
          {"version":"1.0.611","releaseTimeUtc":"2026-12-21T09:00:00Z",
           "timeSource":"github_published","summary":"Newer update",
           "changes":[
             {"title":"Brand new feature","detail":"Added in 611."},
             {"title":"Shared old fix","detail":"Repeated from 610."}
           ]}
        ]}
    """.trimIndent()
    val entries = VersionHistoryCatalog.parse(fixture)
    assertEquals(listOf("Brand new feature"), entries[0].changes.map { it.title })
    assertEquals(listOf("Shared old fix"), entries[1].changes.map { it.title })
}
```

### 7D. Update Comment in `tools/generate_version_history.py`
Near line 2–6, add one clear line to the module docstring:
```python
Each docs/releases/notes.json file must list ONLY the specific changes made
in that release (never copy-forward bullets from previous releases).
```

---

## Step 8 — Refresh Offline Fingerprints & Run Local Checks

Before committing, run **all** of these commands from the repo root:
```bash
python3 tools/offline_model_graph.py --refresh
python3 tools/verify_offline_consumers.py --refresh
python3 -m unittest tools/test_generate_version_history.py
python3 -m unittest tools/tests/test_ci_workflow_contract.py
python3 -c 'import json; d=json.load(open("docs/releases/notes.json")); assert 1 <= len(d["changes"]) <= 30; print("notes.json OK:", len(d["changes"]), "changes")'
git diff --check
```
*(Note: Do NOT skip `offline_model_graph.py --refresh` or `verify_offline_consumers.py --refresh` — skipping them causes CI to fail after 25+ minutes!)*

---

## Step 9 — Commit & Push to `main` (Fast-Forward Only)

```bash
git status
git fetch origin main
git rebase origin/main
git add -A
git commit -m "feat: align iOS 27 roundedness/icons/popup, fix mic glow clipping, white blue-key icon, per-release version history"
git push origin main
```
- If `git push origin main` fails because `origin/main` moved, run `git fetch origin main && git rebase origin/main` and push again. NEVER use `--force`.

---

## Step 10 — Poll GitHub Actions Until Signed APK Is Published (DO NOT STOP EARLY!)

1. Immediately find the triggered workflow run:
   ```bash
   gh run list --workflow=obtainium-release.yml -L 3
   ```
2. Watch/poll the exact run for your pushed SHA until completion:
   ```bash
   gh run watch <RUN_ID> --exit-status
   ```
   (Or check periodically with `gh run view <RUN_ID>`.)
3. **If ANY job fails:**
   - Run `gh run view <RUN_ID> --log-failed`
   - Diagnose the exact failure (compilation error, unit test failure, fingerprint mismatch, privacy scan, etc.).
   - Fix it cleanly in a new commit on `main`, re-run Step 8 (refresh fingerprints if any tracked Kotlin file changed), push, and poll the new run!
   - **Repeat until EVERY mandatory job succeeds!**
4. **Verify the published GitHub Release & signed APK asset exist:**
   ```bash
   gh release list -L 3
   gh release view <LATEST_TAG> --json tagName,name,isDraft,isPrerelease,publishedAt,assets
   ```
   Confirm:
   - `isDraft == false` and `isPrerelease == false`
   - Asset `brrBoard_arm64-v8a_1.0.<RUN_NUMBER>.apk` (or `brrBoard.apk`) and universal asset exist with non-zero size and `sha256:` digest.
   - Only THEN report completion to the user with the exact commit SHA, workflow run URL, release tag, APK asset names, and sizes!
