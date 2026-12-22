/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 横屏时摄像头在屏幕一侧。键盘底板铺满整宽，只有真被摄像头挡住的那一行才让开
 */
package org.fcitx.fcitx5.android.input.keyboard

data class SideInsets(val left: Int, val right: Int) {
    /** 一个挖孔，坐标以键盘视图的左上角为原点 */
    class Hole(val left: Int, val top: Int, val right: Int, val bottom: Int)

    companion object {
        val NONE = SideInsets(0, 0)

        /**
         * [top]~[bottom] 这一段左右各让开多少
         * @param nav 系统按钮在侧边时占的宽度，按不到，整块都要让开
         */
        fun of(holes: List<Hole>, top: Int, bottom: Int, width: Int, nav: SideInsets = NONE): SideInsets {
            var l = nav.left
            var r = nav.right
            for (h in holes) {
                if (h.right <= h.left) continue
                // 只蹭到一点边不算：系统报的范围比镜头大一圈
                if ((minOf(h.bottom, bottom) - maxOf(h.top, top)) * 2 < h.bottom - h.top) continue
                if (h.left + h.right <= width) l = maxOf(l, h.right) else r = maxOf(r, width - h.left)
            }
            // 正中间的挖孔（上边缘那种）躲不开，也不该把键盘挤没
            return if (l + r > width / 3) nav else SideInsets(l, r)
        }
    }
}
