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
    }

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
                    endOfParent(dp(5))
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
        lp.endToStart = ext?.id ?: ConstraintLayout.LayoutParams.UNSET
        lp.endToEnd = if (ext == null) ConstraintLayout.LayoutParams.PARENT_ID else ConstraintLayout.LayoutParams.UNSET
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
    }
}
