package com.gamepad.hid.network

import android.os.SystemClock
import android.util.Log
import com.gamepad.hid.hid.GamepadState
import com.gamepad.hid.hid.HidReportDescriptor
import com.gamepad.hid.hid.RumbleEvent
import com.gamepad.hid.hid.RumbleProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class UdpUiState(
    val isStreaming: Boolean = false,
    val isReachable: Boolean = false,
    val statusMessage: String = "Stopped",
    val packetsSent: Long = 0L,
    val sendRateHz: Int = 0,
    val rumblePacketsReceived: Long = 0L,
)

/**
 * Lightweight Wi-Fi UDP client streaming 14-byte gamepad frames to `/pc-server/gamepad_server.py`
 * and listening on the same socket for 5-byte XInput rumble feedback packets (`"RB\x01<L><S>"`).
 */
class UdpGamepadClient(
    private val onRumble: (RumbleEvent) -> Unit = {},
) {
    private val _uiState = MutableStateFlow(UdpUiState())
    val uiState: StateFlow<UdpUiState> = _uiState.asStateFlow()

    private val lock = ReentrantLock()
    private val condition = lock.newCondition()

    @Volatile
    private var running = false
    private var workerThread: Thread? = null
    private var receiverThread: Thread? = null

    @Volatile
    private var targetHost: String = "192.168.1.100"

    @Volatile
    private var targetPort: Int = 5050

    @Volatile
    private var deadzone: Float = 0.08f

    @Volatile
    private var sensitivityCurve: Float = 1.0f

    private var pendingState: GamepadState = GamepadState.NEUTRAL
    private var pendingVersion: Long = 0L
    private var sentVersion: Long = 0L
    private var lastSentState: GamepadState = GamepadState.NEUTRAL
    private var lastSentTimeNs: Long = 0L

    fun start(host: String, port: Int, deadzone: Float, sensitivityCurve: Float = 1.0f) {
        stop()
        targetHost = host.trim()
        targetPort = port.coerceIn(1, 65535)
        this.deadzone = deadzone
        this.sensitivityCurve = sensitivityCurve

        if (targetHost.isEmpty()) {
            _uiState.value = UdpUiState(statusMessage = "Enter PC IP address")
            return
        }

        running = true
        _uiState.value = UdpUiState(
            isStreaming = true,
            statusMessage = "Connecting to $targetHost:$targetPort…",
        )
        workerThread = Thread({ runLoop() }, "UdpGamepadSender").apply {
            isDaemon = true
            priority = Thread.NORM_PRIORITY + 1
            start()
        }
    }

    fun stop() {
        if (!running && workerThread == null && receiverThread == null) return
        running = false
        lock.withLock {
            condition.signalAll()
        }
        workerThread?.join(350)
        receiverThread?.join(350)
        workerThread = null
        receiverThread = null
        _uiState.update {
            it.copy(
                isStreaming = false,
                isReachable = false,
                sendRateHz = 0,
                statusMessage = "Stopped",
            )
        }
    }

    fun updateTuning(deadzone: Float, sensitivityCurve: Float) {
        this.deadzone = deadzone
        this.sensitivityCurve = sensitivityCurve
    }

    fun updateState(state: GamepadState) {
        if (!running) return
        lock.withLock {
            pendingState = state
            pendingVersion++
            condition.signalAll()
        }
    }

    private fun runLoop() {
        var socket: DatagramSocket? = null
        try {
            val address = InetAddress.getByName(targetHost)
            socket = DatagramSocket().apply {
                soTimeout = 350
            }

            // Probe server reachability before starting async rumble listener on same socket.
            val pingOk = probeServer(socket, address, targetPort)
            _uiState.update {
                it.copy(
                    isReachable = pingOk,
                    statusMessage = if (pingOk) {
                        "Connected (XInput + Rumble) to $targetHost:$targetPort"
                    } else {
                        "Streaming to $targetHost:$targetPort (no PONG yet)"
                    },
                )
            }

            val rxSocket = socket
            receiverThread = Thread({ runRumbleReceiver(rxSocket) }, "UdpRumbleRx").apply {
                isDaemon = true
                start()
            }

            val buffer = ByteArray(HidReportDescriptor.UDP_PACKET_SIZE_BYTES)
            val packet = DatagramPacket(buffer, buffer.size, address, targetPort)
            var sequence = 0
            var totalPackets = 0L
            var windowPackets = 0
            var windowStartNs = SystemClock.elapsedRealtimeNanos()

            while (running) {
                val stateToSend: GamepadState
                val versionToSend: Long

                lock.withLock {
                    if (pendingVersion == sentVersion) {
                        condition.awaitNanos(KEEPALIVE_INTERVAL_NS)
                    }
                    if (!running) return

                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    val candidate = pendingState
                    val changed = pendingVersion != sentVersion
                    val isEdge = changed && candidate.hasImmediateEdgeFrom(lastSentState)

                    if (changed && !isEdge) {
                        val remainingNs = MIN_ANALOG_INTERVAL_NS - (nowNs - lastSentTimeNs)
                        if (remainingNs > 0L) {
                            condition.awaitNanos(remainingNs)
                            if (!running) return
                        }
                    }

                    stateToSend = pendingState
                    versionToSend = pendingVersion
                }

                HidReportDescriptor.encodeUdpPacket(
                    state = stateToSend,
                    sequence = sequence,
                    deadzone = deadzone,
                    sensitivityCurve = sensitivityCurve,
                    out = buffer,
                )
                sequence = (sequence + 1) and 0xFFFF
                packet.setData(buffer, 0, buffer.size)
                socket.send(packet)

                val nowNs = SystemClock.elapsedRealtimeNanos()
                lock.withLock {
                    sentVersion = versionToSend
                    lastSentState = stateToSend
                    lastSentTimeNs = nowNs
                }
                totalPackets++
                windowPackets++

                val elapsedNs = nowNs - windowStartNs
                if (elapsedNs >= RATE_WINDOW_NS) {
                    val hz = ((windowPackets * 1_000_000_000L) / elapsedNs).toInt()
                    windowPackets = 0
                    windowStartNs = nowNs
                    _uiState.update {
                        it.copy(
                            packetsSent = totalPackets,
                            sendRateHz = hz,
                        )
                    }
                }
            }

            HidReportDescriptor.encodeUdpPacket(
                state = GamepadState.NEUTRAL,
                sequence = sequence,
                deadzone = deadzone,
                sensitivityCurve = sensitivityCurve,
                out = buffer,
            )
            packet.setData(buffer, 0, buffer.size)
            socket.send(packet)
        } catch (e: Throwable) {
            Log.w(TAG, "UDP stream error", e)
            _uiState.update {
                it.copy(
                    isStreaming = false,
                    isReachable = false,
                    sendRateHz = 0,
                    statusMessage = "UDP error: ${e.message ?: "unreachable"}",
                )
            }
        } finally {
            running = false
            try {
                socket?.close()
            } catch (_: Throwable) {
            }
            try {
                receiverThread?.join(200)
            } catch (_: Throwable) {
            }
            receiverThread = null
            workerThread = null
        }
    }

    private fun runRumbleReceiver(socket: DatagramSocket) {
        val buf = ByteArray(32)
        val packet = DatagramPacket(buf, buf.size)
        var rxCount = 0L
        while (running && !socket.isClosed) {
            try {
                socket.receive(packet)
                if (packet.length == 4 &&
                    String(packet.data, 0, 4, Charsets.US_ASCII) == "PONG"
                ) {
                    _uiState.update { it.copy(isReachable = true) }
                    continue
                }
                val rumble = RumbleProtocol.decode(packet.data, packet.length) ?: continue
                rxCount++
                onRumble(rumble)
                _uiState.update { it.copy(rumblePacketsReceived = rxCount) }
            } catch (_: SocketTimeoutException) {
            } catch (_: Exception) {
                if (running) break
            }
        }
    }

    private fun probeServer(socket: DatagramSocket, address: InetAddress, port: Int): Boolean {
        return try {
            val ping = "PING".toByteArray(Charsets.US_ASCII)
            socket.send(DatagramPacket(ping, ping.size, address, port))
            val replyBuf = ByteArray(16)
            val reply = DatagramPacket(replyBuf, replyBuf.size)
            socket.receive(reply)
            String(reply.data, 0, reply.length, Charsets.US_ASCII) == "PONG"
        } catch (_: SocketTimeoutException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val TAG = "UdpGamepadClient"
        private const val MIN_ANALOG_INTERVAL_NS = 8_000_000L
        private const val KEEPALIVE_INTERVAL_NS = 200_000_000L
        private const val RATE_WINDOW_NS = 500_000_000L
    }
}
