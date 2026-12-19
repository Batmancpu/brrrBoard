// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.Context
import android.os.Build
import android.os.Process
import android.system.Os
import android.system.OsConstants
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.settings.Settings
import java.io.File

/** Content-free, user-triggered swipe health report and persistent import/load breadcrumbs. */
internal object SwipeDiagnostics {
    private const val PREF_IMPORT_STAGE = "swipe_diag_import_stage"
    private const val PREF_IMPORT_ERROR = "swipe_diag_import_error"
    private const val PREF_IMPORT_TRACE = "swipe_diag_import_trace"
    private const val PREF_IMPORT_CANDIDATE = "swipe_diag_import_candidate"
    private const val PREF_IMPORT_NATIVE = "swipe_diag_import_native"
    private const val PREF_IMPORT_ROLLBACK = "swipe_diag_import_rollback"
    private const val PREF_IMPORT_SHA = "swipe_diag_import_sha256"
    private const val PREF_NATIVE_USER = "swipe_diag_native_user"
    private const val PREF_NATIVE_GOOGLE = "swipe_diag_native_google"
    private const val PREF_DICTIONARY_STATE = "swipe_diag_dictionary_state"
    private const val PREF_DICTIONARY_ERROR = "swipe_diag_dictionary_error"
    private const val PREF_FUTO_STATE = "swipe_diag_futo_state"
    private const val PREF_FUTO_ERROR = "swipe_diag_futo_error"
    private const val PREF_FUTO_DECODE_ERROR = "swipe_diag_futo_decode_error"

    @Volatile private var processContext: Context? = null
    @Volatile private var futoSuccesses = 0L
    @Volatile private var futoEmpty = 0L
    @Volatile private var futoDecodeFailure = "none"

    fun beginImport(context: Context) {
        SwipeTestSession.event("import_selection_received", "")
        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
        runCatching {
            context.protectedPrefs().edit()
                .putString(PREF_IMPORT_STAGE, "selection received")
                .putString(PREF_IMPORT_TRACE, "selection received")
                .remove(PREF_IMPORT_ERROR)
                .remove(PREF_IMPORT_CANDIDATE)
                .remove(PREF_IMPORT_NATIVE)
                .remove(PREF_IMPORT_ROLLBACK)
                .remove(PREF_IMPORT_SHA)
                .apply()
        }
    }

    private fun trace(previous: String?, next: String): String =
        (previous.orEmpty().lineSequence().filter { it.isNotBlank() }.toList() + safe(next))
            .takeLast(32).joinToString("\n")

    fun recordImportStage(context: Context, stage: String) {
        SwipeTestSession.event("import_stage", stage)
        runCatching {
            val prefs = context.protectedPrefs()
            prefs.edit()
                .putString(PREF_IMPORT_STAGE, safe(stage))
                .putString(PREF_IMPORT_TRACE, trace(prefs.getString(PREF_IMPORT_TRACE, ""), stage))
                .apply()
        }
    }

    /** Snapshot the actual selected bytes before validation or cleanup, never their name/path. */
    fun recordImportCandidate(context: Context, library: File, checksum: String) {
        runCatching {
            val elf = ElfLoadAlignmentDiagnostics.inspect(library, Os.sysconf(OsConstants._SC_PAGESIZE))
            context.protectedPrefs().edit()
                .putString(PREF_IMPORT_CANDIDATE, "bytes=${library.length()} sha256=${checksum.ifBlank { "unavailable" }} " + elf.diagnosticLine())
                .apply()
        }
    }

    /** Associate the loader result with the imported checksum, not a later rollback. */
    @JvmStatic
    fun recordCandidateLoad(context: Context?, checksum: String?, error: Throwable?) {
        if (context == null || checksum.isNullOrBlank()) return
        runCatching {
            val prefs = context.protectedPrefs()
            if (prefs.getString(PREF_IMPORT_SHA, null) == checksum) {
                prefs.edit().putString(PREF_IMPORT_NATIVE,
                    if (error == null) "loaded" else "failed: " + failure(error)).apply()
            }
        }
    }

    @JvmStatic
    fun recordImportRollback(context: Context?, status: String) {
        if (context == null) return
        runCatching {
            context.protectedPrefs().edit().putString(PREF_IMPORT_ROLLBACK, safe(status)).apply()
        }
    }

    fun recordImportFailure(context: Context, error: Throwable) {
        SwipeTestSession.failure("import_failure", error)
        runCatching {
            val prefs = context.protectedPrefs()
            val prior = prefs.getString(PREF_IMPORT_STAGE, "unknown").orEmpty()
            prefs.edit()
                .putString(PREF_IMPORT_STAGE, "failed at " + safe(prior))
                .putString(PREF_IMPORT_TRACE, trace(prefs.getString(PREF_IMPORT_TRACE, ""), "failure: " + failure(error)))
                .putString(PREF_IMPORT_ERROR, failure(error))
                .apply()
        }
    }

    fun recordImportSuccess(context: Context, checksum: String) {
        SwipeTestSession.event("import_installed", "restart_available")
        if (SwipeTestSession.isRecording()) SwipeTestSession.flush()
        runCatching {
            val prefs = context.protectedPrefs()
            // Preserve installation evidence before an optional explicit restart.
            prefs.edit()
                .putString(PREF_IMPORT_STAGE, "installed; restart available")
                .putString(PREF_IMPORT_TRACE, trace(prefs.getString(PREF_IMPORT_TRACE, ""), "installed; restart available"))
                .putString(PREF_IMPORT_ERROR, "")
                .putString(PREF_IMPORT_SHA, checksum.take(64))
                .putString(PREF_IMPORT_NATIVE, "pending process restart")
                .commit()
        }
    }

    /** Called from JniUtils' static loader; no raw paths are retained. */
    @JvmStatic
    fun recordNativeLoad(context: Context?, source: String, error: Throwable?) {
        if (context == null) return
        SwipeTestSession.event("native_load_result", source + " " + (error?.javaClass?.simpleName ?: "loaded"))
        val key = if (source == "google_system") PREF_NATIVE_GOOGLE else PREF_NATIVE_USER
        val value = if (error == null) "loaded" else {
            val detail = failure(error)
            if (source == "user_library" && error is UnsatisfiedLinkError) {
                val pageSize = Os.sysconf(OsConstants._SC_PAGESIZE)
                val library = File(DeviceProtectedUtils.getFilesDir(context) ?: context.filesDir,
                    JniUtils.JNI_LIB_IMPORT_FILE_NAME)
                val elf = ElfLoadAlignmentDiagnostics.inspect(library, pageSize)
                val expectedBits = if (Process.is64Bit()) 64 else 32
                when {
                    elf.classBits != null && elf.classBits != expectedBits ->
                        "The imported library ELF class is ${elf.classBits}-bit but this app process is $expectedBits-bit. $detail"
                    pageSize >= 16_384L && elf.pageSizeCompatible == false ->
                        "The imported ELF PT_LOAD alignment is below the device's 16 KB page size; the native loader may reject it. $detail"
                    else -> detail
                }
            } else detail
        }
        runCatching { context.protectedPrefs().edit().putString(key, value).apply() }
    }

    @JvmStatic
    fun recordDictionaryState(context: Context, state: String, error: Throwable?) {
        SwipeTestSession.event("dictionary_state", state + " " + (error?.javaClass?.simpleName ?: ""))
        runCatching {
            // Exception class only: dictionary errors can contain filenames or user content.
            context.protectedPrefs().edit()
                .putString(PREF_DICTIONARY_STATE, safe(state))
                .putString(PREF_DICTIONARY_ERROR, error?.javaClass?.simpleName.orEmpty())
                .apply()
        }
    }

    fun recordFuto(context: Context, state: String, error: Throwable? = null) {
        processContext = context.applicationContext
        helium314.keyboard.latin.brain.SwipeEngineStatus.recordFutoState(state)
        SwipeTestSession.event("futo_state", state + " " + (error?.javaClass?.simpleName ?: ""))
        runCatching {
            context.applicationContext.protectedPrefs().edit()
                .putString(PREF_FUTO_STATE, safe(state))
                .putString(PREF_FUTO_ERROR, error?.let(::failure).orEmpty())
                .apply()
        }
    }

    fun recordFutoOutcome(hasCandidates: Boolean) {
        if (hasCandidates) futoSuccesses++ else futoEmpty++
        SwipeTestSession.keyboardEvent("futo_result", "has_candidates=$hasCandidates")
    }

    fun recordFutoDecodeFailure(error: Throwable) {
        SwipeTestSession.keyboardEvent("futo_decode_error", error.javaClass.simpleName)
        val detail = failure(error)
        futoDecodeFailure = detail
        runCatching {
            processContext?.protectedPrefs()?.edit()?.putString(PREF_FUTO_DECODE_ERROR, detail)?.apply()
        }
    }

    /** Allowlisted public export. Imported file hashes and exception messages stay local. */
    fun exportReport(context: Context): String = buildString {
        val prefs = context.protectedPrefs()
        val settings = context.prefs()
        appendLine("swipe_diagnostics_v1")
        appendLine("primary_abi=" + (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"))
        appendLine("gesture_enabled=" + settings.getBoolean(Settings.PREF_GESTURE_INPUT, true))
        appendLine("trail_enabled=" + settings.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, true))
        appendLine("selected_engine=" + if (settings.getBoolean(Settings.PREF_USE_GOOGLE_SWIPE_ENGINE, false)) "google" else "futo")
        appendLine("native_loaded=" + JniUtils.sHaveGestureLib)
        appendLine("native_core_loaded=" + JniUtils.sLoadedNativeCore)
        val file = File(DeviceProtectedUtils.getFilesDir(context) ?: context.filesDir, JniUtils.JNI_LIB_IMPORT_FILE_NAME)
        appendLine("import_present=" + file.isFile)
        appendLine("import_bytes=" + if (file.isFile) file.length() else 0)
        appendLine("import_checksum_recorded=" + !prefs.getString(PREF_IMPORT_SHA, null).isNullOrBlank())
        appendLine("import_error_recorded=" + !prefs.getString(PREF_IMPORT_ERROR, null).isNullOrBlank())
        appendLine("futo_error_recorded=" + !prefs.getString(PREF_FUTO_ERROR, null).isNullOrBlank())
        appendLine("futo_decode_error_recorded=" + !prefs.getString(PREF_FUTO_DECODE_ERROR, null).isNullOrBlank())
        appendLine("futo_decode_candidates=" + futoSuccesses + " futo_decode_empty=" + futoEmpty)
    }

    fun report(context: Context): String = buildString {
        // Initialize native loading before snapshotting active files: startup can restore a backup.
        val nativeLoaded = JniUtils.sHaveGestureLib
        val prefs = context.protectedPrefs()
        val deviceFiles = DeviceProtectedUtils.getFilesDir(context) ?: context.filesDir
        val library = File(deviceFiles, JniUtils.JNI_LIB_IMPORT_FILE_NAME)
        val recovery = File(library.absolutePath + ".recovery")
        val previous = File(library.absolutePath + ".previous")
        val actualChecksum = if (library.isFile) runCatching { ChecksumCalculator.checksum(library) }.getOrNull() else null
        val recoveryChecksum = if (recovery.isFile) runCatching { ChecksumCalculator.checksum(recovery) }.getOrNull() else null
        val previousChecksum = if (previous.isFile) runCatching { ChecksumCalculator.checksum(previous) }.getOrNull() else null
        val expectedChecksum = JniUtils.expectedDefaultChecksum()
        val activeChecksum = prefs.getString(Settings.PREF_LIBRARY_CHECKSUM, expectedChecksum).orEmpty()
        val appPrefs = context.prefs()
        val googleSelected = appPrefs.getBoolean(Settings.PREF_USE_GOOGLE_SWIPE_ENGINE, false)
        val gestureEnabled = appPrefs.getBoolean(Settings.PREF_GESTURE_INPUT, true)
        val trailEnabled = appPrefs.getBoolean(Settings.PREF_GESTURE_PREVIEW_TRAIL, true)

        appendLine("brrBoard swipe diagnostics v4")
        appendLine("app_version=" + BuildConfig.VERSION_NAME + " source_revision=" + BuildConfig.SOURCE_REVISION + " build_type=" + BuildConfig.BUILD_TYPE)
        appendLine("android_api=" + Build.VERSION.SDK_INT + " android_release=" + safe(Build.VERSION.RELEASE) + " manufacturer=" + safe(Build.MANUFACTURER) + " model=" + safe(Build.MODEL))
        appendLine("primary_abi=" + (Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown") + " supported_abis=" + Build.SUPPORTED_ABIS.joinToString(","))
        appendLine("process_bitness=" + (if (Process.is64Bit()) 64 else 32) +
            " device_page_bytes=" + Os.sysconf(OsConstants._SC_PAGESIZE))
        appendLine(ElfLoadAlignmentDiagnostics.inspect(library,
            Os.sysconf(OsConstants._SC_PAGESIZE)).diagnosticLine())
        appendLine("gesture_input_enabled=" + gestureEnabled + " trail_enabled=" + trailEnabled
            + " selected_engine=" + if (googleSelected) "google" else "futo")
        appendLine("runtime=" + PointerTracker.getGestureRuntimeDiagnostics())
        appendLine("google_compatible_decoder_loaded=" + nativeLoaded)
        appendLine("native_core_loaded=" + JniUtils.sLoadedNativeCore)
        appendLine("imported_library_present=" + library.isFile + " bytes=" + (if (library.isFile) library.length() else 0) + " sha256=" + (actualChecksum ?: "unavailable"))
        appendLine("abi_default_sha256=" + expectedChecksum + " active_approved_sha256=" + activeChecksum + " checksum_matches=" + (actualChecksum != null && actualChecksum == activeChecksum))
        appendLine("recovery_present=" + recovery.isFile + " recovery_sha256=" + (recoveryChecksum ?: "unavailable") + " previous_present=" + previous.isFile + " previous_sha256=" + (previousChecksum ?: "unavailable"))
        appendLine("last_import_stage=" + prefs.getString(PREF_IMPORT_STAGE, "not recorded"))
        appendLine("last_import_error=" + prefs.getString(PREF_IMPORT_ERROR, "").orEmpty().ifBlank { "none" })
        appendLine("last_import_sha256=" + prefs.getString(PREF_IMPORT_SHA, "not recorded"))
        appendLine("last_import_candidate=" + prefs.getString(PREF_IMPORT_CANDIDATE, "not extracted"))
        appendLine("last_import_native_result=" + prefs.getString(PREF_IMPORT_NATIVE, "not attempted"))
        appendLine("last_import_rollback=" + prefs.getString(PREF_IMPORT_ROLLBACK, "not attempted"))
        appendLine("last_import_trace=" + prefs.getString(PREF_IMPORT_TRACE, "not recorded").orEmpty().replace("\n", " -> "))
        appendLine("last_user_library_load=" + prefs.getString(PREF_NATIVE_USER, "not recorded"))
        appendLine("last_system_google_load=" + prefs.getString(PREF_NATIVE_GOOGLE, "not recorded"))
        appendLine("main_dictionary_state=" + prefs.getString(PREF_DICTIONARY_STATE, "not recorded"))
        val activeLocale = runCatching { helium314.keyboard.latin.RichInputMethodManager.getInstance().currentSubtypeLocale }.getOrNull()
        appendLine("dictionary_locale=" + when {
            helium314.keyboard.latin.dictionary.SwipeLexiconPolicy.isRomanHindi(activeLocale) -> "hi-Latn"
            activeLocale?.language == "en" -> activeLocale.toLanguageTag()
            else -> "other_or_unavailable"
        })
        appendLine("main_dictionary_error_class=" + prefs.getString(PREF_DICTIONARY_ERROR, "").orEmpty().ifBlank { "none" })
        appendLine("futo_runtime_state=" + prefs.getString(PREF_FUTO_STATE, "not recorded"))
        appendLine("futo_runtime_error=" + prefs.getString(PREF_FUTO_ERROR, "").orEmpty().ifBlank { "none" })
        appendLine("futo_decode_last_error=" + prefs.getString(PREF_FUTO_DECODE_ERROR, futoDecodeFailure).orEmpty().ifBlank { "none" } + " futo_decode_candidates=" + futoSuccesses + " futo_decode_empty=" + futoEmpty)
        appendLine(SwipeTestSession.report())
        appendLine("Report excludes typed text, document URIs, full file paths, and logcat.")
    }

    private fun failure(error: Throwable): String =
        (error.javaClass.simpleName + ": " + safe(error.message.orEmpty()).ifBlank { "no message" }).take(240)

    private fun safe(value: String): String = value
        .replace(Regex("(?i)(/data/[^\\s,;]+|/storage/[^\\s,;]+|content://[^\\s,;]+)"), "<redacted>")
        .replace(Regex("[\\r\\n\\t]+"), " ")
        .take(180)
}
