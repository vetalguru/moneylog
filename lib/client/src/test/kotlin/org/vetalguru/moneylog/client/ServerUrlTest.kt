package org.vetalguru.moneylog.client

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUrlTest {
    @Test
    fun `makes an address canonical`() {
        val good = mapOf(
            "https://Example.org/" to "https://example.org",
            "money.example.org:8443" to "https://money.example.org:8443",
            " http://192.168.0.10:8090 " to "http://192.168.0.10:8090",
            "http://10.0.0.1" to "http://10.0.0.1",
            "http://172.16.1.1/money/" to "http://172.16.1.1/money",
            "http://100.101.102.103:8090" to "http://100.101.102.103:8090",
            "http://NAS:8090" to "http://nas:8090",
            "http://nas.local" to "http://nas.local",
        )
        assertEquals(good, good.keys.associateWith { (ServerUrl.parse(it) as? ServerUrl.Result.Ok)?.url })
    }

    @Test
    fun `refuses what would send a password in the clear or is no address`() {
        val bad = mapOf(
            "" to "empty",
            "http://example.org" to "https_only",
            "http://8.8.8.8" to "https_only",
            "http://172.32.0.1" to "https_only",
            "http://100.128.0.1" to "https_only",
            "http://192.168.0.300" to "invalid",
            "http://.local" to "invalid",
            "ftp://nas" to "scheme",
            "https://me:pw@nas" to "invalid",
            "https://nas/?a=1" to "invalid",
            "https://bad host" to "invalid",
        )
        assertEquals(bad, bad.keys.associateWith { (ServerUrl.parse(it) as? ServerUrl.Result.Error)?.reason })
    }
}
