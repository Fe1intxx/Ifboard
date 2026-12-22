/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 成对符号自动补全。打「（」补上「）」，光标停在中间
 */
package org.fcitx.fcitx5.android.input

/** 只管该不该补、该补什么，不碰输入框，方便测试 */
class AutoPair {

    sealed interface Step {
        /** 照原样输入 */
        data object Plain : Step

        /** 输入 [open]，后面补上 [close]，光标停在中间 */
        data class Open(val open: Char, val close: Char) : Step

        /** 右半边已经替他补过了：吃掉补的那个，光标走到它后面 */
        data class Close(val close: Char) : Step
    }

    /** 替用户补上、还没走出去的右半边，最里层的在最后 */
    private val pending = ArrayDeque<Char>()

    val idle get() = pending.isEmpty()

    fun reset() = pending.clear()

    /**
     * @param mark 正要输入的符号
     * @param before 光标前面的文字（不含正在组字的部分）
     * @param after 光标后面的文字，一个字就够
     */
    fun onType(mark: Char, before: CharSequence, after: CharSequence): Step {
        val step = decide(mark, before, after.firstOrNull())
        when (step) {
            is Step.Open -> {
                if (pending.size >= MAX_DEPTH) pending.removeFirst()
                pending.addLast(step.close)
            }
            is Step.Close -> pending.removeLast()
            Step.Plain -> {}
        }
        return step
    }

    private fun decide(mark: Char, before: CharSequence, next: Char?): Step {
        val line = before.toString().substringAfterLast('\n')
        val prev = line.lastOrNull()
        val filled = next != null && next == pending.lastOrNull()
        CURLY.find { mark == it.first || mark == it.second }?.let { (open, close) ->
            // don’t：夹在英文字母后面的是撇号
            if (open == '‘' && prev != null && prev.isAsciiWord()) return Step.Plain
            if (filled && next == close) return Step.Close(close)
            // 中文方案轮流给出左右引号，补全以后会对不上号，按前面有没有没关上的来定
            val unclosed = line.count { it == open } > line.count { it == close }
            return if (unclosed || !roomy(next)) Step.Plain else Step.Open(open, close)
        }
        if (mark == '"') return when {
            filled && next == '"' -> Step.Close('"')
            // 27" 是英寸；前面有没关上的，这个就是来关的
            prev != null && prev.isAsciiWord() || line.count { it == '"' } % 2 == 1 || !roomy(next) -> Step.Plain
            else -> Step.Open('"', '"')
        }
        BRACKETS[mark]?.let { close ->
            // :( 和 =( 是表情
            val face = mark == '(' && prev != null && prev in ":;="
            return if (face || !roomy(next)) Step.Plain else Step.Open(mark, close)
        }
        return if (filled && next == mark) Step.Close(mark) else Step.Plain
    }

    /** 光标正夹在刚补好的一对中间：退格要把两个一起删掉 */
    fun onBackspace(before: Char?, after: Char?): Boolean {
        val close = pending.lastOrNull() ?: return false
        if (after != close || before == null || closerOf(before) != close) return false
        pending.removeLast()
        return true
    }

    /** 后面紧跟着字，多半是想把已有的文字括起来，不替他补 */
    private fun roomy(next: Char?) =
        next == null || next.isWhitespace() || next in CLOSERS || next in "，。、；：？！…—,.;:?!"

    private fun Char.isAsciiWord() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

    companion object {
        private const val MAX_DEPTH = 16

        private val CURLY = listOf('“' to '”', '‘' to '’')

        private val BRACKETS = mapOf(
            '(' to ')', '[' to ']', '{' to '}',
            '（' to '）', '［' to '］', '｛' to '｝', '【' to '】', '〔' to '〕',
            '《' to '》', '〈' to '〉', '「' to '」', '『' to '』'
        )

        private val CLOSERS = BRACKETS.values.toSet() + CURLY.map { it.second } + '"'

        private val ALL = BRACKETS.keys + CLOSERS + CURLY.map { it.first }

        private fun closerOf(open: Char) =
            BRACKETS[open] ?: CURLY.find { it.first == open }?.second ?: '"'.takeIf { open == '"' }

        fun concerns(c: Char) = c in ALL
    }
}
