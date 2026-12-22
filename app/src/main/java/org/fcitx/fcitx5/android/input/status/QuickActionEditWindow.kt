/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.status

import android.view.View
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import org.fcitx.fcitx5.android.input.dependency.theme
import org.fcitx.fcitx5.android.input.keyboard.GboardFont
import org.fcitx.fcitx5.android.input.wm.InputWindow
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.mechdancer.dependency.manager.must
import splitties.dimensions.dp
import splitties.views.dsl.core.add
import splitties.views.dsl.core.horizontalLayout
import splitties.views.dsl.core.lParams

/** 键盘里的「编辑菜单栏与磁贴」，内容见 [QuickActionEditor] */
class QuickActionEditWindow : InputWindow.ExtendedInputWindow<QuickActionEditWindow>() {

    private val theme by manager.theme()
    private val windowManager: InputWindowManager by manager.must()

    private val keyBorder by ThemeManager.prefs.keyBorder

    override val title = "编辑菜单栏与磁贴"

    private val editor by lazy {
        QuickActionEditor(
            context,
            QuickActionEditor.Colors(
                theme.keyTextColor, theme.altKeyTextColor, theme.keyBackgroundColor, theme.accentTextColor,
                GboardFont.get(context), 15f
            )
        ).apply {
            if (!keyBorder) view.setBackgroundColor(theme.barColor)
            view.setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(8))
        }
    }

    override fun onCreateView(): View = editor.view

    private val doneButton by lazy {
        ToolButton(context, R.drawable.ic_gb_check, theme).apply {
            contentDescription = "完成"
            setOnClickListener { windowManager.attachWindow(StatusAreaWindow()) }
        }
    }

    private val barExtension by lazy {
        context.horizontalLayout {
            add(doneButton, lParams(dp(40), dp(40)))
        }
    }

    override fun onCreateBarExtension() = barExtension

    override val extendBehindNavBar = true

    override fun onBottomInsetChanged(bottomInset: Int) {
        editor.view.setPadding(context.dp(8), context.dp(4), context.dp(8), context.dp(8) + bottomInset)
    }

    override fun onAttached() = editor.load()

    override fun onDetached() {}
}
