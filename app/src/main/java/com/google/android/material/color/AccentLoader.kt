/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.google.android.material.color

import android.content.Context
import android.content.res.loader.ResourcesLoader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * 运行时换掉几个颜色资源的值。Material 库自己的动态取色就是这么做的，但那个类没有公开，只能在同一个包里调用。
 * 只对写在默认 values 里、没有夜间版本的颜色有效。
 */
@RequiresApi(Build.VERSION_CODES.R)
object AccentLoader {
    fun create(context: Context, colors: Map<Int, Int>): ResourcesLoader? =
        ColorResourcesLoaderCreator.create(context, colors)
}
