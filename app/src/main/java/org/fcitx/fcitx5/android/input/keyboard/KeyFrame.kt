/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 按键自己的外框。ClearFlow 这类键盘的字母格紧紧挨着，两侧的功能键又要留出间隔、占两行高，
 * 统一的按键间距做不到。
 */
package org.fcitx.fcitx5.android.input.keyboard

/**
 * 留边单位是 dp。[corners] 按 左上、右上、右下、左下 的顺序写哪几个角要圆，圆多少跟随主题里的按键圆角。
 * @param pill 两头全圆（回车、符号键）
 * @param rowSpan 从所在的行往下占几行；占多行的键只能放在一行的开头或结尾，下面几行用 [GapKey] 留位置
 */
class KeyFrame(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val corners: Int = ALL,
    val pill: Boolean = false,
    val rowSpan: Int = 1
) {
    companion object {
        const val TOP_LEFT = 1
        const val TOP_RIGHT = 2
        const val BOTTOM_RIGHT = 4
        const val BOTTOM_LEFT = 8
        const val ALL = 15
    }
}

internal fun <T : KeyDef> T.framed(frame: KeyFrame): T = apply { appearance.frame = frame }

/** 只占位置、看不见也按不到 */
class GapKey(percentWidth: Float) : KeyDef(
    Appearance.Text("", textSize = 1f, percentWidth = percentWidth, border = Appearance.Border.Off, margin = false),
    emptySet()
)
