package com.midroid5g.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure-logic tests for the 0.5.0 System & Tweaks batch. */
class TweaksLogicTest {

    @Test fun errorClassification() {
        assertEquals(TvError.NOT_CONNECTED, classifyError("not-connected"))
        assertEquals(TvError.UNAUTHORIZED, classifyError("device unauthorized"))
        assertEquals(TvError.UNREACHABLE, classifyError("failed to connect to /192.168.1.5"))
        assertEquals(TvError.REFUSED, classifyError("Connection refused"))
        assertEquals(TvError.TIMEOUT, classifyError("read timed out"))
        assertEquals(TvError.PROTECTED, classifyError("protected"))
        assertEquals(TvError.REFUSED_PATH, classifyError("refused"))
        assertEquals(TvError.FAILED, classifyError("something odd"))
        assertEquals(TvError.FAILED, classifyError(null))
    }

    @Test fun installFailureCodeExtraction() {
        assertEquals(
            "INSTALL_FAILED_VERSION_DOWNGRADE",
            installFailureCode("Failure [INSTALL_FAILED_VERSION_DOWNGRADE: ...]"),
        )
        assertNull(installFailureCode("Success"))
        assertNull(installFailureCode(null))
    }

    @Test fun briefComponentsParse() {
        val dump = """
            priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=true
            com.google.android.tvlauncher/.home.HomeActivity
            com.example.launcher/.MainActivity
            com.google.android.tvlauncher/.home.HomeActivity
        """.trimIndent()
        assertEquals(
            listOf("com.google.android.tvlauncher/.home.HomeActivity", "com.example.launcher/.MainActivity"),
            parseBriefComponents(dump),
        )
        assertEquals("com.example.launcher/.MainActivity", parseResolvedComponent(dump))
        assertEquals("com.example.launcher", componentPackage("com.example.launcher/.MainActivity"))
        assertEquals("MainActivity", componentShort("com.example.launcher/.MainActivity"))
        assertNull(parseResolvedComponent("No activity found"))
    }

    @Test fun componentsSettingParse() {
        assertEquals(
            listOf("com.a/.Dream", "com.b/.Dream2"),
            parseComponentsSetting("com.a/.Dream:com.b/.Dream2"),
        )
        assertTrue(parseComponentsSetting("null").isEmpty())
        assertTrue(parseComponentsSetting(null).isEmpty())
        assertEquals("1", parseSettingValue(" 1 "))
        assertNull(parseSettingValue("null"))
    }

    @Test fun dnsParsingAndCommands() {
        assertEquals(DnsMode.OFF to "", parseDnsMode("off", null))
        assertEquals(DnsMode.AUTO to "", parseDnsMode("opportunistic", null))
        assertEquals(DnsMode.AUTO to "", parseDnsMode(null, null))
        assertEquals(DnsMode.HOSTNAME to "dns.example.com", parseDnsMode("hostname", "dns.example.com"))
        assertTrue(dnsSetCommands(DnsMode.OFF, "").first().contains("private_dns_mode off"))
        assertTrue(dnsSetCommands(DnsMode.AUTO, "").first().contains("opportunistic"))
        val hostCmds = dnsSetCommands(DnsMode.HOSTNAME, "dns.example.com")
        assertTrue(hostCmds.any { it.contains("private_dns_specifier 'dns.example.com'") })
        assertTrue(hostCmds.any { it.contains("private_dns_mode hostname") })
        assertTrue(isValidDnsHost("dns.example.com"))
        assertTrue(isValidDnsHost("one.one.one.one"))
        assertFalse(isValidDnsHost("localhost"))
        assertFalse(isValidDnsHost("bad host.com"))
        assertFalse(isValidDnsHost("a..b"))
    }

    @Test fun psParsingRichAndPlain() {
        val rich = """
            PID USER %CPU %MEM NAME
            1234 u0_a100 12.5 3.4 com.example.tvapp
            55 root 0.0 0.1 /system/bin/servicemanager
            987 shell 50.0 1.0 top
        """.trimIndent()
        val parsed = parsePs(rich)
        assertEquals(3, parsed.size)
        assertEquals("top", parsed.first().name) // sorted by CPU desc
        val app = parsed.first { it.name == "com.example.tvapp" }
        assertEquals(1234, app.pid)
        assertEquals(12.5f, app.cpuPercent!!, 0.01f)
        assertTrue(app.isPackage)
        assertFalse(parsed.first { it.name.contains("servicemanager") }.isPackage)

        val plain = """
            USER PID PPID VSZ RSS WCHAN ADDR S NAME
            u0_a100 4321 100 123456 7890 0 0 S com.example.other
        """.trimIndent()
        val plainParsed = parsePs(plain)
        assertEquals(1, plainParsed.size)
        assertEquals(4321, plainParsed[0].pid)
        assertNull(plainParsed[0].cpuPercent)
        assertEquals("com.example.other", plainParsed[0].name)
    }

    @Test fun storageRootsAndDeleteGuard() {
        assertEquals(
            listOf("/sdcard", "/storage/1234-ABCD", "/storage/USB2"),
            storageRoots(listOf("emulated", "self", "1234-ABCD", "USB2")),
        )
        assertTrue(deleteAllowed("/sdcard/Download/a.apk"))
        assertTrue(deleteAllowed("/storage/1234-ABCD/Movies"))
        assertFalse(deleteAllowed("/sdcard"))
        assertFalse(deleteAllowed("/storage/1234-ABCD"))
        assertFalse(deleteAllowed("/system/app"))
        assertFalse(deleteAllowed("/data/local/tmp/x"))
    }

    @Test fun safeSegments() {
        assertTrue(isSafeSegment("Movies 2026"))
        assertFalse(isSafeSegment(".."))
        assertFalse(isSafeSegment("a/b"))
        assertFalse(isSafeSegment(""))
    }

    @Test fun installFlagsAndCommand() {
        assertEquals(" -r", installFlags(InstallOptions()))
        assertEquals(" -r -d -g", installFlags(InstallOptions(true, true, true)))
        assertEquals("", installFlags(InstallOptions(false, false, false)))
        assertEquals(
            "pm install -r -d '/data/local/tmp/cleanyourtv/a.apk'",
            pmInstallCommand(InstallOptions(true, true, false), "/data/local/tmp/cleanyourtv/a.apk"),
        )
        assertTrue(InstallOptions().isDefault)
        assertFalse(InstallOptions(grantAll = true).isDefault)
    }

    @Test fun recordCommands() {
        assertEquals(
            "screenrecord --time-limit 180 '/data/local/tmp/cleanyourtv/mi5g-record.mp4'",
            recordCommand(RecordPreset.ORIGINAL, "/data/local/tmp/cleanyourtv/mi5g-record.mp4"),
        )
        assertTrue(recordCommand(RecordPreset.P720, "/x.mp4").contains("--size 1280x720"))
        assertTrue(recordCommand(RecordPreset.P1080, "/x.mp4").contains("--bit-rate 12000000"))
        assertEquals("0:00", formatElapsed(0))
        assertEquals("1:05", formatElapsed(65))
        assertEquals("3:00", formatElapsed(180))
    }
}
