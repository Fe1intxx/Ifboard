/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 英文键盘可选布局。ClearFlow 与 KASROZ 是为滑行输入重排的 5×6 布局，只在英文键盘上生效，
 * 中文（拼音 / 双拼）仍用 QWERTY。滑行识别按按键的实际位置计算，换布局不用另外训练。
 *
 * ClearFlow: https://clearflowkeyboard.github.io （Public Domain）
 * KASROZ:    https://github.com/futo-org/futo-keyboard-layouts （Apache-2.0，仅取字母排列）
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum
import org.fcitx.fcitx5.android.input.keyboard.KeyDef.Appearance.Variant

enum class EnglishLayout(override val stringRes: Int, internal val rows: List<String>) : ManagedPreferenceEnum {
    Qwerty(R.string.english_layout_qwerty, emptyList()),
    ClearFlow(R.string.english_layout_clearflow, listOf("QWCJ", "YOHEVU", "XRTALB", "FSINDZ", "PMGK")),
    Kasroz(R.string.english_layout_kasroz, listOf("GDNM", "KASROZ", "HETIUF", "YCLPBQ", "WVXJ"));

    /** 两侧是功能键与空格，中间 6 列是字母；四个角放常用标点 */
    internal fun keys(): List<List<KeyDef>> {
        if (rows.isEmpty()) return TextKeyboard.Layout
        return buildCompactGlideKeys(rows)
    }

    companion object {
        private const val SIDE = 0.1575f
        private const val LETTER = 0.1141667f

        /**
         * 5×6 滑行专用布局（ClearFlow / KASROZ 共用），排法与 Gboard 一致：字母格紧挨着连成一片，
         * 退格和两边的空格占两行高。字母不带下滑符号，这样往下划一格也能当成滑行；
         * 用户自己给某个字母设了下滑动作时仍然有效。
         */
        internal fun buildCompactGlideKeys(rows: List<String>): List<List<KeyDef>> {
            fun <T : KeyDef> T.cell(corner: Int = 0) = framed(KeyFrame(1f, 1f, 1f, 1f, corner))
            fun <T : KeyDef> T.left(span: Int = 1, pill: Boolean = false) =
                framed(KeyFrame(8f, 1f, 8f, 5f, pill = pill, rowSpan = span))
            fun <T : KeyDef> T.right(span: Int = 1, pill: Boolean = false) =
                framed(KeyFrame(8f, 1f, 8f, if (pill) 1f else 5f, pill = pill, rowSpan = span))
            fun letters(row: Int) = rows[row].map {
                AlphabetKey(it.toString(), "", percentWidth = LETTER, textSize = 27f).cell()
            }
            return listOf(
                listOf(CapsKey(SIDE).left(), SymbolKey("!", LETTER).cell(KeyFrame.TOP_LEFT)) + letters(0) +
                    listOf(SymbolKey("?", LETTER).cell(KeyFrame.TOP_RIGHT), BackspaceKey(SIDE).right(span = 2)),
                listOf<KeyDef>(LanguageKey(SIDE, Variant.Alternative).left()) + letters(1) + GapKey(SIDE),
                listOf<KeyDef>(SpaceKey.side(SIDE, R.id.button_space).left(span = 2)) + letters(2) +
                    SpaceKey.side(SIDE, -1).right(span = 2),
                listOf<KeyDef>(GapKey(SIDE)) + letters(3) + GapKey(SIDE),
                listOf(
                    LayoutSwitchKey("?123", GboardSymbolKeyboard.Page1Name, SIDE).left(pill = true),
                    CommaKey(LETTER, Variant.Normal).cell(KeyFrame.BOTTOM_LEFT)
                ) + letters(4) + listOf(
                    SymbolKey(".", LETTER).cell(KeyFrame.BOTTOM_RIGHT),
                    ReturnKey(SIDE).right(pill = true)
                )
            )
        }
    }
}
