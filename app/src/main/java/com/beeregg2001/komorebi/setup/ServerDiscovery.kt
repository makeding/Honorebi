package com.beeregg2001.komorebi.setup

import androidx.annotation.Keep
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

@Keep
data class DiscoveredServer(val name: String, val address: String, val port: Int)

suspend fun discoverServers(type: String): List<DiscoveredServer> = withContext(Dispatchers.IO) {
    val jellyfin = type == "JELLYFIN"
    val query = if (jellyfin) "who is JellyfinServer?" else "who is HonomiTV?"
    val port = if (jellyfin) 7359 else 7358
    val results = linkedMapOf<String, DiscoveredServer>()
    DatagramSocket().use { socket ->
        socket.broadcast = true
        val bytes = query.toByteArray(Charsets.UTF_8)
        socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName("255.255.255.255"), port))
        val deadline = android.os.SystemClock.elapsedRealtime() + 2000
        while (android.os.SystemClock.elapsedRealtime() < deadline) {
            socket.soTimeout = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(1).toInt()
            val packet = DatagramPacket(ByteArray(8192), 8192)
            try { socket.receive(packet) } catch (_: SocketTimeoutException) { break }
            val json = JsonParser.parseString(String(packet.data, 0, packet.length, Charsets.UTF_8)).asJsonObject
            val name = json.get("Name").asString
            val address = if (jellyfin || json.has("Address")) json.get("Address").asString else
                "https://${packet.address.hostAddress!!.replace('.', '-')}.local.konomi.tv"
            val serverPort = if (jellyfin) 0 else json.get("Port").asInt
            results[address] = DiscoveredServer(name, address, serverPort)
        }
    }
    results.values.toList()
}
