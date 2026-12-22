/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.setup

import android.content.Context
import org.fcitx.fcitx5.android.utils.InputMethodUtil

/**
 * 首次引导的页面。[required] 的两步没做完键盘就不能用，也只有它们会让引导自动弹出；
 * 后面几步是 Ifboard 的个性化设置，随时可以跳过。
 */
enum class SetupPage(val required: Boolean) {
    Enable(true), Select(true), Typing(false), Extras(false), Habits(false), Sync(false), Try(false);

    /** 带用户去做这一步 */
    fun start(context: Context) = when (this) {
        Enable -> InputMethodUtil.startSettingsActivity(context)
        Select -> InputMethodUtil.showPicker()
        else -> {}
    }

    fun isDone() = when (this) {
        Enable -> InputMethodUtil.isEnabled()
        Select -> InputMethodUtil.isSelected()
        else -> true
    }

    companion object {
        fun valueOf(value: Int) = entries[value]
        fun Int.isLastPage() = this == entries.size - 1
        fun hasUndonePage() = entries.any { !it.isDone() }
        fun firstUndonePage() = entries.firstOrNull { !it.isDone() }
    }
}
