/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.ifboard

import org.fcitx.fcitx5.android.ifboard.EngineTips.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineTipsTest {
    @Test
    fun recognisesEngineTipsInEveryLanguage() {
        assertEquals(Kind.Busy, EngineTips.kindOf("中州韵: Rime 正在进行维护程序。可能需要几秒钟。请等待完成……"))
        assertEquals(Kind.Busy, EngineTips.kindOf("Rime: Rime is under maintenance. It may take a few seconds."))
        assertEquals(Kind.Ready, EngineTips.kindOf("中州韵: Rime 就绪。"))
        assertEquals(Kind.Ready, EngineTips.kindOf("中州韻: Rime 準備好了。"))
        assertEquals(Kind.Failed, EngineTips.kindOf("Rime: Rime has encountered an error. See log for details."))
        assertNull(EngineTips.kindOf("Rime: 半角"))
    }
}
