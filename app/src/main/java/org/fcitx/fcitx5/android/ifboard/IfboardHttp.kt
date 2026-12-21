/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: shared base OkHttpClient so modules reuse one ConnectionPool and Dispatcher.
 */
package org.fcitx.fcitx5.android.ifboard

import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 进程内共享的基础 [OkHttpClient]。
 * 各网络模块通过 `IfboardHttp.shared.newBuilder()...build()` 派生各自超时配置，
 * 复用同一个连接池与调度线程池，减少常驻线程与内存占用。
 */
internal object IfboardHttp {
    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder().addNetworkInterceptor { chain ->
            // 重定向后的每一跳也会经过这里
            val url = chain.request().url
            if (!url.isHttps && !isLanHost(url.host)) throw IOException("外网地址必须用 https")
            chain.proceed(chain.request())
        }.build()
    }

    /** 下载词库、方案这类大文件用：弱网时一次读取多等一会儿，免得 10 秒没数据就整个失败 */
    val download: OkHttpClient by lazy {
        shared.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    private const val SPACE_MARGIN = 64L * 1024 * 1024

    /** 写盘前检查剩余空间：[need] 是这次还要写进 [dir] 所在分区的字节数（未知时传负数，跳过检查），另留 64 MB 余量 */
    fun requireSpace(dir: File?, need: Long) {
        if (dir == null || need <= 0) return
        val total = need + SPACE_MARGIN
        if (dir.usableSpace < total) throw IOException("手机存储空间不足，需要约 ${total / 1024 / 1024} MB")
    }

    /** 局域网地址：私有网段、链路本地、本机、Tailscale 的 100.64/10，以及 .local / .lan 这类只在家里解析的名字 */
    fun isLanHost(host: String): Boolean {
        val h = host.trim('[', ']').lowercase()
        if (h == "localhost" || h == "::1") return true
        if (':' in h) return h.startsWith("fe80:") || h.startsWith("fc") || h.startsWith("fd")
        val ip = h.split('.').map { it.toIntOrNull() }
        if (ip.size == 4 && ip.all { it != null && it in 0..255 }) {
            val (a, b) = ip[0]!! to ip[1]!!
            return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
                (a == 169 && b == 254) || (a == 100 && b in 64..127)
        }
        return '.' !in h || listOf(".local", ".lan", ".home", ".internal", ".home.arpa").any { h.endsWith(it) }
    }
}
