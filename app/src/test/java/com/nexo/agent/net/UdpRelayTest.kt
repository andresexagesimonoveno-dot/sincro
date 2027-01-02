package com.nexo.agent.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class UdpRelayTest {
    @Test
    fun relaysDatagramAndReturnsResponseThroughTun() {
        val loopback = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, loopback).use { server ->
            server.soTimeout = 5_000
            val reply = CountDownLatch(1)
            val observed = AtomicReference<ByteArray?>()
            val relay = UdpRelay(
                protect = { true },
                emit = {
                    observed.set(it)
                    reply.countDown()
                },
            )
            try {
                val serverThread = Thread {
                    val buffer = ByteArray(64)
                    val request = DatagramPacket(buffer, buffer.size)
                    server.receive(request)
                    val response = "pong".toByteArray()
                    server.send(DatagramPacket(response, response.size, request.socketAddress))
                }
                serverThread.start()

                val packet = Packet.buildUdp(
                    srcIp = 0x0a6f0002,
                    dstIp = 0x7f000001,
                    srcPort = 43_210,
                    dstPort = server.localPort,
                    payload = "ping".toByteArray(),
                )
                relay.onPacket(packet, packet.size, 20)

                assertTrue("UDP reply not emitted", reply.await(5, TimeUnit.SECONDS))
                val returned = observed.get() ?: error("No packet returned to the TUN")
                assertEquals(Packet.PROTO_UDP, Packet.proto(returned))
                assertEquals(0x7f000001, Packet.srcIp(returned))
                assertEquals(0x0a6f0002, Packet.dstIp(returned))
                assertEquals(server.localPort, Packet.u16(returned, 20))
                assertEquals(43_210, Packet.u16(returned, 22))
                assertEquals("pong", String(returned, 28, returned.size - 28))
            } finally {
                relay.close()
            }
        }
    }

    @Test
    fun rejectsFragmentedDatagramsBeforeOpeningAFlow() {
        val loopback = InetAddress.getByName("127.0.0.1")
        DatagramSocket(0, loopback).use { server ->
            server.soTimeout = 300
            val relay = UdpRelay(protect = { true }, emit = {})
            try {
                val packet = Packet.buildUdp(
                    srcIp = 0x0a6f0002,
                    dstIp = 0x7f000001,
                    srcPort = 43_210,
                    dstPort = server.localPort,
                    payload = "fragment".toByteArray(),
                )
                // Set MF (more fragments) in the IPv4 flags/fragment-offset field.
                Packet.putU16(packet, 6, 0x2000)
                relay.onPacket(packet, packet.size, 20)
                try {
                    val buffer = ByteArray(64)
                    server.receive(DatagramPacket(buffer, buffer.size))
                    throw AssertionError("fragmented datagram must not be forwarded")
                } catch (_: java.net.SocketTimeoutException) {
                    // Expected: fragments are not reassembled by this relay.
                }
            } finally {
                relay.close()
            }
        }
    }
}
