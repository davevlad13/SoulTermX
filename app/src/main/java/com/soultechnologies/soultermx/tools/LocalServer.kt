package com.soultechnologies.soultermx.tools

import com.soultechnologies.soultermx.Diag
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * Items 113 and 114: a small HTTP server on the phone's own network.
 *
 * It serves a status page and the files under /sdcard, on port 8080, and only while it is running.
 * This is HTTP, not SMB or FTP: saying otherwise would be a different feature with a different
 * protocol, and pretending one is the other is exactly the kind of claim he would catch.
 */
object LocalServer {

    @Volatile var running = false
        private set
    @Volatile var port = 8080
        private set
    private var socket: ServerSocket? = null
    private var thread: Thread? = null

    /** The phone's own address on the local network, so he knows what to type on the other device. */
    fun lanAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    fun start(p: Int = 8080): Boolean {
        if (running) return true
        return runCatching {
            val s = ServerSocket(p)
            socket = s
            port = p
            running = true
            thread = Thread {
                while (running) {
                    val client = runCatching { s.accept() }.getOrNull() ?: break
                    runCatching { handle(client) }
                    runCatching { client.close() }
                }
            }.also { it.isDaemon = true; it.start() }
            Diag.log("Server", "شغال على $p")
            true
        }.getOrDefault(false)
    }

    fun stop() {
        running = false
        runCatching { socket?.close() }
        socket = null
        thread = null
    }

    private fun handle(c: Socket) {
        val input = c.getInputStream().bufferedReader()
        val request = input.readLine() ?: return
        // Drain the headers; a browser sends them and we do not need any of them.
        while (true) { val line = input.readLine() ?: break; if (line.isEmpty()) break }
        val path = request.split(" ").getOrNull(1) ?: "/"
        val out = BufferedOutputStream(c.getOutputStream())
        when {
            path == "/" || path.startsWith("/status") -> {
                val body = status()
                header(out, "200 OK", "application/json; charset=utf-8", body.toByteArray().size)
                out.write(body.toByteArray())
            }
            path.startsWith("/files") -> serveFiles(out, path.removePrefix("/files").trimStart('/'))
            else -> {
                val body = "مفيش حاجة هنا. / لل حالة، /files لل ملفات."
                header(out, "404 Not Found", "text/plain; charset=utf-8", body.toByteArray().size)
                out.write(body.toByteArray())
            }
        }
        out.flush()
    }

    private fun status(): String {
        val nets = runCatching { com.soultechnologies.soultermx.radio.RadioMemory.countNets() }.getOrDefault(0)
        val devs = runCatching { com.soultechnologies.soultermx.radio.RadioMemory.countDevices() }.getOrDefault(0)
        return "{\"app\":\"SoulTermX\",\"nets\":$nets,\"devices\":$devs}"
    }

    /**
     * Resolves a requested path under [root], or null when it would land outside it.
     * ".." in a request is not a request for a parent directory; it is a refusal.
     */
    fun resolve(root: File, rel: String): File? {
        val target = if (rel.isBlank()) root else File(root, rel)
        val rp = runCatching { root.canonicalPath }.getOrNull() ?: return null
        val tp = runCatching { target.canonicalPath }.getOrNull() ?: return null
        return if (tp == rp || tp.startsWith(rp + File.separator)) target else null
    }

    private fun serveFiles(out: OutputStream, rel: String) {
        val root = File("/sdcard")
        val target = resolve(root, rel)
        if (target == null) {
            header(out, "403 Forbidden", "text/plain", 3); out.write("no".toByteArray()); return
        }
        if (target.isDirectory) {
            val rows = target.listFiles()?.sortedBy { it.name }?.joinToString("") { f ->
                "<li><a href=\"/files/" + (rel.trim('/') + "/" + f.name).trim('/') + "\">" + f.name + (if (f.isDirectory) "/" else "") + "</a></li>"
            } ?: ""
            val body = "<!doctype html><meta charset=utf-8><h3>" + target.path + "</h3><ul>" + rows + "</ul>"
            header(out, "200 OK", "text/html; charset=utf-8", body.toByteArray().size)
            out.write(body.toByteArray())
        } else if (target.isFile) {
            val bytes = target.readBytes()
            header(out, "200 OK", "application/octet-stream", bytes.size)
            out.write(bytes)
        } else {
            header(out, "404 Not Found", "text/plain", 3); out.write("no".toByteArray())
        }
    }

    private fun header(out: OutputStream, code: String, type: String, len: Int) {
        out.write(("HTTP/1.1 $code\r\nContent-Type: $type\r\nContent-Length: $len\r\nConnection: close\r\n\r\n").toByteArray())
    }
}
