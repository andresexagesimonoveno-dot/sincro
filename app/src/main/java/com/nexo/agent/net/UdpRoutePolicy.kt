package com.nexo.agent.net

internal enum class UdpRoute {
    DNS,
    REJECT_QUIC,
    DROP_INVALID_RESOLVER_TRAFFIC,
    RELAY,
}

internal object UdpRoutePolicy {
    fun route(destinationIp: Int, destinationPort: Int, virtualDnsIp: Int): UdpRoute = when {
        destinationPort == 53 -> UdpRoute.DNS
        destinationPort == 443 -> UdpRoute.REJECT_QUIC
        destinationIp == virtualDnsIp -> UdpRoute.DROP_INVALID_RESOLVER_TRAFFIC
        else -> UdpRoute.RELAY
    }
}
