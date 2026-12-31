package com.gamepad.hid

import com.gamepad.hid.bluetooth.BluetoothDeviceInfo
import com.gamepad.hid.bluetooth.RecentHostsStore
import com.gamepad.hid.hid.AppLanguage
import com.gamepad.hid.hid.EdgeMistouchGuard
import com.gamepad.hid.hid.OledTimeout
import com.gamepad.hid.network.WakeOnLan
import com.gamepad.hid.network.WolTarget
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3Test {

    @Test
    fun wolMacValidationAcceptsStandardFormatsAndRejectsInvalid() {
        assertEquals("AA:BB:CC:DD:EE:FF", WakeOnLan.normalizeMac("aa:bb:cc:dd:ee:ff"))
        assertEquals("00:1A:2B:3C:4D:5E", WakeOnLan.normalizeMac("00-1a-2b-3c-4d-5e"))
        assertEquals("11:22:33:44:55:66", WakeOnLan.normalizeMac("1122.3344.5566"))
        assertEquals("DE:AD:BE:EF:00:01", WakeOnLan.normalizeMac("deadbeef0001"))

        assertTrue(WakeOnLan.isValidMac("AA:BB:CC:DD:EE:FF"))
        assertFalse(WakeOnLan.isValidMac(""))
        assertFalse(WakeOnLan.isValidMac("AA:BB:CC:DD:EE"))
        assertFalse(WakeOnLan.isValidMac("AA:BB:CC:DD:EE:FF:00"))
        assertFalse(WakeOnLan.isValidMac("GG:BB:CC:DD:EE:FF"))
        assertNull(WakeOnLan.normalizeMac("not-a-mac"))
    }

    @Test
    fun wolMagicPacketHasExactSixFfHeaderAndSixteenMacRepeats() {
        val mac = "01:23:45:67:89:AB"
        val expectedMac = byteArrayOf(0x01, 0x23, 0x45, 0x67, 0x89.toByte(), 0xAB.toByte())
        val packet = WakeOnLan.buildMagicPacket(mac)

        assertEquals(WakeOnLan.MAGIC_PACKET_SIZE, packet.size)
        for (i in 0 until 6) {
            assertEquals(0xFF.toByte(), packet[i])
        }
        for (repeat in 0 until 16) {
            val start = 6 + repeat * 6
            val slice = packet.copyOfRange(start, start + 6)
            assertArrayEquals("Repeat $repeat mismatch", expectedMac, slice)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun wolBuildMagicPacketThrowsOnInvalidMac() {
        WakeOnLan.buildMagicPacket("ZZ:ZZ:ZZ:ZZ:ZZ:ZZ")
    }

    @Test
    fun wolTargetSerializationRoundTrip() {
        val targets = listOf(
            WolTarget("id-1", "Living Room PC", "aa-bb-cc-dd-ee-ff", "192.168.1.255", 9),
            WolTarget("id-2", "Work|PC", "11:22:33:44:55:66", "255.255.255.255", 7),
        )
        val encoded = WakeOnLan.serializeList(targets)
        val decoded = WakeOnLan.deserializeList(encoded)

        assertEquals(2, decoded.size)
        assertEquals("id-1", decoded[0].id)
        assertEquals("Living Room PC", decoded[0].name)
        assertEquals("AA:BB:CC:DD:EE:FF", decoded[0].mac)
        assertEquals("192.168.1.255", decoded[0].broadcastIp)
        assertEquals(9, decoded[0].port)
        assertEquals("Work_PC", decoded[1].name)
        assertEquals(7, decoded[1].port)
        assertNull(WolTarget.deserialize("broken|row"))
    }

    @Test
    fun recentHostsDeduplicatesMovesToFrontAndMergesBonded() {
        var hosts = RecentHostsStore.recordConnection(emptyList(), "aa:aa:aa:aa:aa:01", "TV Box", 100L, maxItems = 3)
        hosts = RecentHostsStore.recordConnection(hosts, "bb:bb:bb:bb:bb:02", "Gaming PC", 200L, maxItems = 3)
        hosts = RecentHostsStore.recordConnection(hosts, "cc:cc:cc:cc:cc:03", "Laptop", 300L, maxItems = 3)
        hosts = RecentHostsStore.recordConnection(hosts, "AA:AA:AA:AA:AA:01", "TV Box 4K", 400L, maxItems = 3)

        assertEquals(3, hosts.size)
        assertEquals("AA:AA:AA:AA:AA:01", hosts[0].address)
        assertEquals("TV Box 4K", hosts[0].name)
        assertEquals("CC:CC:CC:CC:CC:03", hosts[1].address)

        val roundTripped = RecentHostsStore.deserializeList(RecentHostsStore.serializeList(hosts))
        assertEquals(hosts, roundTripped)

        val bonded = listOf(
            BluetoothDeviceInfo("DD:DD:DD:DD:DD:04", "New Host", isBonded = true, isConnected = false),
            BluetoothDeviceInfo("BB:BB:BB:BB:BB:02", "Gaming PC", isBonded = true, isConnected = true),
            BluetoothDeviceInfo("AA:AA:AA:AA:AA:01", "TV Box 4K", isBonded = true, isConnected = false),
        )
        val merged = RecentHostsStore.mergeWithBonded(roundTripped, bonded)
        assertEquals(3, merged.size)
        assertEquals("AA:AA:AA:AA:AA:01", merged[0].address)
        assertEquals("BB:BB:BB:BB:BB:02", merged[1].address)
        assertTrue(merged[1].isConnected)
        assertEquals("DD:DD:DD:DD:DD:04", merged[2].address)
    }

    @Test
    fun edgeMistouchGuardAndPhase3EnumsBehaveCorrectly() {
        assertFalse(EdgeMistouchGuard.isInsideMargin(0f, 0f, 1000f, 500f, 0f))
        assertTrue(EdgeMistouchGuard.isInsideMargin(10f, 250f, 1000f, 500f, 24f))
        assertTrue(EdgeMistouchGuard.isInsideMargin(990f, 250f, 1000f, 500f, 24f))
        assertTrue(EdgeMistouchGuard.isInsideMargin(500f, 5f, 1000f, 500f, 24f))
        assertTrue(EdgeMistouchGuard.isInsideMargin(500f, 495f, 1000f, 500f, 24f))
        assertFalse(EdgeMistouchGuard.isInsideMargin(500f, 250f, 1000f, 500f, 24f))

        assertEquals(OledTimeout.OFF, OledTimeout.fromName(null))
        assertEquals(OledTimeout.SEC_30, OledTimeout.fromName("SEC_30"))
        assertEquals(60_000L, OledTimeout.fromName("SEC_60").millis)
        assertEquals(AppLanguage.ARABIC, AppLanguage.fromName("ARABIC"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromName("unknown"))
        assertNotNull(AppLanguage.ENGLISH.tag)
    }

    @Test
    fun crashReporterFormatsStackTraceWithDeviceMetadata() {
        val report = CrashReporter.formatCrashReport(
            threadName = "main",
            throwable = IllegalStateException("Test BT failure"),
            manufacturer = "TestMfg",
            model = "TestPhone",
            sdkInt = 34,
            appVersion = "1.0.0",
            timestampMs = 1700000000000L,
        )
        assertTrue(report.contains("App: v1.0.0 (SDK 34)"))
        assertTrue(report.contains("Device: TestMfg TestPhone"))
        assertTrue(report.contains("Thread: main"))
        assertTrue(report.contains("IllegalStateException: Test BT failure"))
    }
}
