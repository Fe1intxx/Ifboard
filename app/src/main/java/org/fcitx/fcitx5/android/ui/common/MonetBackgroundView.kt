/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 设置页的底色。和顶栏同一个颜色，整页连成一片。
 */
package org.fcitx.fcitx5.android.ui.common

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import android.view.View

class MonetBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    init {
        setBackgroundColor(WarmPaperUi.palette(context).canvas)
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        setBackgroundColor(WarmPaperUi.palette(context).canvas)
    }
}
