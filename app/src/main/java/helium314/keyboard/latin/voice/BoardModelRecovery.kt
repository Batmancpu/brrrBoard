// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.Context
import android.os.UserManager
import helium314.keyboard.latin.brain.FutoModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Local health only. Verification and provisioning never run on the input or UI thread. */
internal object BoardModelRecovery {
    enum class State { CHECKING, PREPARING, READY, MISSING, LOCKED, FAILED }
    data class Health(val state: State, val affected: List<String> = emptyList(), val percent: Int = 0)
    private val mutable = MutableStateFlow(Health(State.CHECKING))
    val health = mutable.asStateFlow()
    private val mutex = Mutex()
    private var checked = false
    @Volatile private var voiceRuntimeFailed = false
    @Volatile private var swipeDirectory: java.io.File? = null

    fun progress(percent: Int) {
        if (mutable.value.state == State.PREPARING)
            mutable.value = Health(State.PREPARING, percent = percent.coerceIn(0, 100))
    }

    fun voiceRuntimeFailure() {
        voiceRuntimeFailed = true
        mutable.value = Health(State.FAILED, listOf("Voice typing"))
    }

    fun voiceRuntimeSuccess() {
        voiceRuntimeFailed = false
        if (mutable.value.state == State.FAILED) mutable.value = Health(State.READY)
    }

    suspend fun check(context: Context, force: Boolean = false): Health = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val unlocked = app.getSystemService(UserManager::class.java)?.isUserUnlocked == true
            if (!unlocked) {
                checked = false
                return@withLock Health(State.LOCKED).also { mutable.value = it }
            }
            if (checked && !force &&
                VoiceModelInstaller.isInstalled(app) && swipeDirectory?.isDirectory == true)
                return@withLock mutable.value
            mutable.value = Health(State.CHECKING)
            if (force && voiceRuntimeFailed) VoiceModelChoice.retryFluid()
            FullApkModelImport.cleanup(app)
            val missing = mutableListOf<String>()
            val pack = FluidProVoiceModelManifest.pack
            val verified = runCatching { VoiceModelInstaller.verifyInstalled(app, pack) }.getOrDefault(false)
            val voiceReady = verified || runCatching {
                mutable.value = Health(State.PREPARING)
                VoiceModelInstaller.installBundledIfPresent(app, pack)
            }.getOrDefault(false)
            if (!voiceReady) {
                missing += "Voice typing"
                // Keep a verified historical recognizer available during migration.
                FluidProVoiceModelManifest.retiredPacks.forEach { old ->
                    runCatching { VoiceModelInstaller.verifyInstalled(app, old) }
                }
            }
            if (voiceReady) VoiceModelInstaller.resumeVerifiedRetirement(app)
            val swipeReady = runCatching { swipeDirectory = FutoModelStore.prepare(app); true }.getOrDefault(false)
            if (!swipeReady) missing += "Swipe typing"
            val result = if (missing.isNotEmpty()) Health(State.MISSING, missing)
                else if (voiceRuntimeFailed) Health(State.FAILED, listOf("Voice typing"))
                else Health(State.READY)
            checked = true
            mutable.value = result
            result
        }
    }

    /** The signed APK supplies the record; still constrain it to our public release route. */
    fun fullLink(context: Context): String? = runCatching {
        val record = context.assets.open("board-recovery.json").bufferedReader().use { JSONObject(it.readText()) }
        @Suppress("DEPRECATION")
        val version = requireNotNull(context.packageManager.getPackageInfo(context.packageName, 0).versionName)
        require(record.getInt("schema") == 1 && record.getString("application_id") == "com.mangoloads.board")
        require(version.matches(Regex("1\\.0\\.[0-9]+")))
        require(record.getInt("version_code").toString() == version.substringAfterLast('.'))
        require(record.getString("full_tag") == "v$version")
        val abi = if (android.os.Build.SUPPORTED_ABIS.firstOrNull() == "arm64-v8a") "arm64-v8a" else "universal"
        val name = record.getJSONObject("assets").getString(abi)
        require(name == "brrBoard_${abi}_${version}.apk")
        "https://github.com/Batmancpu/brrrBoard/releases/download/v$version/$name"
    }.getOrNull()
}
