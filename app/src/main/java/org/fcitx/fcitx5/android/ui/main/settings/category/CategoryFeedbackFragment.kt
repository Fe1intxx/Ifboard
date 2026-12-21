/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「声音与振动」分类页
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.main.settings.SettingsRoute
import org.fcitx.fcitx5.android.utils.lazyRoute

class CategoryFeedbackFragment : CategoryPreferenceFragment(AppPrefs.getInstance().keyboard) {

    private val args by lazyRoute<SettingsRoute.CategoryFeedback>()

    override fun highlightTargetKey(): String? = args.highlightKey

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val kb = AppPrefs.getInstance().keyboard
        screen.addSection("振动") {
            addManaged(
                kb,
                "haptic_on_keypress",
                "haptic_on_keyup",
                "haptic_on_repeat",
                "button_vibration_press_milliseconds",
                "button_vibration_press_amplitude"
            )
        }
        screen.addSection("按键音") {
            addManaged(kb, "sound_on_keypress", "button_sound_volume")
        }
        screen.addSection("按键气泡") {
            addManaged(kb, "popup_on_key_press")
        }
    }
}
