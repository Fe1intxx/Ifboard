/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 设置界面的动效。数值取自 Material 3 的弹簧参数；只动缩放和位移，不触发重新排版
 */
package org.fcitx.fcitx5.android.ui.common

import android.animation.TimeInterpolator
import android.view.View
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** 用算式直接给出弹簧某一刻的位置，和普通动画一样跑，不用逐帧模拟。[damping] 要小于 1 */
class Spring(private val damping: Float, stiffness: Float) : TimeInterpolator {
    private val omega = sqrt(stiffness)

    /** 偏差小于 0.5% 就算停住 */
    val durationMs = (ln(200f / sqrt(1 - damping * damping)) / (damping * omega) * 1000).toLong()

    override fun getInterpolation(input: Float): Float {
        if (input >= 1f) return 1f
        val t = input * durationMs / 1000f
        val damped = omega * sqrt(1 - damping * damping)
        val decay = damping * omega
        return 1 - exp(-decay * t) * (cos(damped * t) + decay / damped * sin(damped * t))
    }

    companion object {
        /** 小东西：按钮松手、色块选中，带一点回弹 */
        val FAST = Spring(0.6f, 800f)
    }
}

object Motion {
    val enabled get() = !AppPrefs.getInstance().advanced.disableAnimation.getValue()

    /** 刚选中的小东西弹一下 */
    fun pop(view: View, from: Float = 0.8f) {
        if (!enabled) return
        view.scaleX = from
        view.scaleY = from
        view.animate().scaleX(1f).scaleY(1f).setInterpolator(Spring.FAST).setDuration(Spring.FAST.durationMs)
    }
}
