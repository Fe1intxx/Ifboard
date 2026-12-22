/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.status

import android.content.Context
import android.provider.Settings
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.Action
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.ifboard.Features
import org.fcitx.fcitx5.android.ifboard.clipsync.ClipSync
import org.fcitx.fcitx5.android.input.HostAppearance
import org.fcitx.fcitx5.android.input.status.StatusAreaEntry.Android.Type

/** 能放进菜单栏和磁贴的全部功能：名字、图标、现在开没开。键盘和设置页共用 */
object QuickActionCatalog {

    private val floatingKeyboard = AppPrefs.getInstance().keyboard.floatingKeyboard
    private val autoSpaceAfterPeriod = AppPrefs.getInstance().keyboard.autoSpaceAfterPeriod
    private val oneHandedMode = AppPrefs.getInstance().internal.oneHandedMode

    private fun entry(type: Type, label: String, icon: Int, active: Boolean = false) =
        StatusAreaEntry.Android(label, icon, type, active)

    /** 当前所有可用的 Ifboard 功能，按默认顺序 */
    fun androidEntries(context: Context, translating: Boolean, syncing: Boolean): List<StatusAreaEntry.Android> = buildList {
        add(entry(Type.Translate, "翻译", R.drawable.ic_gb_g_translate, translating))
        add(entry(Type.Undo, "撤销", R.drawable.ic_gb_undo))
        if (Features.clipboardAvailable) add(entry(Type.Clipboard, context.getString(R.string.clipboard), R.drawable.ic_gb_content_paste))
        add(entry(Type.Emoji, "表情", R.drawable.ic_gb_sentiment_satisfied))
        add(entry(Type.Settings, "设置", R.drawable.ic_gb_settings))
        if (Features.dictSyncAvailable) add(
            entry(
                Type.SyncDict,
                if (syncing) "正在同步…" else "同步词库",
                R.drawable.ic_baseline_sync_24,
                syncing
            )
        )
        add(entry(Type.OneHanded, "单手模式", R.drawable.ic_gb_one_handed, oneHandedMode.getValue() != QuickActionComponent.OneHanded.OFF))
        add(entry(Type.TextEditing, "文本编辑", R.drawable.ic_gb_text_select))
        add(entry(Type.SwitchInputMethod, "切换输入法", R.drawable.ic_baseline_language_24))
        add(
            entry(
                Type.FloatingKeyboard, context.getString(R.string.floating_keyboard),
                R.drawable.ic_gb_floating_keyboard, floatingKeyboard.getValue()
            )
        )
        if (Features.clipSyncAvailable) add(
            entry(
                // 菜单里直接显示同步状态：已连电脑 / 网盘中转 / 待机 / 缺账号
                Type.ClipSync,
                if (ClipSync.isEnabled()) "同步·${ClipSync.shortState()}" else "剪贴板同步",
                R.drawable.ic_gb_devices,
                ClipSync.isEnabled()
            )
        )
        if (Features.transferAvailable) add(entry(Type.Transfer, "传输文件", R.drawable.ic_baseline_send_24))
        add(entry(Type.AutoSpace, "「. ,」后加空格", R.drawable.ic_baseline_space_bar_24, autoSpaceAfterPeriod.getValue()))
        add(entry(Type.ThemeList, context.getString(R.string.theme), R.drawable.ic_baseline_palette_24))
        if (HostAppearance.canChoose) {
            val choice = HostAppearance.choice
            add(
                entry(
                    Type.AppColor, "配色·${choice.label}", R.drawable.ic_baseline_dark_mode_24,
                    choice != HostAppearance.Choice.Auto
                )
            )
        }
        // 地球图标留给「切换输入法」，这里用调节图标，免得两个一样
        add(entry(Type.InputMethod, context.getString(R.string.input_method_options), R.drawable.ic_baseline_tune_24))
        add(entry(Type.Keyboard, context.getString(R.string.virtual_keyboard), R.drawable.ic_baseline_keyboard_24))
        add(entry(Type.ReloadConfig, context.getString(R.string.reload_config), R.drawable.ic_gb_refresh))
        passwordManagerLabel(context)?.let { add(entry(Type.PasswordManager, it, R.drawable.ic_gb_key)) }
    }

    // ---------------------------------------------------------------- 编辑布局时用

    /** 编辑时只看这是什么功能，名字里不带状态 */
    data class Item(val key: String, val label: String, val icon: Int, val glyph: String)

    fun knownOf(a: Action): QuickActionLayout.Known {
        val e = StatusAreaEntry.fromAction(a)
        val label = RimeSwitch.lookOf(a.name, a.shortText)?.name ?: a.shortText.ifBlank { a.name }
        return QuickActionLayout.Known(e.orderKey, label, e.glyph, a.icon)
    }

    fun editorItems(ctx: Context): LinkedHashMap<String, Item> {
        val map = LinkedHashMap<String, Item>()
        androidEntries(ctx, translating = false, syncing = false).forEach {
            val label = when (it.type) {
                Type.ClipSync -> "剪贴板同步"
                Type.AppColor -> "应用配色"
                else -> it.label
            }
            map[it.orderKey] = Item(it.orderKey, label, it.icon, "")
        }
        // 刚打开设置、还没在哪个应用里打过字时也要能摆
        val color = QuickActionLayout.key(Type.AppColor)
        if (color !in map && HostAppearance.usable) map[color] = Item(color, "应用配色", R.drawable.ic_baseline_dark_mode_24, "")
        QuickActionLayout.known().forEach {
            map[it.key] = Item(it.key, it.label, StatusAreaEntry.drawableFromIconName(it.icon), it.glyph)
        }
        return map
    }

    // ---------------------------------------------------------------- 密码管理器

    private var passwordPackageCache: String? = null
    private var passwordLabelCache: String? = null
    private var passwordCheckedAt = 0L

    /** 系统设置的自动填充服务（例如 Bitwarden）。没有设置时不显示这个功能 */
    fun passwordManagerPackage(context: Context): String? {
        val now = System.currentTimeMillis()
        if (now - passwordCheckedAt < 30_000L) return passwordPackageCache
        passwordCheckedAt = now
        val component = runCatching {
            Settings.Secure.getString(context.contentResolver, "autofill_service")
        }.getOrNull()
        val pkg = component?.substringBefore('/')?.takeIf { it.isNotBlank() && it != "null" }
        passwordPackageCache = pkg
        passwordLabelCache = pkg?.let {
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(it, 0)).toString()
            }.getOrNull()
        }
        return pkg
    }

    private fun passwordManagerLabel(context: Context): String? {
        passwordManagerPackage(context) ?: return null
        return passwordLabelCache?.let { "打开 $it" } ?: "密码管理器"
    }
}
