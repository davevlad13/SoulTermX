package com.soultechnologies.soultermx.tools

import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Item 110: publish one message to an MQTT broker, QoS 0, MQTT 3.1.1, no library.
 *
 * Just enough to push a line to a broker he already runs. No subscribe, no TLS, no keep-alive
 * loop, and the screen says so.
 */
object Mqtt {

    fun publish(host: String, port: Int, topic: String, payload: String, clientId: String = "soultermx", timeoutMs: Int = 6000): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), timeoutMs)
            s.soTimeout = timeoutMs
            val out = s.getOutputStream()
            val input = s.getInputStream()
            out.write(connect(clientId))
            out.flush()
            if (!readConnAck(input)) return false
            out.write(publishPacket(topic, payload))
            out.flush()
            // QoS 0 has no acknowledgement: the write leaving the socket is the whole promise.
            true
        }
    }.getOrDefault(false)

    private fun connect(clientId: String): ByteArray {
        val id = clientId.toByteArray()
        val variable = byteArrayOf(0x00, 0x04, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 0x04, 0x02, 0x00, 0x3C)
        val body = variable + byteArrayOf(((id.size shr 8) and 0xff).toByte(), (id.size and 0xff).toByte()) + id
        return byteArrayOf(0x10) + varint(body.size) + body
    }

    private fun publishPacket(topic: String, payload: String): ByteArray {
        val t = topic.toByteArray()
        val p = payload.toByteArray()
        val body = byteArrayOf(((t.size shr 8) and 0xff).toByte(), (t.size and 0xff).toByte()) + t + p
        return byteArrayOf(0x30) + varint(body.size) + body
    }

    private fun readConnAck(input: InputStream): Boolean {
        val first = input.read()
        if (first != 0x20) return false
        val len = input.read()
        if (len <= 0) return false
        val body = ByteArray(len)
        var read = 0
        while (read < len) {
            val n = input.read(body, read, len - read)
            if (n <= 0) break
            read += n
        }
        // CONNACK: byte 0 is the session flag, byte 1 is the return code. 0 means accepted.
        return body.size >= 2 && body[1].toInt() == 0
    }

    internal fun varintForTest(n: Int) = varint(n)
    internal fun connectForTest(clientId: String) = connect(clientId)
    internal fun publishForTest(topic: String, payload: String) = publishPacket(topic, payload)

    private fun varint(n: Int): ByteArray {
        var x = n
        val out = ArrayList<Byte>()
        do {
            var b = x % 128
            x /= 128
            if (x > 0) b = b or 0x80
            out.add(b.toByte())
        } while (x > 0)
        return out.toByteArray()
    }
}
