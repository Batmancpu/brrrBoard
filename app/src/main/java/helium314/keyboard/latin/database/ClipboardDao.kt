// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import javax.crypto.SecretKey
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import helium314.keyboard.compat.isDeviceLocked
import helium314.keyboard.latin.ClipboardImageHistoryClip
import helium314.keyboard.latin.ClipboardHistoryEntry
import helium314.keyboard.latin.ClipboardTextCapacity
import helium314.keyboard.latin.ClipboardEntityExtractor
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.utils.prefs
import java.util.concurrent.atomic.AtomicLong
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import java.io.File

/*
 possible extension for later: allow non-text
 setting whether to allow it at all (because it could be slow with large files)
 separate retention time setting
 add mime type column
 add file name column
 add hash column (sha 256) for quick unique check (check full content on hash conflict)
 more sophisticated content loading: some getContent that reads the file, with cache
 async file reads and writes
 caches should be dropped on low memory
 */

/** Class providing cached access to the clipboard table */
// A screenshot worker and settings export can run concurrently with the IME.
 // Serialize mutations, including vault migration, before publishing cache changes.
class ClipboardDao private constructor(private val db: Database, context: Context) {
    interface Listener {
        fun onClipInserted(position: Int)
        fun onClipsRemoved(position: Int, count: Int)
        fun onClipMoved(oldPosition: Int, newPosition: Int)
    }

    @Volatile var listener: Listener? = null
    private val undoImages = LinkedHashMap<ClipboardHistoryEntry, Uri>()
    private val delayedImageDeletes = HashSet<String>()
    private var imageCaptures = 0
    private var imageAdmissionEpoch = 0L
    private val pendingImageDeletes = LinkedHashSet<Uri>()
    private val context = context.applicationContext

    // we clean up old clips when a new clip is added, but not too frequently
    private var lastClearOldClips = 0L

    private var vaultKey: SecretKey? = if (ClipboardTextVault.enabled(db.readableDatabase))
        ClipboardTextVault.key(context, false) else null
    private var payloadWritesBlocked = false

    // No history-wide plaintext list. HMAC is process-local, never stored on disk.
    // Existing rows are indexed without decrypting their payloads. Resolve the
    // process-local fingerprint and kind only when an operation needs them.
    private inner class IndexEntry(val id: Long,var timeStamp: Long,var isPinned: Boolean,
                                  private var kind: Boolean? = null,
                                  private var fingerprintBytes: ByteArray? = null): Comparable<IndexEntry> {
        private fun resolve() {
            if (kind != null && fingerprintBytes != null) return
            val text = readPayload(id)
            kind = ClipboardImageHistoryClip.hasImageHistoryPrefix(text)
            fingerprintBytes = fingerprint(text)
        }
        val image: Boolean get() { resolve(); return requireNotNull(kind) }
        val digest: ByteArray get() { resolve(); return requireNotNull(fingerprintBytes) }
        override fun compareTo(other: IndexEntry): Int {
            val pin=other.isPinned.compareTo(isPinned)
            if(pin==0) return other.timeStamp.compareTo(timeStamp)
            return if(Settings.getValues()?.mClipboardHistoryPinnedFirst==false) -pin else pin
        }
        fun copyEntry()=IndexEntry(id,timeStamp,isPinned,kind,fingerprintBytes)
    }
    private val digestKey=SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) },"HmacSHA256")
    private fun fingerprint(text: String): ByteArray {
        val bytes=text.toByteArray(Charsets.UTF_8)
        return try { Mac.getInstance("HmacSHA256").apply { init(digestKey) }.doFinal(bytes) }
        finally { bytes.fill(0) }
    }
    private fun index(id: Long,stamp: Long,pinned: Boolean,text: String)=
        IndexEntry(id,stamp,pinned,ClipboardImageHistoryClip.hasImageHistoryPrefix(text),fingerprint(text))
    private val payloadCache=ClipboardPayloadCache(SystemClock::elapsedRealtime)
    private val expiryHandler=Handler(Looper.getMainLooper())
    private val expirePayloads: Runnable=Runnable { synchronized(this) { payloadCache.prune(); scheduleExpiry() } }
    private fun scheduleExpiry() {
        expiryHandler.removeCallbacks(expirePayloads)
        val deadline=payloadCache.expiry()
        if(deadline!=0L) expiryHandler.postDelayed(expirePayloads,(deadline-SystemClock.elapsedRealtime()).coerceAtLeast(1L))
    }
    @Synchronized fun clearDecryptedHistory() {
        expiryHandler.removeCallbacks(expirePayloads)
        payloadCache.clear()
    }
    private fun readPayload(id: Long): String {
        check(!isDeviceLocked(context))
        return ClipboardTextVault.readPayload(db.readableDatabase,id,vaultKey)
    }
    private fun materialize(e: IndexEntry): ClipboardHistoryEntry? {
        if(isDeviceLocked(context)) { clearDecryptedHistory(); return null }
        val text=payloadCache.get(e.id) ?: try { readPayload(e.id).also { payloadCache.put(e.id,it); scheduleExpiry() } }
            catch (_: Exception) {
                helium314.keyboard.latin.ClipboardIssueDiagnostics.record(
                    helium314.keyboard.latin.ClipboardIssueDiagnostics.Reason.PAYLOAD_READ_FAILED)
                clearDecryptedHistory(); return null
            }
        return ClipboardHistoryEntry(e.id,e.timeStamp,e.isPinned,text)
    }
    private fun same(e: IndexEntry,digest: ByteArray,text: String): Boolean =
        e.digest.contentEquals(digest) && readPayload(e.id)==text
    private val cache = mutableListOf<IndexEntry>().apply {
        check(!isDeviceLocked(context))
        db.readableDatabase.query(TABLE,arrayOf(COLUMN_ID,COLUMN_TIMESTAMP,COLUMN_PINNED),
            null,null,null,null,null).use {
            while(it.moveToNext()) {
                val id=it.getLong(0)
                add(IndexEntry(id,it.getLong(1),it.getInt(2)!=0))
            }
        }
        sort()
    }

    @Synchronized fun addClip(timestamp: Long, pinned: Boolean, text: String) {
        check(!isDeviceLocked(context))
        clearOldClips()
        val digest=fingerprint(text)
        val existingIndex = cache.indexOfFirst { same(it,digest,text) }
        if (existingIndex >= 0 && cache[existingIndex].timeStamp >= timestamp)
            return // nothing to do
        if (existingIndex >= 0) {
            updateTimestampAt(existingIndex, timestamp)
            return
        }
        insertNewEntry(timestamp, pinned, text)
    }

    enum class ReportSave { INSERTED, PROMOTED, UNCHANGED, BLOCKED, FAILED }

    /** Serialize admission with clear and verify the encrypted row before reporting success. */
    @Synchronized internal fun admitText(timestamp: Long, text: String, admission: Long,
        eligible: () -> Boolean): ReportSave {
        if (admission != reportAdmission.get() || isDeviceLocked(context) || !eligible() ||
            ClipboardEntityExtractor.excludeFromAutomaticHistory(text))
            return ReportSave.BLOCKED
        return try {
            val digest = fingerprint(text)
            val old = cache.firstOrNull { same(it, digest, text) }
            val oldTime = old?.timeStamp
            addClip(timestamp, false, text)
            val saved = cache.firstOrNull { same(it, digest, text) } ?: return ReportSave.FAILED
            if (readPayload(saved.id) != text) return ReportSave.FAILED
            when {
                oldTime == null -> ReportSave.INSERTED
                saved.timeStamp > oldTime -> ReportSave.PROMOTED
                else -> ReportSave.UNCHANGED
            }
        } catch (_: Exception) { ReportSave.FAILED }
    }

    /** Explicit Settings export only. A label on a system clip never authorizes this. */
    @Synchronized internal fun saveDiagnosticReport(
        text: String, timestamp: Long, admission: Long
    ): ReportSave {
        val prefs = context.prefs()
        if (admission != reportAdmission.get() || isDeviceLocked(context) ||
            !prefs.getBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, Defaults.PREF_ENABLE_CLIPBOARD_HISTORY) ||
            prefs.getBoolean(Settings.PREF_ALWAYS_INCOGNITO_MODE, Defaults.PREF_ALWAYS_INCOGNITO_MODE) ||
            ClipboardEntityExtractor.excludeFromAutomaticHistory(text)) return ReportSave.BLOCKED
        return try {
            val digest = fingerprint(text)
            val previous = cache.firstOrNull { same(it, digest, text) }
            val oldTime = previous?.timeStamp
            addClip(timestamp, false, text)
            val saved = cache.firstOrNull { same(it, digest, text) } ?: return ReportSave.FAILED
            if (readPayload(saved.id) != text) return ReportSave.FAILED
            when {
                oldTime == null -> ReportSave.INSERTED
                saved.timeStamp > oldTime -> ReportSave.PROMOTED
                else -> ReportSave.UNCHANGED
            }
        } catch (_: Exception) { ReportSave.FAILED }
    }

    /** Provider reads are off the DAO lock. Cleanup is deferred until all
     * in-flight file-to-row admissions have completed. Clearing history
     * invalidates older captures so they cannot repopulate a cleared history. */
    fun storeImage(timestamp: Long, mime: String, label: String,
                   eligible: () -> Boolean, cacheImage: () -> Uri?): Uri? {
        val admission = synchronized(this) {
            if (!eligible() || isDeviceLocked(context)) return null
            imageCaptures++
            imageAdmissionEpoch
        }
        var uri: Uri? = null
        try {
            val stored = cacheImage() ?: return null
            uri = stored
            return synchronized(this) {
                if (!eligible() || isDeviceLocked(context) || imageAdmissionEpoch != admission) {
                    pendingImageDeletes.add(stored)
                    return@synchronized null
                }
                val existing = cache.indexOfFirst { e ->
                    e.image && ClipboardImageHistoryClip.decode(readPayload(e.id))?.uri == stored
                }
                if (existing >= 0) {
                    if (timestamp > cache[existing].timeStamp) updateTimestampAt(existing,timestamp)
                } else addClip(timestamp,false,ClipboardImageHistoryClip.encode(stored,mime,label))
                stored
            }
        } catch (e: Exception) {
            synchronized(this) { uri?.let(pendingImageDeletes::add) }
            throw e
        } finally {
            synchronized(this) {
                imageCaptures--
                if (imageCaptures == 0 && pendingImageDeletes.isNotEmpty() && !isDeviceLocked(context)) {
                    val pending = pendingImageDeletes.toList()
                    pendingImageDeletes.clear()
                    deleteCachedImageFiles(pending)
                }
            }
        }
    }

    private fun dispatchListener(action: (Listener) -> Unit) {
        val target = listener ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) action(target)
        else expiryHandler.post { if (listener === target) action(target) }
    }

    private fun insertNewEntry(timestamp: Long, pinned: Boolean, text: String) {
        val cv = ContentValues(3)
        cv.put(COLUMN_TIMESTAMP, timestamp)
        cv.put(COLUMN_PINNED, pinned)
        val rowId = insertPayload(db.writableDatabase,cv,text,null)

        val entry = index(rowId, timestamp, pinned, text)
        cache.add(entry)
        cache.sort()
        dispatchListener { target ->
            val position = synchronized(this) { cache.indexOf(entry) }
            if (position >= 0) target.onClipInserted(position)
        }
    }

    private fun insertPayload(database: SQLiteDatabase, values: ContentValues,
                              text: String, fixedId: Long?): Long {
        check(!payloadWritesBlocked) { "Clipboard vault state unavailable" }
        val key = vaultKey
        if (key == null) {
            values.put(COLUMN_TEXT,text)
            return database.insertOrThrow(TABLE,null,values)
        }
        if (fixedId != null) {
            values.put(COLUMN_TEXT,ClipboardTextVault.seal(key,fixedId,text))
            return database.insertOrThrow(TABLE,null,values)
        }
        // No plaintext enters a journal, even temporarily: allocate the id with
        // a null payload in the same transaction, then write authenticated bytes.
        val ownsTransaction = !database.inTransaction()
        if (ownsTransaction) database.beginTransaction()
        try {
            values.putNull(COLUMN_TEXT)
            val id = database.insertOrThrow(TABLE,null,values)
            val sealed = ContentValues().apply { put(COLUMN_TEXT,ClipboardTextVault.seal(key,id,text)) }
            check(database.update(TABLE,sealed,"$COLUMN_ID = ?",arrayOf(id.toString())) == 1)
            if (ownsTransaction) database.setTransactionSuccessful()
            return id
        } finally { if (ownsTransaction) database.endTransaction() }
    }

    /** Opt-in, irreversible per database. On any pre-commit failure the old rows remain intact. */
    @Synchronized fun enableTextVault(): ClipboardTextVault.Status {
        clearDecryptedHistory()
        val database = db.writableDatabase
        if (vaultKey == null) {
            val key = ClipboardTextVault.key(context,true)
            try {
                ClipboardTextVault.migrate(database,key)
                vaultKey = key
            } catch (failure: Exception) {
                // A commit can report a late I/O error. Recheck the durable mode,
                // never resume plaintext writes if it cannot be established.
                val mode = runCatching { ClipboardTextVault.status(database) }.getOrNull()
                if (mode == null) payloadWritesBlocked = true
                else if (mode != ClipboardTextVault.Status.OFF) vaultKey = key
                throw failure
            }
        }
        payloadWritesBlocked = false
        ClipboardTextVault.finishCleanup(database)
        return ClipboardTextVault.status(database)
    }

    @Synchronized fun textVaultStatus(): ClipboardTextVault.Status =
        ClipboardTextVault.status(db.readableDatabase)

    @Synchronized fun portableText(): List<ClipboardPortableBackup.Entry> {
        check(!helium314.keyboard.compat.isDeviceLocked(context))
        val result=ArrayList<ClipboardPortableBackup.Entry>()
        var chars=0L
        for(e in cache) if(!e.image) {
            val text=readPayload(e.id)
            val size = ClipboardTextCapacity.encodedSize(text, ClipboardTextCapacity.MAX_LEGACY_BYTES)
            require(size >= 0) { "Clipboard entry exceeds export limit" }
            chars+=size
            require(result.size<10_000 && chars<=8*1024*1024) { "Clipboard export exceeds limit" }
            result.add(ClipboardPortableBackup.Entry(e.timeStamp,e.isPinned,text))
        }
        return result
    }

    /** Validate the entire import, then merge without destroying existing clips or pins. */
    @Synchronized fun mergePortableText(entries: List<ClipboardPortableBackup.Entry>) {
        require(ClipboardPortableBackup.valid(entries))
        check(!helium314.keyboard.compat.isDeviceLocked(context))
        check(listener == null) { "Close clipboard before restoring history" }
        val database = db.writableDatabase
        val original = cache.toList()
        val next = original.map { it.copyEntry() }.toMutableList()
        database.beginTransaction()
        try {
            for (item in entries) {
                val digest=fingerprint(item.text)
                val existing = next.firstOrNull { same(it,digest,item.text) }
                if (existing != null) {
                    val stamp = maxOf(existing.timeStamp,item.timestamp)
                    val pin = existing.isPinned || item.pinned
                    if (stamp != existing.timeStamp || pin != existing.isPinned) {
                        val cv = ContentValues().apply { put(COLUMN_TIMESTAMP,stamp); put(COLUMN_PINNED,pin) }
                        check(database.update(TABLE,cv,"$COLUMN_ID = ?",arrayOf(existing.id.toString())) == 1)
                        existing.timeStamp = stamp; existing.isPinned = pin
                    }
                } else {
                    val cv = ContentValues().apply { put(COLUMN_TIMESTAMP,item.timestamp); put(COLUMN_PINNED,item.pinned) }
                    val id = insertPayload(database,cv,item.text,null)
                    next.add(index(id,item.timestamp,item.pinned,item.text))
                }
            }
            database.setTransactionSuccessful()
        } finally { database.endTransaction() }
        clearDecryptedHistory(); cache.clear(); cache.addAll(next); cache.sort()
        // Restore normally restarts the settings/IME. Refuse to mutate an active
        // RecyclerView through background callbacks; settings callers must hide it.
    }

    private fun updateTimestampAt(index: Int, timestamp: Long) {
        val entry = cache[index]
        val cv = ContentValues(1).apply { put(COLUMN_TIMESTAMP,timestamp) }
        check(db.writableDatabase.update(TABLE,cv,"$COLUMN_ID = ${entry.id}",null) == 1)
        entry.timeStamp = timestamp
        cache.sort()
        dispatchListener { target ->
            val position = synchronized(this) { cache.indexOf(entry) }
            if (position >= 0) target.onClipMoved(index, position)
        }
    }

    @Synchronized fun isPinned(index: Int) = cache.getOrNull(index)?.isPinned ?: true

    @Synchronized fun getAt(index: Int) = cache.getOrNull(index)?.let { materialize(it) }

    @Synchronized fun get(id: Long) = cache.firstOrNull { it.id == id }?.let { materialize(it) }

    /** Short-lived references for deliberate recent-paste ordering. No payload is retained. */
    internal data class RecentTextReference(val id: Long, val timestamp: Long, val token: Any)

    @Synchronized internal fun previousRecentText(
        primary: String, timestamp: Long, now: Long
    ): RecentTextReference? {
        val digest = fingerprint(primary)
        val current = cache.firstOrNull { !it.image && it.timeStamp == timestamp && same(it, digest, primary) }
            ?: return null
        val previous = cache.asSequence()
            .filter { !it.image && !it.isPinned && it !== current &&
                it.timeStamp in (now - 180_000L)..timestamp &&
                (it.timeStamp < timestamp || it.id < current.id) }
            .sortedWith(compareByDescending<IndexEntry> { it.timeStamp }.thenByDescending { it.id })
            .take(16)
            .firstOrNull { entry ->
                runCatching {
                    val text = readPayload(entry.id)
                    text != primary && !ClipboardEntityExtractor.excludeFromAutomaticHistory(text)
                }.getOrDefault(false)
            } ?: return null
        return RecentTextReference(previous.id, previous.timeStamp, previous)
    }

    @Synchronized internal fun readRecentText(reference: RecentTextReference): String? {
        val entry = cache.firstOrNull {
            it === reference.token && it.id == reference.id && it.timeStamp == reference.timestamp &&
                !it.image && !it.isPinned
        } ?: return null
        if (isDeviceLocked(context)) return null
        return runCatching { readPayload(entry.id) }
            .getOrNull()?.takeUnless { ClipboardEntityExtractor.excludeFromAutomaticHistory(it) }
    }

    /** Object identity changes when a deleted row id is reused. No payload or digest is exposed. */
    @Synchronized internal fun snippetSourceToken(id: Long): Any? =
        cache.firstOrNull { it.id == id && it.isPinned && !it.image }

    @Synchronized internal fun readSnippetSource(id: Long, token: Any): ClipboardHistoryEntry? =
        cache.firstOrNull { it === token && it.id == id && it.isPinned && !it.image }?.let { materialize(it) }

    data class BrowseEntry(val id: Long, val isPinned: Boolean)

    /** Stable metadata snapshot for the first clipboard frame. */
    @Synchronized fun browseIndex(): List<BrowseEntry> =
        cache.map { BrowseEntry(it.id, it.isPinned) }

    @Synchronized fun count() = cache.size

    /** Browse section geometry needs only cached pin metadata, not plaintext. */
    @Synchronized fun pinnedAt(index: Int): Boolean? = cache.getOrNull(index)?.isPinned

    /** Scan one decrypted row at a time; return only IDs, never a plaintext results list. */
    @Synchronized fun searchIds(query: String): List<Long> {
        val q=query.trim()
        if(q.isEmpty() || isDeviceLocked(context)) return emptyList()
        return cache.asSequence().filter { !it.image && runCatching { readPayload(it.id).contains(q,ignoreCase=true) }.getOrDefault(false) }
            .sortedWith(compareByDescending<IndexEntry> { it.timeStamp }.thenByDescending { it.id })
            .map { it.id }.toList()
    }
    @Synchronized fun hasUnpinned() = cache.any { !it.isPinned }

    @Synchronized fun sort() = cache.sort()

    @Synchronized fun togglePinned(id: Long) {
        val entry = cache.firstOrNull { it.id == id } ?: return
        setPinned(id, !entry.isPinned)
    }

    /** Idempotent pin operation: a repeated save must never unpin a source. */
    @Synchronized fun setPinned(id: Long, pinned: Boolean): Boolean {
        val entry = cache.firstOrNull { it.id == id } ?: return false
        if (entry.isPinned == pinned) return true
        val timestamp = System.currentTimeMillis()
        val cv = ContentValues(2).apply { put(COLUMN_PINNED,pinned); put(COLUMN_TIMESTAMP,timestamp) }
        check(db.writableDatabase.update(TABLE,cv,"$COLUMN_ID = ${entry.id}",null) == 1)
        entry.isPinned = pinned
        entry.timeStamp = timestamp
        if (listener != null) {
            val oldPos = cache.indexOf(entry)
            cache.sort()
            val newPos = cache.indexOf(entry)
            listener?.onClipMoved(oldPos, newPos)
        } else {
            cache.sort()
        }
        return true
    }

    // RecyclerView initiates this, so we don't call listener (or we'll get an IndexOutOfRangeException from RecyclerView)
    /** Resolve stable ID under the same lock as deletion; never decrypt other rows. */
    @Synchronized fun deleteUnpinnedById(id: Long): Pair<Int,ClipboardHistoryEntry>? {
        val index = cache.indexOfFirst { it.id == id && !it.isPinned }
        if(index < 0) return null
        return deleteClipAt(index)?.let { index to it }
    }

    @Synchronized fun deleteClipAt(index: Int): ClipboardHistoryEntry? {
        val entry = cache.getOrNull(index) ?: return null
        val result=materialize(entry) ?: return null
        check(db.writableDatabase.delete(TABLE, "$COLUMN_ID = ${entry.id}", null) == 1)
        cache.remove(entry); payloadCache.remove(entry.id)
        ClipboardImageHistoryClip.decode(result.text)?.uri?.let { undoImages[result] = it }
        return result
    }

    @Synchronized fun restoreClip(entry: ClipboardHistoryEntry, targetIndex: Int): Int {
        val cv = ContentValues(4)
        cv.put(COLUMN_ID, entry.id)
        cv.put(COLUMN_TIMESTAMP, entry.timeStamp)
        cv.put(COLUMN_PINNED, entry.isPinned)
        // A restored swipe-delete id must not replace a different live record.
        if (cache.any { it.id == entry.id }) return -1
        insertPayload(db.writableDatabase,cv,entry.text,entry.id)
        undoImages.remove(entry)

        val insertIndex = targetIndex.coerceIn(0, cache.size)
        val indexed=index(entry.id,entry.timeStamp,entry.isPinned,entry.text)
        cache.add(insertIndex, indexed)
        cache.sort()
        return cache.indexOf(indexed)
    }

    /** UI explicitly closes a single undo receipt; shared retained rows remain authoritative. */
    @Synchronized fun finalizeDeletion(entry: ClipboardHistoryEntry) {
        val uri = undoImages.remove(entry) ?: return
        deleteCachedImageFiles(listOf(uri))
    }

    /** Only old, unreferenced, app-owned vault files. No collection while locked or
     * when retained row metadata cannot be authenticated. A grace period protects
     * crash-interrupted transactions, recipients and legacy upgrade recovery. */
    @Synchronized fun pruneOrphanImages() {
        if (isDeviceLocked(context) || listener != null || imageCaptures > 0) return
        val files = ClipboardImageVault.orphanCandidates(context,System.currentTimeMillis() - 24*60*60*1000L)
        if (files.isEmpty()) return
        val uris = files.mapNotNull { file -> runCatching {
            androidx.core.content.FileProvider.getUriForFile(context,"${context.packageName}.fileprovider",file)
        }.getOrNull() }
        deleteCachedImageFiles(uris)
    }

    @Synchronized fun clearOldClips(now: Boolean = false) {
        if (listener != null || isDeviceLocked(context))
            return // never clear when clipboard is visible or locked
        if (!now && lastClearOldClips > SystemClock.elapsedRealtime() - 5 * 1000)
            return

        lastClearOldClips = SystemClock.elapsedRealtime()
        val retentionTime = Settings.getValues()?.mClipboardHistoryRetentionTime ?: 121L
        if (retentionTime > 120) return
        val minTime = System.currentTimeMillis() - retentionTime * 60 * 1000L
        val entriesToRemove = cache.filter { it.timeStamp < minTime && !it.isPinned }
        if (entriesToRemove.isEmpty())
            return // nothing was removed
        val images=imageUris(entriesToRemove)
        db.writableDatabase.delete(TABLE, "$COLUMN_TIMESTAMP < $minTime AND $COLUMN_PINNED = 0", null)
        cache.removeAll(entriesToRemove.toSet()); clearDecryptedHistory()
        deleteCachedImageFiles(images)
    }

    @Synchronized fun clearNonPinned() {
        reportAdmission.incrementAndGet()
        imageAdmissionEpoch++
        val entriesToRemove = cache.filter { !it.isPinned }
        if (entriesToRemove.isEmpty())
            return // nothing to remove

        val images=imageUris(entriesToRemove)
        db.writableDatabase.delete(TABLE, "$COLUMN_PINNED = 0", null)
        clearDecryptedHistory()
        if (listener != null) {
            val indicesToRemove = mutableListOf<Int>()
            cache.forEachIndexed { idx, clip ->
                if (!clip.isPinned)
                    indicesToRemove.add(idx)
            }
            cache.removeAll(entriesToRemove.toSet())
            listener?.onClipsRemoved(indicesToRemove[0], indicesToRemove.size)
        } else {
            cache.removeAll(entriesToRemove.toSet())
        }
        deleteCachedImageFiles(images)
    }

    @Synchronized fun clear() {
        reportAdmission.incrementAndGet()
        imageAdmissionEpoch++
        if (count() == 0) return
        val entriesToRemove = cache.toList()
        val removedCount = entriesToRemove.size
        val images=imageUris(entriesToRemove)
        db.writableDatabase.delete(TABLE, null, null)
        clearDecryptedHistory(); cache.clear()
        listener?.onClipsRemoved(0, removedCount)
        deleteCachedImageFiles(images)
    }

    private fun imageUris(entries: Collection<IndexEntry>): List<Uri> =
        entries.filter { it.image }.mapNotNull { e ->
            runCatching { ClipboardImageHistoryClip.decode(readPayload(e.id))?.uri }.getOrNull()
        }

    private fun deleteCachedImageFiles(entries: Collection<Uri>) {
        if (entries.isEmpty()) return
        if (imageCaptures > 0 || isDeviceLocked(context)) {
            pendingImageDeletes.addAll(entries)
            return
        }
        // A retained row may reference the same canonical image via another label.
        // Fail closed if its metadata is unreadable rather than delete shared data.
        val retained = try {
            cache.filter { it.image }.map { e ->
                val uri = ClipboardImageHistoryClip.decode(readPayload(e.id))?.uri ?: return
                cachedImageFile(uri)?.canonicalPath ?: return
            }.toMutableSet().apply {
                undoImages.values.forEach { uri -> add(cachedImageFile(uri)?.canonicalPath ?: return) }
            }
        } catch (_: Exception) { return }
        entries.distinct().forEach { uri ->
            val file = cachedImageFile(uri) ?: return@forEach
            if (file.canonicalPath in retained) return@forEach
            val delay = ClipboardImageVault.recipientDelay(file)
            if (delay > 0L) {
                if (delayedImageDeletes.add(file.name)) expiryHandler.postDelayed({
                    synchronized(this) {
                        delayedImageDeletes.remove(file.name)
                        if (!isDeviceLocked(context)) deleteCachedImageFiles(listOf(uri))
                    }
                },delay+100L)
                return@forEach
            }
            if (ClipboardImageVault.hasStored(context,file) && !ClipboardImageVault.delete(context,file)) {
                Log.e(TAG, "can't delete cached clipboard image")
            }
            runCatching { context.revokeUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    private fun cachedImageFile(uri: Uri): File? {
        val clipboardDir = File(context.cacheDir, "clipboard")
        val file = when (uri.scheme) {
            "content" -> {
                if (uri.authority != "${context.packageName}.fileprovider") return null
                val segments = uri.pathSegments
                if (segments.size < 3 || segments[0] != "cache" || segments[1] != "clipboard") return null
                File(context.cacheDir, segments.drop(1).joinToString(File.separator))
            }
            "file" -> File(uri.path ?: return null)
            else -> return null
        }
        return try {
            val canonicalDir = clipboardDir.canonicalFile
            val canonicalFile = file.canonicalFile
            val dirPath = canonicalDir.path
            val filePath = canonicalFile.path
            if (filePath.startsWith("$dirPath${File.separator}")) canonicalFile else null
        } catch (e: Exception) {
            Log.e(TAG, "can't resolve cached clipboard image (${e.javaClass.simpleName})")
            null
        }
    }

    companion object {
        private val reportAdmission = AtomicLong()
        internal fun reportAdmissionToken(): Long = reportAdmission.get()
        private const val TAG = "ClipboardDao"

        private const val TABLE = "CLIPBOARD"
        // it's possible timestamp is not unique, so we use a separate ID
        // ID is generated and returned on insert, see https://sqlite.org/rowidtable.html
        private const val COLUMN_ID = "ID"
        private const val COLUMN_TIMESTAMP = "TIMESTAMP"
        private const val COLUMN_PINNED = "PINNED"
        private const val COLUMN_TEXT = "TEXT" // we could enforce unique text, but that's only necessary if we can drop the cache (later)
        const val CREATE_TABLE = """
            CREATE TABLE $TABLE (
                $COLUMN_ID INTEGER PRIMARY KEY,
                $COLUMN_TIMESTAMP INTEGER NOT NULL,
                $COLUMN_PINNED TINYINT NOT NULL,
                $COLUMN_TEXT TEXT
            )
        """

        private var instance: ClipboardDao? = null

        /** Returns the instance or creates a new one. Returns null if instance can't be created (e.g. no access to db due to device being locked) */
        @Synchronized fun getInstance(context: Context): ClipboardDao? {
            if (instance == null)
                try {
                    instance = ClipboardDao(Database.getInstance(context), context)
                } catch (e: Throwable) {
                    Log.e(TAG, "Clipboard storage unavailable (${e.javaClass.simpleName})")
                }
            return instance
        }
    }
}
