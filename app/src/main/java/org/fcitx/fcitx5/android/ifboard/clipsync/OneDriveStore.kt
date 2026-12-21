/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 把词库和设置存到 OneDrive 的应用文件夹，目录结构与 WebDAV 相同。
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.fcitx.fcitx5.android.ifboard.SettingsSync
import kotlin.coroutines.CoroutineContext

/**
 * 只在 IO 线程里用（[SettingsSync.RemoteStore] 是同步接口）。
 * 调用方用 [io] 切到 IO 线程时，这里的阻塞调用会跟着调用方一起取消（包括 429 时的长时间等待和大文件分片上传）。
 */
internal object OneDriveStore : SettingsSync.RemoteStore {
    private val caller = ThreadLocal<Job?>()

    /** 代替 Dispatchers.IO：同时记下调用方，让下面的阻塞调用能被取消 */
    suspend fun io(): CoroutineContext = Dispatchers.IO + caller.asContextElement(currentCoroutineContext().job)

    @OptIn(InternalCoroutinesApi::class)
    private fun <T> call(block: suspend CoroutineScope.() -> T): T = runBlocking {
        val me = coroutineContext.job
        val handle = caller.get()?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { me.cancel() }
        try {
            block()
        } finally {
            handle?.dispose()
        }
    }

    /** 按路径上传时 OneDrive 会自己建好上级目录 */
    override fun mkcol(path: String) = Unit

    override fun getWithMeta(path: String): SettingsSync.RemoteBlob? = call {
        CloudDrive.downloadPath(path)?.let { (bytes, ms) -> SettingsSync.RemoteBlob(bytes, ms) }
    }

    override fun put(path: String, bytes: ByteArray, contentType: String) = call { CloudDrive.upload(path, bytes) }

    override fun list(path: String): List<String> = call { CloudDrive.children(path) }

    override fun delete(path: String) = call { CloudDrive.deletePath(path) }
}
