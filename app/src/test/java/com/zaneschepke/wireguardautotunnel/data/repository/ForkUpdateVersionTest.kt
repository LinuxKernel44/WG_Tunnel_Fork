package com.zaneschepke.wireguardautotunnel.data.repository

import com.zaneschepke.wireguardautotunnel.data.entity.Asset
import com.zaneschepke.wireguardautotunnel.util.NumberUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForkUpdateVersionTest {

    @Test
    fun `a newer fork release is an update`() {
        assertTrue(NumberUtils.compareVersions("5.13.0-fork.4", "5.13.0-fork.3") > 0)
        assertTrue(NumberUtils.compareVersions("5.13.0-fork.10", "5.13.0-fork.9") > 0)
    }

    @Test
    fun `the same fork release is not an update`() {
        assertEquals(0, NumberUtils.compareVersions("5.13.0-fork.4", "5.13.0-fork.4"))
    }

    @Test
    fun `a fork release on a newer upstream base is an update`() {
        assertTrue(NumberUtils.compareVersions("5.14.0-fork.1", "5.13.0-fork.4") > 0)
    }

    @Test
    fun `the apk version keeps the fork suffix`() {
        fun asset(name: String) =
            Asset(name = name, browserDownloadUrl = "https://example.org/$name")
        val assets =
            listOf(
                asset("wgtunnel-standalone-v5.13.0-fork.4.apk"),
                asset("wgtunnel-standalone-v5.13.0-fork.4-arm64.apk"),
                asset("wgtunnel-standalone-v5.13.0-fork.4-armv7.apk"),
            )
        val choice = ApkAssetSelector.select(assets, "standalone", listOf("arm64-v8a"))
        assertEquals("5.13.0-fork.4", choice?.version)
        assertTrue(choice?.asset?.name?.endsWith("-arm64.apk") == true)
    }
}
