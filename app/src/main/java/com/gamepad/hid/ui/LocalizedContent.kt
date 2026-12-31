package com.gamepad.hid.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.gamepad.hid.hid.AppLanguage
import java.util.Locale

private val LocalAppResources = staticCompositionLocalOf<Resources?> { null }

/**
 * Resolves localized [Resources] for the selected [AppLanguage] without EVER replacing
 * `LocalContext.current` with a detached `ConfigurationContext` or calling `Activity.recreate()`.
 *
 * Keeping `LocalContext.current` as the real `MainActivity` prevents Activity/IME/Compose crashes
 * across Android 9–15 and OEM builds while still enabling instant Arabic RTL / English LTR switching.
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

    val (localizedResources, layoutDir) = remember(language, baseConfig) {
        resolveLocalizedResources(baseContext, baseConfig, language)
    }

    CompositionLocalProvider(
        LocalAppResources provides localizedResources,
        LocalLayoutDirection provides layoutDir,
    ) {
        content()
    }
}

@Composable
fun appStr(@StringRes id: Int): String {
    val res = LocalAppResources.current
    val fallback = LocalContext.current.resources
    return try {
        (res ?: fallback).getString(id)
    } catch (_: Throwable) {
        try {
            fallback.getString(id)
        } catch (_: Throwable) {
            ""
        }
    }
}

@Composable
fun appStr(@StringRes id: Int, vararg formatArgs: Any): String {
    val res = LocalAppResources.current
    val fallback = LocalContext.current.resources
    return try {
        (res ?: fallback).getString(id, *formatArgs)
    } catch (_: Throwable) {
        try {
            fallback.getString(id, *formatArgs)
        } catch (_: Throwable) {
            try {
                fallback.getString(id)
            } catch (_: Throwable) {
                ""
            }
        }
    }
}

fun Context.localizedStr(language: AppLanguage, @StringRes id: Int, vararg formatArgs: Any): String {
    return try {
        val (res, _) = resolveLocalizedResources(this, resources.configuration, language)
        if (formatArgs.isEmpty()) res.getString(id) else res.getString(id, *formatArgs)
    } catch (_: Throwable) {
        try {
            if (formatArgs.isEmpty()) getString(id) else getString(id, *formatArgs)
        } catch (_: Throwable) {
            ""
        }
    }
}

private fun resolveLocalizedResources(
    baseContext: Context,
    baseConfig: Configuration,
    language: AppLanguage,
): Pair<Resources, LayoutDirection> {
    val targetLocale = try {
        when (language) {
            AppLanguage.SYSTEM -> {
                val sysLocales = Resources.getSystem().configuration.locales
                if (!sysLocales.isEmpty) sysLocales[0] else Locale.ENGLISH
            }
            AppLanguage.ARABIC -> Locale("ar")
            AppLanguage.ENGLISH -> Locale("en")
        }
    } catch (_: Throwable) {
        Locale.ENGLISH
    }

    val isRtl = try {
        targetLocale.language.equals("ar", ignoreCase = true)
    } catch (_: Throwable) {
        false
    }
    val dir = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    if (language == AppLanguage.SYSTEM) {
        val sysDir = try {
            if (baseConfig.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                LayoutDirection.Rtl
            } else {
                dir
            }
        } catch (_: Throwable) {
            dir
        }
        return baseContext.resources to sysDir
    }

    val localizedRes = try {
        val config = Configuration(baseConfig).apply {
            setLocale(targetLocale)
            setLayoutDirection(targetLocale)
        }
        baseContext.createConfigurationContext(config).resources ?: baseContext.resources
    } catch (_: Throwable) {
        baseContext.resources
    }
    return localizedRes to dir
}
