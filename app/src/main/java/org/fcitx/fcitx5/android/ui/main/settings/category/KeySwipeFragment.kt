/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 「字母键上滑 / 下滑」设置页 —— 往哪边滑、滑多远，以及给每个字母键指定滑动时做什么。
 */
package org.fcitx.fcitx5.android.ui.main.settings.category

import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceScreen
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ifboard.Features
import org.fcitx.fcitx5.android.input.keyboard.AlphabetKey
import org.fcitx.fcitx5.android.input.keyboard.KeySwipeActions
import org.fcitx.fcitx5.android.input.keyboard.KeySwipeBinding
import org.fcitx.fcitx5.android.input.keyboard.KeySwipeCommand
import org.fcitx.fcitx5.android.input.keyboard.SwipeSymbolDirection
import org.fcitx.fcitx5.android.input.keyboard.TextKeyboard
import org.fcitx.fcitx5.android.ui.common.WarmPaperUi
import org.fcitx.fcitx5.android.ui.common.showWarm
import org.fcitx.fcitx5.android.ui.main.modified.MySwitchPreference

class KeySwipeFragment : CategoryPreferenceFragment(AppPrefs.getInstance().keyboard) {

    private val letterPrefs = LinkedHashMap<Char, Preference>()
    private val sections = ArrayList<Preference>()
    private val rowSections = ArrayList<Pair<String, Preference>>()
    private val directionPref = AppPrefs.getInstance().keyboard.swipeSymbolDirection

    @androidx.annotation.Keep
    private val directionListener =
        org.fcitx.fcitx5.android.data.prefs.ManagedPreference.OnChangeListener<SwipeSymbolDirection> { _, _ ->
            view?.post { render() }
        }

    /** 没设置动作时这个键滑出来的符号 */
    private val symbols: Map<Char, String> by lazy {
        TextKeyboard.Layout.flatten().filterIsInstance<AlphabetKey>()
            .associate { it.character[0].lowercaseChar() to it.punctuation }
    }

    override fun buildPreferenceScreen(screen: PreferenceScreen) {
        val kb = AppPrefs.getInstance().keyboard
        directionPref.registerOnChangeListener(directionListener)
        // 方向和距离对符号、自定义动作都生效，放最前面
        screen.addSection("怎么滑") {
            addManaged(kb, "swipe_symbol_behavior", "key_swipe_distance")
        }
        screen.addSection("自定义动作") {
            addPreference(MySwitchPreference(context).apply {
                key = "key_swipe_enabled"
                isPersistent = false
                title = "给字母键指定动作"
                summary = "默认关闭，滑一下输入键帽角上的符号。打开后可以给每个键改成复制、粘贴，或输入你自己的文字和符号"
                isIconSpaceReserved = false
                isChecked = KeySwipeActions.enabled
                setOnPreferenceChangeListener { _, on ->
                    KeySwipeActions.enabled = on as Boolean
                    render()
                    true
                }
            })
        }
        // 滑行输入也是在字母键上划动，开关和灵敏度放在一起调，免得互相误触
        screen.addSection("和滑行输入一起调") {
            addManaged(kb, "glide_typing", "glide_sensitivity")
        }
        sections.clear()
        sections += screen.addSection("快速设置") {
            addKeyedPreference(
                key = "ifb_swipe_recommended",
                title = "套用推荐配置",
                summary = "和电脑快捷键位置一致：A 全选、Z 撤销、X 剪切、C 复制、V 粘贴。其他键保持不变"
            ) {
                KeySwipeActions.save(KeySwipeActions.all() + KeySwipeActions.Recommended)
                render()
            }
            addKeyedPreference(
                key = "ifb_swipe_clear",
                title = "全部恢复默认",
                summary = "所有字母键滑动时都输入符号"
            ) {
                AlertDialog.Builder(requireContext())
                    .setTitle("全部恢复默认？")
                    .setMessage("已设置的动作和自定义文字都会清除。")
                    .setPositiveButton("恢复默认") { _, _ ->
                        KeySwipeActions.save(emptyMap())
                        render()
                    }
                    .setNegativeButton("取消", null)
                    .create()
                    .showWarm(destructive = true)
            }
        }
        letterPrefs.clear()
        rowSections.clear()
        for (row in listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")) {
            val section = screen.addSection(row.uppercase()) {
                for (c in row) {
                    letterPrefs[c] = addKeyedPreference(key = "ifb_swipe_$c", title = c.uppercase()) { choose(c) }
                }
            }
            sections += section
            rowSections += row to section
        }
        render()
    }

    override fun onDestroy() {
        directionPref.unregisterOnChangeListener(directionListener)
        super.onDestroy()
    }

    private fun render() {
        val all = KeySwipeActions.all()
        val dir = when (directionPref.getValue()) {
            SwipeSymbolDirection.Up -> "按住向上滑"
            SwipeSymbolDirection.Down -> "按住向下滑"
            SwipeSymbolDirection.Disabled -> "滑动已关（在上面选方向）"
        }
        rowSections.forEach { (row, section) -> section.title = "$dir · ${row.uppercase()}" }
        sections.forEach { it.isVisible = KeySwipeActions.enabled }
        letterPrefs.forEach { (c, pref) ->
            pref.summary = all[c]?.label ?: "默认：输入 ${symbols[c].orEmpty()}"
        }
    }

    private fun choose(c: Char) {
        val commands = KeySwipeCommand.entries.filter {
            it != KeySwipeCommand.Clipboard || Features.clipboardAvailable
        }
        val current = KeySwipeActions.all()[c]
        val items = listOf("默认：输入 ${symbols[c].orEmpty()}", "输入自定义文字或符号…") + commands.map { it.label }
        val checked = when (current) {
            null -> 0
            is KeySwipeBinding.Text -> 1
            is KeySwipeBinding.Command -> 2 + commands.indexOf(current.command)
        }
        AlertDialog.Builder(requireContext())
            .setTitle("${c.uppercase()} 键滑动时")
            .setSingleChoiceItems(items.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                when (which) {
                    0 -> set(c, null)
                    1 -> editText(c, (current as? KeySwipeBinding.Text)?.text.orEmpty())
                    else -> set(c, KeySwipeBinding.Command(commands[which - 2]))
                }
            }
            .setNegativeButton("取消", null)
            .create()
            .showWarm()
    }

    private fun editText(c: Char, text: String) {
        val ctx = requireContext()
        val editor = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            hint = "例如 ¥、→、常用的一句话、表情或网址"
            maxLines = 4
            setText(text)
            setSelection(text.length)
        }
        val box = FrameLayout(ctx).apply {
            val pad = WarmPaperUi.dp(ctx, 20f)
            setPadding(pad, WarmPaperUi.dp(ctx, 8f), pad, 0)
            addView(editor)
        }
        AlertDialog.Builder(ctx)
            .setTitle("${c.uppercase()} 键滑动时输入")
            .setView(box)
            .setPositiveButton("保存") { _, _ ->
                val value = editor.text.toString()
                set(c, if (value.isEmpty()) null else KeySwipeBinding.Text(value))
            }
            .setNegativeButton("取消", null)
            .create()
            .showWarm()
        editor.requestFocus()
    }

    private fun set(c: Char, binding: KeySwipeBinding?) {
        KeySwipeActions.set(c, binding)
        render()
    }
}
