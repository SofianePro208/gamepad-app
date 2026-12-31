package com.gamepad.hid.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.R
import com.gamepad.hid.ui.theme.OledColors
import kotlinx.coroutines.delay

/**
 * Pure-black OLED burn-in protection blackout overlay used in Remote, Mouse, and Presenter modes.
 * Keeps Bluetooth HID completely active while shifting a barely-visible wake cue periodically
 * so no pixel stays lit. A single tap wakes immediately without triggering controls underneath.
 */
@Composable
fun OledBurnInOverlay(
    visible: Boolean,
    onWake: () -> Unit,
) {
    // Cycle between subtle vertical/horizontal offsets every 20s to avoid static pixel wear.
    val positions = remember {
        listOf(
            0.0f to -0.18f,
            -0.18f to 0.10f,
            0.16f to 0.22f,
            -0.10f to -0.26f,
            0.14f to -0.04f,
        )
    }
    var posIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(visible) {
        while (visible) {
            delay(20_000L)
            posIdx = (posIdx + 1) % positions.size
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val (xFrac, yFrac) = positions[posIdx]
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(OledColors.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onWake,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .offset(x = maxWidth * xFrac, y = maxHeight * yFrac)
                    .alpha(0.24f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(OledColors.White),
                )
                Text(
                    text = stringResource(R.string.oled_tap_to_wake),
                    color = OledColors.White,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
