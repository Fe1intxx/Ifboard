/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 设置界面的主色。只换按钮、开关、图标这些点缀，底色和文字不变。
 */
package org.fcitx.fcitx5.android.ui.common

import android.app.Activity
import android.content.Context
import android.content.res.loader.ResourcesLoader
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import com.google.android.material.color.AccentLoader
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import org.fcitx.fcitx5.android.data.theme.PlateColor
import timber.log.Timber
import java.util.WeakHashMap

/**
 * @param seed 主色本身；动态取色和自己调的为 0
 * @param ink 手调过的文字、图标颜色；0 表示按 [seed] 算
 * @param overlay 叠在页面主题上，弹窗、输入框这些系统控件跟着变
 */
enum class AppAccent(
    @StringRes override val stringRes: Int,
    val group: Group,
    @ColorInt private val seed: Int = 0,
    @ColorRes private val ink: Int = 0,
    @StyleRes private val overlay: Int = 0
) : ManagedPreferenceEnum {
    // 安卓的动态取色（Material You）：系统从壁纸里取出来的三种颜色
    Wallpaper(R.string.ifb_accent_wallpaper, Group.Dynamic),
    Wallpaper2(R.string.ifb_accent_wallpaper2, Group.Dynamic),
    Wallpaper3(R.string.ifb_accent_wallpaper3, Group.Dynamic),
    Custom(R.string.ifb_accent_custom, Group.Dynamic),

    Coral(R.string.ifb_accent_coral, Group.Warm, 0xffcc785c.toInt(), R.color.ifb_accent_coral_ink, R.style.ThemeOverlay_Ifboard_Accent_Coral),
    Brick(R.string.ifb_accent_brick, Group.Warm, 0xffb4483c.toInt()),
    Orange(R.string.ifb_accent_orange, Group.Warm, 0xffd2712b.toInt()),
    Amber(R.string.ifb_accent_amber, Group.Warm, 0xffb0742a.toInt(), R.color.ifb_accent_amber_ink, R.style.ThemeOverlay_Ifboard_Accent_Amber),
    Honey(R.string.ifb_accent_honey, Group.Warm, 0xffe0b341.toInt()),
    Sakura(R.string.ifb_accent_sakura, Group.Warm, 0xffe08fa4.toInt()),
    Rose(R.string.ifb_accent_rose, Group.Warm, 0xffb85a7a.toInt(), R.color.ifb_accent_rose_ink, R.style.ThemeOverlay_Ifboard_Accent_Rose),
    Berry(R.string.ifb_accent_berry, Group.Warm, 0xff96416f.toInt()),

    Olive(R.string.ifb_accent_olive, Group.Cool, 0xff7c8540.toInt()),
    Green(R.string.ifb_accent_green, Group.Cool, 0xff5c8a5e.toInt(), R.color.ifb_accent_green_ink, R.style.ThemeOverlay_Ifboard_Accent_Green),
    Mint(R.string.ifb_accent_mint, Group.Cool, 0xff6fbf9f.toInt()),
    Teal(R.string.ifb_accent_teal, Group.Cool, 0xff3d8d7f.toInt(), R.color.ifb_accent_teal_ink, R.style.ThemeOverlay_Ifboard_Accent_Teal),
    Sky(R.string.ifb_accent_sky, Group.Cool, 0xff3a94bd.toInt()),
    Blue(R.string.ifb_accent_blue, Group.Cool, 0xff4f7cac.toInt(), R.color.ifb_accent_blue_ink, R.style.ThemeOverlay_Ifboard_Accent_Blue),
    Indigo(R.string.ifb_accent_indigo, Group.Cool, 0xff4a5bb0.toInt()),
    Violet(R.string.ifb_accent_violet, Group.Cool, 0xff8468b0.toInt(), R.color.ifb_accent_violet_ink, R.style.ThemeOverlay_Ifboard_Accent_Violet),

    Graphite(R.string.ifb_accent_graphite, Group.Neutral, 0xff6b6e73.toInt()),
    Slate(R.string.ifb_accent_slate, Group.Neutral, 0xff61758a.toInt()),
    Cocoa(R.string.ifb_accent_cocoa, Group.Neutral, 0xff80604f.toInt()),
    Sand(R.string.ifb_accent_sand, Group.Neutral, 0xffb39b7a.toInt());

    enum class Group(@StringRes val label: Int) {
        Dynamic(R.string.ifb_accent_group_dynamic),
        Warm(R.string.ifb_accent_group_warm),
        Cool(R.string.ifb_accent_group_cool),
        Neutral(R.string.ifb_accent_group_neutral)
    }

    /**
     * @param fill 按钮、打开的开关
     * @param on 放在 [fill] 上的字
     * @param ink 当文字、图标用
     * @param soft 浅底
     */
    data class Tones(val fill: Int, val on: Int, val ink: Int, val soft: Int)

    /** 动态取色要安卓 12 */
    val available get() = this !in dynamic || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun tones(ctx: Context, dark: Boolean): Tones = when {
        this in dynamic -> systemTones(ctx, dynamic.indexOf(this), dark) ?: Coral.tones(ctx, dark)
        this == Custom -> tonesOf(customColor, dark)
        ink != 0 -> tonesOf(seed, dark).copy(
            ink = PlateColor.legible(ctx.getColor(ink), WarmPaperUi.palette(dark).cardBg, WarmPaperUi.palette(dark).text)
        )
        else -> tonesOf(seed, dark)
    }

    companion object {
        private val dynamic = listOf(Wallpaper, Wallpaper2, Wallpaper3)

        val current: AppAccent get() = AppPrefs.getInstance().advanced.appAccent.getValue()

        var customColor: Int
            get() = AppPrefs.getInstance().internal.accentColor.getValue()
            set(value) = AppPrefs.getInstance().internal.accentColor.setValue(value)

        // 每一行设置都会来取，同一个颜色只算一次
        private var memo: Triple<Int, Boolean, Tones>? = null

        fun tonesOf(@ColorInt seed: Int, dark: Boolean): Tones {
            memo?.let { (s, d, t) -> if (s == seed && d == dark) return t }
            val white = 0xffffffff.toInt()
            val card = if (dark) WarmPaperUi.CARD_DARK else WarmPaperUi.CARD_LIGHT
            val text = if (dark) 0xfffaf9f5.toInt() else 0xff141413.toInt()
            // 自己调的颜色可能和卡片几乎一样，拉开一点，不然按钮和开关看不见
            val fill = PlateColor.legible(seed, card, text, 1.4)
            return Tones(
                fill = fill,
                on = if (PlateColor.contrast(white, fill) >= 2.9) white else 0xff1b1a18.toInt(),
                ink = PlateColor.legible(seed, card, text),
                soft = PlateColor.blend(card, fill, if (dark) 0.25 else 0.2)
            ).also { memo = Triple(seed, dark, it) }
        }

        /** 系统从壁纸取的颜色。深色模式下系统用浅色调，上面配深色的字 */
        private fun systemTones(ctx: Context, index: Int, dark: Boolean): Tones? {
            fun pick(light: IntArray, night: IntArray) = (if (dark) night else light).map(ctx::getColor)
                .let { (fill, on, soft) -> Tones(fill, on, ink = fill, soft = soft) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return when (index) {
                0 -> pick(
                    intArrayOf(android.R.color.system_primary_light, android.R.color.system_on_primary_light, android.R.color.system_primary_container_light),
                    intArrayOf(android.R.color.system_primary_dark, android.R.color.system_on_primary_dark, android.R.color.system_primary_container_dark)
                )
                1 -> pick(
                    intArrayOf(android.R.color.system_secondary_light, android.R.color.system_on_secondary_light, android.R.color.system_secondary_container_light),
                    intArrayOf(android.R.color.system_secondary_dark, android.R.color.system_on_secondary_dark, android.R.color.system_secondary_container_dark)
                )
                else -> pick(
                    intArrayOf(android.R.color.system_tertiary_light, android.R.color.system_on_tertiary_light, android.R.color.system_tertiary_container_light),
                    intArrayOf(android.R.color.system_tertiary_dark, android.R.color.system_on_tertiary_dark, android.R.color.system_tertiary_container_dark)
                )
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
            return when (index) {
                0 -> pick(
                    intArrayOf(android.R.color.system_accent1_600, android.R.color.system_accent1_0, android.R.color.system_accent1_100),
                    intArrayOf(android.R.color.system_accent1_200, android.R.color.system_accent1_800, android.R.color.system_accent1_700)
                )
                1 -> pick(
                    intArrayOf(android.R.color.system_accent2_600, android.R.color.system_accent2_0, android.R.color.system_accent2_100),
                    intArrayOf(android.R.color.system_accent2_200, android.R.color.system_accent2_800, android.R.color.system_accent2_700)
                )
                else -> pick(
                    intArrayOf(android.R.color.system_accent3_600, android.R.color.system_accent3_0, android.R.color.system_accent3_100),
                    intArrayOf(android.R.color.system_accent3_200, android.R.color.system_accent3_800, android.R.color.system_accent3_700)
                )
            }
        }

        private val loaders = WeakHashMap<Activity, ResourcesLoader>()

        fun applyTo(activity: Activity) {
            val accent = current
            val style = if (accent.overlay != 0) accent.overlay else {
                val tones = accent.tones(activity, WarmPaperUi.isDark(activity))
                if (override(activity, tones)) R.style.ThemeOverlay_Ifboard_Accent_Custom
                else nearest(tones.fill).overlay
            }
            activity.theme.applyStyle(style, true)
        }

        /** 把 ifb_accent_custom* 这几个颜色资源换成 [tones]。安卓 11 以下做不到 */
        private fun override(activity: Activity, tones: Tones): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
            return runCatching {
                val loader = AccentLoader.create(
                    activity, mapOf(
                        R.color.ifb_accent_custom to tones.fill,
                        R.color.ifb_accent_custom_on to tones.on,
                        R.color.ifb_accent_custom_ink to tones.ink,
                        R.color.ifb_accent_custom_soft to tones.soft
                    )
                ) ?: return false
                loaders.put(activity, loader)?.let { activity.resources.removeLoaders(it) }
                activity.resources.addLoaders(loader)
                true
            }.onFailure { Timber.w(it, "accent override failed") }.getOrDefault(false)
        }

        /** 换不了资源的旧系统：弹窗里的系统控件用最接近的一种预设，其余地方仍是准的 */
        private fun nearest(@ColorInt color: Int) =
            entries.filter { it.overlay != 0 }.minBy { PlateColor.distance(it.seed, color) }
    }
}
