/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.data.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardDao
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardDatabase
import org.fcitx.fcitx5.android.data.clipboard.db.ClipboardEntry
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.utils.WeakHashSet
import org.fcitx.fcitx5.android.utils.appContext
import org.fcitx.fcitx5.android.utils.clipboardManager
import timber.log.Timber

object ClipboardManager : ClipboardManager.OnPrimaryClipChangedListener,
    CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default) {
    private lateinit var clbDb: ClipboardDatabase
    private lateinit var clbDao: ClipboardDao

    fun interface OnClipboardUpdateListener {
        fun onUpdate(entry: ClipboardEntry)
    }

    fun interface OnClipboardImageListener {
        fun onImage(uri: android.net.Uri, mime: String, timestamp: Long)
    }

    private val clipboardManager = appContext.clipboardManager

    private val mutex = Mutex()

    var itemCount: Int = 0
        private set

    @Volatile
    var lastImageUri: android.net.Uri? = null
        private set

    @Volatile
    var lastImageMime: String? = null
        private set

    @Volatile
    var lastImageTimestamp: Long = 0L
        private set

    private suspend fun updateItemCount() {
        itemCount = clbDao.itemCount()
    }

    private val onUpdateListeners = WeakHashSet<OnClipboardUpdateListener>()
    private val onImageListeners = WeakHashSet<OnClipboardImageListener>()

    var transformer: ((String) -> String)? = null

    // 界面在主线程增减，通知在后台线程发：不加锁会在遍历时出错闪退
    private val listenerLock = Any()

    fun addOnUpdateListener(listener: OnClipboardUpdateListener) {
        synchronized(listenerLock) { onUpdateListeners.add(listener) }
    }

    fun removeOnUpdateListener(listener: OnClipboardUpdateListener) {
        synchronized(listenerLock) { onUpdateListeners.remove(listener) }
    }

    fun addOnImageListener(listener: OnClipboardImageListener) {
        synchronized(listenerLock) { onImageListeners.add(listener) }
    }

    fun removeOnImageListener(listener: OnClipboardImageListener) {
        synchronized(listenerLock) { onImageListeners.remove(listener) }
    }

    /** SQLite 一条语句最多带 999 个参数：记录很多时分批处理 */
    private suspend fun inBatches(ids: IntArray, action: suspend (IntArray) -> Unit) {
        for (start in ids.indices step 500) action(ids.copyOfRange(start, minOf(start + 500, ids.size)))
    }

    fun copyPlainText(label: String, text: String) {
        runCatching {
            clipboardManager.setPrimaryClip(ClipData.newPlainText(label, text))
        }.onFailure { Timber.w(it, "copyPlainText failed") }
    }

    private val enabledPref = AppPrefs.getInstance().clipboard.clipboardListening

    @Keep
    private val enabledListener = ManagedPreference.OnChangeListener<Boolean> { _, value ->
        if (value) {
            clipboardManager.addPrimaryClipChangedListener(this)
        } else {
            clipboardManager.removePrimaryClipChangedListener(this)
        }
    }

    private val limitPref = AppPrefs.getInstance().clipboard.clipboardHistoryLimit

    @Keep
    private val limitListener = ManagedPreference.OnChangeListener<Int> { _, _ ->
        launch {
            mutex.withLock {
                removeOutdated()
                updateItemCount()
            }
        }
    }

    private val keepPref = AppPrefs.getInstance().clipboard.clipboardKeep

    @Keep
    private val keepListener = ManagedPreference.OnChangeListener<ClipboardKeep> { _, _ -> pruneExpired() }

    /** 按「剪贴板记录保留多久」清理过期的记录（已固定的不动）；打开键盘剪贴板时也会调用 */
    fun pruneExpired() {
        if (!::clbDao.isInitialized) return
        launch {
            mutex.withLock {
                runCatching {
                    removeOutdated()
                    updateItemCount()
                }.onFailure { Timber.w(it, "clipboard prune failed") }
            }
        }
    }

    var lastEntry: ClipboardEntry? = null

    private fun updateLastEntry(entry: ClipboardEntry) {
        lastEntry = entry
        synchronized(listenerLock) { onUpdateListeners.toList() }.forEach { it.onUpdate(entry) }
    }

    private fun clearLastEntry(predicate: (ClipboardEntry) -> Boolean) {
        val current = lastEntry ?: return
        if (predicate(current)) {
            lastEntry = null
        }
    }

    fun init(context: Context) {
        clbDb = Room
            .databaseBuilder(context, ClipboardDatabase::class.java, "clbdb")
            // allow wipe the database instead of crashing when downgrade
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()
        clbDao = clbDb.clipboardDao()
        enabledListener.onChange(enabledPref.key, enabledPref.getValue())
        enabledPref.registerOnChangeListener(enabledListener)
        limitListener.onChange(limitPref.key, limitPref.getValue())
        limitPref.registerOnChangeListener(limitListener)
        keepPref.registerOnChangeListener(keepListener)
        launch { updateItemCount() }
    }

    suspend fun get(id: Int) = clbDao.get(id)

    suspend fun haveUnpinned() = clbDao.haveUnpinned()

    fun allEntries() = clbDao.allEntries()

    fun recentEntries() = clbDao.recentEntries()

    fun pinnedEntries() = clbDao.pinnedEntries()

    suspend fun pin(id: Int) = clbDao.updatePinStatus(id, true)

    suspend fun unpin(id: Int) = clbDao.updatePinStatus(id, false)

    suspend fun updateText(id: Int, text: String) {
        lastEntry?.let {
            if (id == it.id) updateLastEntry(it.copy(text = text))
        }
        clbDao.updateText(id, text)
    }

    /** 彻底删掉内容为 [text] 的记录（令牌之类用完就不该留下的东西） */
    suspend fun forget(text: String) {
        val ids = listOfNotNull(clbDao.find(text, false), clbDao.find(text, true)).map { it.id }
        if (ids.isEmpty()) return
        clearLastEntry { it.id in ids }
        clbDao.markAsDeleted(*ids.toIntArray())
        clbDao.realDelete()
        updateItemCount()
    }

    suspend fun delete(id: Int) {
        clearLastEntry { it.id == id }
        clbDao.markAsDeleted(id)
        updateItemCount()
    }

    suspend fun deleteAll(skipPinned: Boolean = true): IntArray {
        clearLastEntry { !skipPinned || !it.pinned }
        val ids = if (skipPinned) {
            clbDao.findUnpinnedIds()
        } else {
            clbDao.findAllIds()
        }
        inBatches(ids) { clbDao.markAsDeleted(*it) }
        updateItemCount()
        return ids
    }

    suspend fun undoDelete(vararg ids: Int) {
        inBatches(ids) { clbDao.undoDelete(*it) }
        updateItemCount()
    }

    suspend fun realDelete() {
        clbDao.realDelete()
    }

    /** 恢复备份前关掉数据库，免得旧的日志文件写进换上来的那份。之后要重启应用 */
    fun closeForRestore() {
        clipboardManager.removePrimaryClipChangedListener(this)
        runCatching { clbDb.close() }.onFailure { Timber.w(it, "close clipboard db") }
    }

    suspend fun nukeTable() {
        withContext(coroutineContext) {
            lastEntry = null
            clbDb.clearAllTables()
            updateItemCount()
        }
    }

    private val processStartTime = System.currentTimeMillis()
    private var lastClipTimestamp = -1L

    /** 上面那一次是系统通知来的（true），还是弹键盘时自己补读的 */
    private var lastClipHeard = false
    private var lastClipHash = 0

    override fun onPrimaryClipChanged() {
        val clip = runCatching { clipboardManager.primaryClip }.getOrNull() ?: return
        handlePrimaryClip(clip, fromListener = true)
    }

    /**
     * 主动从系统剪贴板同步一次当前内容，避免在输入法尚未唤醒时漏记系统复制事件。
     */
    fun syncFromSystemClipboard() {
        if (!::clbDao.isInitialized || !enabledPref.getValue()) return
        val clip = runCatching { clipboardManager.primaryClip }.getOrNull() ?: return
        handlePrimaryClip(clip, fromListener = false)
    }

    private fun handlePrimaryClip(clip: ClipData, fromListener: Boolean) {
        /**
         * skip duplicate ClipData
         * https://developer.android.com/reference/android/content/ClipboardManager.OnPrimaryClipChangedListener#onPrimaryClipChanged()
         */
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val timestamp = clip.description.timestamp
            // 弹键盘时的补读可能抢在系统通知前面：补读过的，通知到了仍要处理一次，否则不会同步给别的设备
            if (timestamp == lastClipTimestamp && (lastClipHeard || !fromListener)) return
            lastClipHeard = fromListener
            lastClipTimestamp = timestamp
        } else {
            val timestamp = System.currentTimeMillis()
            val hash = clip.hashCode()
            if (timestamp - lastClipTimestamp < 100L && hash == lastClipHash) return
            lastClipTimestamp = timestamp
            lastClipHash = hash
        }
        launch {
            mutex.withLock {
                val entry = ClipboardEntry.fromClipData(clip, transformer, appContext)
                if (entry == null) {
                    val imageClip = extractReadableImage(clip)
                    if (imageClip != null) {
                        val (uri, mime) = imageClip
                        val ts = System.currentTimeMillis()
                        lastImageUri = uri
                        lastImageMime = mime
                        lastImageTimestamp = ts
                        if (fromListener || ts >= processStartTime - 60_000L) {
                            synchronized(listenerLock) { onImageListeners.toList() }.forEach { it.onImage(uri, mime, ts) }
                        }
                        if (fromListener) org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync.onLocalImage(uri, mime)
                    } else if (fromListener) {
                        // 不是文字也不是图片：可能是文件管理器复制的文件
                        org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync.onLocalFile(clip)
                    }
                    return@withLock
                }
                if (entry.text.isBlank()) return@withLock
                lastImageTimestamp = 0L
                // 剪贴板同步：本机真实的复制事件才发送（主动补读不算）
                if (fromListener) {
                    val first = clip.getItemAt(0)
                    // 文件管理器复制的文件：只有 content:// 链接、没有文字，按文件同步而不是发链接字符串
                    if (first?.text == null && first?.uri?.scheme == "content")
                        org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync.onLocalFile(clip)
                    else
                        org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync.onLocalText(entry.text)
                }
                try {
                    clbDao.find(entry.text, entry.sensitive)?.let {
                        // 主动同步发现库中已存在时，不覆盖原时间戳或重复弹出工具栏提示
                        if (fromListener) {
                            updateLastEntry(it.copy(timestamp = entry.timestamp))
                            clbDao.updateTime(it.id, entry.timestamp)
                        }
                        return@withLock
                    }
                    val insertedEntry = clbDb.withTransaction {
                        val rowId = clbDao.insert(entry)
                        removeOutdated()
                        // new entry can be deleted immediately if clipboard limit == 0
                        clbDao.get(rowId) ?: entry
                    }
                    if (fromListener || entry.timestamp >= processStartTime - 60_000L) {
                        updateLastEntry(insertedEntry)
                    }
                    updateItemCount()
                } catch (exception: Exception) {
                    Timber.w("Failed to update clipboard database: $exception")
                    if (fromListener) updateLastEntry(entry)
                }
            }
        }
    }

    private suspend fun removeOutdated() {
        keepPref.getValue().cutoff(System.currentTimeMillis())?.let { clbDao.markUnpinnedAsDeletedEarlierThan(it) }
        val toDelete = ClipboardEntry.selectOutdatedIds(clbDao.getAllUnpinned(), limitPref.getValue())
        if (toDelete.isNotEmpty()) {
            inBatches(toDelete) { clbDao.markAsDeleted(*it) }
        }
    }

    private fun extractReadableImage(clip: ClipData): Pair<android.net.Uri, String>? {
        val ownAuthority = "${appContext.packageName}.clipimage"
        val descMimes = clip.description.let { d -> (0 until d.mimeTypeCount).map { d.getMimeType(it) } }
        for (i in 0 until clip.itemCount) {
            val uri = clip.getItemAt(i).uri ?: continue
            // 跳过本输入法兜底复制回剪贴板的 FileProvider URI，避免自我循环提醒
            if (uri.authority == ownAuthority) continue
            val mime = appContext.contentResolver.getType(uri)
                ?: descMimes.firstOrNull { it.startsWith("image/") }
                ?: continue
            if (!mime.startsWith("image/")) continue
            val readable = runCatching {
                appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
            if (readable) return uri to mime
        }
        return null
    }

}