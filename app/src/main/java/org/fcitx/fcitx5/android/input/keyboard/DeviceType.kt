/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 手机还是平板。默认按屏幕自动识别，认错了可以在「关于与帮助」里手动改。
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.content.Context
import android.content.res.Resources
import androidx.preference.PreferenceManager
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.utils.appContext

object DeviceType {
    const val PREF = "ifb_device_type"
    val Choices = listOf("auto" to "自动识别", "phone" to "手机", "tablet" to "平板")

    /** 屏幕短边 600dp 是安卓自己区分手机和平板的界线；折叠屏展开后也算平板 */
    fun detected(res: Resources = appContext.resources): Boolean = res.configuration.smallestScreenWidthDp >= 600

    fun choice(ctx: Context = appContext): String =
        PreferenceManager.getDefaultSharedPreferences(ctx).getString(PREF, null) ?: "auto"

    fun choose(ctx: Context, choice: String) {
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val was = isTablet
        sp.edit().putString(PREF, choice).apply()
        val now = isTablet
        // 没自己动过滑行开关时，它跟着设备类型换默认值（平板关、手机开）
        if (now != was && (!sp.contains("glide_typing") ||
                (sp.getBoolean(GLIDE_AUTO, false) && sp.getBoolean("glide_typing", true) == !was))
        ) {
            AppPrefs.getInstance().keyboard.glideTyping.setValue(!now)
            sp.edit().putBoolean(GLIDE_AUTO, true).apply()
        }
    }

    private const val GLIDE_AUTO = "ifb_glide_auto"
    private const val GLIDE_DEFAULT = "ifb_glide_default"

    /** 滑行输入的默认值只在第一次打开时定：折叠屏开合再重启，它不会自己变 */
    fun glideDefault(ctx: Context = appContext): Boolean {
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        if (!sp.contains(GLIDE_DEFAULT)) sp.edit().putBoolean(GLIDE_DEFAULT, !isTablet).apply()
        return sp.getBoolean(GLIDE_DEFAULT, true)
    }

    val isTablet: Boolean
        get() = when (choice()) {
            "phone" -> false
            "tablet" -> true
            else -> detected()
        }
}
