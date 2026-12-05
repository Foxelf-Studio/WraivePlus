package moye.wear.wraive.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography
import androidx.wear.compose.material3.dynamicColorScheme
import moye.wear.wraive.ui.LocalUiLocaleTag
import moye.wear.wraive.ui.components.LocalHapticsEnabled

val LocalScreenRound = staticCompositionLocalOf { true }

private val BrandPrimary = Color(0xFFEEF3FF)
private val BrandPrimaryDim = Color(0xFFC9D3EA)
private val BrandPrimaryContainer = Color(0xFF2A3550)
private val BrandOnPrimaryContainer = Color(0xFFEEF3FF)
private val BrandSecondary = Color(0xFFC9D3E8)
private val BrandSecondaryDim = Color(0xFF9FAAC4)
private val BrandSecondaryContainer = Color(0xFF2C364E)
private val BrandOnSecondaryContainer = Color(0xFFE3E9F8)
private val BrandTertiary = Color(0xFFA8D4FF)
private val BrandTertiaryDim = Color(0xFF7FB6E6)
private val BrandTertiaryContainer = Color(0xFF17405C)
private val BrandOnTertiaryContainer = Color(0xFFD6ECFF)

/*
 * Light palette: DeepSeek's paper-and-ink language. Warm neutral paper instead
 * of the old blue-tinted wash, pure white cards, near-black body ink and a
 * single brand blue reserved for actions and selection.
 *
 * Every text pair below clears WCAG 2.1 AA (4.5:1) and every interactive
 * outline clears 3:1 against its own surface.
 */
private val Paper = Color(0xFFF5F5F5)
private val PaperRaised = Color(0xFFFFFFFF)
private val PaperMuted = Color(0xFFF0F0F2)
private val Ink = Color(0xFF17181C)
private val InkMuted = Color(0xFF5A5D66)
private val Hairline = Color(0xFFE4E4E8)
private val StrongOutline = Color(0xFF8A8C94)
private val AccentBlue = Color(0xFF3F5CE6)
private val AccentBlueDim = Color(0xFF5B78F2)
private val AccentBlueContainer = Color(0xFFE8EDFF)
private val OnAccentBlueContainer = Color(0xFF1B2A66)
private val AccentTeal = Color(0xFF0E6B85)
private val AccentTealDim = Color(0xFF3B8AA3)
private val AccentTealContainer = Color(0xFFDDF1F8)
private val OnAccentTealContainer = Color(0xFF002B39)

private val brandScheme = ColorScheme(
    primary = BrandPrimary,
    primaryDim = BrandPrimaryDim,
    onPrimary = Color(0xFF10182B),
    primaryContainer = BrandPrimaryContainer,
    onPrimaryContainer = BrandOnPrimaryContainer,
    secondary = BrandSecondary,
    secondaryDim = BrandSecondaryDim,
    onSecondary = Color(0xFF1A2338),
    secondaryContainer = BrandSecondaryContainer,
    onSecondaryContainer = BrandOnSecondaryContainer,
    tertiary = BrandTertiary,
    tertiaryDim = BrandTertiaryDim,
    onTertiary = Color(0xFF002B45),
    tertiaryContainer = BrandTertiaryContainer,
    onTertiaryContainer = BrandOnTertiaryContainer,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color.Black,
    onBackground = Color(0xFFE6E9F2),
    onSurface = Color(0xFFE6E9F2),
    onSurfaceVariant = Color(0xFFC3C8D8),
    outline = Color(0xFF8D94A8),
    outlineVariant = Color(0xFF454B5E),
    surfaceContainerLow = Color(0xFF151922),
    surfaceContainer = Color(0xFF1B1F29),
    surfaceContainerHigh = Color(0xFF252A36)
)


private val brandLightScheme = ColorScheme(
    primary = AccentBlue,
    primaryDim = AccentBlueDim,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = AccentBlueContainer,
    onPrimaryContainer = OnAccentBlueContainer,
    secondary = Color(0xFF52555E),
    secondaryDim = Color(0xFF6E727C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECECEF),
    onSecondaryContainer = Color(0xFF1E1F24),
    tertiary = AccentTeal,
    tertiaryDim = AccentTealDim,
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = AccentTealContainer,
    onTertiaryContainer = OnAccentTealContainer,
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE7E5),
    onErrorContainer = Color(0xFF410E0B),
    background = Paper,
    onBackground = Ink,
    onSurface = Ink,
    onSurfaceVariant = InkMuted,
    outline = StrongOutline,
    outlineVariant = Hairline,
    surfaceContainerLow = PaperRaised,
    surfaceContainer = PaperRaised,
    surfaceContainerHigh = PaperMuted
)

/** True when the active palette is a light one. */
val ColorScheme.isLightScheme: Boolean
    get() = background.luminance() > 0.5f

/**
 * Link colour separate from [ColorScheme.primary]: in the dark palette primary
 * is near-white, which made links indistinguishable from body text. Light mode
 * keeps the brand blue; dark mode uses the pale blue tertiary accent.
 */
val ColorScheme.linkColor: Color
    get() = if (isLightScheme) primary else tertiary

/**
 * Keeps the brand accent (#416FFF) stable while letting dynamic color tint the dark surfaces.
 */
private fun ColorScheme.withBrandAccents(): ColorScheme = copy(
    primary = BrandPrimary,
    primaryDim = BrandPrimaryDim,
    onPrimary = Color(0xFF10182B),
    primaryContainer = BrandPrimaryContainer,
    onPrimaryContainer = BrandOnPrimaryContainer,
    secondary = BrandSecondary,
    secondaryDim = BrandSecondaryDim,
    onSecondary = Color(0xFF1A2338),
    secondaryContainer = BrandSecondaryContainer,
    onSecondaryContainer = BrandOnSecondaryContainer,
    tertiary = BrandTertiary,
    tertiaryDim = BrandTertiaryDim,
    onTertiary = Color(0xFF002B45),
    tertiaryContainer = BrandTertiaryContainer,
    onTertiaryContainer = BrandOnTertiaryContainer
)

@Composable
fun WraiveTheme(
    dynamicColor: Boolean = true,
    customFontPath: String = "",
    localeTag: String = "system",
    themeMode: String = "system",
    displayScale: Float = 1f,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }
    // Dynamic color already follows the system mode, so only use it when the
    // requested mode matches the system. Light mode always uses the fixed
    // palette: system pastels tint the paper and break the ink/paper contrast.
    val scheme = if (dark) {
        val dynamic = if (dynamicColor && systemDark) {
            dynamicColorScheme(LocalContext.current)?.withBrandAccents()
        } else {
            null
        }
        dynamic ?: brandScheme
    } else {
        brandLightScheme
    }
    val fontFamily = androidx.compose.runtime.remember(customFontPath) {
        customFontPath.takeIf(String::isNotBlank)?.let { path ->
            runCatching { FontFamily(Typeface.createFromFile(path)) }.getOrNull()
        } ?: FontFamily.Default
    }
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, displayScale) {
        Density(
            density = baseDensity.density * displayScale.coerceIn(0.75f, 1.5f),
            fontScale = baseDensity.fontScale
        )
    }
    // The manifest window background is black; repaint it with the active
    // palette so light mode does not flash black on launch or transitions.
    val view = LocalView.current
    SideEffect {
        view.context.findActivity()?.window?.decorView
            ?.setBackgroundColor(scheme.background.toArgb())
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalScreenRound provides LocalConfiguration.current.isScreenRound,
        LocalUiLocaleTag provides localeTag,
        LocalHapticsEnabled provides hapticsEnabled
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(defaultFontFamily = fontFamily),
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
