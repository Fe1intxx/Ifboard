/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 剪贴板固定条目在各设备之间同步。
 *
 * 本机的固定、取消和删除随时记进 [PinDoc]；同步时在局域网连接里互换整份，
 * 并在主同步方式的存储里放一份（用配对码派生的钥匙加密），离线的设备上线后也能补上。
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

import android.content.Context
import android.util.AtomicFile
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.data.clipboard.ClipboardManager
import org.fcitx.fcitx5.android.ifboard.CloudStore
import org.fcitx.fcitx5.android.ifboard.Features
import org.fcitx.fcitx5.android.ifboard.IfboardSync
import timber.log.Timber
import java.io.File

object PinSync {
    const val PREF_ON = "ifb_sync_pins"
    private const val PREF_SEEN = "ifb_sync_pins_seen"
    private const val PUSH_DELAY_MS = 1500L

    private val app: Context get() = FcitxApplication.getInstance()
    private val sp get() = PreferenceManager.getDefaultSharedPreferences(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 保护文档本身 */
    private val lock = Mutex()
    private val cloudLock = Mutex()
    private var cached: PinDoc? = null
    private var pushJob: Job? = null

    @Volatile
    private var lastCheckMs = 0L

    val on: Boolean
        get() = Features.clipSyncAvailable && ClipSync.isEnabled() && sp.getBoolean(PREF_ON, true)

    private val file get() = AtomicFile(File(app.filesDir, "ifboard_pins.json"))

    private fun load(): PinDoc = cached ?: (runCatching { PinDoc.decode(file.readFully()) }.getOrNull() ?: PinDoc()).also { cached = it }

    private fun save(doc: PinDoc) {
        cached = doc
        val f = file
        val out = f.startWrite()
        try {
            out.write(doc.encode())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            Timber.w(e, "pin sync: save failed")
        }
    }

    /** 当前文档；升级前就固定着的条目在这里补进去 */
    private suspend fun current(): PinDoc {
        val old = load()
        var doc = old
        ClipboardManager.pinnedForSync().forEach { doc = doc.adopt(it.text, it.timestamp.coerceAtLeast(1L)) }
        if (doc !== old) save(doc)
        return doc
    }

    // ------------------------------------------------------------ 本机的改动（没开同步也记，之后打开时才不会错）

    private suspend fun change(edit: (PinDoc) -> PinDoc) {
        lock.withLock {
            val old = load()
            val doc = edit(old)
            if (doc === old) return
            save(doc)
        }
        push()
    }

    suspend fun pinned(texts: List<String>) = change { d ->
        val now = System.currentTimeMillis()
        texts.fold(d) { acc, t -> acc.pin(t, now) }
    }

    suspend fun unpinned(texts: List<String>, deleted: Boolean) = change { d ->
        val now = System.currentTimeMillis()
        texts.fold(d) { acc, t -> acc.unpin(t, deleted, now) }
    }

    private fun push() {
        if (!on) return
        pushJob?.cancel()
        pushJob = scope.launch {
            delay(PUSH_DELAY_MS) // 连着固定几条、删了又撤销，只发一次
            ClipSync.sendPins(lock.withLock { load() }.encode())
            cloud()
        }
    }

    // ------------------------------------------------------------ 和别的设备合并

    suspend fun digest(): String = lock.withLock { current().digest }
    suspend fun encoded(): ByteArray = lock.withLock { current().encode() }

    /** 并进别的设备的那一份，返回合并后的文档 */
    suspend fun merge(remote: PinDoc): PinDoc = lock.withLock {
        val mine = current()
        val merged = PinDoc.merge(mine, remote, System.currentTimeMillis())
        if (merged.digest != mine.digest) {
            save(merged)
            ClipboardManager.applyPins(merged)
            Timber.i("pin sync: merged, %d pinned", merged.live.size)
        }
        merged
    }

    /** 检查一次云端；[minGapMs] 内检查过就跳过，本机有没传上去的改动时最多隔 30 秒 */
    fun check(minGapMs: Long = 0L) {
        if (!on) return
        scope.launch {
            val dirty = sp.getString(PREF_SEEN, null)?.substringBefore('|') != digest()
            val gap = if (dirty) minOf(minGapMs, 30_000L) else minGapMs
            if (System.currentTimeMillis() - lastCheckMs < gap) return@launch
            cloud()
        }
    }

    suspend fun cloud() = cloudLock.withLock {
        if (!on) return@withLock
        val key = ClipSync.pinKey() ?: return@withLock
        val (base, store) = IfboardSync.primaryStore(app, notice = "pins") ?: return@withLock
        lastCheckMs = System.currentTimeMillis()
        runCatching {
            val path = "$base/_pins/pins.dat"
            val seen = sp.getString(PREF_SEEN, null)
            // Cloudflare 的列表里就带着内容摘要：两边都没变就不用下载
            val sha = (store as? CloudStore)?.entry(path)?.sha256
            if (sha != null && seen == "${digest()}|$sha") return@runCatching
            val remote = store.getWithMeta(path)?.let { PinDoc.decode(ClipSyncCrypto.open(key, it.bytes)) }
            val merged = if (remote != null) merge(remote) else lock.withLock { current() }
            if (remote?.digest != merged.digest && (remote != null || merged.items.isNotEmpty())) {
                store.mkcol(base)
                store.mkcol("$base/_pins")
                store.put(path, ClipSyncCrypto.seal(key, merged.encode()))
                Timber.i("pin sync: uploaded, %d pinned", merged.live.size)
            }
            val now = (store as? CloudStore)?.entry(path)?.sha256.orEmpty()
            sp.edit().putString(PREF_SEEN, "${merged.digest}|$now").apply()
        }.onFailure { Timber.w(it, "pin sync: cloud failed") }
    }
}
