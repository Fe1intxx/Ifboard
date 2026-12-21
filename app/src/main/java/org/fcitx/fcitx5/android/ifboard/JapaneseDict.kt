/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 日语（Anthy）词典按需下载。引擎只有几百 KB，随主程序带着；20 MB 的词典等用户选了日语才下载。
 * 词典取自小企鹅官方发布的 Anthy 插件安装包，固定版本，安装包与词典都校验 SHA-256。只取其中的词典文件，不安装该插件。
 */
package org.fcitx.fcitx5.android.ifboard

import android.content.Context
import android.os.Build
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.core.SubtypeManager
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

object JapaneseDict {
    /** Fcitx 里日语输入法的名字 */
    const val IME = "anthy"

    private const val URL = "https://github.com/fcitx5-android/fcitx5-android/releases/download/0.1.3/" +
        "org.fcitx.fcitx5.android.plugin.anthy-0.1.3-0-g048f581c-arm64-v8a-release.apk"
    const val SIZE = 6_849_744L
    private const val SHA256 = "ca0696f181763e074b32e0249ed74b021b40fe578dcaa0191808f5239ffceac2"
    private const val ENTRY = "assets/usr/share/anthy/anthy.dic"
    private const val DICT_SHA256 = "24dcde33e6b5849f8d02e0ce857167b4398d2176f3330e4c263cbf8943798a36"
    private const val CONNECTION = "JapaneseDict"

    sealed class State {
        data object Idle : State()
        data class Downloading(val done: Long) : State()
        data class Failed(val message: String) : State()
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private var job: Job? = null
    val busy get() = job?.isActive == true

    // 引擎按 anthy-unicode.conf 所在的目录找词典，所以两个文件要放在一起
    private fun dir(ctx: Context) = File(ctx.getExternalFilesDir(null), "data/anthy")
    private fun dict(ctx: Context) = File(dir(ctx), "anthy.dic")
    private fun conf(ctx: Context) = File(dir(ctx), "anthy-unicode.conf")

    fun installed(ctx: Context) = dict(ctx).length() > 0 && conf(ctx).isFile

    /** 下载词典，完成后把日语加进输入法列表；已经下载过就直接启用 */
    fun startAndEnable(ctx: Context) {
        if (busy) return
        val app = ctx.applicationContext
        _state.value = if (installed(app)) State.Idle else State.Downloading(0)
        job = FcitxApplication.getInstance().coroutineScope.launch {
            try {
                if (!installed(app)) withContext(Dispatchers.IO) { download(app) }
                setEnabled(true)
                _state.value = State.Idle
                toast(app, "日语已启用，按地球键切换")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Timber.w(e, "Japanese dictionary download failed")
                _state.value = State.Failed(e.message ?: e.javaClass.simpleName)
                toast(app, "日语词典下载失败：${e.message}")
            }
        }
    }

    /** 移出输入法列表；词典留着，下次不用重新下载 */
    fun disable() {
        FcitxApplication.getInstance().coroutineScope.launch { setEnabled(false) }
    }

    /** 移出输入法列表并删掉词典（学习记录保留） */
    fun delete(ctx: Context) {
        val app = ctx.applicationContext
        job?.cancel()
        job = FcitxApplication.getInstance().coroutineScope.launch {
            setEnabled(false)
            withContext(Dispatchers.IO) {
                dict(app).delete()
                conf(app).delete()
            }
            _state.value = State.Idle
        }
    }

    private suspend fun toast(ctx: Context, text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
    }

    private suspend fun setEnabled(on: Boolean) {
        val fcitx = FcitxDaemon.connect(CONNECTION)
        try {
            fcitx.runOnReady {
                val now = enabledIme().map { it.uniqueName }
                val next = (if (on) (now + IME).distinct() else now - IME).ifEmpty { listOf("rime") }
                if (next != now) {
                    setEnabledIme(next.toTypedArray())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        SubtypeManager.syncWith(enabledIme())
                    }
                }
            }
        } finally {
            FcitxDaemon.disconnect(CONNECTION)
        }
    }

    private suspend fun download(ctx: Context) = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "anthy-dict.apk")
        val staging = File(dir(ctx).apply { mkdirs() }, "anthy.dic.part")
        try {
            val req = Request.Builder().url(URL).build()
            val hash = IfboardSync.executeFriendly(IfboardHttp.download, req).use { resp ->
                if (!resp.isSuccessful) error("服务器返回 ${resp.code}")
                val body = resp.body ?: error("没有内容")
                // 安装包和从里面取出的词典会同时存在
                IfboardHttp.requireSpace(staging.parentFile, body.contentLength() * 2)
                tmp.outputStream().use { out ->
                    copyHashed(body.byteStream(), out) { done ->
                        ensureActive()
                        _state.value = State.Downloading(done)
                    }
                }
            }
            if (hash != SHA256) error("文件校验失败，请重试")
            ZipFile(tmp).use { zip ->
                val entry = zip.getEntry(ENTRY) ?: error("安装包里没有词典")
                val dictHash = zip.getInputStream(entry).use { input ->
                    staging.outputStream().use { copyHashed(input, it) {} }
                }
                if (dictHash != DICT_SHA256) error("词典校验失败，请重试")
            }
            conf(ctx).writeText("# 由 Ifboard 生成，词典路径在运行时指定\n")
            if (!staging.renameTo(dict(ctx))) error("无法保存词典")
        } finally {
            tmp.delete()
            staging.delete()
        }
    }

    internal inline fun copyHashed(input: InputStream, out: OutputStream, onProgress: (Long) -> Unit): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(128 * 1024)
        var done = 0L
        var told = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            md.update(buf, 0, n)
            done += n
            // 快的网络一秒能读上百次，进度报得太勤会让界面一直重画
            val now = System.nanoTime()
            if (now - told >= 100_000_000L) {
                told = now
                onProgress(done)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
