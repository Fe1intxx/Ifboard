/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeySwipeActionsTest {
    @Test
    fun roundTripKeepsCommandsAndText() {
        val map = mapOf(
            'a' to KeySwipeBinding.Command(KeySwipeCommand.SelectAll),
            'm' to KeySwipeBinding.Text("第一行\n第二行 C:\\new = x"),
            'z' to KeySwipeBinding.Text("text:a=b")
        )
        assertEquals(map, KeySwipeActions.parse(KeySwipeActions.serialize(map)))
    }

    @Test
    fun unknownOrBrokenLinesFallBackToDefault() {
        val parsed = KeySwipeActions.parse("a=future_action\n\nb\n1=copy\nc=text:\nd=copy")
        assertEquals(mapOf('d' to KeySwipeBinding.Command(KeySwipeCommand.Copy)), parsed)
        assertTrue(KeySwipeActions.parse("").isEmpty())
    }

    @Test
    fun commandIdsAreUnique() {
        assertEquals(KeySwipeCommand.entries.size, KeySwipeCommand.entries.map { it.id }.toSet().size)
    }
}
