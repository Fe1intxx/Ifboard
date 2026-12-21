package org.fcitx.fcitx5.android.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsBackupTest {
    private fun xml(vararg items: String) =
        "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n${items.joinToString("\n")}\n</map>".toByteArray()

    private val backup = xml(
        "<string name=\"ifb_sync_method\">webdav</string>",
        "<string name=\"ifb_clip_pair_v3\">OLD-PAIR</string>",
        "<string name=\"note\">一行&amp;两行&#10;中文</string>",
        "<boolean name=\"glide_typing\" value=\"false\" />"
    )

    @Test
    fun exported_settings_carry_no_keys() {
        val s = PrefsBackup.withoutPrivate(backup).decodeToString()
        assertFalse(s.contains("OLD-PAIR"))
        assertTrue(s.contains("webdav"))
        assertTrue(s.contains("glide_typing"))
    }

    @Test
    fun restoring_keeps_this_phones_own_keys() {
        val local = xml(
            "<string name=\"ifb_clip_pair_v3\">MY-PAIR</string>",
            "<string name=\"ifb_sync_method\">lan</string>",
            "<set name=\"other\"><string>x</string></set>"
        )
        val s = PrefsBackup.merge(backup, local).decodeToString()
        assertTrue(s.contains("MY-PAIR"))
        assertFalse(s.contains("OLD-PAIR"))
        // 本机设置过同步：方式、地址和账号整组留本机的，免得和本机的密码、配对对不上
        assertTrue(s.contains(">lan<"))
        assertFalse(s.contains("webdav"))
        assertTrue(s.contains("&amp;") && s.contains("中文"))
    }

    @Test
    fun sync_settings_come_from_the_backup_when_this_phone_has_none() {
        val local = xml(
            "<string name=\"ifb_relay_url\"></string>",
            "<string name=\"ifb_clip_pair_v3\">MY-PAIR</string>"
        )
        assertTrue(PrefsBackup.merge(backup, local).decodeToString().contains("webdav"))
    }

    @Test
    fun sync_settings_are_kept_as_a_whole_group() {
        val from = xml(
            "<string name=\"ifb_sync_method\">webdav</string>",
            "<string name=\"ifb_webdav_user\">someone-else</string>"
        )
        val s = PrefsBackup.merge(from, xml("<string name=\"ifb_relay_url\">https://mine.example</string>")).decodeToString()
        assertTrue(s.contains("mine.example"))
        assertFalse(s.contains("someone-else"))
    }

    @Test
    fun restoring_on_a_fresh_phone_leaves_keys_empty() {
        assertFalse(PrefsBackup.merge(backup, null).decodeToString().contains("ifb_clip_pair_v3"))
    }
}
