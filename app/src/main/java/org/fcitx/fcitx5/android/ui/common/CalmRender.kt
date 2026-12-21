/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 下载进度每秒会变很多次，而一些页面一变就整片重建。这里放慢刷新，并且手指正按着按钮时先不重建，
 * 不然按钮在松手前被换掉，点「取消」没有反应。
 */
package org.fcitx.fcitx5.android.ui.common

import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private fun View.hasPressed(): Boolean = isPressed ||
    (this is ViewGroup && (0 until childCount).any { getChildAt(it).hasPressed() })

/** [roots] 是会被重建的视图；最后一个状态一定会显示出来 */
suspend fun <T> StateFlow<T>.collectCalmly(roots: () -> List<View?>, render: (T) -> Unit) {
    collect {
        while (roots().any { v -> v?.hasPressed() == true }) delay(50)
        render(value)
        delay(400)
    }
}
