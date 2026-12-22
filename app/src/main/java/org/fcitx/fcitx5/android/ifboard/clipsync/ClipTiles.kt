/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 下拉控制中心里的「同步剪贴板」。
 * 平时会自动同步；自动那次没赶上时，点一下把两边还差的补齐。
 */
package org.fcitx.fcitx5.android.ifboard.clipsync

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.ifboard.Features

@RequiresApi(Build.VERSION_CODES.N)
class ClipSyncTile : TileService() {

    @Volatile
    private var busy = false
    private val main = Handler(Looper.getMainLooper())
    private val reset = Runnable { if (!busy) show(Tile.STATE_INACTIVE, null) }

    override fun onStartListening() {
        super.onStartListening()
        listening = true
        if (!busy) show(Tile.STATE_INACTIVE, null)
    }

    /** vivo 的控制中心盖在提示上面，收起来以后再说一遍 */
    private var unseen: String? = null
    private var unseenAt = 0L
    private var listening = false

    override fun onStopListening() {
        listening = false
        unseen?.takeIf { SystemClock.elapsedRealtime() - unseenAt < 15_000L }?.let { toast(applicationContext, it) }
        unseen = null
        super.onStopListening()
    }

    private fun show(newState: Int, note: String?) {
        runCatching {
            qsTile?.apply {
                state = newState
                label = getString(R.string.ifb_tile_sync)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = note
                updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        // 锁屏时系统不让读剪贴板
        if (isLocked) unlockAndRun { start() } else start()
    }

    private fun start() {
        if (busy) return
        val app = applicationContext
        if (!Features.clipSyncAvailable || !ClipSync.isEnabled()) return toast(app, "先在 Ifboard 里打开剪贴板同步")
        busy = true
        main.removeCallbacks(reset)
        show(Tile.STATE_ACTIVE, getString(R.string.ifb_tile_busy))
        val begin = SystemClock.elapsedRealtime()
        FcitxApplication.getInstance().coroutineScope.launch(Dispatchers.IO) {
            val result = runCatching { withTimeoutOrNull(25_000L) { ClipSync.syncClipboard() } ?: "没连上其他设备" }
                .getOrElse { "没有成功：${it.message ?: "网络不可用"}" }
            // 有的系统把提示盖在控制中心下面，按钮至少亮一会儿，看得出点到了
            val rest = (900L - (SystemClock.elapsedRealtime() - begin)).coerceAtLeast(0L)
            main.postDelayed({
                busy = false
                show(Tile.STATE_INACTIVE, result)
                if (listening && Build.MANUFACTURER.equals("vivo", ignoreCase = true)) {
                    unseen = result
                    unseenAt = SystemClock.elapsedRealtime()
                } else toast(app, result)
                main.postDelayed(reset, 5_000L)
            }, rest)
        }
    }

    private fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
}
