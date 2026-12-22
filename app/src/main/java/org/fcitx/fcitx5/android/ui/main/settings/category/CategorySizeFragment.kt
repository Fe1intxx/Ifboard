/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「键盘大小」分类页
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute

class CategorySizeFragment : CategoryPreferenceFragment(AppPrefs.getInstance().keyboard, AppPrefs.getInstance().advanced) {

    private val args by lazyRoute<SettingsRoute.CategorySize>()

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val kb = AppPrefs.getInstance().keyboard
        screen.addSection("高度") {
            addManaged(kb, "keyboard_height_percent")
            addManaged(AppPrefs.getInstance().advanced, "keyboard_height_percent_base")
        }
        screen.addSection("留白") {
            addManaged(kb, "keyboard_side_padding", "keyboard_bottom_padding")
        }
    }
}
