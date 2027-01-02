package moe.huggy.honorebi.data.honolink

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HonoLinkRouteTest {
    @Test fun recognizesPrivateLanAndKonomiLocalHosts() {
        assertTrue(HonoLinkRoute.isPrivateLanHost("192.168.1.10"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("10.0.0.5"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("172.16.0.1"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("172.31.255.254"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("169.254.1.2"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("127.0.0.1"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("localhost"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("192-168-1-10.local.konomi.tv"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("my.local.konomi.tv"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("honomitv.local"))
        assertTrue(HonoLinkRoute.isPrivateLanHost("tv.lan"))
    }

    @Test fun excludesPublicHostsAndOutOfRange172() {
        assertFalse(HonoLinkRoute.isPrivateLanHost("172.15.0.1"))
        assertFalse(HonoLinkRoute.isPrivateLanHost("172.32.0.1"))
        assertFalse(HonoLinkRoute.isPrivateLanHost("8.8.8.8"))
        assertFalse(HonoLinkRoute.isPrivateLanHost("honomi.example.com"))
        assertFalse(HonoLinkRoute.isPrivateLanHost("abc123.honolink.invalid"))
        assertFalse(HonoLinkRoute.isPrivateLanHost(""))
    }
}
