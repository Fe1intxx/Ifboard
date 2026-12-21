package org.fcitx.fcitx5.android.ifboard.clipsync

import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress

/** 用本机模拟的 Cloudflare 接口检查请求顺序和内容 */
class RelayDeployerTest {

    private val calls = ArrayList<Pair<String, String>>()
    private var scripts = "[]"
    private var subdomain: String? = "someone"
    private var tokenOk = true

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex ->
            val body = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val what = ex.requestMethod + " " + ex.requestURI.path
            calls += what to body
            val (code, out) = when {
                !tokenOk || ex.requestHeaders.getFirst("Authorization") != "Bearer tok" ->
                    403 to """{"success":false,"errors":[{"code":10000,"message":"Authentication error"}]}"""
                what == "GET /accounts" -> 200 to """{"success":true,"result":[{"id":"acc","name":"Me"}]}"""
                what == "GET /accounts/acc/workers/scripts" -> 200 to """{"success":true,"result":$scripts}"""
                what == "GET /accounts/acc/workers/subdomain" ->
                    subdomain?.let { 200 to """{"success":true,"result":{"subdomain":"$it"}}""" }
                        ?: (404 to """{"success":false,"errors":[{"code":10007,"message":"no subdomain"}]}""")
                else -> 200 to """{"success":true,"result":{}}"""
            }
            val bytes = out.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        start()
    }

    private fun deployer() =
        RelayDeployer(" tok\n", "export default {}".toByteArray(), OkHttpClient(), "http://127.0.0.1:${server.address.port}")

    @After
    fun stop() = server.stop(0)

    @Test
    fun first_deploy_uploads_with_migration() {
        val d = deployer()
        assertEquals("https://ifboard-relay.someone.workers.dev", d.deploy(d.accounts().single()) {})
        val put = calls.single { it.first == "PUT /accounts/acc/workers/scripts/ifboard-relay" }.second
        assertTrue(put.contains("\"new_sqlite_classes\":[\"Room\"]"))
        assertTrue(put.contains("\"class_name\":\"Room\""))
        assertTrue(put.contains("application/javascript+module"))
        assertTrue(put.contains("export default {}"))
        assertTrue(calls.last().first == "POST /accounts/acc/workers/scripts/ifboard-relay/subdomain")
        assertTrue(calls.last().second.contains("\"enabled\":true"))
    }

    @Test
    fun update_keeps_stored_data_and_new_account_gets_a_subdomain() {
        scripts = """[{"id":"other"},{"id":"ifboard-relay","migration_tag":"v1"}]"""
        subdomain = null
        val d = deployer()
        val url = d.deploy(d.accounts().single()) {}
        assertTrue(Regex("https://ifboard-relay\\.ifb-[a-z0-9]{10}\\.workers\\.dev").matches(url))
        assertFalse(calls.single { it.first == "PUT /accounts/acc/workers/scripts/ifboard-relay" }.second.contains("migrations"))
    }

    @Test
    fun bad_token_is_explained() {
        tokenOk = false
        val e = runCatching { deployer().accounts() }.exceptionOrNull()
        assertTrue(e!!.message!!.startsWith("令牌不对"))
    }

    @Test
    fun invite_round_trip() {
        val code = PairingCode.format(PairingCode.generate())
        val s = SyncInvite.format(code, "wss://ifboard-relay.someone.workers.dev/")
        assertEquals("$code@ifboard-relay.someone.workers.dev", s)
        assertEquals(SyncInvite.Parsed(code, "https://ifboard-relay.someone.workers.dev"), SyncInvite.parse(" $s\n"))
        assertEquals(SyncInvite.Parsed(code, null), SyncInvite.parse(code))
        assertNull(SyncInvite.parse("hello@example.com"))
    }
}
