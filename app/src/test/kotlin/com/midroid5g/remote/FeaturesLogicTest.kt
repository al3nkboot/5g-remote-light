package com.midroid5g.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeaturesLogicTest {
    @Test fun rotationCommands() {
        assertTrue(rotationCommand(TvRotation.Landscape).contains("user_rotation 0"))
        assertTrue(rotationCommand(TvRotation.Portrait).contains("user_rotation 1"))
        assertTrue(rotationCommand(TvRotation.Inverted).contains("user_rotation 2"))
        assertTrue(rotationCommand(TvRotation.Portrait).contains("accelerometer_rotation 0"))
        assertTrue(rotationCommand(TvRotation.Natural).contains("accelerometer_rotation 1"))
    }

    @Test fun batchPartitionProtectsCritical() {
        val apps = listOf(
            TvApp("com.example.a", "A", "/x", 1, false, true),
            TvApp("com.android.systemui", "UI", "/y", 1, true, true),
            TvApp("com.android.providers.media", "Media", "/z", 1, true, true),
        )
        val (eligible, skipped) = partitionBatch(apps, BatchAction.Freeze)
        assertEquals(listOf("com.example.a"), eligible.map { it.pkg })
        assertEquals(2, skipped.size)
        val (allEligible, noneSkipped) = partitionBatch(apps, BatchAction.ClearCache)
        assertEquals(3, allEligible.size)
        assertTrue(noneSkipped.isEmpty())
    }

    @Test fun clearCacheCommandQuotesPackage() {
        assertEquals("pm clear --cache-only 'com.example.a'", clearCacheCommand("com.example.a"))
    }

    @Test fun appMetaCacheRoundTripAndFreshness() {
        val meta = AppMeta("com.example.a", "My App | TV", 12345)
        assertEquals(meta, decodeAppMeta(encodeAppMeta(meta)))
        assertNull(decodeAppMeta("junk"))
        assertNull(decodeAppMeta("com.example.a|notanumber|Label"))
        val app = TvApp("com.example.a", "com.example.a", "/x", 12345, false, true)
        assertTrue(metaIsFresh(meta, app))
        assertFalse(metaIsFresh(meta, app.copy(sizeBytes = 999)))
        assertFalse(metaIsFresh(null, app))
    }

    @Test fun versionCompare() {
        assertTrue(compareVersions("0.4.0", "0.3.1") > 0)
        assertTrue(compareVersions("v0.3.1", "0.3.1") == 0)
        assertTrue(compareVersions("0.3.0", "0.3.1") < 0)
        assertTrue(compareVersions("1.0", "0.9.9") > 0)
        assertTrue(compareVersions("0.4", "0.4.0") == 0)
    }

    @Test fun releaseParse() {
        val json = """
            {"tag_name":"v0.4.0","assets":[
              {"name":"SHA256SUMS","browser_download_url":"https://example.invalid/sums","size":10},
              {"name":"Mi5G-Remote.apk","browser_download_url":"https://example.invalid/app.apk","size":8704038}
            ]}
        """.trimIndent()
        val release = parseRelease(json)
        assertEquals("0.4.0", release?.version)
        assertEquals("https://example.invalid/app.apk", release?.apkUrl)
        assertEquals(8704038L, release?.apkSize)
        assertNull(parseRelease("{}"))
        assertNull(parseRelease("not json"))
        assertNull(parseRelease("""{"tag_name":"v1","assets":[]}"""))
    }

    @Test fun sha1HexFormat() {
        // SHA-1 of empty input is a well-known constant.
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", sha1Hex(ByteArray(0)))
    }
}
