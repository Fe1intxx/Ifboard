/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.bar.ui

import android.content.Context
import android.graphics.Typeface
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.after
import splitties.views.dsl.constraintlayout.before
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.centerVertically
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.matchConstraints
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.Ui
import splitties.views.dsl.core.add
import splitties.views.dsl.core.textView
import splitties.views.dsl.core.wrapContent
import splitties.views.gravityVerticalCenter

class TitleUi(override val ctx: Context, theme: Theme) : Ui {

    private val backButton = ToolButton(ctx, R.drawable.ic_baseline_arrow_back_24, theme).apply {
        contentDescription = ctx.getString(R.string.back_to_keyboard)
        id = View.generateViewId()
    }

    /** 返回键在右边（设置「面板返回键放在右边」） */
    private var backOnRight = false

    private val titleText = textView {
        typeface = Typeface.defaultFromStyle(Typeface.BOLD)
        setTextColor(theme.altKeyTextColor)
        gravity = gravityVerticalCenter
        textSize = 16f
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private var extension: View? = null
    private var badge: View? = null

    override val root = constraintLayout {
        add(backButton, lParams(dp(40), dp(40)) {
            topOfParent()
            startOfParent()
            bottomOfParent()
        })
        add(titleText, lParams(wrapContent, dp(40)) {
            topOfParent()
            after(backButton, dp(8))
            bottomOfParent()
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            horizontalBias = 0f
            constrainedWidth = true
        })
    }

    /** 每次打开面板前调用：按设置把返回键放到左边或右边（要在 [addExtension] 之前调用） */
    fun setBackOnRight(right: Boolean) {
        if (right == backOnRight) return
        backOnRight = right
        val unset = ConstraintLayout.LayoutParams.UNSET
        val parent = ConstraintLayout.LayoutParams.PARENT_ID
        val blp = backButton.layoutParams as ConstraintLayout.LayoutParams
        if (right) {
            blp.startToStart = unset
            blp.endToEnd = parent
        } else {
            blp.endToEnd = unset
            blp.startToStart = parent
        }
        backButton.layoutParams = blp
        val tlp = titleText.layoutParams as ConstraintLayout.LayoutParams
        if (right) {
            tlp.startToEnd = unset
            tlp.startToStart = parent
            tlp.marginStart = ctx.dp(16)
        } else {
            tlp.startToStart = unset
            tlp.startToEnd = backButton.id
            tlp.marginStart = ctx.dp(8)
        }
        titleText.layoutParams = tlp
        extension?.let { ext ->
            if (titleText.isVisible) {
                val elp = ext.layoutParams as ConstraintLayout.LayoutParams
                placeExtensionEnd(elp)
                ext.layoutParams = elp
            }
        }
        boundTitle(extension)
    }

    /** 带标题的面板：扩展按钮贴右边；返回键在右边时排在返回键左边 */
    private fun placeExtensionEnd(lp: ConstraintLayout.LayoutParams) {
        val unset = ConstraintLayout.LayoutParams.UNSET
        if (backOnRight) {
            lp.endToEnd = unset
            lp.endToStart = backButton.id
            lp.marginEnd = ctx.dp(4)
        } else {
            lp.endToStart = unset
            lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            lp.marginEnd = ctx.dp(5)
        }
    }

    fun setReturnButtonOnClickListener(block: () -> Unit) {
        backButton.setOnClickListener {
            block()
        }
    }

    fun setTitle(title: String) {
        titleText.text = title
    }

    fun addExtension(view: View, showTitle: Boolean) {
        if (extension != null) {
            throw IllegalStateException("TitleBar extension is already present")
        }
        backButton.isVisible = showTitle
        titleText.isVisible = showTitle
        extension = view
        if (showTitle) boundTitle(view)
        root.run {
            add(view, lParams(if (showTitle) wrapContent else matchConstraints, dp(40)) {
                centerVertically()
                if (showTitle) {
                    placeExtensionEnd(this)
                } else {
                    centerHorizontally()
                }
            })
        }
    }

    /** 标题不能压到右边的按钮上，放不下就省略 */
    private fun boundTitle(ext: View?) {
        if (ext != null && ext.id == View.NO_ID) ext.id = View.generateViewId()
        val lp = titleText.layoutParams as ConstraintLayout.LayoutParams
        // 右边依次是：扩展按钮（有的话）→ 返回键（放在右边时）→ 面板边缘
        lp.endToStart = ext?.id ?: (if (backOnRight) backButton.id else ConstraintLayout.LayoutParams.UNSET)
        lp.endToEnd = if (ext == null && !backOnRight) ConstraintLayout.LayoutParams.PARENT_ID else ConstraintLayout.LayoutParams.UNSET
        titleText.layoutParams = lp
    }

    /** 在标题和扩展按钮之间放一枚小标签；要在 [addExtension] 之后调用 */
    fun addBadge(view: View) {
        val ext = extension ?: return
        badge = view
        root.run {
            add(view, lParams(matchConstraints, wrapContent) {
                centerVertically()
                after(titleText, dp(8))
                before(ext, dp(4))
                horizontalBias = 0f
                matchConstraintDefaultWidth = ConstraintLayout.LayoutParams.MATCH_CONSTRAINT_WRAP
            })
        }
    }

    fun removeExtension() {
        badge?.let {
            root.removeView(it)
            badge = null
        }
        extension?.let {
            root.removeView(it)
            extension = null
            boundTitle(null)
        }
        // 不带标题的面板（磁贴页、表情）会把返回键和标题藏起来；下一个面板不一定有扩展按钮，在这里放回来
        backButton.isVisible = true
        titleText.isVisible = true
    }
}
