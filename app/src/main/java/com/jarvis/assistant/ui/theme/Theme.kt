package com.jarvis.assistant.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.jarvis.assistant.domain.model.AccentColorOption
import com.jarvis.assistant.domain.model.ChatBubbleStyle
import com.jarvis.assistant.domain.model.FontSizeOption
import com.jarvis.assistant.domain.model.ThemeMode

@Immutable
data class JarvisExtendedColors(
    val canvasBackground: Color,
    val deepSpace: Color,
    val neonCyan: Color,
    val electricBlue: Color,
    val userBubble: Color,
    val assistantBubble: Color,
    val borderSubtle: Color,
    val borderCyan: Color,
    val warningAmber: Color,
    val successGreen: Color,
    val isDark: Boolean,
    val animationsEnabled: Boolean,
    val glowEffectsEnabled: Boolean,
    val compactMode: Boolean,
    val bubbleStyle: ChatBubbleStyle
)

val LocalJarvisColors = staticCompositionLocalOf {
    JarvisExtendedColors(
        canvasBackground = JarvisObsidianBlack,
        deepSpace = JarvisDeepSpace,
        neonCyan = JarvisNeonCyan,
        electricBlue = JarvisElectricBlue,
        userBubble = JarvisUserBubble,
        assistantBubble = JarvisAssistantBubble,
        borderSubtle = JarvisBorderSubtle,
        borderCyan = JarvisBorderCyan,
        warningAmber = JarvisAmber,
        successGreen = JarvisSuccessGreen,
        isDark = true,
        animationsEnabled = true,
        glowEffectsEnabled = true,
        compactMode = false,
        bubbleStyle = ChatBubbleStyle.HUD_OUTLINED
    )
}

private fun resolveAccentColors(option: AccentColorOption): Pair<Color, Color> = when (option) {
    AccentColorOption.CYAN -> Color(0xFF00F0FF) to Color(0xFF2979FF)
    AccentColorOption.BLUE -> Color(0xFF3B82F6) to Color(0xFF00D4FF)
    AccentColorOption.PURPLE -> Color(0xFFB388FF) to Color(0xFF651FFF)
    AccentColorOption.GREEN -> Color(0xFF00E676) to Color(0xFF00BFA5)
    AccentColorOption.RED -> Color(0xFFFF5252) to Color(0xFFFF8A65)
}

@Composable
fun JarvisTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentColor: AccentColorOption = AccentColorOption.CYAN,
    fontSizeOption: FontSizeOption = FontSizeOption.MEDIUM,
    bubbleStyle: ChatBubbleStyle = ChatBubbleStyle.HUD_OUTLINED,
    animationsEnabled: Boolean = true,
    glowEffectsEnabled: Boolean = true,
    compactMode: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTOMATIC -> systemDark
    }
    val isAmoled = themeMode == ThemeMode.AMOLED_BLACK

    val (primaryAccent, secondaryAccent) = resolveAccentColors(accentColor)

    val colorScheme = if (useDark) {
        val bg = if (isAmoled) Color.Black else JarvisObsidianBlack
        val surface = if (isAmoled) Color(0xFF080C12) else JarvisSurfaceDark
        val surfaceVariant = if (isAmoled) Color(0xFF101722) else JarvisSurfaceElevated
        darkColorScheme(
            primary = primaryAccent,
            onPrimary = JarvisObsidianBlack,
            primaryContainer = primaryAccent.copy(alpha = 0.18f),
            onPrimaryContainer = primaryAccent,
            secondary = secondaryAccent,
            onSecondary = JarvisTextPrimary,
            secondaryContainer = surfaceVariant,
            onSecondaryContainer = JarvisTextPrimary,
            tertiary = JarvisTealGlow,
            onTertiary = JarvisObsidianBlack,
            background = bg,
            onBackground = JarvisTextPrimary,
            surface = surface,
            onSurface = JarvisTextPrimary,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = JarvisTextSecondary,
            outline = JarvisBorderSubtle,
            outlineVariant = primaryAccent.copy(alpha = 0.4f),
            error = JarvisErrorRed,
            onError = JarvisObsidianBlack,
            errorContainer = JarvisErrorSurface,
            onErrorContainer = JarvisTextPrimary
        )
    } else {
        val lightAccent = when (accentColor) {
            AccentColorOption.CYAN -> Color(0xFF007791)
            AccentColorOption.BLUE -> Color(0xFF1D4ED8)
            AccentColorOption.PURPLE -> Color(0xFF6D28D9)
            AccentColorOption.GREEN -> Color(0xFF047857)
            AccentColorOption.RED -> Color(0xFFDC2626)
        }
        lightColorScheme(
            primary = lightAccent,
            onPrimary = Color.White,
            primaryContainer = lightAccent.copy(alpha = 0.14f),
            onPrimaryContainer = lightAccent,
            secondary = secondaryAccent,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFE6EEF8),
            onSecondaryContainer = Color(0xFF0F172A),
            background = Color(0xFFF3F7FC),
            onBackground = Color(0xFF0B1320),
            surface = Color.White,
            onSurface = Color(0xFF0B1320),
            surfaceVariant = Color(0xFFE8F0FA),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFCBD5E1),
            outlineVariant = lightAccent.copy(alpha = 0.45f),
            error = Color(0xFFB91C1C),
            onError = Color.White,
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF7F1D1D)
        )
    }

    val extendedColors = JarvisExtendedColors(
        canvasBackground = colorScheme.background,
        deepSpace = if (useDark) {
            if (isAmoled) Color.Black else JarvisDeepSpace
        } else {
            Color(0xFFEAF1FA)
        },
        neonCyan = colorScheme.primary,
        electricBlue = secondaryAccent,
        userBubble = if (useDark) {
            colorScheme.primary.copy(alpha = 0.16f)
        } else {
            colorScheme.primary.copy(alpha = 0.12f)
        },
        assistantBubble = if (useDark) {
            if (isAmoled) Color(0xFF090E16) else JarvisAssistantBubble
        } else {
            Color.White
        },
        borderSubtle = colorScheme.outline,
        borderCyan = colorScheme.primary.copy(alpha = 0.45f),
        warningAmber = JarvisAmber,
        successGreen = JarvisSuccessGreen,
        isDark = useDark,
        animationsEnabled = animationsEnabled,
        glowEffectsEnabled = glowEffectsEnabled,
        compactMode = compactMode,
        bubbleStyle = bubbleStyle
    )

    CompositionLocalProvider(LocalJarvisColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = createJarvisTypography(fontSizeOption.scale),
            shapes = JarvisShapes,
            content = content
        )
    }
}

object JarvisPalette {
    val colors: JarvisExtendedColors
        @Composable
        get() = LocalJarvisColors.current
}
