/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ui.setup

import org.fcitx.fcitx5.android.ui.main.MainActivity

/**
 * 从新手引导里点进去的设置页。
 * [MainActivity] 是 singleTask，直接打开会把压在它上面的引导清掉，返回就回了桌面；
 * 这个叠在引导上面，返回还是引导刚才那一页
 */
class GuideSettingsActivity : MainActivity() {
    override val fromGuide = true
}
