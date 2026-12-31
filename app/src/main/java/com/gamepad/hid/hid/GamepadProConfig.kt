package com.gamepad.hid.hid

/**
 * Configuration models, presets, serialization, and macro structures for Gamepad Pro features.
 * Uses deterministic zero-dependency serialization so R8 shrinking stays tiny and reflection-free.
 */

enum class VolumeKeyMapping(val label: String, val hint: String) {
    OFF("Off", "System volume behaves normally"),
    BUMPERS("LB / RB", "Vol− → LB • Vol+ → RB"),
    TRIGGERS("LT / RT", "Vol− → LT • Vol+ → RT"),
}

enum class GyroStickMode(val label: String) {
    OFF("Disabled"),
    STEERING("Steering (L-X)"),
    AIMING("Aiming (R-X/Y)"),
}

enum class ControlId(val label: String, val isFloatingMacro: Boolean = false) {
    LT("LT"),
    LB("LB"),
    RB("RB"),
    RT("RT"),
    BACK("Back"),
    HOME("Home"),
    START("Start"),
    DPAD("D-Pad"),
    FACE("A/B/X/Y"),
    L3("L3"),
    R3("R3"),
    LEFT_STICK("L-Stick"),
    RIGHT_STICK("R-Stick"),
    MACRO_1("M1", isFloatingMacro = true),
    MACRO_2("M2", isFloatingMacro = true),
}

data class ControlPlacement(
    val xFrac: Float,
    val yFrac: Float,
    val scale: Float = 1f,
    val alpha: Float = 1f,
    val visible: Boolean = true,
) {
    fun clamped(): ControlPlacement = copy(
        xFrac = xFrac.coerceIn(0.04f, 0.96f),
        yFrac = yFrac.coerceIn(0.06f, 0.94f),
        scale = scale.coerceIn(0.6f, 1.6f),
        alpha = alpha.coerceIn(0.2f, 1.0f),
    )

    fun mirrored(): ControlPlacement = copy(xFrac = (1f - xFrac).coerceIn(0.04f, 0.96f))
}

data class GamepadLayoutProfile(
    val name: String,
    val placements: Map<ControlId, ControlPlacement>,
) {
    fun placementFor(id: ControlId): ControlPlacement =
        placements[id] ?: GamepadPresets.DEFAULT.placements.getValue(id)

    fun withPlacement(id: ControlId, placement: ControlPlacement): GamepadLayoutProfile =
        copy(placements = placements + (id to placement.clamped()))

    fun mirrored(): GamepadLayoutProfile = copy(
        placements = placements.mapValues { (_, p) -> p.mirrored() },
    )

    fun serialize(): String {
        val safeName = name.replace("|", "_").replace(";", "_").replace(":", "_")
        val body = ControlId.entries.joinToString(";") { id ->
            val p = placementFor(id).clamped()
            "${id.name}:${fmt(p.xFrac)},${fmt(p.yFrac)},${fmt(p.scale)},${fmt(p.alpha)},${if (p.visible) 1 else 0}"
        }
        return "$safeName|$body"
    }

    private fun fmt(v: Float): String = "%.4f".format(java.util.Locale.US, v)

    companion object {
        fun deserialize(raw: String?): GamepadLayoutProfile? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|", limit = 2)
            if (parts.size != 2) return null
            val name = parts[0].ifBlank { "Custom" }
            val map = GamepadPresets.DEFAULT.placements.toMutableMap()
            for (entry in parts[1].split(";")) {
                if (entry.isBlank()) continue
                val kv = entry.split(":", limit = 2)
                if (kv.size != 2) continue
                val id = ControlId.entries.find { it.name == kv[0] } ?: continue
                val nums = kv[1].split(",")
                if (nums.size != 5) continue
                val x = nums[0].toFloatOrNull() ?: continue
                val y = nums[1].toFloatOrNull() ?: continue
                val scale = nums[2].toFloatOrNull() ?: continue
                val alpha = nums[3].toFloatOrNull() ?: continue
                val vis = nums[4] == "1"
                map[id] = ControlPlacement(x, y, scale, alpha, vis).clamped()
            }
            return GamepadLayoutProfile(name, map)
        }
    }
}

object GamepadPresets {
    private val defaultPlacements: Map<ControlId, ControlPlacement> = mapOf(
        ControlId.LT to ControlPlacement(0.105f, 0.165f),
        ControlId.LB to ControlPlacement(0.229f, 0.165f),
        ControlId.RB to ControlPlacement(0.771f, 0.165f),
        ControlId.RT to ControlPlacement(0.895f, 0.165f),
        ControlId.BACK to ControlPlacement(0.393f, 0.140f),
        ControlId.HOME to ControlPlacement(0.500f, 0.140f),
        ControlId.START to ControlPlacement(0.607f, 0.140f),
        ControlId.DPAD to ControlPlacement(0.155f, 0.490f),
        ControlId.FACE to ControlPlacement(0.845f, 0.490f),
        ControlId.L3 to ControlPlacement(0.088f, 0.825f),
        ControlId.R3 to ControlPlacement(0.912f, 0.825f),
        ControlId.LEFT_STICK to ControlPlacement(0.308f, 0.750f),
        ControlId.RIGHT_STICK to ControlPlacement(0.692f, 0.750f),
        ControlId.MACRO_1 to ControlPlacement(0.425f, 0.840f, scale = 0.9f, alpha = 0.85f, visible = false),
        ControlId.MACRO_2 to ControlPlacement(0.575f, 0.840f, scale = 0.9f, alpha = 0.85f, visible = false),
    )

    val DEFAULT = GamepadLayoutProfile("Default", defaultPlacements)

    val FOOTBALL = GamepadLayoutProfile(
        name = "Football",
        placements = defaultPlacements.toMutableMap().apply {
            put(ControlId.LEFT_STICK, ControlPlacement(0.210f, 0.650f, scale = 1.22f))
            put(ControlId.DPAD, ControlPlacement(0.125f, 0.360f, scale = 0.72f, alpha = 0.55f))
            put(ControlId.FACE, ControlPlacement(0.815f, 0.610f, scale = 1.20f))
            put(ControlId.RT, ControlPlacement(0.895f, 0.230f, scale = 1.20f))
            put(ControlId.RB, ControlPlacement(0.760f, 0.210f, scale = 1.05f))
            put(ControlId.LT, ControlPlacement(0.105f, 0.210f, scale = 1.05f))
            put(ControlId.LB, ControlPlacement(0.240f, 0.210f, scale = 1.05f))
            put(ControlId.RIGHT_STICK, ControlPlacement(0.640f, 0.780f, scale = 0.85f, alpha = 0.55f))
            put(ControlId.L3, ControlPlacement(0.085f, 0.860f, visible = false))
            put(ControlId.R3, ControlPlacement(0.915f, 0.860f, visible = false))
        },
    )

    val RACING = GamepadLayoutProfile(
        name = "Racing",
        placements = defaultPlacements.toMutableMap().apply {
            put(ControlId.LEFT_STICK, ControlPlacement(0.200f, 0.660f, scale = 1.28f))
            put(ControlId.LT, ControlPlacement(0.720f, 0.720f, scale = 1.35f)) // Brake pedal
            put(ControlId.RT, ControlPlacement(0.880f, 0.680f, scale = 1.45f)) // Gas pedal
            put(ControlId.LB, ControlPlacement(0.115f, 0.230f, scale = 1.08f)) // Shift down
            put(ControlId.RB, ControlPlacement(0.885f, 0.230f, scale = 1.08f)) // Shift up
            put(ControlId.FACE, ControlPlacement(0.815f, 0.410f, scale = 0.86f, alpha = 0.85f))
            put(ControlId.DPAD, ControlPlacement(0.125f, 0.380f, scale = 0.78f, alpha = 0.65f))
            put(ControlId.RIGHT_STICK, ControlPlacement(0.600f, 0.780f, visible = false))
            put(ControlId.L3, ControlPlacement(0.088f, 0.860f, visible = false))
            put(ControlId.R3, ControlPlacement(0.912f, 0.860f, visible = false))
        },
    )

    val RETRO = GamepadLayoutProfile(
        name = "Retro",
        placements = defaultPlacements.toMutableMap().apply {
            put(ControlId.DPAD, ControlPlacement(0.200f, 0.560f, scale = 1.28f))
            put(ControlId.FACE, ControlPlacement(0.800f, 0.560f, scale = 1.26f))
            put(ControlId.LT, ControlPlacement(0.105f, 0.165f, visible = false))
            put(ControlId.LB, ControlPlacement(0.140f, 0.185f, scale = 1.0f, visible = false))
            put(ControlId.RB, ControlPlacement(0.860f, 0.185f, scale = 1.0f, visible = false))
            put(ControlId.RT, ControlPlacement(0.895f, 0.165f, visible = false))
            put(ControlId.L3, ControlPlacement(0.088f, 0.825f, visible = false))
            put(ControlId.R3, ControlPlacement(0.912f, 0.825f, visible = false))
            put(ControlId.LEFT_STICK, ControlPlacement(0.308f, 0.750f, visible = false))
            put(ControlId.RIGHT_STICK, ControlPlacement(0.692f, 0.750f, visible = false))
            put(ControlId.BACK, ControlPlacement(0.395f, 0.180f))
            put(ControlId.HOME, ControlPlacement(0.500f, 0.180f))
            put(ControlId.START, ControlPlacement(0.605f, 0.180f))
        },
    )

    val ALL: List<GamepadLayoutProfile> = listOf(DEFAULT, FOOTBALL, RACING, RETRO)

    fun byName(name: String): GamepadLayoutProfile? =
        ALL.find { it.name.equals(name, ignoreCase = true) }
}

/**
 * Single timestamped snapshot inside a programmable macro sequence.
 * [delayMs] is the duration to wait after the previous step before applying this state.
 */
data class MacroStep(
    val buttonsMask: Int,
    val dpadMask: Int,
    val delayMs: Long,
)

data class GamepadMacro(
    val slot: Int,
    val name: String,
    val steps: List<MacroStep> = emptyList(),
) {
    fun totalDurationMs(): Long = steps.sumOf { it.delayMs.coerceAtLeast(0L) }

    fun serialize(): String {
        val safeName = name.replace("|", "_").replace(";", "_")
        val encoded = steps.joinToString(";") { "${it.buttonsMask},${it.dpadMask},${it.delayMs}" }
        return "$slot|$safeName|$encoded"
    }

    companion object {
        const val MAX_STEPS = 64
        const val MAX_DURATION_MS = 15_000L

        fun deserialize(raw: String?, fallbackSlot: Int): GamepadMacro? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split("|", limit = 3)
            if (parts.size < 3) return null
            val slot = parts[0].toIntOrNull() ?: fallbackSlot
            val name = parts[1].ifBlank { "M$slot" }
            val steps = parts[2].split(";").mapNotNull { entry ->
                if (entry.isBlank()) return@mapNotNull null
                val nums = entry.split(",")
                if (nums.size != 3) return@mapNotNull null
                val btn = nums[0].toIntOrNull() ?: return@mapNotNull null
                val dpad = nums[1].toIntOrNull() ?: return@mapNotNull null
                val delay = nums[2].toLongOrNull()?.coerceIn(0L, MAX_DURATION_MS) ?: return@mapNotNull null
                MacroStep(btn, dpad, delay)
            }.take(MAX_STEPS)
            return GamepadMacro(slot, name, steps)
        }
    }
}

/**
 * Decoded rumble command sent by `/pc-server/gamepad_server.py` (`<2sBBB`: "RB", ver=1, large, small).
 */
data class RumbleEvent(
    val largeMotor: Int,
    val smallMotor: Int,
)

object RumbleProtocol {
    const val MAGIC_0: Byte = 'R'.code.toByte()
    const val MAGIC_1: Byte = 'B'.code.toByte()
    const val VERSION: Byte = 1
    const val PACKET_SIZE_BYTES: Int = 5

    fun encode(largeMotor: Int, smallMotor: Int): ByteArray = byteArrayOf(
        MAGIC_0,
        MAGIC_1,
        VERSION,
        largeMotor.coerceIn(0, 255).toByte(),
        smallMotor.coerceIn(0, 255).toByte(),
    )

    fun decode(data: ByteArray, length: Int = data.size): RumbleEvent? {
        if (length != PACKET_SIZE_BYTES || data.size < PACKET_SIZE_BYTES) return null
        if (data[0] != MAGIC_0 || data[1] != MAGIC_1 || data[2] != VERSION) return null
        return RumbleEvent(
            largeMotor = data[3].toInt() and 0xFF,
            smallMotor = data[4].toInt() and 0xFF,
        )
    }
}
