package com.gamepad.hid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepad.hid.ui.theme.OledColors

/**
 * Non-blocking OLED diagnostic dialog shown if `filesDir/last_crash.txt` was recorded
 * by [com.gamepad.hid.CrashReporter] during a previous crash.
 */
@Composable
fun CrashReportDialog(
    stackTrace: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OledColors.SurfaceElevated,
        titleContentColor = OledColors.White,
        textContentColor = OledColors.TextSecondary,
        title = {
            Text(
                text = "Previous Crash Captured",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = OledColors.StatusError,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(OledColors.Black)
                    .border(1.dp, OledColors.OutlineSubtle, RoundedCornerShape(8.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
            ) {
                Text(
                    text = stackTrace,
                    color = OledColors.White,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 13.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    try {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("HID Gamepad Crash Log", stackTrace))
                        Toast.makeText(context, "Crash log copied", Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {
                    }
                },
            ) {
                Text("Copy Error", color = OledColors.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Dismiss", color = OledColors.TextSecondary)
            }
        },
    )
}
