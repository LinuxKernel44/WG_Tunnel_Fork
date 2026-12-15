package com.zaneschepke.wireguardautotunnel.core.tunnel

import com.wgtunnel.parser.Config
import com.wgtunnel.parser.crypto.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Ipv6BlockerTest {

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
            PublicKey = ${Key.generatePrivateKey().toBase64()}
            Endpoint = 192.0.2.1:51820
            AllowedIPs = $allowed
            """
                .trimIndent(),
        )

    @Test
    fun `peers keep only their IPv4 ranges and their endpoint`() {
        val result = Ipv6Blocker.apply(config())
        assertEquals(1, result.peers.size)
        assertEquals("0.0.0.0/0", result.peers.first().allowedIPs)
        assertEquals("192.0.2.1:51820", result.peers.first().endpoint)
    }

    @Test
    fun `IPv6 addresses and DNS servers are removed from the interface`() {
        val iface = Ipv6Blocker.apply(config()).`interface`
        assertEquals("10.0.0.2/32", iface.address)
        assertEquals("10.0.0.1", iface.dns)
    }

    @Test
    fun `an IPv4 only config is unchanged`() {
        val original = config(address = "10.0.0.2/32", dns = "10.0.0.1", allowed = "10.0.0.0/24")
        val result = Ipv6Blocker.apply(original)
        assertEquals("10.0.0.0/24", result.peers.first().allowedIPs)
        assertEquals("10.0.0.2/32", result.`interface`.address)
    }

    @Test
    fun `a peer with only IPv6 ranges is left with none`() {
        assertNull(Ipv6Blocker.apply(config(allowed = "::/0")).peers.first().allowedIPs)
    }

    @Test
    fun `IPv6 entries are dropped from a list`() {
        assertEquals("10.0.0.0/8", with(Ipv6Blocker) { "10.0.0.0/8, fe80::/10".dropIpv6() })
        assertNull(with(Ipv6Blocker) { "fe80::/10".dropIpv6() })
    }

    @Test
    fun `the source config is left untouched`() {
        val original = config()
        Ipv6Blocker.apply(original)
        assertTrue(original.peers.first().allowedIPs!!.contains("::/0"))
    }
}
