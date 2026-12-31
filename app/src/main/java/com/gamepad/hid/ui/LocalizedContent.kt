package com.gamepad.hid.ui

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.gamepad.hid.hid.AppLanguage
import java.util.Locale

/**
 * Provides runtime in-app locale (System / Arabic / English) and matching LTR/RTL layout direction
 * without recreating the Activity or dropping an active Bluetooth HID session.
 *
 * NOTE: The physical Gamepad control surface MUST wrap itself with
 * `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr)` so Arabic RTL
 * never mirrors or scrambles gameplay buttons unless the user explicitly turns on Mirror Layout.
 */
@Composable
fun ProvideAppLocale(
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val baseContext = LocalContext.current
    val baseConfig = LocalConfiguration.current

    val (localizedContext, localizedConfig, layoutDir) = remember(language, baseConfig) {
        val systemLocale = Resources.getSystem().configuration.locales.let { list ->
            if (!list.isEmpty) list[0] else Locale.ENGLISH
        }
        val targetLocale = when (language) {
            AppLanguage.SYSTEM -> systemLocale
            AppLanguage.ARABIC -> Locale("ar")
            AppLanguage.ENGLISH -> Locale("en")
        }
        val config = Configuration(baseConfig).apply {
            setLocale(targetLocale)
            setLayoutDirection(targetLocale)
        }
        val ctx = baseContext.createConfigurationContext(config)
        val dir = if (targetLocale.language.equals("ar", ignoreCase = true) ||
            config.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        ) {
            LayoutDirection.Rtl
        } else {
            LayoutDirection.Ltr
        }
        Triple(ctx, config, dir)
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDir,
    ) {
        content()
    }
}
