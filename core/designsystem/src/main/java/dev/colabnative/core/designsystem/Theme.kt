package dev.colabnative.core.designsystem

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val ColabBlue = Color(0xFF1A73E8)
private val ColabBlueDark = Color(0xFF8AB4F8)
private val ColabYellow = Color(0xFFF9AB00)
private val ColabGreen = Color(0xFF188038)
private val ColabRed = Color(0xFFD93025)

private val LightScheme = lightColorScheme(
    primary = ColabBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3E3FD),
    onPrimaryContainer = Color(0xFF041E49),
    secondary = Color(0xFF5F6368),
    secondaryContainer = Color(0xFFE8EAED),
    onSecondaryContainer = Color(0xFF202124),
    tertiary = ColabYellow,
    error = ColabRed,
    background = Color(0xFFF8F9FA),
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F3F4),
    onSurfaceVariant = Color(0xFF5F6368),
)

private val DarkScheme = darkColorScheme(
    primary = ColabBlueDark,
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF0842A0),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF9AA0A6),
    secondaryContainer = Color(0xFF3C4043),
    onSecondaryContainer = Color(0xFFE8EAED),
    tertiary = ColabYellow,
    error = Color(0xFFF28B82),
    background = Color(0xFF131314),
    surface = Color(0xFF1E1F20),
    surfaceVariant = Color(0xFF2A2B2D),
    onSurfaceVariant = Color(0xFF9AA0A6),
)

/** 语义色，供运行状态、错误、成功等场景使用。 */
object ColabColors {
    val Success = ColabGreen
    val Warning = ColabYellow
    val Danger = ColabRed
    val Info = ColabBlue
}

@Composable
fun ColabNativeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkScheme
        else -> LightScheme
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = ColabTypography,
        content = content,
    )
}
