package app.filesetu

import app.filesetu.core.AppUpdater
import app.filesetu.core.Release
import app.filesetu.mb.Strokes
import app.filesetu.transfer.EndpointKind
import app.filesetu.transfer.NetworkMonitor
import app.filesetu.transfer.TransferServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL
import java.time.LocalDate

class AppTest {
    @Test
    fun whichNetworkIsWhich() {
        fun kind(iface: String, host: String, wifi: Boolean = false) = NetworkMonitor.kindOf(iface, host, wifi)
        assertEquals(EndpointKind.WIFI, kind("wlan0", "192.168.1.20", wifi = true))
        assertEquals(EndpointKind.HOTSPOT, kind("wlan1", "10.185.195.51"))
        assertEquals(EndpointKind.HOTSPOT, kind("ap0", "192.168.43.1"))
        assertEquals(EndpointKind.USB, kind("rndis0", "192.168.42.129"))
        assertEquals("an office with its own kind of addresses", EndpointKind.WIFI, kind("wlan0", "100.72.3.4", wifi = true))
        for (mobile in listOf("rmnet_data0", "ccmni1", "tun0", "v4-rmnet_data1")) assertNull(mobile, kind(mobile, "10.1.2.3"))
    }

    @Test
    fun updates() {
        assertTrue(AppUpdater.isNewer("1.0.10", "1.0.9") && AppUpdater.isNewer("v1.1.0", "1.0.99") && AppUpdater.isNewer("2", "1.9.9"))
        assertFalse(AppUpdater.isNewer("1.1.0", "1.1.0") || AppUpdater.isNewer("v1.0.23", "1.1.0") || AppUpdater.isNewer("", "1.0"))
        fun ok(u: String) = AppUpdater.trusted(URL(u))
        assertTrue(ok("https://github.com/x") && ok("https://objects.githubusercontent.com/x"))
        assertFalse(ok("http://github.com/x") || ok("https://github.com.evil.example/x") || ok("https://notgithub.com/x"))
        val r = Release("1.2", "notes", "a.apk", "https://github.com/a.apk", 5)
        assertEquals(r, Release.fromJson(r.toJson()))
        assertNull(Release.fromJson("broken"))
    }

    @Test
    fun festivals() {
        fun on(d: String) = FestivalIcon.aliasFor(LocalDate.parse(d))
        assertEquals("LauncherChristmas", on("2026-12-24"))
        assertEquals("LauncherChristmas", on("2026-12-25"))
        assertEquals("LauncherDefault", on("2026-12-26"))
        assertEquals("LauncherNewYear", on("2026-12-31"))
        assertEquals("LauncherNewYear", on("2027-01-01"))
        assertEquals("LauncherHoli", on("2027-03-21"))
        assertEquals("LauncherDiwali", on("2028-10-17"))
        assertEquals("LauncherDefault", on("2028-10-18"))
        assertEquals("LauncherEid", on("2027-03-09"))
    }

    @Test
    fun aSignatureSurvivesAsText() {
        val s = Strokes().begin(0.1f, 0.2f).extend(0.3f, 0.4f).begin(0.5f, 0.5f)
        assertEquals("0.1000,0.2000 0.3000,0.4000;0.5000,0.5000", s.encode())
        assertEquals(s, Strokes.decode(s.encode()))
        assertTrue(Strokes.decode("").isEmpty && Strokes.decode("x;,;1").isEmpty)
    }

    @Test
    fun namesOfPcs() {
        val edge = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36 Edg/130.0"
        assertEquals("Edge · Windows", TransferServer.pcLabel(edge))
        assertEquals("Firefox · Linux", TransferServer.pcLabel("Mozilla/5.0 (X11; Linux x86_64; rv:130.0) Gecko/20100101 Firefox/130.0"))
        assertEquals("Browser", TransferServer.pcLabel(null))
    }
}
