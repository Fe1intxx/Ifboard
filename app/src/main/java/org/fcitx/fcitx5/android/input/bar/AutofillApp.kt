/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Ifboard Contributors
 */
package org.fcitx.fcitx5.android.input.bar

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.provider.Settings

/** 系统里选的自动填充服务（Bitwarden、1Password、Google 等）的名字和图标 */
class AutofillApp(val label: String?, private val icon: Drawable?) {

    /** 每个按钮各拿一份，免得两个按钮互相改大小 */
    fun newIcon(): Drawable? = icon?.let { it.constantState?.newDrawable()?.mutate() ?: it }

    companion object {
        @Volatile private var cachedFor: String? = null
        @Volatile private var cached = AutofillApp(null, null)

        /** 服务没换就用上次的结果；读不到时名字和图标都是空的。要在后台线程调用 */
        fun load(ctx: Context): AutofillApp {
            val name = runCatching {
                Settings.Secure.getString(ctx.contentResolver, "autofill_service")
            }.getOrNull().orEmpty()
            if (name == cachedFor) return cached
            val pm = ctx.packageManager
            val app = runCatching {
                val info = pm.getServiceInfo(ComponentName.unflattenFromString(name)!!, 0)
                // 服务没有自己的图标时，系统会给出应用图标
                AutofillApp(info.loadLabel(pm).toString().ifBlank { null }, info.loadIcon(pm))
            }.getOrElse { AutofillApp(null, null) }
            cached = app
            cachedFor = name
            return app
        }
    }
}
