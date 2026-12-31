package com.gamepad.hid.bluetooth

/**
 * Persisted record of recently connected HID hosts (e.g., TV Box, PC) for instant 1-tap switching
 * and optional auto-reconnect on app launch.
 */
data class RecentHost(
    val address: String,
    val name: String,
    val lastConnectedMs: Long,
) {
    fun serialize(): String {
        val safeAddr = address.trim().uppercase()
        val safeName = name.replace("|", "_").replace("\n", " ").trim().ifBlank { safeAddr }
        return "$safeAddr|$safeName|$lastConnectedMs"
    }

    companion object {
        fun deserialize(raw: String?): RecentHost? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|", limit = 3)
            if (parts.size < 2) return null
            val addr = parts[0].trim().uppercase()
            if (addr.isBlank()) return null
            val name = parts[1].ifBlank { addr }
            val ts = parts.getOrNull(2)?.toLongOrNull() ?: 0L
            return RecentHost(addr, name, ts)
        }
    }
}

object RecentHostsStore {
    const val DEFAULT_MAX_ITEMS = 6

    fun recordConnection(
        existing: List<RecentHost>,
        address: String,
        name: String,
        timestampMs: Long,
        maxItems: Int = DEFAULT_MAX_ITEMS,
    ): List<RecentHost> {
        val cleanAddr = address.trim().uppercase()
        if (cleanAddr.isBlank()) return existing
        val cleanName = name.trim().ifBlank { cleanAddr }
        val updated = listOf(RecentHost(cleanAddr, cleanName, timestampMs)) +
            existing.filterNot { it.address.equals(cleanAddr, ignoreCase = true) }
        return updated.take(maxItems.coerceAtLeast(1))
    }

    fun serializeList(list: List<RecentHost>): String =
        list.joinToString("\n") { it.serialize() }

    fun deserializeList(raw: String?): List<RecentHost> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { RecentHost.deserialize(it) }
    }

    /**
     * Merges recent host ordering with live Bluetooth bonded devices so the quick switcher
     * always reflects current connection status and shows bonded hosts first by recency.
     */
    fun mergeWithBonded(
        recent: List<RecentHost>,
        bonded: List<BluetoothDeviceInfo>,
        maxItems: Int = DEFAULT_MAX_ITEMS,
    ): List<BluetoothDeviceInfo> {
        val bondedByAddr = bonded.associateBy { it.address.uppercase() }
        val result = mutableListOf<BluetoothDeviceInfo>()
        val seen = mutableSetOf<String>()

        for (entry in recent) {
            val key = entry.address.uppercase()
            val live = bondedByAddr[key]
            if (live != null && seen.add(key)) {
                result.add(live)
            }
        }
        for (device in bonded) {
            val key = device.address.uppercase()
            if (seen.add(key)) {
                result.add(device)
            }
        }
        return result.take(maxItems.coerceAtLeast(1))
    }
}
