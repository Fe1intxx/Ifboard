/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「菜单栏与磁贴」设置页，和键盘里的编辑界面是同一个
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.status.QuickActionEditor
import org.fcitx.fcitx5.android.ui.common.WarmPaperUi
import kotlin.math.max

class QuickActionFragment : Fragment() {

    private var editor: QuickActionEditor? = null
    private var toolbar: View? = null

    /** 内容从顶栏下面开始，滚动时可以滑进它后面 */
    private val underToolbar = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> makeRoom(v) }

    private fun makeRoom(bar: View) {
        val top = maxOf(bar.bottom, bar.height) + WarmPaperUi.dp(bar.context, 4f)
        editor?.view?.run { if (bar.height > 0 && paddingTop != top) post { updatePadding(top = top); scrollToPosition(0) } }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val p = WarmPaperUi.palette(ctx)
        val e = QuickActionEditor(ctx, QuickActionEditor.Colors(p.text, p.muted, p.cardBg, p.brandInk, null, 16f))
        editor = e
        val side = WarmPaperUi.dp(ctx, 12f)
        e.view.setPadding(side, WarmPaperUi.dp(ctx, 92f), side, side)
        ViewCompat.setOnApplyWindowInsetsListener(e.view) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val gestures = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures())
            v.updatePadding(bottom = max(nav.bottom, gestures.bottom) + WarmPaperUi.dp(ctx, 20f))
            insets
        }
        toolbar = activity?.findViewById<View>(R.id.toolbar)?.also {
            makeRoom(it)
            it.addOnLayoutChangeListener(underToolbar)
        }
        return e.view
    }

    // 从键盘里也能改，每次回来都重新读
    override fun onResume() {
        super.onResume()
        editor?.load()
    }

    override fun onDestroyView() {
        toolbar?.removeOnLayoutChangeListener(underToolbar)
        toolbar = null
        editor = null
        super.onDestroyView()
    }
}
