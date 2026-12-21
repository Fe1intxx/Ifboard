/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

/** Temporarily overrides key margins while a keyboard builds its key views (e.g. tighter numpad like Gboard) */
object KeyMarginOverride {
    var dp: Float? = null

    /** 九键这类格子布局：?123、回车也按普通圆角画，不画成胶囊（窄格子里会变成正圆，和旁边的键不搭） */
    var noPill: Boolean = false

    /** 格子键盘自己的圆角（外观里「九键和九宫格数字按键形状」）；null 时用字母键盘的 */
    var radiusDp: Float? = null
}
