/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 键盘够宽时（手机横屏、平板），字母旁边再放一块数字区。
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import org.fcitx.fcitx5.android.data.theme.Theme

enum class SidePadPosition(override val stringRes: Int) : ManagedPreferenceEnum {
    Off(R.string.ifb_side_pad_off),
    Left(R.string.ifb_side_pad_left),
    Right(R.string.ifb_side_pad_right)
}

/** 数字从上往下怎么排 */
enum class SidePadOrder(override val stringRes: Int) : ManagedPreferenceEnum {
    Phone(R.string.ifb_side_pad_order_phone),
    Computer(R.string.ifb_side_pad_order_computer)
}

/** 字母旁边的数字区 */
@SuppressLint("ViewConstructor")
class SideNumberPad(context: Context, theme: Theme, val order: SidePadOrder) : BaseKeyboard(context, theme, rows(order)) {
    companion object {
        /** 数字区和字母之间空的宽度 */
        const val GAP = 0.03f

        private const val W = 1f / 3f

        private fun key(text: String, sym: Int, variant: KeyDef.Appearance.Variant = KeyDef.Appearance.Variant.Normal) =
            NumPadKey(text, sym, 22f, W, variant)

        /** 每一行的数字 */
        internal fun digits(order: SidePadOrder): List<IntRange> =
            listOf(1..3, 4..6, 7..9).let { if (order == SidePadOrder.Computer) it.reversed() else it }

        private fun rows(order: SidePadOrder): List<List<KeyDef>> =
            digits(order).map { row -> row.map { key("$it", 0xffb0 + it) } } + listOf(listOf(
                key(".", 0xffae, KeyDef.Appearance.Variant.Alternative),
                key("0", 0xffb0),
                key("@", 0x40, KeyDef.Appearance.Variant.Alternative)
            ))
    }
}
