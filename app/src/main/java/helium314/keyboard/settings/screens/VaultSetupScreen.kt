// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.screens

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import helium314.keyboard.latin.VaultFooterGestureView
import helium314.keyboard.latin.VaultGestureStore
import helium314.keyboard.latin.VaultGestureTrace
import helium314.keyboard.latin.VaultPracticeSession
import helium314.keyboard.latin.VaultStrokeCapture
import helium314.keyboard.latin.WhatsAppVaultPolicy
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.settings.SearchSettingsScreen
import helium314.keyboard.settings.preferences.SettingsSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun isBrrBoardActiveIme(context: Context): Boolean {
    val active = android.provider.Settings.Secure.getString(
        context.contentResolver,
        android.provider.Settings.Secure.DEFAULT_INPUT_METHOD,
    ) ?: return false
    return active.startsWith("${context.packageName}/")
}

private fun rejectMessage(reason: VaultStrokeCapture.RejectReason): String = when (reason) {
    VaultStrokeCapture.RejectReason.OUTSIDE_FOOTER ->
        "Start inside the highlighted Start here bar below space."
    VaultStrokeCapture.RejectReason.MULTI_TOUCH ->
        "Lift your other thumb first — draw with one thumb at a time."
    VaultStrokeCapture.RejectReason.LEFT_AREA ->
        "Keep your thumb inside the keyboard box while drawing."
    VaultStrokeCapture.RejectReason.TOO_FAST ->
        "Draw a little slower so every turn is captured."
    VaultStrokeCapture.RejectReason.TOO_SLOW ->
        "Pattern took too long — draw it in one smooth motion."
    VaultStrokeCapture.RejectReason.TOO_SMALL,
    VaultStrokeCapture.RejectReason.TOO_FEW_POINTS ->
        "Draw a slightly larger pattern across the keys."
    VaultStrokeCapture.RejectReason.TOO_FLAT ->
        "Add a clearer vertical or horizontal turn to your shape."
    VaultStrokeCapture.RejectReason.TOO_STRAIGHT ->
        "A nearly straight swipe is rejected — add a clear curve or turn."
    VaultStrokeCapture.RejectReason.INVALID,
    VaultStrokeCapture.RejectReason.NONE ->
        "Start inside the highlighted footer; draw one continuous shape with a clear turn."
}

/** No saved-state password, raw traces, clipboard or exported entry point. */
@Composable
internal fun VaultSetupScreen(onClickBack: () -> Unit) {
    val context = LocalContext.current
    val activity = context.getActivity()
    val owner = LocalLifecycleOwner.current
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    val samples = remember { mutableStateListOf<FloatArray>() }
    var authorized by remember { mutableStateOf(false) }
    var pendingAuth by remember { mutableStateOf(false) }
    var reauthForSave by remember { mutableStateOf(false) }
    var authCancel by remember { mutableStateOf<CancellationSignal?>(null) }

    var configured by remember { mutableStateOf(VaultGestureStore.configured(context)) }
    var failureCount by remember { mutableStateOf(VaultGestureStore.failureCount(context)) }
    var password by remember { mutableStateOf("") }
    var instant by remember { mutableStateOf(VaultGestureStore.savedMode(context) == 2) }
    var tolerance by remember { mutableStateOf(VaultGestureStore.tolerance(context)) }
    var practiceMode by remember { mutableStateOf(VaultPracticeSession.Mode.OFF) }
    var useMockPad by remember { mutableStateOf(!isBrrBoardActiveIme(context)) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmClearPrivacy by remember { mutableStateOf(false) }
    var searchOnly by remember { mutableStateOf(context.prefs().getBoolean(WhatsAppVaultPolicy.PREF_SEARCH_ONLY, false)) }
    var rememberedFields by remember { mutableStateOf(WhatsAppVaultPolicy.hasRememberedFields(context.prefs())) }
    var scoped by remember { mutableStateOf(context.prefs().getBoolean(WhatsAppVaultPolicy.PREF_CONFIRMED, false)) }
    var lastScore by remember { mutableStateOf<VaultGestureTrace.MatchScore?>(null) }
    var status by remember { mutableStateOf("Confirm your fingerprint or screen lock to continue.") }
    var practiceInput by remember { mutableStateOf<EditText?>(null) }
    var practiceToken by remember { mutableStateOf(0L) }

    fun stopPractice() {
        VaultPracticeSession.clear(practiceToken)
        practiceToken = 0L
        practiceMode = VaultPracticeSession.Mode.OFF
        lastScore = null
        practiceInput?.clearFocus()
        keyboard?.hide()
    }

    fun clearEnrollment(keepPassword: Boolean = false) {
        samples.forEach { it.fill(0f) }
        samples.clear()
        if (!keepPassword) password = ""
        reauthForSave = false
        stopPractice()
    }

    fun showPracticeKeyboard(target: EditText? = practiceInput) {
        val et = target ?: return
        et.requestFocus()
        et.post {
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm?.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun performSave(upgradeSmartKey: Boolean, onNeedReauth: () -> Unit) {
        val value = password
        val mode = instant
        val currentTolerance = tolerance
        val enrolledSamples = samples.map { it.copyOf() }
        busy = true
        scope.launch {
            var needReauth = false
            var errorHint: String? = null
            val ok = try {
                withContext(Dispatchers.IO) {
                    VaultGestureStore.save(
                        context = context,
                        samples = enrolledSamples,
                        password = value,
                        instant = mode,
                        tolerance = currentTolerance,
                        upgradeSmartKeyOnAuthError = upgradeSmartKey,
                    )
                }
                true
            } catch (e: Exception) {
                if (e.javaClass.name.contains("UserNotAuthenticated")) {
                    needReauth = true
                    errorHint = "Confirm your fingerprint or screen lock once more to finish saving. Your code and 3 samples are kept."
                } else {
                    errorHint = when {
                        e is IllegalArgumentException ->
                            "Check password length and screen lock state, then try again."
                        e.javaClass.name.contains("KeyStore") || e.javaClass.name.contains("KeyPermanentlyInvalidated") ->
                            "Android Keystore rejected the key. Lock/unlock your phone and try again."
                        else -> "Could not save. Your code and samples are kept — try again."
                    }
                }
                false
            } finally {
                enrolledSamples.forEach { it.fill(0f) }
                busy = false
            }

            configured = VaultGestureStore.configured(context)
            failureCount = VaultGestureStore.failureCount(context)
            scoped = context.prefs().getBoolean(WhatsAppVaultPolicy.PREF_CONFIRMED, false)
            if (ok) {
                clearEnrollment(keepPassword = false)
                status = "Saved encrypted (${currentTolerance.label}). Use Test saved gesture to try both hands, or open WhatsApp Search."
            } else if (needReauth) {
                status = errorHint ?: "Confirm your screen lock to finish saving."
                onNeedReauth()
            } else {
                // Keep code and samples so the user never has to start over.
                status = errorHint ?: "Could not save. Your code and samples are kept."
            }
        }
    }

    fun authenticate(forSaveRetry: Boolean = false) {
        val kg = context.getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT < 30 || kg == null || !kg.isDeviceSecure || activity == null) {
            status = "Android 11 or later with a secure screen lock is required."
            return
        }
        // Ensure Smart-mode key exists before prompting so the new auth timestamp covers it.
        if (!forSaveRetry) {
            VaultGestureStore.ensureSmartKeyIfMissing(context)
        }
        authCancel?.cancel()
        val signal = CancellationSignal()
        authCancel = signal
        pendingAuth = true
        reauthForSave = forSaveRetry
        try {
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(if (forSaveRetry) "Finish saving secret code" else "WhatsApp Secret Code vault")
                .setSubtitle(
                    if (forSaveRetry) "Confirm once to encrypt your code and pattern"
                    else "Confirm your fingerprint or screen lock"
                )
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build()
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        pendingAuth = false
                        authCancel = null
                        val unlocked = VaultGestureStore.isDeviceUnlocked(context)
                        if (!unlocked) {
                            authorized = false
                            reauthForSave = false
                            status = "Device appears locked. Unlock and try again."
                            return
                        }
                        authorized = runCatching { VaultGestureStore.resetFailures(context) }.isSuccess
                        if (!authorized) {
                            reauthForSave = false
                            status = "Could not unlock vault."
                            return
                        }
                        failureCount = VaultGestureStore.failureCount(context)
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching { VaultGestureStore.prepareSettingsVerifier(context.applicationContext) }
                            }
                        }
                        if (forSaveRetry && samples.size == VaultGestureTrace.ENROLLMENT_SAMPLES && password.length in 4..512) {
                            reauthForSave = false
                            performSave(upgradeSmartKey = true, onNeedReauth = {
                                status = "Android Keystore still needs a fresh screen lock confirmation. Try Instant mode or re-authenticate."
                            })
                        } else {
                            reauthForSave = false
                            status = if (configured) {
                                "Vault unlocked. Your saved code stays hidden."
                            } else {
                                "Enter a secret code and enroll your pattern on the real keyboard."
                            }
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        pendingAuth = false
                        authCancel = null
                        if (!forSaveRetry) {
                            authorized = false
                            status = if (errString.isNotBlank()) "Authentication cancelled: $errString"
                            else "Authentication cancelled or unavailable."
                        } else {
                            reauthForSave = false
                            status = "Save paused — your code and 3 samples are kept. Tap Save again when ready."
                        }
                    }
                },
            )
        } catch (_: Exception) {
            pendingAuth = false
            authCancel = null
            reauthForSave = false
            status = "Unable to start system authentication."
        }
    }

    fun handleTrace(sample: FloatArray) {
        if (busy || !authorized) return
        when (practiceMode) {
            VaultPracticeSession.Mode.ENROLL -> {
                if (samples.size >= VaultGestureTrace.ENROLLMENT_SAMPLES) return
                val mismatch = samples.any { !VaultGestureTrace.matchesAligned(it, sample, tolerance) }
                if (mismatch) {
                    status = "That stroke differs from your saved samples (${tolerance.label}). Try again; accepted samples are kept."
                    return
                }
                samples.add(sample.copyOf())
                status = "Accepted ${samples.size}/3 (${tolerance.label}). Repeat at a comfortable speed."
                if (samples.size == VaultGestureTrace.ENROLLMENT_SAMPLES) {
                    val avg = VaultGestureTrace.average(samples, tolerance)
                    if (avg == null) {
                        samples.last().fill(0f)
                        samples.removeAt(samples.lastIndex)
                        status = "Samples were too different from each other. Redraw the 3rd sample at a similar angle."
                    } else {
                        avg.fill(0f)
                        performSave(upgradeSmartKey = true, onNeedReauth = { authenticate(forSaveRetry = true) })
                    }
                }
            }
            VaultPracticeSession.Mode.TEST -> {
                val copy = sample.copyOf()
                val activeTol = tolerance
                scope.launch {
                    val (score, matchStatus) = try {
                        withContext(Dispatchers.IO) {
                            VaultGestureStore.testAgainstSaved(context, copy, activeTol)
                        }
                    } finally {
                        copy.fill(0f)
                    }
                    lastScore = score
                    status = when (matchStatus) {
                        VaultGestureStore.LastMatchStatus.OK -> {
                            val pct = score?.closenessPercent ?: 100
                            val angle = score?.bestAngleDeg ?: 0
                            val angleNote = if (angle != 0) " · tilt ${angle}°" else ""
                            "Matched! ($pct% · ${activeTol.label}$angleNote)"
                        }
                        VaultGestureStore.LastMatchStatus.NO_MATCH -> {
                            val pct = score?.closenessPercent ?: 0
                            val hint = when (score?.issue) {
                                VaultGestureTrace.MatchIssue.ENDPOINTS -> "start/end slightly off"
                                VaultGestureTrace.MatchIssue.SHAPE -> "shape slightly off"
                                else -> "didn't match"
                            }
                            "Missed ($pct% · ${activeTol.label}) — $hint. Try adjusting tolerance or redraw."
                        }
                        VaultGestureStore.LastMatchStatus.AUTH_EXPIRED ->
                            "Smart-mode authentication expired. Tap Unlock to refresh."
                        else -> "Could not read saved pattern. Tap Unlock and try again."
                    }
                }
            }
            VaultPracticeSession.Mode.OFF -> Unit
        }
    }

    fun startPractice(mode: VaultPracticeSession.Mode) {
        focus.clearFocus()
        useMockPad = !isBrrBoardActiveIme(context)
        lastScore = null
        practiceMode = mode
        if (mode == VaultPracticeSession.Mode.ENROLL) {
            samples.forEach { it.fill(0f) }
            samples.clear()
            status = "Draw your pattern 3 times — start in the outlined Start here footer bar."
        } else if (mode == VaultPracticeSession.Mode.TEST) {
            status = "Test mode (${tolerance.label}): draw from the Start here footer bar. Nothing is typed."
        }
        val token = VaultPracticeSession.start(
            newMode = mode,
            onTrace = { trace -> handleTrace(trace) },
            onRejectedReason = { reason ->
                if (!busy && authorized) status = rejectMessage(reason)
            },
        )
        practiceToken = token
        if (!useMockPad) showPracticeKeyboard()
    }

    DisposableEffect(activity, owner) {
        val window = activity?.window
        val wasSecure = window != null && window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                VaultPracticeSession.clear()
                practiceToken = 0L
                practiceMode = VaultPracticeSession.Mode.OFF
                if (!pendingAuth) {
                    authorized = false
                    clearEnrollment()
                    confirmDelete = false
                    confirmClearPrivacy = false
                }
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            authCancel?.cancel()
            owner.lifecycle.removeObserver(observer)
            VaultPracticeSession.clear()
            clearEnrollment()
            if (!wasSecure) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    LaunchedEffect(Unit) { authenticate(forSaveRetry = false) }

    // Hidden masked EditText owned by com.mangoloads.board to summon the real brrBoard keyboard
    // while keeping practice input strictly isolated (no learning, no suggestions, no extract UI).
    if (authorized && practiceMode != VaultPracticeSession.Mode.OFF && !useMockPad) {
        AndroidView(
            factory = { ctx ->
                EditText(ctx).apply {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                    imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
                    isCursorVisible = false
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setTextColor(android.graphics.Color.TRANSPARENT)
                    practiceInput = this
                    showPracticeKeyboard(this)
                }
            },
            modifier = Modifier.size(1.dp).alpha(0f),
            update = { view ->
                practiceInput = view
            },
        )
    }

    SearchSettingsScreen(
        onClickBack = {
            stopPractice()
            onClickBack()
        },
        title = "WhatsApp Secret Code vault",
        settings = emptyList(),
        hideTopSearchBar = true,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live status banner (explains silent WhatsApp failures here without public toasts).
            val lastRuntime = VaultGestureStore.lastMatchStatus
            val alertText = when {
                failureCount >= VaultGestureStore.MAX_FAILURES ->
                    "Locked out after ${VaultGestureStore.MAX_FAILURES} missed gestures in WhatsApp. Unlock below to reset."
                lastRuntime == VaultGestureStore.LastMatchStatus.AUTH_EXPIRED ->
                    "Last WhatsApp gesture failed: Smart-mode 5-minute auth expired. Unlock to refresh."
                lastRuntime == VaultGestureStore.LastMatchStatus.NO_MATCH && authorized && practiceMode == VaultPracticeSession.Mode.OFF ->
                    "Last WhatsApp gesture didn't match. Use Test saved gesture below to tune tolerance."
                else -> null
            }
            if (alertText != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        alertText,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            Text(status, style = MaterialTheme.typography.bodyMedium)

            if (!authorized) {
                Button(
                    onClick = { authenticate(forSaveRetry = false) },
                    enabled = !pendingAuth && !busy,
                ) {
                    Text("Unlock with fingerprint or screen lock")
                }
            } else {
                // Tolerance band selector (takes effect immediately in Test mode and WhatsApp).
                Text("Gesture tolerance", style = MaterialTheme.typography.labelLarge)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VaultGestureTrace.Tolerance.entries.forEach { option ->
                        val selected = option == tolerance
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else Color.Transparent
                                )
                                .clickable(enabled = !busy) {
                                    tolerance = option
                                    VaultGestureStore.setTolerance(context, option)
                                    lastScore = null
                                    if (practiceMode == VaultPracticeSession.Mode.TEST) {
                                        status = "Tolerance set to ${option.label}. Draw on the keyboard to test."
                                    }
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                option.label,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Text(
                    when (tolerance) {
                        VaultGestureTrace.Tolerance.STRICT -> "Strict: tight shape & endpoint match (up to ±8° wrist tilt). Rejects mirrors/reversals."
                        VaultGestureTrace.Tolerance.BALANCED -> "Balanced (default): forgiving for left & right thumb draws (up to ±12° tilt). Rejects mirrors/reversals."
                        VaultGestureTrace.Tolerance.RELAXED -> "Relaxed: comfortable one-hand tolerance (up to ±16° tilt). Still rejects straight swipes, mirrors & reversals."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // Live closeness meter during Test mode.
                if (practiceMode == VaultPracticeSession.Mode.TEST) {
                    lastScore?.let { score ->
                        val barColor = if (score.matched) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            LinearProgressIndicator(
                                progress = { (score.closenessPercent / 100f).coerceIn(0f, 1f) },
                                color = barColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            )
                            Text(
                                if (score.matched) "Pass · ${score.closenessPercent}% match (${tolerance.label})"
                                else "Miss · ${score.closenessPercent}% match (need 70%+)",
                                style = MaterialTheme.typography.labelMedium,
                                color = barColor,
                            )
                        }
                    }
                }

                if (practiceMode == VaultPracticeSession.Mode.OFF) {
                    Text(
                        "Start in the free footer below space and draw across the keyboard without lifting. Only WhatsApp text fields receive your saved code, and it is never auto-sent.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (configured && !scoped) {
                        Text(
                            "Re-enroll your WhatsApp secret code to enable this app-only vault.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Only fields reporting Search to Android", Modifier.weight(1f))
                        SettingsSwitch(
                            checked = searchOnly,
                            onCheckedChange = { next ->
                                if (context.prefs().edit().putBoolean(WhatsAppVaultPolicy.PREF_SEARCH_ONLY, next).commit()) {
                                    searchOnly = next
                                }
                            },
                            enabled = !busy,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Instant gesture on unlocked phone")
                            Text(
                                if (instant) "No 5-minute re-auth prompt while unlocked"
                                else "Smart mode: requires fingerprint or screen lock within 5 min",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        SettingsSwitch(
                            checked = instant,
                            onCheckedChange = { instant = it },
                            enabled = !busy,
                        )
                    }

                    OutlinedTextField(
                        value = password,
                        onValueChange = { if (it.length <= 512) password = it },
                        label = { Text(if (configured) "New WhatsApp secret code (replace)" else "WhatsApp secret code") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        enabled = !busy,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { startPractice(VaultPracticeSession.Mode.ENROLL) },
                            enabled = password.length in 4..512 && !busy,
                        ) {
                            Text("Enroll on real keyboard")
                        }
                        if (configured) {
                            OutlinedButton(
                                onClick = { startPractice(VaultPracticeSession.Mode.TEST) },
                                enabled = !busy,
                            ) {
                                Text("Test saved gesture")
                            }
                        }
                    }

                    if (configured) {
                        OutlinedButton(onClick = { confirmDelete = true }, enabled = !busy) {
                            Text("Delete saved code and pattern")
                        }
                    }
                    if (rememberedFields) {
                        TextButton(onClick = { confirmClearPrivacy = true }, enabled = !busy) {
                            Text("Reset WhatsApp field privacy")
                        }
                    }
                } else {
                    // Active Enroll or Test mode.
                    val titleText = if (practiceMode == VaultPracticeSession.Mode.ENROLL) {
                        "Enroll on real keyboard · Sample ${samples.size}/3"
                    } else {
                        "Test saved gesture · ${tolerance.label}"
                    }
                    Text(titleText, style = MaterialTheme.typography.titleMedium)

                    if (!useMockPad) {
                        Text(
                            "Draw on your real brrBoard keyboard below — start inside the outlined Start here footer bar, sweep across keys, lift once. Nothing is typed or saved to history.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showPracticeKeyboard() },
                                enabled = !busy,
                            ) {
                                Text("Show keyboard")
                            }
                            TextButton(
                                onClick = {
                                    keyboard?.hide()
                                    useMockPad = true
                                },
                                enabled = !busy,
                            ) {
                                Text("Use practice box")
                            }
                        }
                    } else {
                        if (!isBrrBoardActiveIme(context)) {
                            Text(
                                "brrBoard isn't your active system keyboard right now. Using practice box fallback.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        val practiceInk = MaterialTheme.colorScheme.onSurface.toArgb()
                        val practiceAccent = MaterialTheme.colorScheme.primary.toArgb()
                        AndroidView(
                            factory = { VaultFooterGestureView(it).apply { setCaptureEnabled(true) } },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)),
                            update = { view ->
                                view.practiceInk = practiceInk
                                view.practiceAccent = practiceAccent
                                view.tolerance = tolerance
                                view.setCaptureEnabled(!busy)
                                view.onRejected = null
                                view.onRejectedReason = { reason ->
                                    if (!busy && authorized) status = rejectMessage(reason)
                                }
                                view.onTrace = { sample -> handleTrace(sample) }
                            },
                        )
                        if (isBrrBoardActiveIme(context)) {
                            TextButton(
                                onClick = {
                                    useMockPad = false
                                    showPracticeKeyboard()
                                },
                                enabled = !busy,
                            ) {
                                Text("Switch to real keyboard")
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (practiceMode == VaultPracticeSession.Mode.ENROLL) {
                            TextButton(
                                onClick = {
                                    samples.forEach { it.fill(0f) }
                                    samples.clear()
                                    status = "Samples reset. Draw your new pattern 3 times."
                                },
                                enabled = !busy,
                            ) {
                                Text("Reset samples")
                            }
                            if (samples.size == VaultGestureTrace.ENROLLMENT_SAMPLES && password.length in 4..512) {
                                Button(
                                    onClick = { performSave(upgradeSmartKey = true, onNeedReauth = { authenticate(forSaveRetry = true) }) },
                                    enabled = !busy,
                                ) {
                                    Text("Retry save")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                if (practiceMode == VaultPracticeSession.Mode.ENROLL) {
                                    clearEnrollment(keepPassword = true)
                                    status = "Enrollment paused. Your typed code is still ready."
                                } else {
                                    stopPractice()
                                    status = "Test mode closed."
                                }
                            },
                            enabled = !busy,
                        ) {
                            Text(if (practiceMode == VaultPracticeSession.Mode.ENROLL) "Cancel enrollment" else "Done testing")
                        }
                    }
                }
            }
        }
    }

    if (confirmClearPrivacy) AlertDialog(
        onDismissRequest = { confirmClearPrivacy = false },
        title = { Text("Reset WhatsApp field privacy?") },
        text = { Text("First remove the secret code from every WhatsApp field where you inserted it. Resetting allows predictions and learning again in previously protected fields.") },
        confirmButton = {
            TextButton(onClick = {
                confirmClearPrivacy = false
                if (authorized && WhatsAppVaultPolicy.clearRememberedFields(context.prefs())) {
                    rememberedFields = false
                    status = "Field privacy reset."
                }
            }) { Text("I removed the code; reset") }
        },
        dismissButton = { TextButton(onClick = { confirmClearPrivacy = false }) { Text("Cancel") } },
    )

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete saved credential?") },
        text = { Text("This removes the encrypted mapping and its vault keys.") },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                busy = true
                scope.launch {
                    val ok = runCatching { withContext(Dispatchers.IO) { VaultGestureStore.delete(context) } }.isSuccess
                    busy = false
                    configured = VaultGestureStore.configured(context)
                    failureCount = VaultGestureStore.failureCount(context)
                    status = if (ok) "Saved credential deleted." else "Could not complete deletion."
                }
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}
