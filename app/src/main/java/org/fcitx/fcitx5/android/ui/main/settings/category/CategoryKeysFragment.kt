/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「按键与手势」分类页 —— 滑行、长按、下滑、键盘行为与实体键盘快捷键。
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute
import org.fcitx.fcitx5.android.utils.navigateWithAnim

class CategoryKeysFragment : CategoryPreferenceFragment(AppPrefs.getInstance().keyboard) {

    private val args by lazyRoute<SettingsRoute.CategoryKeys>()

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val kb = AppPrefs.getInstance().keyboard

        screen.addSection("盲打与误触") {
            addManaged(kb, "ifb_smart_target", "ifb_touch_model")
        }

        screen.addSection("滑动与长按") {
            addManaged(
                kb,
                "glide_typing",
                "glide_sensitivity",
                "glide_typing_trail",
                "space_long_press_behavior",
                "space_swipe_move_cursor"
            )
            // 「往哪边滑」和「每个键滑出什么」原来分在两处，合到一页
            addKeyedPreference(
                key = "ifb_keys_swipe_actions",
                title = "字母键上滑 / 下滑",
                summary = "往上还是往下滑、要滑多远；每个键默认滑出键帽角上的符号，也可以改成复制、粘贴，或你自己的文字和符号"
            ) {
                navigateWithAnim(SettingsRoute.KeySwipe)
            }
            addManaged(
                kb,
                "keyboard_long_press_delay",
                "expand_keypress_area"
            )
        }

        screen.addSection("键盘行为") {
            addManaged(
                kb,
                "floating_keyboard",
                "expand_toolbar_by_default",
                "ifb_panel_back_right",
                "ifb_remember_number_pad",
                "toolbar_num_row_on_password",
                "inline_suggestions",
                "ifb_inline_suggestions_compact",
                "ifb_inline_suggestions_place",
                "reset_keyboard_on_focus_change",
                "keep_keyboard_letters_uppercase"
            )
        }

        screen.addSection("实体键盘与快捷键") {
            addKeyedPreference(
                key = "ifb_keys_global_config",
                title = "全局选项与实体键盘快捷键",
                summary = "外接键盘的中英切换、翻页快捷键与默认输入状态"
            ) {
                navigateWithAnim(SettingsRoute.GlobalConfig)
            }
        }
    }
}
