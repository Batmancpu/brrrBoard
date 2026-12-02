// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.provider.MediaStore
import helium314.keyboard.latin.utils.JniUtils
import java.io.IOException
import android.content.SharedPreferences
import java.io.InputStream
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.result.ActivityResult
import androidx.compose.material3.Text
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.database.ClipboardPortableBackup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import helium314.keyboard.dictionarypack.DictionaryPackConstants
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.emoji.SupportedEmojis
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.FileUtils
import helium314.keyboard.latin.database.Database
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ExecutorUtils
import helium314.keyboard.latin.utils.LayoutUtilsCustom
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getActivity
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.protectedPrefs
import helium314.keyboard.settings.Setting
import helium314.keyboard.settings.SettingsActivity
import helium314.keyboard.settings.dialogs.ConfirmationDialog
import helium314.keyboard.settings.dialogs.SlideActionDialog
import helium314.keyboard.settings.dialogs.InfoDialog
import helium314.keyboard.settings.filePicker
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import androidx.core.content.edit
import helium314.keyboard.latin.checkVersionUpgrade
import helium314.keyboard.latin.transferOldPinnedClips

@Composable
fun BackupRestorePreference(setting: Setting) {
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var showRestoreSlide by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    var error: String? by rememberSaveable { mutableStateOf(null) }
    var includeClipboard by rememberSaveable { mutableStateOf(false) }
    val backupLauncher = backupLauncher(includeClipboard) { error = it }
    val restoreLauncher = restoreLauncher { error = it }
    Preference(name = setting.title, onClick = { includeClipboard = false; showDialog = true })
    if (showDialog) {
        ConfirmationDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.backup_restore_title)) },
            content = {
                Column {
                    Text(stringResource(R.string.backup_restore_message))
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Checkbox(includeClipboard,{ includeClipboard=it })
                        Text("Include clipboard text (unencrypted portable export)")
                    }
                    Text("Clipboard images and encrypted templates/rules are not exported. Restoring text merges clips and preserves local pins.")
                }
            },
            confirmButtonText = stringResource(R.string.button_backup),
            neutralButtonText = stringResource(R.string.button_restore),
            onNeutral = {
                showDialog = false
                showRestoreSlide = true
            },
            onConfirmed = {
                // Local Downloads export: no cloud picker, network or background upload.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    backupToLocalDownloads(ctx,includeClipboard) { error = it }
                } else {
                    val currentDate = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                        .format(Calendar.getInstance().time)
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .putExtra(Intent.EXTRA_TITLE, "brrBoard_backup_$currentDate.zip")
                        .setType("application/zip")
                    backupLauncher.launch(intent)
                }
            }
        )
    }
    if (showRestoreSlide) {
        SlideActionDialog(
            title = "Restore a keyboard backup?",
            explanation = "Importing a backup can replace your current keyboard preferences and learned data. Your current backup files are not deleted.",
            instruction = "slide to select backup",
            onDismiss = { showRestoreSlide = false },
            onConfirmed = {
                showRestoreSlide = false
                restoreLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip"))
            }
        )
    }
    if (error != null) {
        InfoDialog(
            if (error!!.startsWith("b"))
                stringResource(R.string.backup_error, error!!.drop(1))
            else stringResource(R.string.restore_error, error!!.drop(1))
        ) { error = null }
    }
}

@Composable
private fun backupLauncher(includeClipboard: Boolean,onError: (String) -> Unit): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    return filePicker { uri ->
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                writeBackupArchive(ctx, uri, includeClipboard)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(ctx, R.string.backup_saved_local, Toast.LENGTH_LONG).show()
                }
            } catch (t: Throwable) {
                Log.w("BackupRestorePreference", "Backup failed", t)
                Handler(Looper.getMainLooper()).post { onError("b" + t.message) }
            }
        }
    }
}

/**
 * Writes a brrBoard-only portable ZIP to Android's LOCAL Downloads provider.
 * Clipboard/database and learned words can be private, so the user keeps the
 * ZIP; brrBoard never transfers it to a server.
 */
@android.annotation.SuppressLint("NewApi")
private fun backupToLocalDownloads(ctx: Context, includeClipboard: Boolean, onError: (String) -> Unit) {
    ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
        val resolver = ctx.contentResolver
        var uri: Uri? = null
        try {
            val date = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)
                .format(Calendar.getInstance().time)
            val details = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "brrBoard_full_backup_$date.zip")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/brrBoard")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, details)
                ?: throw IOException("Could not create local Downloads backup")
            writeBackupArchive(ctx, uri, includeClipboard)
            val published = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, published, null, null)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(ctx, R.string.backup_saved_local, Toast.LENGTH_LONG).show()
            }
        } catch (t: Throwable) {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            Log.w("BackupRestorePreference", "Local backup failed", t)
            Handler(Looper.getMainLooper()).post { onError("b" + t.message) }
        }
    }
}

private fun writeBackupArchive(ctx: Context, uri: Uri, includeClipboard: Boolean) {
    val filesDir = ctx.filesDir ?: throw IOException("App data directory unavailable")
    val filesPath = filesDir.absolutePath + File.separator
    val files = filesDir.walkTopDown().filter { file ->
        val path = file.absolutePath.removePrefix(filesPath)
        file.isFile && backupFilePatterns.any { path.matches(it) }
    }.toList()
    val protectedDir = DeviceProtectedUtils.getFilesDir(ctx)
    val protectedPath = protectedDir.absolutePath + File.separator
    val protectedFiles = protectedDir.walkTopDown().filter { file ->
        val path = file.absolutePath.removePrefix(protectedPath)
        file.isFile && backupFilePatterns.any { path.matches(it) }
    }.toList()

    val output = ctx.contentResolver.openOutputStream(uri)
        ?: throw IOException("Could not open backup destination")
    ZipOutputStream(output.buffered()).use { zip ->
        for (file in files) {
            zip.putNextEntry(ZipEntry(file.absolutePath.removePrefix(filesPath)))
            file.inputStream().buffered().use { it.copyTo(zip, 8192) }
            zip.closeEntry()
        }
        for (file in protectedFiles) {
            zip.putNextEntry(ZipEntry("unprotected/" + file.absolutePath.removePrefix(protectedPath)))
            file.inputStream().buffered().use { it.copyTo(zip, 8192) }
            zip.closeEntry()
        }
        // Never copy live SQLite pages, WAL or device-bound ciphertext to an archive.
        if (includeClipboard) {
            val dao = checkNotNull(ClipboardDao.getInstance(ctx)) { "Clipboard unavailable" }
            val bytes = ClipboardPortableBackup.encode(dao.portableText())
            try {
                zip.putNextEntry(ZipEntry(ClipboardPortableBackup.ENTRY_NAME))
                zip.write(bytes)
                zip.closeEntry()
            } finally { bytes.fill(0) }
        }
        zip.putNextEntry(ZipEntry(PREFS_FILE_NAME))
        settingsToJsonStream(ctx.prefs().all, zip)
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(PROTECTED_PREFS_FILE_NAME))
        settingsToJsonStream(ctx.protectedPrefs().all, zip)
        zip.closeEntry()
    }
}

@Composable
private fun restoreLauncher(onError: (String) -> Unit): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val ctx = LocalContext.current
    return filePicker { uri ->
        val wait = CountDownLatch(1)
        val restoredDb = ctx.getDatabasePath(Database.NAME + "_restored")
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute {
            try {
                restoredDb.delete()
                var importedText: List<ClipboardPortableBackup.Entry>? = null
                val input = ctx.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open backup file")
                input.use { inputStream ->
                    ZipInputStream(inputStream).use { zip ->
                        var entry: ZipEntry? = zip.nextEntry
                        val filesDir = ctx.filesDir ?: return@execute
                        val deviceProtectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
                        filesDir.mkdirs()
                        deviceProtectedFilesDir.mkdirs()
                        LayoutUtilsCustom.onLayoutFileChanged()
                        Settings.getInstance().stopListener()
                        while (entry != null) {
                            if (entry.name.startsWith("unprotected${File.separator}")) {
                                val adjustedName = entry.name.substringAfter("unprotected${File.separator}")
                                if (backupFilePatterns.any { adjustedName.matches(it) }) {
                                    if (!restoreEntryToDir(zip, deviceProtectedFilesDir, adjustedName)) {
                                        Log.w("AdvancedScreen", "skipping unsafe backup entry $adjustedName")
                                    }
                                }
                            } else if (backupFilePatterns.any { entry.name.matches(it) }) {
                                if (!restoreEntryToDir(zip, filesDir, entry.name)) {
                                    Log.w("AdvancedScreen", "skipping unsafe backup entry ${entry.name}")
                                }
                            } else if (entry.name == ClipboardPortableBackup.ENTRY_NAME) {
                                check(importedText == null && !restoredDb.exists())
                                importedText = ClipboardPortableBackup.decode(zip)
                            } else if (entry.name == Database.NAME) {
                                check(importedText == null && !restoredDb.exists())
                                copyLegacyClipboardDatabase(zip, restoredDb)
                            } else if (entry.name == PREFS_FILE_NAME) {
                                val prefLines = String(zip.readBytes()).split("\n")
                                val prefs = ctx.prefs()
                                if (!readJsonLinesToSettings(prefLines, prefs))
                                    throw IOException("Invalid preference backup")
                            } else if (entry.name == PROTECTED_PREFS_FILE_NAME) {
                                val prefLines = String(zip.readBytes()).split("\n")
                                val protectedPrefs = ctx.protectedPrefs()
                                if (!readJsonLinesToSettings(prefLines, protectedPrefs))
                                    throw IOException("Invalid protected preferences")
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                }

                importedText?.let { checkNotNull(ClipboardDao.getInstance(ctx)).mergePortableText(it) }
                if (restoredDb.exists()) Database.copyFromDb(restoredDb, ctx)
                Looper.prepare()
                Toast.makeText(ctx, ctx.getString(R.string.backup_restored), Toast.LENGTH_LONG).show()
            } catch (t: Throwable) {
                onError("r" + t.message)
                Log.w("AdvancedScreen", "error during restore", t)
            } finally {
                restoredDb.delete()
                wait.countDown()
            }
        }
        wait.await()
        checkVersionUpgrade(ctx)
        transferOldPinnedClips(ctx)
        Settings.getInstance().startListener()
        SubtypeSettings.reloadEnabledSubtypes(ctx)
        val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
        ctx.getActivity()?.sendBroadcast(newDictBroadcast)
        LayoutUtilsCustom.onLayoutFileChanged()
        LayoutUtilsCustom.removeMissingLayouts(ctx)
        (ctx.getActivity() as? SettingsActivity)?.prefChanged()
        SupportedEmojis.load(ctx)
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }
}

@Suppress("UNCHECKED_CAST") // it is checked... but whatever (except string set, because can't check for that))
private fun settingsToJsonStream(settings: Map<String?, Any?>, out: OutputStream) {
    val portable = settings.filterKeys { it != null && !helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it) }
    val booleans = portable.filter { it.key is String && it.value is Boolean } as Map<String, Boolean>
    val ints = portable.filter { it.key is String && it.value is Int } as Map<String, Int>
    val longs = portable.filter { it.key is String && it.value is Long } as Map<String, Long>
    val floats = portable.filter { it.key is String && it.value is Float } as Map<String, Float>
    val strings = portable.filter { it.key is String && it.value is String } as Map<String, String>
    val stringSets = portable.filter { it.key is String && it.value is Set<*> } as Map<String, Set<String>>
    // now write
    out.write("boolean settings\n".toByteArray())
    out.write(Json.encodeToString(booleans).toByteArray())
    out.write("\nint settings\n".toByteArray())
    out.write(Json.encodeToString(ints).toByteArray())
    out.write("\nlong settings\n".toByteArray())
    out.write(Json.encodeToString(longs).toByteArray())
    out.write("\nfloat settings\n".toByteArray())
    out.write(Json.encodeToString(floats).toByteArray())
    out.write("\nstring settings\n".toByteArray())
    out.write(Json.encodeToString(strings).toByteArray())
    out.write("\nstring set settings\n".toByteArray())
    out.write(Json.encodeToString(stringSets).toByteArray())
}

private fun readJsonLinesToSettings(list: List<String>, prefs: SharedPreferences): Boolean {
    val i = list.iterator()
    val e = prefs.edit()
    try {
        while (i.hasNext()) {
            when (i.next()) {
                "boolean settings" -> Json.decodeFromString<Map<String, Boolean>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putBoolean(it.key, it.value) }
                "int settings" -> Json.decodeFromString<Map<String, Int>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putInt(it.key, it.value) }
                "long settings" -> Json.decodeFromString<Map<String, Long>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putLong(it.key, it.value) }
                "float settings" -> Json.decodeFromString<Map<String, Float>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putFloat(it.key, it.value) }
                "string settings" -> Json.decodeFromString<Map<String, String>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putString(it.key, it.value) }
                "string set settings" -> Json.decodeFromString<Map<String, Set<String>>>(i.next()).forEach { if (!helium314.keyboard.settings.SettingsDataBoundary.isNonPortable(it.key)) e.putStringSet(it.key, it.value) }
            }
        }
        e.apply()
        return true
    } catch (e: Exception) {
        return false
    }
}

private fun restoreEntryToDir(zip: ZipInputStream, baseDir: File, entryName: String): Boolean {
    val file = File(baseDir, entryName)
    val canonicalBase = baseDir.canonicalFile
    val canonicalTarget = file.canonicalFile
    if (canonicalTarget.path != canonicalBase.path
        && !canonicalTarget.path.startsWith(canonicalBase.path + File.separator)
    ) return false
    if (entryName == JniUtils.JNI_LIB_IMPORT_FILE_NAME ||
        entryName == JniUtils.JNI_LIB_IMPORT_FILE_NAME + ".recovery") {
        // A portable gesture library is executable native code. Keep the
        // imported module bounded and read-only, as the normal import flow does.
        val maximum = 8L * 1024 * 1024
        if (file.exists() && !file.delete()) throw IOException("Cannot replace gesture library")
        var copied = 0L
        FileOutputStream(file).use { out ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = zip.read(buffer)
                if (count < 0) break
                copied += count
                if (copied > maximum) throw IOException("Gesture library backup is too large")
                out.write(buffer, 0, count)
            }
        }
        if (!file.setReadOnly()) throw IOException("Cannot protect gesture library")
    } else {
        FileUtils.copyStreamToNewFile(zip, file)
    }
    return true
}

private const val PREFS_FILE_NAME = "preferences.json"
private const val PROTECTED_PREFS_FILE_NAME = "protected_preferences.json"

private val backupFilePatterns by lazy { listOf(
    "blacklists${File.separator}.*\\.txt".toRegex(),
    "layouts${File.separator}.*${LayoutUtilsCustom.CUSTOM_LAYOUT_PREFIX}+\\..{0,4}".toRegex(), // can't expect a period at the end, as this would break restoring older backups
    "dicts${File.separator}.*${File.separator}.*user\\.dict".toRegex(),
    "UserHistoryDictionary.*${File.separator}UserHistoryDictionary.*\\.(body|header)".toRegex(),
    "custom_background_image.*".toRegex(),
    "custom_font".toRegex(),
    "custom_emoji_font".toRegex(),
    "emoji_describe_custom\\.tsv".toRegex(),
    // Preserve the user's opted-in swipe/glide native module across package-ID
    // migration; the recorded protected checksum is also in this local ZIP.
    Regex(Regex.escape(JniUtils.JNI_LIB_IMPORT_FILE_NAME)),
    Regex(Regex.escape(JniUtils.JNI_LIB_IMPORT_FILE_NAME + ".recovery")),
) }

fun restoreSilently(ctx: Context, inputStream: InputStream): Boolean {
    val restoredDb = ctx.getDatabasePath(Database.NAME + "_restored")
    try {
        restoredDb.delete()
        var importedText: List<ClipboardPortableBackup.Entry>? = null
        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            val filesDir = ctx.filesDir ?: return false
            val deviceProtectedFilesDir = DeviceProtectedUtils.getFilesDir(ctx)
            filesDir.mkdirs()
            deviceProtectedFilesDir.mkdirs()
            filesDir.mkdirs()
            deviceProtectedFilesDir.mkdirs()
            LayoutUtilsCustom.onLayoutFileChanged()
            runCatching { Settings.getInstance().stopListener() }
            while (entry != null) {
                if (entry.name.startsWith("unprotected${File.separator}")) {
                    val adjustedName = entry.name.substringAfter("unprotected${File.separator}")
                    if (backupFilePatterns.any { adjustedName.matches(it) }) {
                        if (!restoreEntryToDir(zip, deviceProtectedFilesDir, adjustedName)) {
                            Log.w("BackupRestorePreference", "skipping unsafe backup entry $adjustedName")
                        }
                    }
                } else if (backupFilePatterns.any { entry.name.matches(it) }) {
                    if (!restoreEntryToDir(zip, filesDir, entry.name)) {
                        Log.w("BackupRestorePreference", "skipping unsafe backup entry ${entry.name}")
                    }
                } else if (entry.name == ClipboardPortableBackup.ENTRY_NAME) {
                    check(importedText == null && !restoredDb.exists())
                    importedText = ClipboardPortableBackup.decode(zip)
                } else if (entry.name == Database.NAME) {
                    check(importedText == null && !restoredDb.exists())
                    copyLegacyClipboardDatabase(zip, restoredDb)
                } else if (entry.name == PREFS_FILE_NAME) {
                    val prefLines = String(zip.readBytes()).split("\n")
                    val prefs = ctx.prefs()
                    if (!readJsonLinesToSettings(prefLines, prefs)) return false
                } else if (entry.name == PROTECTED_PREFS_FILE_NAME) {
                    val prefLines = String(zip.readBytes()).split("\n")
                    val protectedPrefs = ctx.protectedPrefs()
                    if (!readJsonLinesToSettings(prefLines, protectedPrefs)) return false
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        
        importedText?.let { checkNotNull(ClipboardDao.getInstance(ctx)).mergePortableText(it) }
        if (restoredDb.exists()) Database.copyFromDb(restoredDb, ctx)
        runCatching { transferOldPinnedClips(ctx) }
        runCatching { Settings.getInstance().startListener() }
        runCatching { SubtypeSettings.reloadEnabledSubtypes(ctx) }
        runCatching {
            val newDictBroadcast = Intent(DictionaryPackConstants.NEW_DICTIONARY_INTENT_ACTION)
            ctx.sendBroadcast(newDictBroadcast)
        }
        runCatching { LayoutUtilsCustom.onLayoutFileChanged() }
        runCatching { LayoutUtilsCustom.removeMissingLayouts(ctx) }
        runCatching { SupportedEmojis.load(ctx) }
        runCatching { KeyboardSwitcher.getInstance().setThemeNeedsReload() }
        return true
    } catch (t: Throwable) {
        Log.w("BackupRestorePreference", "error during silent restore (${t.javaClass.simpleName})")
        return false
    } finally { restoredDb.delete() }
}

private fun copyLegacyClipboardDatabase(input: InputStream,file: File) {
    file.parentFile?.mkdirs()
    file.outputStream().use { out ->
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= 64L*1024*1024) { "Clipboard backup too large" }
            out.write(buffer,0,n)
        }
    }
}
