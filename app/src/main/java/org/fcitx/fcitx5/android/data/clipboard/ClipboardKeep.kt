/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Ifboard Contributors
 */
package org.fcitx.fcitx5.android.data.clipboard

import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceEnum

/** 剪贴板记录（没固定的文字、键盘里显示的截图）保留多久，超过就自动清理；[ms] 为 0 表示一直保留 */
enum class ClipboardKeep(override val stringRes: Int, val ms: Long) : ManagedPreferenceEnum {
    Hour1(R.string.ifb_keep_1h, 60L * 60 * 1000),
    Day1(R.string.ifb_keep_1d, 24L * 60 * 60 * 1000),
    Day3(R.string.ifb_keep_3d, 3L * 24 * 60 * 60 * 1000),
    Day7(R.string.ifb_keep_7d, 7L * 24 * 60 * 60 * 1000),
    Day30(R.string.ifb_keep_30d, 30L * 24 * 60 * 60 * 1000),
    Forever(R.string.ifb_keep_forever, 0L);

    /** 早于这个时间的记录要清理；一直保留时为 null */
    fun cutoff(now: Long): Long? = if (ms > 0) now - ms else null
}
