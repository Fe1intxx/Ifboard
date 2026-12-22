/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.utils

import androidx.navigation.NavController
import androidx.navigation.navOptions
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs

fun <T : Any> NavController.navigateWithAnim(route: T) {
    if (AppPrefs.getInstance().advanced.disableAnimation.getValue()) {
        navigate(route)
        return
    }
    navigate(route, navOptions {
        anim {
            enter = R.animator.ifb_page_enter
            exit = R.animator.ifb_page_exit
            popEnter = R.animator.ifb_page_pop_enter
            popExit = R.animator.ifb_page_pop_exit
        }
    })
}
