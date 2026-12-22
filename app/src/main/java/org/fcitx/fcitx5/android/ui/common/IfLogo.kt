/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ui.common

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/** Ifboard 的图标 */
fun ifLogoBadge(ctx: Context, sizeDp: Float): View {
    val sizePx = WarmPaperUi.dp(ctx, sizeDp)
    val inset = WarmPaperUi.dp(ctx, sizeDp * 0.14f)
    val inner = FrameLayout(ctx).apply {
        background = GradientDrawable().apply {
            cornerRadius = WarmPaperUi.dpf(ctx, sizeDp * 0.18f)
            setColor(0xFFFAF9F5.toInt())
        }
    }
    inner.addView(TextView(ctx).apply {
        text = "If"
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        // 图标里的字不跟系统字号变大，否则会撑出框
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp * 0.39f)
        setTextColor(0xFFC6613F.toInt())
        gravity = Gravity.CENTER
        includeFontPadding = false
    }, FrameLayout.LayoutParams(-1, -1))
    val dotSize = WarmPaperUi.dp(ctx, sizeDp * 0.12f)
    inner.addView(View(ctx).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFF7D8B6A.toInt())
        }
    }, FrameLayout.LayoutParams(dotSize, dotSize, Gravity.TOP or Gravity.END).apply {
        topMargin = WarmPaperUi.dp(ctx, sizeDp * 0.11f)
        marginEnd = topMargin
    })
    return FrameLayout(ctx).apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFFE38667.toInt(), 0xFFBC5736.toInt())
        ).apply { cornerRadius = WarmPaperUi.dpf(ctx, sizeDp * 0.27f) }
        addView(inner, FrameLayout.LayoutParams(sizePx - inset * 2, sizePx - inset * 2, Gravity.CENTER))
    }
}
