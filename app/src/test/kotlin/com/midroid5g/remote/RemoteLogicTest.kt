package com.midroid5g.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.cleanyour.core.flows.MouseMapper
import tv.cleanyour.core.flows.MousePoint
import tv.cleanyour.core.flows.RemoteButton
import tv.cleanyour.core.flows.TrackpadMapper
import tv.cleanyour.core.flows.keyFor
import tv.cleanyour.core.flows.sanitizeForTv
import tv.cleanyour.core.model.TvKeyEvent
import tv.cleanyour.core.ops.ShellRenderer

class RemoteLogicTest {
    @Test fun buttonsMapToKeyEvents() {
        assertEquals(TvKeyEvent.DPAD_CENTER, keyFor(RemoteButton.OK))
        assertEquals(TvKeyEvent.BACK, keyFor(RemoteButton.BACK))
        assertEquals(TvKeyEvent.VOICE_ASSIST, keyFor(RemoteButton.VOICE_ASSIST))
        assertTrue(ShellRenderer.keyEventLine(TvKeyEvent.DPAD_UP).text.contains("input"))
        assertTrue(ShellRenderer.keyLongPressLine(TvKeyEvent.DPAD_CENTER).text.contains("--longpress"))
    }
    @Test fun mouseClampsToScreen() {
        val p = MouseMapper.move(MousePoint(1919, 1079), 500f, 500f, MouseMapper.DEFAULT_SCREEN)
        assertEquals(MousePoint(1919, 1079), p)
    }
    @Test fun trackpadSwipeDirections() {
        assertEquals(RemoteButton.RIGHT, TrackpadMapper.swipe(100f, 0f, 40f))
        assertEquals(RemoteButton.UP, TrackpadMapper.swipe(0f, -100f, 40f))
        assertNull(TrackpadMapper.swipe(1f, 1f, 40f))
    }
    @Test fun arabicTextIsDroppedNotSent() {
        val plan = sanitizeForTv("مرحبا")
        assertNull(plan.latinToken)
        assertTrue(plan.droppedNonAscii)
    }
    @Test fun subnetSweepCoversSlash24() {
        val hosts = subnetHosts("192.168.1.20")
        assertEquals(254, hosts.size)
        assertEquals("192.168.1.1", hosts.first())
        assertEquals("192.168.1.254", hosts.last())
        assertTrue(subnetHosts("not-an-ip").isEmpty())
    }
    @Test fun displaySizeParsesOverride() {
        assertEquals(1280 to 720, ShellRenderer.parseDisplaySize("Physical size: 1920x1080\nOverride size: 1280x720"))
    }
}

class ToolsLogicTest {
    @Test fun packagePathsParse() {
        val apps = parsePackagePaths("package:/data/app/com.a-1/base.apk=com.a\npackage:/system/app/B/B.apk=com.b\njunk")
        assertEquals(listOf("com.a" to "/data/app/com.a-1/base.apk", "com.b" to "/system/app/B/B.apk"), apps)
    }
    @Test fun criticalPackagesProtected() {
        assertTrue(isCriticalPackage("com.android.systemui"))
        assertTrue(isCriticalPackage("com.android.providers.media.module"))
        assertTrue(!isCriticalPackage("com.netflix.ninja"))
    }
    @Test fun fileListParsesAndSortsDirsFirst() {
        val files = parseFileList("F|123|/sdcard/a.txt\nD|0|/sdcard/Download\nF||/sdcard/b.bin")
        assertEquals(listOf("Download", "a.txt", "b.bin"), files.map { it.name })
        assertEquals(123L, files[1].sizeBytes)
    }
    @Test fun permissionsParseRuntimeOnly() {
        val out = "requested permissions:\n  android.permission.INTERNET\nruntime permissions:\n  android.permission.CAMERA: granted=true, flags=[ USER_SET ]\n  android.permission.RECORD_AUDIO: granted=false\ninstall permissions:\n  android.permission.X: granted=true"
        assertEquals(listOf("android.permission.CAMERA" to true, "android.permission.RECORD_AUDIO" to false), parsePermissions(out))
    }
    @Test fun shellQuoteEscapes() {
        assertEquals("'a'\\''b'", shellQuote("a'b"))
        assertEquals("'/sdcard/My File.txt'", shellQuote("/sdcard/My File.txt"))
    }
    @Test fun infoParsers() {
        assertEquals(50L * 1024 to 100L * 1024, parseDf("Filesystem 1K-blocks Used Available Use% Mounted on\n/dev/block/dm-1 100 50 50 50% /data"))
        val (used, total) = parseMemInfo("MemTotal: 2000 kB\nMemAvailable: 500 kB")
        assertEquals(1500L * 1024, used); assertEquals(2000L * 1024, total)
        assertEquals(50, cpuPercent("cpu 0 0 0 100 0 0 0", "cpu 25 0 25 150 0 0 0"))
        assertEquals(300L to 40L, parseNetDev(" eth0: 300 1 0 0 0 0 0 0 40 1 0 0 0 0 0 0\n lo: 9 1 0 0 0 0 0 0 9 1 0 0 0 0 0 0"))
    }
    @Test fun stagingNameSanitizes() {
        assertEquals("My_File.apk", stagingName("/tmp/My File.apk"))
        assertEquals("file.bin", stagingName("///"))
    }
}
