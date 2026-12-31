package com.gamepad.hid.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.hid.PresenterKeys
import com.gamepad.hid.ui.theme.OledColors
import kotlinx.coroutines.delay

enum class PresenterTimerMode(val label: String) {
    COUNTDOWN("Countdown"),
    ELAPSED("Stopwatch"),
}

private val PRESET_MINUTES = listOf(5, 10, 15, 30)

fun formatPresenterSeconds(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "%02d:%02d".format(mins, secs)
}

/**
 * 5th Mode — Portrait One-Handed OLED Presenter controller:
 * - Built-in Countdown / Elapsed timer with preset durations & subtle vibration alert
 * - 1-tap Air Mouse toggle reusing device Gyroscope as cursor pointer
 * - Huge blind-friendly Next Slide (Right Arrow) and Previous Slide (Left Arrow) controls
 * - Start Presentation (F5), Exit (Esc), and Black Screen toggle (B)
 */
@Composable
fun PresenterModeScreen(
    hapticsEnabled: Boolean,
    airMouseAvailable: Boolean,
    airMouseEnabled: Boolean,
    volumeKeysEnabled: Boolean,
    onToggleAirMouse: (Boolean) -> Unit,
    onSendPresenterKey: (label: String, keycode: Byte) -> Unit,
    onTimerAlert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current

    var timerMode by remember { mutableStateOf(PresenterTimerMode.COUNTDOWN) }
    var countdownPresetSec by remember { mutableIntStateOf(10 * 60) }
    var remainingOrElapsedSec by remember { mutableIntStateOf(10 * 60) }
    var timerRunning by remember { mutableStateOf(false) }
    var timerFinished by remember { mutableStateOf(false) }
    var blackScreenActive by remember { mutableStateOf(false) }

    LaunchedEffect(timerRunning, timerMode) {
        while (timerRunning) {
            delay(1000L)
            if (timerMode == PresenterTimerMode.COUNTDOWN) {
                if (remainingOrElapsedSec > 1) {
                    remainingOrElapsedSec--
                } else {
                    remainingOrElapsedSec = 0
                    timerRunning = false
                    timerFinished = true
                    onTimerAlert()
                }
            } else {
                remainingOrElapsedSec++
            }
        }
    }

    fun haptic() {
        if (hapticsEnabled) {
            view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    fun switchTimerMode(mode: PresenterTimerMode) {
        timerRunning = false
        timerFinished = false
        timerMode = mode
        remainingOrElapsedSec = if (mode == PresenterTimerMode.COUNTDOWN) countdownPresetSec else 0
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(OledColors.Black)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top card: Timer + Air Mouse pointer toggle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(OledColors.Surface)
                .border(
                    width = 1.dp,
                    color = if (timerFinished) OledColors.StatusError else OledColors.OutlineSubtle,
                    shape = RoundedCornerShape(18.dp),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PresenterTimerMode.entries.forEach { m ->
                        val selected = m == timerMode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) OledColors.FillPressed else OledColors.Black)
                                .border(
                                    1.dp,
                                    if (selected) OledColors.White else OledColors.OutlineSubtle,
                                    RoundedCornerShape(8.dp),
                                )
                                .clickable { switchTimerMode(m) }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (m == PresenterTimerMode.COUNTDOWN) R.string.presenter_countdown else R.string.presenter_stopwatch,
                                ),
                                color = if (selected) OledColors.White else OledColors.TextSecondary,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }

                // 1-tap Air Mouse cursor pointer toggle
                Row(
                    modifier = Modifier
                        .alpha(if (airMouseAvailable) 1f else 0.45f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (airMouseEnabled) OledColors.FillPressed else OledColors.Black)
                        .border(
                            1.dp,
                            if (airMouseEnabled) OledColors.StatusConnected else OledColors.Outline,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable(enabled = airMouseAvailable) {
                            haptic()
                            onToggleAirMouse(!airMouseEnabled)
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sensors,
                        contentDescription = stringResource(R.string.presenter_ptr),
                        tint = if (airMouseEnabled) OledColors.StatusConnected else OledColors.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(if (airMouseEnabled) R.string.presenter_ptr_on else R.string.presenter_ptr),
                        color = OledColors.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatPresenterSeconds(remainingOrElapsedSec),
                    color = if (timerFinished) OledColors.StatusError else OledColors.White,
                    fontSize = 34.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledColors.Black)
                            .border(1.dp, OledColors.Outline, RoundedCornerShape(12.dp))
                            .clickable {
                                haptic()
                                if (timerFinished) {
                                    timerFinished = false
                                    remainingOrElapsedSec = countdownPresetSec
                                }
                                timerRunning = !timerRunning
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (timerRunning) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (timerRunning) "Pause timer" else "Start timer",
                            tint = OledColors.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(OledColors.Black)
                            .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(12.dp))
                            .clickable {
                                haptic()
                                timerRunning = false
                                timerFinished = false
                                remainingOrElapsedSec = if (timerMode == PresenterTimerMode.COUNTDOWN) {
                                    countdownPresetSec
                                } else {
                                    0
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Reset timer",
                            tint = OledColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (timerMode == PresenterTimerMode.COUNTDOWN) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRESET_MINUTES.forEach { mins ->
                        val active = countdownPresetSec == mins * 60
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) OledColors.FillPressed else OledColors.Black)
                                .border(
                                    1.dp,
                                    if (active) OledColors.White else OledColors.OutlineSubtle,
                                    RoundedCornerShape(7.dp),
                                )
                                .clickable {
                                    countdownPresetSec = mins * 60
                                    timerRunning = false
                                    timerFinished = false
                                    remainingOrElapsedSec = countdownPresetSec
                                }
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "${mins}m",
                                color = if (active) OledColors.White else OledColors.TextSecondary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }

        // Huge one-handed Next Slide button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.35f)
                .clip(RoundedCornerShape(24.dp))
                .background(OledColors.Black)
                .border(1.5.dp, OledColors.Outline, RoundedCornerShape(24.dp))
                .clickable {
                    haptic()
                    onSendPresenterKey("Next Slide", PresenterKeys.NEXT_SLIDE)
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = "Next Slide",
                    tint = OledColors.White,
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = stringResource(R.string.presenter_next),
                    color = OledColors.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                )
                if (volumeKeysEnabled) {
                    Text(
                        text = "Vol +",
                        color = OledColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // Large Previous Slide button
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.85f)
                .clip(RoundedCornerShape(22.dp))
                .background(OledColors.Black)
                .border(1.5.dp, OledColors.Outline, RoundedCornerShape(22.dp))
                .clickable {
                    haptic()
                    onSendPresenterKey("Prev Slide", PresenterKeys.PREV_SLIDE)
                },
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.presenter_prev),
                    tint = OledColors.White,
                    modifier = Modifier.size(34.dp),
                )
                Column {
                    Text(
                        text = stringResource(R.string.presenter_prev),
                        color = OledColors.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp,
                    )
                    if (volumeKeysEnabled) {
                        Text(
                            text = "Vol −",
                            color = OledColors.TextSecondary,
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }

        // Bottom row: Start (F5), Exit (Esc), Black Screen (B)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PresenterUtilityButton(
                icon = Icons.Outlined.PlayArrow,
                label = stringResource(R.string.presenter_start),
                active = false,
                onClick = {
                    haptic()
                    onSendPresenterKey("Start Slideshow (F5)", PresenterKeys.START_PRESENTATION)
                },
                modifier = Modifier.weight(1f),
            )
            PresenterUtilityButton(
                icon = Icons.Outlined.Close,
                label = stringResource(R.string.presenter_exit),
                active = false,
                onClick = {
                    haptic()
                    blackScreenActive = false
                    onSendPresenterKey("Exit Slideshow (Esc)", PresenterKeys.EXIT_PRESENTATION)
                },
                modifier = Modifier.weight(1f),
            )
            PresenterUtilityButton(
                icon = Icons.Outlined.DarkMode,
                label = stringResource(R.string.presenter_black),
                active = blackScreenActive,
                onClick = {
                    haptic()
                    blackScreenActive = !blackScreenActive
                    onSendPresenterKey("Black Screen (B)", PresenterKeys.BLACK_SCREEN)
                },
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun PresenterUtilityButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) OledColors.FillPressed else OledColors.Black)
            .border(
                width = if (active) 2.dp else 1.5.dp,
                color = if (active) OledColors.White else OledColors.Outline,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = OledColors.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            color = OledColors.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
        )
    }
}
