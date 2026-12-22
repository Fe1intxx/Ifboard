/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 备份设置文件时，把只属于这台设备的内容（设备号、钥匙、登录、同步进度）挑出来。
 */
package org.fcitx.fcitx5.android.data

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/** 直接处理 SharedPreferences 的 XML：导入时进程里的设置还是旧的，走 API 写回去会把刚恢复的盖掉 */
object PrefsBackup {
    private val keys = setOf(
        "ifb_clip_pair_v3", "ifb_clip_sync_keys", "ifb_clip_sync_id", "ifb_clip_sync_peers",
        "ifb_clip_sync_pc_addrs", "ifb_clip_sync_last_pc", "ifb_clip_last_ts",
        "ifb_webdav_password", "ifb_webdav_password_enc",
        "ifb_od_refresh", "ifb_od_account", "ifb_od_cid_used",
        "ifb_webdav_last", "ifb_sync_last_via", "ifb_sync_last_backup", "ifb_cf_store_migrated",
        "ifb_device_type", "ifb_tablet_split", "ifb_landscape_split", "ifb_glide_default", "ifb_glide_auto"
    )

    /** 用哪种方式同步、地址和账号：要和本机的配对、密码对得上，所以是一整组 */
    private val syncKeys = setOf(
        "ifb_sync_method", "ifb_sync_backup", "ifb_relay_url",
        "ifb_webdav_url", "ifb_webdav_user", "ifb_webdav_dir", "ifb_od_client_id",
        "ifb_feature_sync", "ifb_clip_sync", "ifb_feature_transfer"
    )

    /** 本机有其中任何一项，就算设置过同步 */
    private val syncMarks = setOf("ifb_sync_method", "ifb_relay_url", "ifb_webdav_user", "ifb_od_refresh")

    fun isPrivate(key: String) = key in keys

    private fun parse(bytes: ByteArray): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream())

    private fun Document.items(): List<Element> {
        val nodes = documentElement.childNodes
        return (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
    }

    private fun Document.bytes(): ByteArray = ByteArrayOutputStream().also {
        TransformerFactory.newInstance().newTransformer().transform(DOMSource(this), StreamResult(it))
    }.toByteArray()

    private fun Document.dropPrivate() =
        items().filter { isPrivate(it.getAttribute("name")) }.forEach { documentElement.removeChild(it) }

    fun withoutPrivate(xml: ByteArray): ByteArray = parse(xml).apply { dropPrivate() }.bytes()

    /** 备份里的设置 + 本机自己的私有项 */
    fun merge(backup: ByteArray, local: ByteArray?): ByteArray {
        val doc = parse(backup)
        doc.dropPrivate()
        if (local != null) {
            val mine = parse(local).items()
            // 本机设置过同步就整组留本机的，否则地址会丢，或者账号和密码对不上；没设置过才用备份里的
            val keepSync = mine.any { it.getAttribute("name") in syncMarks && it.textContent.isNotBlank() }
            if (keepSync) doc.items().filter { it.getAttribute("name") in syncKeys }
                .forEach { doc.documentElement.removeChild(it) }
            mine.filter { e -> e.getAttribute("name").let { isPrivate(it) || (keepSync && it in syncKeys) } }
                .forEach { doc.documentElement.appendChild(doc.importNode(it, true)) }
        }
        return doc.bytes()
    }
}
