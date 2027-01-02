package com.nexo.agent.net

import org.junit.Assert.assertEquals
import org.junit.Test

class UdpRoutePolicyTest {
    private val virtualDns = 0x0a6f0035 // 10.111.0.53

    @Test
    fun dnsAndQuicKeepTheirDedicatedHandling() {
        assertEquals(UdpRoute.DNS, UdpRoutePolicy.route(0x08080808, 53, virtualDns))
        assertEquals(UdpRoute.REJECT_QUIC, UdpRoutePolicy.route(0x08080808, 443, virtualDns))
    }

    @Test
    fun nonDnsNonQuicUdpUsesRelay() {
        assertEquals(UdpRoute.RELAY, UdpRoutePolicy.route(0x08080808, 123, virtualDns))
    }

    @Test
    fun virtualResolverDoesNotBecomeAnArbitraryUdpRelayTarget() {
        assertEquals(UdpRoute.DROP_INVALID_RESOLVER_TRAFFIC, UdpRoutePolicy.route(virtualDns, 123, virtualDns))
    }
}
