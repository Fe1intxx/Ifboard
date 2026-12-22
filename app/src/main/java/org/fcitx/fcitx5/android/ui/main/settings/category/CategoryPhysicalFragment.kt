/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「实体键盘」分类页 —— 外接键盘的快捷键和悬浮候选窗
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class CategoryPhysicalFragment : CategoryPreferenceFragment(AppPrefs.getInstance().candidates) {

    private val args by lazyRoute<SettingsRoute.CategoryPhysical>()

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        screen.addSection("快捷键") {
            addKeyedPreference(
                key = "ifb_keys_global_config",
                title = "快捷键与默认状态",
                summary = "中英切换、翻页快捷键，打开时默认中文还是英文"
            ) {
                navigateWithAnim(SettingsRoute.GlobalConfig)
            }
        }
        screen.addSection("悬浮候选窗") {
            addAllManaged(AppPrefs.getInstance().candidates)
        }
    }
}
