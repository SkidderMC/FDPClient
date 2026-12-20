package net.ccbluex.liquidbounce.ui.client.gui.multiplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ViaServerPingTest {
    private val loopback = InetAddress.getLoopbackAddress()

    private fun DataInputStream.varInt(): Int {
        var value = 0
        for (shift in 0..28 step 7) {
            val byte = readUnsignedByte()
            value = value or ((byte and 127) shl shift)
            if (byte < 128) return value
        }
        throw AssertionError("Overlong VarInt")
    }

    private fun DataInputStream.readHandshake(port: Int): Int {
        val request = ByteArray(varInt())
        readFully(request)
        val packet = DataInputStream(request.inputStream())
        assertEquals(0, packet.varInt())
        val protocol = packet.varInt()
        val host = ByteArray(packet.varInt())
        packet.readFully(host)
        assertEquals(loopback.hostAddress, String(host).substringBefore(0.toChar()))
        assertEquals(port, packet.readUnsignedShort())
        assertEquals(1, packet.varInt())
        assertEquals(1, varInt())
        assertEquals(0, varInt())
        return protocol
    }

    private fun respond(socket: Socket, port: Int) {
        socket.soTimeout = 4000
        val input = DataInputStream(socket.getInputStream())
        val output = DataOutputStream(socket.getOutputStream())
        val id = input.readHandshake(port)
        val json = """{"version":{"name":"test","protocol":$id},"description":{"text":"local"}}""".toByteArray()
        output.writeByte(json.size + 2)
        output.writeByte(0)
        output.writeByte(json.size)
        output.write(json)
        assertEquals(9, input.varInt())
        assertEquals(1, input.varInt())
        output.writeByte(9)
        output.writeByte(1)
        output.writeLong(input.readLong())
    }

    @Test(timeout = 15000)
    fun simultaneousEntriesKeepSeparateVersionsAtTheSameAddress() {
        val executor = Executors.newFixedThreadPool(3)
        try {
            ServerSocket(0, 3, loopback).use { server ->
                server.soTimeout = 4000
                val queries = listOf(767, 5, 47).associateWith { id ->
                    executor.submit<ViaServerPing.Result> {
                        Socket().use { ViaServerPing(id, 5000).query(it, loopback.hostAddress, server.localPort) }
                    }
                }
                // All three connections must be live together before any one receives a response.
                val peers = List(queries.size) { server.accept() }
                try {
                    peers.reversed().forEach { respond(it, server.localPort) }
                    queries.forEach { (expected, future) ->
                        val result = future.get(5, TimeUnit.SECONDS)
                        assertEquals(expected, result.status.protocolVersionInfo.protocol)
                        assertTrue(result.latency >= 0L)
                    }
                } finally {
                    peers.forEach { it.close() }
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test(timeout = 10000)
    fun rejectsAnOversizedStatusFrameBeforeReadingItsPayload() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            ServerSocket(0, 1, loopback).use { server ->
                server.soTimeout = 4000
                val caught = executor.submit<Throwable?> {
                    runCatching {
                        Socket().use { ViaServerPing(47, 3000).query(it, loopback.hostAddress, server.localPort) }
                    }.exceptionOrNull()
                }
                server.accept().use { peer ->
                    peer.soTimeout = 3000
                    DataInputStream(peer.getInputStream()).readHandshake(server.localPort)
                    peer.getOutputStream().write(byteArrayOf(-1, -1, 127))
                    assertEquals("Invalid status frame size", caught.get(4, TimeUnit.SECONDS)?.message)
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
