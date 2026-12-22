/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.keyboard

import android.content.SharedPreferences
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.theme.ThemePrefs

/**
 * 统一计算与 Gboard 对齐的键盘工具栏高度、顶部呼吸留白，
 * 以及窄屏/悬浮窗口下的自适应按键边距与圆角大小。
 */
object KeyboardLayoutMetrics {
    const val BAR_HEIGHT_PORTRAIT_DP = 44
    const val BAR_HEIGHT_LANDSCAPE_DP = 40

    // 实测 Gboard 竖屏：顶沿到第 1 行键帽顶边约 52dp（44dp 工具栏 + 8dp 顶部留白）
    private const val PORTRAIT_TOP_TO_FIRST_ROW_DP = 52f
    private const val STANDARD_MIN_WIDTH_DP = 380f
    private const val FLOATING_MAX_WIDTH_DP = 345f
    private const val COMPACT_H_MARGIN_SCALE = 0.78f
    private const val COMPACT_V_MARGIN_SCALE = 5f / 6f
    private const val FLOATING_V_MARGIN_SCALE = 0.78f
    private const val COMPACT_RADIUS_SCALE = 6f / 7f

    data class KeyMetricsDp(
        val hMarginDp: Float,
        val vMarginDp: Float,
        val radiusDp: Float
    )

    /** 工具栏高度（dp）：竖屏 44dp 对齐 Gboard，横屏保持 40dp。 */
    fun barHeightDp(landscape: Boolean): Int =
        if (landscape) BAR_HEIGHT_LANDSCAPE_DP else BAR_HEIGHT_PORTRAIT_DP

    /**
     * 工具栏上方的顶部呼吸留白（dp），让图标在面板上沿和首行按键之间居中。
     * 与首行按键上边距合计约为 8dp（总计顶沿到第 1 行键帽约 52dp），横屏固定为 0dp。
     */
    fun topPaddingDp(landscape: Boolean, effectiveVMarginDp: Float): Float {
        if (landscape) return 0f
        val barDp = barHeightDp(false).toFloat()
        return (PORTRAIT_TOP_TO_FIRST_ROW_DP - barDp - effectiveVMarginDp).coerceIn(2f, 4f)
    }

    /**
     * 工具栏还要往下挪多少（dp）：上面是 [topPaddingDp]，下面是首行按键的上边距，两边一样宽才居中。
     * 挪进去的是按键上边距的空白，不改变键盘总高。
     */
    fun barShiftDp(landscape: Boolean, effectiveVMarginDp: Float): Float =
        if (landscape) 0f else (effectiveVMarginDp - topPaddingDp(false, effectiveVMarginDp)) / 2

    /** 悬浮模式内部左右留白（px）。 */
    fun computeFloatingSidePaddingPx(
        baseSidePaddingPx: Int,
        dp5Px: Int,
        dp7Px: Int
    ): Int = baseSidePaddingPx.coerceIn(dp5Px, dp7Px)

    /** 悬浮窗口宽度（px）：横竖屏统一按屏幕短边（竖屏宽度）的 85% 计算并限制在 [280dp, 344dp]，保持横竖屏比例一致。 */
    fun computeFloatingWidthPx(
        availableWidthPx: Int,
        displayWidthPx: Int,
        displayHeightPx: Int,
        dp280Px: Int,
        dp344Px: Int
    ): Int {
        val portraitWidthPx = minOf(displayWidthPx, displayHeightPx).let {
            if (it > 0) it else availableWidthPx
        }
        val minBoundPx = minOf(dp280Px, availableWidthPx)
        val maxBoundPx = maxOf(minBoundPx, dp344Px)
        return (portraitWidthPx * 0.85f).toInt().coerceIn(minBoundPx, maxBoundPx)
    }

    /** 悬浮窗口按键区域高度（px）：横竖屏统一基于竖屏按键区高度的 0.84x 计算。 */
    fun computeFloatingKeyboardHeightPx(
        portraitKeyboardHeightPx: Int,
        dp150Px: Int
    ): Int = (portraitKeyboardHeightPx * 0.84f).toInt()
        .coerceAtLeast(minOf(portraitKeyboardHeightPx, dp150Px))

    /**
     * 根据容器实际宽度（dp）和行数解析按键有效边距与圆角：
     * - 横屏或宽屏（>= 380dp）：1:1 遵循设置值
     * - 窄屏竖屏（345~379dp，如 360dp 机型）：横向收窄至 ~0.78x，纵向默认 6dp 档收至 5dp 档，圆角 7dp 收至 6dp
     * - 悬浮窄窗（< 345dp，多行键盘）：横向 ~0.78x、纵向 ~0.78x，避免窄窗内键帽显得细长
     */
    /** 横屏时给小白条留的高度：小白条在屏幕底边往上 15dp 以内 */
    const val LANDSCAPE_HANDLE_DP = 20f
    /** 系统报 0、小白条却画在键盘上（vivo 横屏）：它贴得更低 */
    const val LANDSCAPE_OVERLAID_HANDLE_DP = 14f

    /**
     * 键盘底部要让出多高（px）。横屏本来就矮，手势导航时只留小白条的位置；
     * 三键导航（[tappablePx] > 0）或系统在底部画了收起、切换按钮（[systemButtons]）时照系统给的留。
     */
    fun bottomInsetPx(
        reportedPx: Int, tappablePx: Int, landscape: Boolean, systemButtons: Boolean, overlaidHandle: Boolean, density: Float
    ): Int = when {
        !landscape || tappablePx > 0 -> reportedPx
        reportedPx <= 0 -> if (overlaidHandle) Math.round(LANDSCAPE_OVERLAID_HANDLE_DP * density) else 0
        systemButtons -> reportedPx
        else -> minOf(reportedPx, Math.round(LANDSCAPE_HANDLE_DP * density))
    }

    fun resolveKeyMetricsDp(
        containerWidthDp: Float,
        landscape: Boolean,
        rowCount: Int,
        prefHMarginDp: Float,
        prefVMarginDp: Float,
        prefRadiusDp: Float
    ): KeyMetricsDp {
        if (landscape || containerWidthDp <= 0f || containerWidthDp >= STANDARD_MIN_WIDTH_DP) {
            return KeyMetricsDp(prefHMarginDp, prefVMarginDp, prefRadiusDp)
        }
        val hMargin = prefHMarginDp * COMPACT_H_MARGIN_SCALE
        val radius = prefRadiusDp * COMPACT_RADIUS_SCALE
        val vMargin = when {
            rowCount <= 1 -> prefVMarginDp
            containerWidthDp < FLOATING_MAX_WIDTH_DP -> {
                if (prefVMarginDp > 5f) prefVMarginDp * FLOATING_V_MARGIN_SCALE
                else prefVMarginDp * 0.93f
            }
            else -> {
                if (prefVMarginDp > 5f) (prefVMarginDp * COMPACT_V_MARGIN_SCALE).coerceAtLeast(5f)
                else prefVMarginDp
            }
        }
        return KeyMetricsDp(hMargin, vMargin, radius)
    }

    /**
     * 从 v1.2.3 及更早默认间距升级时，仅在用户仍处于旧默认值（vMargin=5, radius=6）时迁移一次，
     * 使已装机设备同步获得与 Gboard 对齐的自适应基准，且不覆盖用户后续手动调整。
     */
    fun migrateLegacyDefaultsIfNeeded(
        appPrefs: AppPrefs,
        themePrefs: ThemePrefs,
        rawPrefs: SharedPreferences
    ) {
        val versionPref = appPrefs.internal.layoutMetricsVersion
        val version = versionPref.getValue()
        // 1.6.1 加了按键形状预设（默认「圆角 Gboard 样式」）。以前自己调过圆角或关过胶囊的，归到「自定义」，外观不变
        if (!rawPrefs.contains(themePrefs.letterKeyShape.key)) {
            val customized = (rawPrefs.contains(themePrefs.keyRadius.key) && themePrefs.keyRadius.getValue() != 7) ||
                (rawPrefs.contains(themePrefs.keyPillShape.key) && !themePrefs.keyPillShape.getValue())
            if (customized) themePrefs.letterKeyShape.setValue(ThemePrefs.KeyShape.Custom)
        }
        if (version < 2) {
            // 1.6 起长按空格默认是触控板。旧默认值「选输入法」在打开过设置页后会被存下来，这里换成新默认
            val longPress = appPrefs.keyboard.spaceKeyLongPressBehavior
            if (rawPrefs.contains(longPress.key) && longPress.getValue() == SpaceLongPressBehavior.ShowPicker) {
                longPress.setValue(SpaceLongPressBehavior.MoveCursor)
            }
        }
        if (version >= 1) {
            if (version < 2) versionPref.setValue(2)
            return
        }
        if (rawPrefs.contains(themePrefs.keyVerticalMargin.key) && themePrefs.keyVerticalMargin.getValue() == 5) {
            themePrefs.keyVerticalMargin.setValue(6)
        }
        if (rawPrefs.contains(themePrefs.keyRadius.key) && themePrefs.keyRadius.getValue() == 6) {
            themePrefs.keyRadius.setValue(7)
        }
        versionPref.setValue(2)
    }
}
