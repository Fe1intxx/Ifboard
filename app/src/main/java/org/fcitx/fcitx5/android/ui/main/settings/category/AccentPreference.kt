/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 选主色的色块，按动态取色、暖色、冷色、中性分组；点了马上换，不用重开页面
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.flexbox.FlexWrap
import com.google.android.flexbox.FlexboxLayout
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ui.common.AppAccent
import org.fcitx.fcitx5.android.ui.common.Motion
import org.fcitx.fcitx5.android.ui.common.WarmPaperUi

class AccentPreference(context: Context, private val onPicked: () -> Unit) : Preference(context) {

    private val pref = AppPrefs.getInstance().advanced.appAccent

    init {
        key = pref.key
        isPersistent = false
        layoutResource = R.layout.ifb_pref_accent
        setTitle(R.string.ifb_accent_title)
        isSelectable = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val box = holder.findViewById(R.id.ifb_accent_box) as LinearLayout
        box.removeAllViews()
        val current = pref.getValue()
        val muted = WarmPaperUi.palette(context).muted
        val all = AppAccent.entries.filter { it.available }
        if (!expanded) {
            // 平时只露一行：正在用的排第一个
            box.addView(row((listOf(current) + all).distinct().filter { it != AppAccent.Custom }.take(3) + AppAccent.Custom, current))
            box.addView(toggle("更多颜色"))
            return
        }
        all.groupBy { it.group }.forEach { (group, list) ->
            box.addView(TextView(context).apply {
                // 没有动态取色的旧系统只剩「自己调」，用不着标题
                if (list.size == 1) visibility = View.GONE
                setText(group.label)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(muted)
                setPadding(0, WarmPaperUi.dp(context, 10f), 0, 0)
            })
            box.addView(row(list, current))
        }
        box.addView(toggle("收起"))
        // 弹过就算，滚出去再回来不用再弹。换色会连着刷新几次，所以晚一点清
        if (justPicked != null) box.postDelayed({ justPicked = null }, 300)
    }

    private var justPicked: AppAccent? = null
    private var expanded = false

    private fun row(list: List<AppAccent>, current: AppAccent) = FlexboxLayout(context).apply {
        flexWrap = FlexWrap.WRAP
        list.distinct().forEach { accent ->
            addView(swatch(accent, accent == current).also { if (accent == justPicked) Motion.pop(it.getChildAt(0)) })
        }
    }

    private fun toggle(label: String) = TextView(context).apply {
        text = label
        typeface = WarmPaperUi.MEDIUM
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(WarmPaperUi.palette(context).brandInk)
        gravity = Gravity.CENTER
        minHeight = WarmPaperUi.dp(context, 44f)
        background = WarmPaperUi.pillRipple(context, Color.TRANSPARENT)
        setOnClickListener {
            expanded = !expanded
            notifyChanged()
        }
    }

    private fun rainbow() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        gradientType = GradientDrawable.SWEEP_GRADIENT
        colors = IntArray(7) { Color.HSVToColor(floatArrayOf(it * 60f % 360f, 0.55f, 0.9f)) }
    }

    private fun swatch(accent: AppAccent, selected: Boolean): LinearLayout {
        val ctx = context
        val p = WarmPaperUi.palette(ctx)
        fun dp(v: Float) = WarmPaperUi.dp(ctx, v)
        fun oval(fill: Int, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != Color.TRANSPARENT) setStroke(dp(2f), stroke)
        }
        val tones = accent.tones(ctx, WarmPaperUi.isDark(ctx))
        val fill = tones.fill
        val ring = FrameLayout(ctx).apply {
            background = oval(Color.TRANSPARENT, if (selected) fill else Color.TRANSPARENT)
            addView(ImageView(ctx).apply {
                // 「自己调」没选中时是一圈彩虹，选中后就是调好的颜色
                background = if (accent == AppAccent.Custom && !selected) rainbow() else oval(fill)
                scaleType = ImageView.ScaleType.CENTER
                if (selected) {
                    setImageResource(R.drawable.ic_baseline_check_24)
                    imageTintList = ColorStateList.valueOf(tones.on)
                }
            }, FrameLayout.LayoutParams(dp(32f), dp(32f), Gravity.CENTER))
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6f), 0, dp(2f))
            isSelected = selected
            contentDescription = ctx.getString(accent.stringRes)
            addView(ring, LinearLayout.LayoutParams(dp(42f), dp(42f)))
            addView(TextView(ctx).apply {
                setText(accent.stringRes)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(if (selected) p.text else p.muted)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4f) })
            layoutParams = FlexboxLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT).apply { flexBasisPercent = 0.248f }
            WarmPaperUi.pressScale(this, 0.92f)
            setOnClickListener {
                if (accent == AppAccent.Custom) {
                    AccentPicker.show(ctx, AppAccent.customColor) { color ->
                        AppAccent.customColor = color
                        pref.setValue(AppAccent.Custom)
                        justPicked = AppAccent.Custom
                        onPicked()
                    }
                    return@setOnClickListener
                }
                if (pref.getValue() == accent) return@setOnClickListener
                pref.setValue(accent)
                justPicked = accent
                onPicked()
            }
        }
    }
}
