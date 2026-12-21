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
                "space_swipe_move_cursor",
                "swipe_symbol_behavior"
            )
            addKeyedPreference(
                key = "ifb_keys_swipe_actions",
                title = "按键下滑动作",
                summary = "下滑要滑多远，以及给字母键指定下滑时做什么：全选、复制、粘贴、语音、单手模式，或输入一段自定义文字（默认关闭）"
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
