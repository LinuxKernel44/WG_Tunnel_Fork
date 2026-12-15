package com.zaneschepke.wireguardautotunnel.core.tunnel

import com.wgtunnel.parser.Config
import com.wgtunnel.parser.crypto.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Ipv6BlockerTest {

    private val serverKey = Key.generatePrivateKey().toBase64()

    private fun config(
        address: String = "10.0.0.2/32, fd00::2/128",
        dns: String = "10.0.0.1, fd00::1",
        allowed: String = "0.0.0.0/0, ::/0",
    ): Config =
        Config.parseQuickString(
            """
            [Interface]
            PrivateKey = ${Key.generatePrivateKey().toBase64()}
            Address = $address
            DNS = $dns

            [Peer]
            PublicKey = $serverKey
            Endpoint = 192.0.2.1:51820
            AllowedIPs = $allowed
            """
                .trimIndent(),
        )

    @Test
    fun `real peers keep only their IPv4 ranges`() {
        val result = Ipv6Blocker.apply(config())
        assertEquals("0.0.0.0/0", result.peers.first().allowedIPs)
        assertEquals("192.0.2.1:51820", result.peers.first().endpoint)
    }

    @Test
    fun `a placeholder peer without endpoint takes all of IPv6`() {
        val result = Ipv6Blocker.apply(config())
        assertEquals(2, result.peers.size)
        val blocker = result.peers.last()
        assertEquals("::/0", blocker.allowedIPs)
        assertTrue(blocker.endpoint.isNullOrBlank())
        assertNotEquals(serverKey, blocker.publicKey)
    }

    @Test
    fun `IPv6 addresses and DNS servers are removed from the interface`() {
        val iface = Ipv6Blocker.apply(config()).`interface`
        assertEquals("10.0.0.2/32", iface.address)
        assertEquals("10.0.0.1", iface.dns)
    }

    @Test
    fun `an IPv4 only config only gains the placeholder peer`() {
        val original = config(address = "10.0.0.2/32", dns = "10.0.0.1", allowed = "10.0.0.0/24")
        val result = Ipv6Blocker.apply(original)
        assertEquals("10.0.0.0/24", result.peers.first().allowedIPs)
        assertEquals("10.0.0.2/32", result.`interface`.address)
        assertEquals(2, result.peers.size)
    }

    @Test
    fun `a config with only IPv6 ranges ends up with none on the real peer`() {
        val result = Ipv6Blocker.apply(config(allowed = "::/0"))
        assertNull(result.peers.first().allowedIPs?.takeIf { it.isNotBlank() })
        assertEquals("::/0", result.peers.last().allowedIPs)
    }

    @Test
    fun `IPv6 is also dropped from disallowed ranges`() {
        assertEquals("10.0.0.0/8", with(Ipv6Blocker) { "10.0.0.0/8, fe80::/10".dropIpv6() })
        assertNull(with(Ipv6Blocker) { "fe80::/10".dropIpv6() })
    }

    @Test
    fun `the source config is left untouched`() {
        val original = config()
        Ipv6Blocker.apply(original)
        assertEquals(1, original.peers.size)
        assertFalse(original.peers.first().allowedIPs!!.isEmpty())
        assertTrue(original.peers.first().allowedIPs!!.contains("::/0"))
    }
}
