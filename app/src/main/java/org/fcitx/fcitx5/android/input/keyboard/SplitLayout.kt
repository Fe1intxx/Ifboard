/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 分体键盘从哪个键开始算右半边。
 */
package org.fcitx.fcitx5.android.input.keyboard

internal object SplitLayout {
    /**
     * @param widths 一行里每个键占键盘宽度的比例；0 表示「剩下的都归它」（空格）
     * @return 右半边第一个键的位置；-1 表示这一行不用留空（空格会自己把中间填满）
     */
    fun splitIndex(widths: FloatArray): Int {
        if (widths.size < 2) return -1
        val sum = widths.sum()
        var x = if (widths.any { it == 0f }) 0f else (1f - sum) / 2f
        for (i in widths.indices) {
            if (widths[i] == 0f) return -1
            // 偶数个键正好从中间分；奇数个时中间那个键归左边（T G B 在左，Y H N 在右）
            if (i > 0 && x >= 0.5f - 1e-3f) return i
            x += widths[i]
        }
        return -1
    }
}
