/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 记住「现在用的」和「上一次用的」输入法，给语言键的「最近两个输入法来回切」用。
 */
package org.fcitx.fcitx5.android.input.keyboard

/**
 * [schema] 只有中文（Rime）才有：雾凇拼音、小鹤双拼、九键在切换面板里就是并列的几个输入法，
 * 这里也分开记，否则「英文 ↔ 小鹤」会变成「英文 ↔ 随便哪个中文方案」。
 */
data class ImeRef(val uniqueName: String, val schema: String = "") {
    fun encode(): String = "$uniqueName\t$schema"

    companion object {
        fun decode(s: String): ImeRef? = s.split('\t')
            .takeIf { it.size == 2 && it[0].isNotBlank() }
            ?.let { ImeRef(it[0], it[1]) }
    }
}

class RecentInputMethods(saved: String = "") {
    var current: ImeRef? = null
        private set
    var previous: ImeRef? = null
        private set
    private var since = 0L

    init {
        saved.split('\n').let {
            current = it.getOrNull(0)?.let(ImeRef::decode)
            previous = it.getOrNull(1)?.let(ImeRef::decode)
        }
    }

    fun encode(): String = current?.encode().orEmpty() + "\n" + previous?.encode().orEmpty()

    /**
     * 记下一次切换，返回有没有变化。
     * 从英文切到小鹤时会先经过上次的中文方案再换过去；停留不到 [PASSING_MS] 的都算路过，不记成「上一次用的」。
     */
    fun onSwitched(to: ImeRef, now: Long): Boolean {
        val from = current
        if (to == from) return false
        val passing = previous != null && previous != to && now - since < PASSING_MS
        if (!passing) previous = from
        current = to
        since = now
        return true
    }

    companion object {
        const val PASSING_MS = 700L
    }
}
