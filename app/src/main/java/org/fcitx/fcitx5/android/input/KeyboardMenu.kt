/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Ifboard contributors
 */
package org.fcitx.fcitx5.android.input

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.PopupMenu
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.utils.styledColorCompat

/** 键盘上弹出菜单用的上下文：深浅跟着键盘主题走，不看系统的深色模式，也不用手机厂商改过的菜单样式 */
fun Context.keyboardMenuContext(): Context = ContextThemeWrapper(
    this,
    if (ThemeManager.activeTheme.isDark) R.style.KeyboardMenu_Dark else R.style.KeyboardMenu_Light
)

/**
 * 键盘上用的弹出菜单。有的手机（如 vivo）的菜单项布局不看主题，文字固定画成浅色主题的深灰色，
 * 不可点的项还会整体变淡；所以弹出前直接给每一项的文字上色，标题行改成可点（点了只是关掉菜单）。
 */
class KeyboardPopupMenu(context: Context, anchor: View) : PopupMenu(context.keyboardMenuContext(), anchor) {
    private val textColor = context.keyboardMenuContext().styledColorCompat(android.R.attr.textColorPrimary)

    override fun show() {
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val title = item.title ?: continue
            if (title.isEmpty() || title.startsWith("─")) continue
            if (!item.isEnabled) {
                item.isEnabled = true
                item.setOnMenuItemClickListener { true }
            }
            val colored = title is Spanned &&
                title.getSpans(0, title.length, ForegroundColorSpan::class.java).isNotEmpty()
            if (!colored) item.title = SpannableString(title).apply {
                setSpan(ForegroundColorSpan(textColor), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            }
        }
        super.show()
    }
}
