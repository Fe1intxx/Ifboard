/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 自动填充收成图标时，临时占用哪个按钮。长按图标仍执行原来那个按钮的功能。
 */
package org.fcitx.fcitx5.android.input.bar

import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum

enum class AutofillPlace(override val stringRes: Int) : ManagedPreferenceEnum {
    /** 菜单栏最右边那个，不管用户在那里放了什么 */
    NextToVoice(R.string.ifb_autofill_place_next_to_voice),
    VoiceKey(R.string.ifb_autofill_place_voice_key)
}
