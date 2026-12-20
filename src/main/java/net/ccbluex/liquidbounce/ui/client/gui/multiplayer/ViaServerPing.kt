package net.ccbluex.liquidbounce.ui.client.gui.multiplayer

import io.netty.buffer.Unpooled
import net.minecraft.network.EnumConnectionState
import net.minecraft.network.Packet
import net.minecraft.network.PacketBuffer
import net.minecraft.network.ServerStatusResponse
import net.minecraft.network.handshake.client.C00Handshake
import net.minecraft.network.status.client.C00PacketServerQuery
import net.minecraft.network.status.client.C01PacketPing
import net.minecraft.network.status.server.S00PacketServerInfo
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/** Release protocols from 1.7 share the same status exchange. Only the handshake version varies. */
internal class ViaServerPing(private val protocol: Int, private val timeout: Int) {
    data class Result(val status: ServerStatusResponse, val latency: Long)

    fun query(socket: Socket, host: String, port: Int): Result {
        socket.soTimeout = timeout
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(host, port), timeout)
        val input = DataInputStream(socket.getInputStream().buffered())
        val output = DataOutputStream(socket.getOutputStream().buffered())
        output.send(0, C00Handshake(protocol, host, port, EnumConnectionState.STATUS))
        output.send(0, C00PacketServerQuery())
        output.flush()
        val status = readStatus(input)
        val start = System.nanoTime()
        output.send(1, C01PacketPing(start))
        output.flush()
        require(input.readUnsignedByte() == 9 && input.readUnsignedByte() == 1 && input.readLong() == start) {
            "Invalid status pong"
        }
        return Result(status, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
    }

    private fun DataOutputStream.send(id: Int, packet: Packet<*>) {
        val payload = PacketBuffer(Unpooled.buffer())
        try {
            payload.writeVarIntToBuffer(id)
            packet.writePacketData(payload)
            var length = payload.readableBytes()
            while (length >= 128) {
                writeByte(length or 128)
                length = length ushr 7
            }
            writeByte(length)
            payload.readBytes(this, payload.readableBytes())
        } finally {
            payload.release()
        }
    }

    private fun readStatus(input: DataInputStream): ServerStatusResponse {
        val length = readLength(input)
        // One packet id, a three-byte string length and Minecraft's 32767-character JSON limit.
        require(length in 2..(32767 * 4 + 4)) { "Invalid status frame size" }
        val bytes = ByteArray(length)
        input.readFully(bytes)
        val payload = PacketBuffer(Unpooled.wrappedBuffer(bytes))
        try {
            require(payload.readVarIntFromBuffer() == 0) { "Expected server status" }
            return requireNotNull(S00PacketServerInfo().apply { readPacketData(payload) }.response)
        } finally {
            payload.release()
        }
    }

    private fun readLength(input: DataInputStream): Int {
        var length = 0
        for (shift in 0..14 step 7) {
            val part = input.readUnsignedByte()
            length = length or ((part and 127) shl shift)
            if (part < 128) return length
        }
        throw IllegalArgumentException("Invalid status frame length")
    }
}
