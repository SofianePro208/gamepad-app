package com.gamepad.hid.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Wake-on-LAN (WoL) configuration and pure-Kotlin magic packet builder/sender.
 * Sends a standard 102-byte UDP broadcast packet: 6x 0xFF followed by 16x 6-byte MAC address.
 */
data class WolTarget(
    val id: String,
    val name: String,
    val mac: String,
    val broadcastIp: String = WakeOnLan.DEFAULT_BROADCAST_IP,
    val port: Int = WakeOnLan.DEFAULT_PORT,
) {
    fun serialize(): String {
        val safeId = id.replace("|", "_").replace("\n", "")
        val safeName = name.replace("|", "_").replace("\n", " ").trim()
        val safeMac = WakeOnLan.normalizeMac(mac) ?: mac.trim()
        val safeIp = broadcastIp.replace("|", "").replace("\n", "").trim()
            .ifBlank { WakeOnLan.DEFAULT_BROADCAST_IP }
        val safePort = port.coerceIn(1, 65535)
        return "$safeId|$safeName|$safeMac|$safeIp|$safePort"
    }

    companion object {
        fun deserialize(raw: String?): WolTarget? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|")
            if (parts.size < 3) return null
            val id = parts[0].ifBlank { return null }
            val name = parts[1].ifBlank { "PC" }
            val normalizedMac = WakeOnLan.normalizeMac(parts[2]) ?: return null
            val ip = parts.getOrNull(3)?.trim().orEmpty().ifBlank { WakeOnLan.DEFAULT_BROADCAST_IP }
            val port = parts.getOrNull(4)?.toIntOrNull()?.coerceIn(1, 65535) ?: WakeOnLan.DEFAULT_PORT
            return WolTarget(id = id, name = name, mac = normalizedMac, broadcastIp = ip, port = port)
        }
    }
}

object WakeOnLan {
    const val DEFAULT_BROADCAST_IP = "255.255.255.255"
    const val DEFAULT_PORT = 9
    const val MAGIC_PACKET_SIZE = 102

    /**
     * Accepts `AA:BB:CC:DD:EE:FF`, `AA-BB-CC-DD-EE-FF`, `AABB.CCDD.EEFF`, or `AABBCCDDEEFF`.
     * Returns uppercase colon-separated form (`AA:BB:CC:DD:EE:FF`) or `null` if invalid.
     */
    fun normalizeMac(raw: String): String? {
        val hex = raw.trim().replace(":", "").replace("-", "").replace(".", "").replace(" ", "")
        if (hex.length != 12) return null
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val upper = hex.uppercase()
        return buildString(17) {
            for (i in 0 until 12 step 2) {
                if (i > 0) append(':')
                append(upper[i])
                append(upper[i + 1])
            }
        }
    }

    fun isValidMac(raw: String): Boolean = normalizeMac(raw) != null

    fun parseMacBytes(raw: String): ByteArray {
        val normalized = normalizeMac(raw)
            ?: throw IllegalArgumentException("Invalid MAC address: $raw")
        val parts = normalized.split(":")
        return ByteArray(6) { idx -> parts[idx].toInt(16).toByte() }
    }

    /**
     * Builds the standard 102-byte WoL magic packet: 6x `0xFF` + 16 repetitions of the 6-byte MAC.
     */
    fun buildMagicPacket(mac: String): ByteArray {
        val macBytes = parseMacBytes(mac)
        val packet = ByteArray(MAGIC_PACKET_SIZE)
        for (i in 0 until 6) {
            packet[i] = 0xFF.toByte()
        }
        var offset = 6
        repeat(16) {
            System.arraycopy(macBytes, 0, packet, offset, 6)
            offset += 6
        }
        return packet
    }

    fun serializeList(targets: List<WolTarget>): String =
        targets.joinToString("\n") { it.serialize() }

    fun deserializeList(raw: String?): List<WolTarget> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { WolTarget.deserialize(it) }
    }

    suspend fun sendMagicPacket(target: WolTarget): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildMagicPacket(target.mac)
            val ip = target.broadcastIp.trim().ifBlank { DEFAULT_BROADCAST_IP }
            val port = target.port.coerceIn(1, 65535)
            val address = InetAddress.getByName(ip)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.send(DatagramPacket(payload, payload.size, address, port))
            }
        }
    }
}
