/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 检查 GitHub Releases 上的新版本并弹窗提示。
 */
package org.fcitx.fcitx5.android.ifboard

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.BuildConfig
import org.fcitx.fcitx5.android.ui.common.showWarm
import java.util.Locale

object UpdateUi {
    private fun formatReleaseNotes(raw: String): String {
        val cleaned = raw.lines().mapNotNull { line ->
            val s = line.trimEnd()
            val t = s.trim()
            when {
                t.startsWith("### ") -> "【${t.removePrefix("### ").trim()}】"
                t.startsWith("## ") -> "【${t.removePrefix("## ").trim()}】"
                t.startsWith("# ") -> "【${t.removePrefix("# ").trim()}】"
                t == "---" || t == "***" -> null
                else -> s
                    .replace(Regex("""\*\*(.+?)\*\*"""), "$1")
                    .replace(Regex("""`([^`]+)`"""), "$1")
                    .let { if (it.startsWith("- ")) "• " + it.removePrefix("- ") else it }
            }
        }.joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return if (cleaned.length > 900) cleaned.take(900).trimEnd() + "\n..." else cleaned
    }

    /** 检查 GitHub Releases 新版本 */
    fun checkUpdate(activity: AppCompatActivity, verbose: Boolean) {
        activity.lifecycleScope.launch {
            runCatching { IfboardSync.checkUpdate() }
                .onSuccess { rel ->
                    if (rel == null) {
                        if (verbose) Toast.makeText(activity, "已是最新版本（${BuildConfig.VERSION_NAME}）", Toast.LENGTH_SHORT).show()
                        return@onSuccess
                    }
                    AlertDialog.Builder(activity)
                        .setTitle("发现新版本 ${rel.version}")
                        .setMessage(formatReleaseNotes(rel.notes).ifBlank { "有新版本可以更新。" })
                        .setPositiveButton("下载") { _, _ ->
                            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(rel.apkUrl ?: rel.url)))
                        }
                        .setNegativeButton("以后再说", null)
                        .create()
                        .showWarm()
                }
                .onFailure {
                    if (verbose) Toast.makeText(activity, it.message ?: "检查更新失败", Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun autoCheck(activity: AppCompatActivity) {
        val sp = PreferenceManager.getDefaultSharedPreferences(activity)
        if (sp.getBoolean("ifb_auto_check_update", true)) checkUpdate(activity, verbose = false)
    }

    /** 判断当前是否处于移动流量 / 计费网络 */
    fun isMeteredNetwork(ctx: Context): Boolean = runCatching {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return@runCatching false
        if (cm.isActiveNetworkMetered) return@runCatching true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }.getOrDefault(false)

    /** 人类可读的字节大小文案（如 "26.1 MB"、"402 MB"） */
    fun formatSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return "大小未知"
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 100.0 -> String.format(Locale.US, "%.0f MB", mb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", (bytes / 1024.0).coerceAtLeast(1.0))
        }
    }

    /**
     * 大文件下载前写明大小，使用移动流量时先询问确认。
     * @param alreadyConfirmedSize 若上一步弹窗已经展示过文件大小且用户刚点过确认，仅在移动网络下再二次提醒流量
     */
    fun confirmDownload(
        ctx: Context,
        title: String,
        sizeBytes: Long?,
        detail: String? = null,
        alreadyConfirmedSize: Boolean = false,
        onProceed: () -> Unit
    ) {
        val metered = isMeteredNetwork(ctx)
        val sizeText = formatSize(sizeBytes)
        if (!metered && alreadyConfirmedSize) {
            onProceed()
            return
        }
        val msg = buildString {
            if (!detail.isNullOrBlank()) {
                append(detail.trim())
                append("\n\n")
            }
            append("预计下载大小：").append(sizeText)
            if (metered) {
                append("\n\n当前正在使用移动网络（或计费热点），继续下载将消耗手机流量。")
            } else {
                append("\n建议在稳定的 Wi-Fi 环境下下载。")
            }
        }
        AlertDialog.Builder(ctx)
            .setTitle(if (metered) "正在使用移动流量" else title)
            .setMessage(msg)
            .setPositiveButton(if (metered) "仍用流量下载" else "开始下载") { _, _ -> onProceed() }
            .setNegativeButton("取消", null)
            .create()
            .showWarm()
    }
}
