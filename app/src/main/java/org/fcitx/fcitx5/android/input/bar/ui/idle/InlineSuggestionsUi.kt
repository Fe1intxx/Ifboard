/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.bar.ui.idle

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.inline.InlineContentView
import androidx.annotation.RequiresApi
import androidx.core.view.updateLayoutParams
import com.google.android.flexbox.FlexWrap
import com.google.android.flexbox.FlexboxLayout
import com.google.android.flexbox.JustifyContent
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.before
import splitties.views.dsl.constraintlayout.centerOn
import splitties.views.dsl.constraintlayout.centerVertically
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.matchConstraints
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.core.Ui
import splitties.views.dsl.core.add
import splitties.views.dsl.core.frameLayout
import splitties.views.dsl.core.horizontalMargin
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import kotlin.math.abs

class InlineSuggestionsUi(override val ctx: Context) : Ui {

    private val scrollView = ctx.view(::HorizontalScrollView) {
        isFillViewport = true
        scrollBarSize = dp(1)
    }

    private val scrollableContentViews = mutableListOf<InlineContentView>()

    private val scrollSurfaceView = ctx.view(::SurfaceView) {
        setZOrderOnTop(true)
        // 收成图标时这一层是隐藏的，点开才有 surface，而且往往比建议本身晚建好：建好后把建议都挂上来
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    scrollableContentViews.forEach { v -> v.surfaceControl?.let(::attachToClip) }
                }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

            override fun surfaceDestroyed(holder: SurfaceHolder) {}
        })
    }

    /** 把一条建议挂到裁剪层下面。裁剪层还没建好就先不动，等它建好再挂；挂到空处会整条看不见也点不动 */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun attachToClip(surfaceControl: SurfaceControl) {
        val parent = scrollSurfaceView.surfaceControl?.takeIf { it.isValid } ?: return
        if (!surfaceControl.isValid) return
        SurfaceControl.Transaction().reparent(surfaceControl, parent).apply()
    }

    private val pinnedView = frameLayout { }

    private var pinnedContentView: InlineContentView? = null

    /** 用户把整条建议左右划走了 */
    var onSwipedAway: (() -> Unit)? = null

    private val content = constraintLayout {
        add(scrollView, lParams(matchConstraints, matchParent) {
            startOfParent()
            before(pinnedView)
            centerVertically()
        })
        add(scrollSurfaceView, lParams(matchConstraints, matchParent) {
            centerOn(scrollView)
        })
        add(pinnedView, lParams(wrapContent, matchParent) {
            endOfParent()
            centerVertically()
        })
    }

    /**
     * 建议由密码管理器自己的进程画，手指先落在它那边；横着滑起来后系统才把触摸交还给键盘，
     * 所以从收到的第一个事件开始算距离。内容比一屏宽时先照常滚动，滚到头了才算划走。
     */
    override val root: FrameLayout = object : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var dragging = false
        private var tracker: VelocityTracker? = null

        private fun wantsDrag(e: MotionEvent): Boolean {
            val dx = e.x - downX
            return abs(dx) > slop && abs(dx) > abs(e.y - downY) * 1.2f &&
                !scrollView.canScrollHorizontally(if (dx > 0) -1 else 1)
        }

        private fun track(e: MotionEvent) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                tracker?.recycle()
                tracker = VelocityTracker.obtain()
                downX = e.x
                downY = e.y
                dragging = false
                content.animate().cancel()
            }
            tracker?.addMovement(e)
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            track(e)
            if (e.actionMasked == MotionEvent.ACTION_MOVE && wantsDrag(e)) startDrag(e)
            return dragging
        }

        private fun startDrag(e: MotionEvent) {
            dragging = true
            downX = e.x
            parent?.requestDisallowInterceptTouchEvent(true)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_DOWN) track(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && wantsDrag(e)) startDrag(e)
                    if (dragging) content.translationX = e.x - downX
                }
                MotionEvent.ACTION_UP -> if (dragging) {
                    tracker?.computeCurrentVelocity(1000)
                    val v = tracker?.xVelocity ?: 0f
                    val dx = content.translationX
                    val flung = abs(v) > dp(500) && v * dx > 0 && abs(dx) > slop
                    finish(abs(dx) > width * 0.25f || flung)
                }
                MotionEvent.ACTION_CANCEL -> if (dragging) finish(false)
            }
            return true
        }

        private fun finish(away: Boolean) {
            dragging = false
            tracker?.recycle()
            tracker = null
            if (away) {
                val to = if (content.translationX > 0) width.toFloat() else -width.toFloat()
                content.animate().translationX(to).setDuration(120).withEndAction {
                    onSwipedAway?.invoke()
                    content.translationX = 0f
                }
            } else {
                content.animate().translationX(0f).setDuration(150).withEndAction(null)
            }
        }
    }.apply {
        add(content, FrameLayout.LayoutParams(matchParent, matchParent))
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun clearScrollView() {
        scrollView.scrollTo(0, 0)
        scrollView.removeAllViews()
        scrollableContentViews.forEach { v ->
            v.surfaceControl?.let { sc ->
                SurfaceControl.Transaction().reparent(sc, null).apply()
            }
        }
        scrollableContentViews.clear()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun clearPinnedView() {
        pinnedView.removeAllViews()
        pinnedContentView = null
    }

    /** 键盘换颜色重建时，把已经送到的建议整个搬过来。系统不会再送第二遍，不搬就没了 */
    @RequiresApi(Build.VERSION_CODES.R)
    fun adopt(old: InlineSuggestionsUi) {
        val pinned = old.pinnedContentView
        val views = old.scrollableContentViews.toList()
        old.clear()
        views.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        setPinnedView(pinned)
        setScrollableViews(views)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun clear() {
        clearScrollView()
        clearPinnedView()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun setPinnedView(view: InlineContentView?) {
        pinnedView.removeAllViews()
        pinnedContentView = view?.also {
            pinnedView.addView(it)
            it.updateLayoutParams<FrameLayout.LayoutParams> {
                horizontalMargin = ctx.dp(10)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun setScrollableViews(views: List<InlineContentView?>) {
        clearScrollView()
        val flexbox = view(::FlexboxLayout) {
            flexWrap = FlexWrap.NOWRAP
            justifyContent = JustifyContent.CENTER
        }
        views.forEach {
            if (it == null) return@forEach
            scrollableContentViews.add(it)
            it.setSurfaceControlCallback(object : InlineContentView.SurfaceControlCallback {
                override fun onCreated(surfaceControl: SurfaceControl) = attachToClip(surfaceControl)

                override fun onDestroyed(surfaceControl: SurfaceControl) {}
            })
            flexbox.addView(it)
            it.updateLayoutParams<FlexboxLayout.LayoutParams> {
                flexShrink = 0f
            }
        }
        scrollView.apply {
            scrollTo(0, 0)
            removeAllViews()
            add(flexbox, lParams(wrapContent, matchParent))
        }
    }
}
