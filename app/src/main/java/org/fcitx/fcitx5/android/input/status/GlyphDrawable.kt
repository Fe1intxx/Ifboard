/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.status

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build

/** 一两个字当图标用：没有图标的状态开关直接写出「简」「半」，和普通图标一样能着色、能缩放 */
class GlyphDrawable(private val text: String, density: Float) : Drawable() {

    private val size = (24 * density).toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.DEFAULT, 600, false)
        else Typeface.DEFAULT_BOLD
    }
    private val ink = Rect()

    /** 「，。」「,.」只占格子的一角：收紧间距，再放大一点 */
    private val punct = text.none(Char::isLetterOrDigit)

    override fun onBoundsChange(bounds: Rect) {
        // 先按大字量一次墨迹，再缩到放得下；标点的墨迹小，封顶免得放得太大
        if (punct) paint.letterSpacing = if (text.all { it.code > 0x2000 }) -0.4f else -0.02f
        val h = bounds.height().toFloat()
        paint.textSize = h
        paint.getTextBounds(text, 0, text.length, ink)
        val fit = minOf(bounds.width() * 0.84f / ink.width().coerceAtLeast(1), h * 0.8f / ink.height().coerceAtLeast(1))
        paint.textSize = h * minOf(fit, if (punct) 1.5f else 1f)
        paint.getTextBounds(text, 0, text.length, ink)
    }

    override fun draw(canvas: Canvas) = canvas.drawText(
        text, bounds.exactCenterX() - ink.exactCenterX(), bounds.exactCenterY() - ink.exactCenterY(), paint
    )

    override fun getIntrinsicWidth() = size

    override fun getIntrinsicHeight() = size

    override fun setTintList(tint: ColorStateList?) {
        paint.color = tint?.defaultColor ?: Color.WHITE
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
