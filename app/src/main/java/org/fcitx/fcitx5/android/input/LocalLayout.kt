/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 内容变了只重排自己。普通的 requestLayout 会一路通知到最外层，整个键盘跟着重新测量一遍；
 * 候选栏、拼音条每按一个键都在变，放到画之前自己排好，其他按键不用陪着算。
 */
package org.fcitx.fcitx5.android.input

import android.view.View
import android.view.ViewTreeObserver

class LocalLayout(private val view: View, private val relayout: () -> Unit) : ViewTreeObserver.OnPreDrawListener {

    private var observer: ViewTreeObserver? = null

    /** 返回 false 表示现在不能自己排（还没摆过，或不在界面上），要走普通流程 */
    fun request(): Boolean {
        if (!view.isAttachedToWindow || !view.isLaidOut || view.width <= 0 || view.height <= 0) return false
        // 上层已经在重新排了，跟着它走
        if ((view.parent as? View)?.isLayoutRequested != false) return false
        view.forceLayout()
        if (observer == null) observer = view.viewTreeObserver.also { it.addOnPreDrawListener(this) }
        view.invalidate()
        return true
    }

    fun cancel() {
        observer?.let { (if (it.isAlive) it else view.viewTreeObserver).removeOnPreDrawListener(this) }
        observer = null
    }

    override fun onPreDraw(): Boolean {
        cancel()
        // 这期间上层正常排过一次，就不用再排
        if (view.isLayoutRequested && view.isAttachedToWindow) relayout()
        return true
    }
}
