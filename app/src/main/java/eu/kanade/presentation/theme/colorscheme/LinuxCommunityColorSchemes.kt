package eu.kanade.presentation.theme.colorscheme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/**
 * Curated Linux community color schemes (Catppuccin Latte/Frappé/Macchiato/Mocha,
 * Dracula, Gruvbox Dark/Light, Rosé Pine, Everforest, Kanagawa, Solarized Dark/Light).
 * Built with a parameterized helper so surface elevation and WCAG contrast stay consistent.
 */
private class CommunityPaletteColorScheme(
    private val darkBg: Color,
    private val darkSurfaceLow: Color,
    private val darkSurfaceHigh: Color,
    private val darkFg: Color,
    private val darkPrimary: Color,
    private val darkSecondary: Color,
    private val darkTertiary: Color,
    private val lightBg: Color,
    private val lightSurfaceLow: Color,
    private val lightSurfaceHigh: Color,
    private val lightFg: Color,
    private val lightPrimary: Color,
    private val lightSecondary: Color,
    private val lightTertiary: Color,
) : BaseColorScheme() {

    private fun contrastOn(bg: Color, darkChoice: Color, lightChoice: Color): Color {
        return if (bg.luminance() > 0.42f) darkChoice else lightChoice
    }

    override val darkScheme: ColorScheme = darkColorScheme(
        primary = darkPrimary,
        onPrimary = contrastOn(darkPrimary, darkBg, Color.White),
        primaryContainer = darkPrimary.copy(alpha = 0.24f).compositeOver(darkSurfaceHigh),
        onPrimaryContainer = darkPrimary,
        secondary = darkSecondary,
        onSecondary = contrastOn(darkSecondary, darkBg, Color.White),
        secondaryContainer = darkSurfaceHigh,
        onSecondaryContainer = darkPrimary,
        tertiary = darkTertiary,
        onTertiary = contrastOn(darkTertiary, darkBg, Color.White),
        tertiaryContainer = darkSurfaceLow,
        onTertiaryContainer = darkFg,
        error = Color(0xFFF38BA8),
        onError = Color(0xFF11111B),
        errorContainer = Color(0xFF68001C),
        onErrorContainer = Color(0xFFFFD9E2),
        background = darkBg,
        onBackground = darkFg,
        surface = darkBg,
        onSurface = darkFg,
        surfaceVariant = darkSurfaceLow,
        onSurfaceVariant = darkFg.copy(alpha = 0.85f),
        outline = darkPrimary.copy(alpha = 0.7f),
        outlineVariant = darkSurfaceHigh,
        scrim = Color.Black,
        inverseSurface = lightBg,
        inverseOnSurface = lightFg,
        inversePrimary = lightPrimary,
        surfaceDim = darkBg,
        surfaceBright = darkSurfaceHigh,
        surfaceContainerLowest = darkBg,
        surfaceContainerLow = darkSurfaceLow,
        surfaceContainer = darkSurfaceLow,
        surfaceContainerHigh = darkSurfaceHigh,
        surfaceContainerHighest = darkSurfaceHigh.copy(alpha = 0.85f).compositeOver(darkFg.copy(alpha = 0.08f)),
    )

    override val lightScheme: ColorScheme = lightColorScheme(
        primary = lightPrimary,
        onPrimary = contrastOn(lightPrimary, lightFg, Color.White),
        primaryContainer = lightPrimary.copy(alpha = 0.16f).compositeOver(lightSurfaceLow),
        onPrimaryContainer = lightPrimary,
        secondary = lightSecondary,
        onSecondary = contrastOn(lightSecondary, lightFg, Color.White),
        secondaryContainer = lightSurfaceHigh,
        onSecondaryContainer = lightPrimary,
        tertiary = lightTertiary,
        onTertiary = contrastOn(lightTertiary, lightFg, Color.White),
        tertiaryContainer = lightSurfaceLow,
        onTertiaryContainer = lightFg,
        error = Color(0xFFD20F39),
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = lightBg,
        onBackground = lightFg,
        surface = lightBg,
        onSurface = lightFg,
        surfaceVariant = lightSurfaceLow,
        onSurfaceVariant = lightFg.copy(alpha = 0.82f),
        outline = lightPrimary.copy(alpha = 0.7f),
        outlineVariant = lightSurfaceHigh,
        scrim = Color.Black,
        inverseSurface = darkBg,
        inverseOnSurface = darkFg,
        inversePrimary = darkPrimary,
        surfaceDim = lightSurfaceHigh,
        surfaceBright = lightBg,
        surfaceContainerLowest = lightBg,
        surfaceContainerLow = lightSurfaceLow,
        surfaceContainer = lightSurfaceLow,
        surfaceContainerHigh = lightSurfaceHigh,
        surfaceContainerHighest = lightSurfaceHigh.copy(alpha = 0.9f).compositeOver(lightFg.copy(alpha = 0.06f)),
    )
}

internal val CatppuccinLatteColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF181825), darkSurfaceLow = Color(0xFF1E1E2E), darkSurfaceHigh = Color(0xFF313244),
    darkFg = Color(0xFFCDD6F4), darkPrimary = Color(0xFF8839EF), darkSecondary = Color(0xFF7287FD), darkTertiary = Color(0xFF40A02B),
    lightBg = Color(0xFFEFF1F5), lightSurfaceLow = Color(0xFFE6E9EF), lightSurfaceHigh = Color(0xFFCCD0DA),
    lightFg = Color(0xFF4C4F69), lightPrimary = Color(0xFF8839EF), lightSecondary = Color(0xFF1E66F5), lightTertiary = Color(0xFF40A02B),
)

internal val CatppuccinFrappeColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF292C3C), darkSurfaceLow = Color(0xFF303446), darkSurfaceHigh = Color(0xFF414559),
    darkFg = Color(0xFFC6D0F5), darkPrimary = Color(0xFFCA9EE6), darkSecondary = Color(0xFF8CAAEE), darkTertiary = Color(0xFFA6D189),
    lightBg = Color(0xFFEFF1F5), lightSurfaceLow = Color(0xFFE6E9EF), lightSurfaceHigh = Color(0xFFCCD0DA),
    lightFg = Color(0xFF4C4F69), lightPrimary = Color(0xFF8839EF), lightSecondary = Color(0xFF7287FD), lightTertiary = Color(0xFF40A02B),
)

internal val CatppuccinMacchiatoColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF1E2030), darkSurfaceLow = Color(0xFF24273A), darkSurfaceHigh = Color(0xFF363A4F),
    darkFg = Color(0xFFCAD3F5), darkPrimary = Color(0xFFC6A0F6), darkSecondary = Color(0xFF8AADF4), darkTertiary = Color(0xFFA6DA95),
    lightBg = Color(0xFFEFF1F5), lightSurfaceLow = Color(0xFFE6E9EF), lightSurfaceHigh = Color(0xFFCCD0DA),
    lightFg = Color(0xFF4C4F69), lightPrimary = Color(0xFF8839EF), lightSecondary = Color(0xFF1E66F5), lightTertiary = Color(0xFF40A02B),
)

internal val CatppuccinMochaColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF181825), darkSurfaceLow = Color(0xFF1E1E2E), darkSurfaceHigh = Color(0xFF313244),
    darkFg = Color(0xFFCDD6F4), darkPrimary = Color(0xFFCBA6F7), darkSecondary = Color(0xFF89B4FA), darkTertiary = Color(0xFFA6E3A1),
    lightBg = Color(0xFFEFF1F5), lightSurfaceLow = Color(0xFFE6E9EF), lightSurfaceHigh = Color(0xFFCCD0DA),
    lightFg = Color(0xFF4C4F69), lightPrimary = Color(0xFF8839EF), lightSecondary = Color(0xFF1E66F5), lightTertiary = Color(0xFF40A02B),
)

internal val DraculaColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF21222C), darkSurfaceLow = Color(0xFF282A36), darkSurfaceHigh = Color(0xFF44475A),
    darkFg = Color(0xFFF8F8F2), darkPrimary = Color(0xFFBD93F9), darkSecondary = Color(0xFFFF79C6), darkTertiary = Color(0xFF50FA7B),
    lightBg = Color(0xFFF8F8F2), lightSurfaceLow = Color(0xFFEDEDFA), lightSurfaceHigh = Color(0xFFDCD8EE),
    lightFg = Color(0xFF282A36), lightPrimary = Color(0xFF7B4DFF), lightSecondary = Color(0xFFD63384), lightTertiary = Color(0xFF1B9E4B),
)

internal val GruvboxDarkColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF1D2021), darkSurfaceLow = Color(0xFF282828), darkSurfaceHigh = Color(0xFF3C3836),
    darkFg = Color(0xFFEBDBB2), darkPrimary = Color(0xFFFE8019), darkSecondary = Color(0xFFFABD2F), darkTertiary = Color(0xFFB8BB26),
    lightBg = Color(0xFFFBF1C7), lightSurfaceLow = Color(0xFFF2E5BC), lightSurfaceHigh = Color(0xFFD5C4A1),
    lightFg = Color(0xFF3C3836), lightPrimary = Color(0xFFD65D0E), lightSecondary = Color(0xFFB57614), lightTertiary = Color(0xFF79740E),
)

internal val GruvboxLightColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF282828), darkSurfaceLow = Color(0xFF32302F), darkSurfaceHigh = Color(0xFF504945),
    darkFg = Color(0xFFEBDBB2), darkPrimary = Color(0xFFD65D0E), darkSecondary = Color(0xFFD79921), darkTertiary = Color(0xFF98971A),
    lightBg = Color(0xFFFBF1C7), lightSurfaceLow = Color(0xFFF2E5BC), lightSurfaceHigh = Color(0xFFEBDBB2),
    lightFg = Color(0xFF282828), lightPrimary = Color(0xFFAF3A03), lightSecondary = Color(0xFFB57614), lightTertiary = Color(0xFF79740E),
)

internal val RosePineColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF191724), darkSurfaceLow = Color(0xFF1F1D2E), darkSurfaceHigh = Color(0xFF26233A),
    darkFg = Color(0xFFE0DEF4), darkPrimary = Color(0xFFC4A7E7), darkSecondary = Color(0xFFEBBCBA), darkTertiary = Color(0xFF9CCFD8),
    lightBg = Color(0xFFFAF4ED), lightSurfaceLow = Color(0xFFFFFAF3), lightSurfaceHigh = Color(0xFFF2E9E1),
    lightFg = Color(0xFF575279), lightPrimary = Color(0xFF907AA9), lightSecondary = Color(0xFFD7827E), lightTertiary = Color(0xFF56949F),
)

internal val EverforestColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF232A2E), darkSurfaceLow = Color(0xFF2D353B), darkSurfaceHigh = Color(0xFF3D484D),
    darkFg = Color(0xFFD3C6AA), darkPrimary = Color(0xFFA7C080), darkSecondary = Color(0xFF83C092), darkTertiary = Color(0xFFDBBC7F),
    lightBg = Color(0xFFFDF6E3), lightSurfaceLow = Color(0xFFF4F0D9), lightSurfaceHigh = Color(0xFFE6E2CC),
    lightFg = Color(0xFF5C6A72), lightPrimary = Color(0xFF8DA101), lightSecondary = Color(0xFF35A77C), lightTertiary = Color(0xFFDFA000),
)

internal val KanagawaColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF16161D), darkSurfaceLow = Color(0xFF1F1F28), darkSurfaceHigh = Color(0xFF2A2A37),
    darkFg = Color(0xFFDCD7BA), darkPrimary = Color(0xFF7E9CD8), darkSecondary = Color(0xFF957FB8), darkTertiary = Color(0xFF98BB6C),
    lightBg = Color(0xFFF2ECBC), lightSurfaceLow = Color(0xFFE7DBA0), lightSurfaceHigh = Color(0xFFD5CEA3),
    lightFg = Color(0xFF545464), lightPrimary = Color(0xFF4D699B), lightSecondary = Color(0xFF624C83), lightTertiary = Color(0xFF6F894E),
)

internal val SolarizedDarkColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF002B36), darkSurfaceLow = Color(0xFF073642), darkSurfaceHigh = Color(0xFF0B4654),
    darkFg = Color(0xFF93A1A1), darkPrimary = Color(0xFF268BD2), darkSecondary = Color(0xFF2AA198), darkTertiary = Color(0xFF859900),
    lightBg = Color(0xFFFDF6E3), lightSurfaceLow = Color(0xFFEEE8D5), lightSurfaceHigh = Color(0xFFE0D9C5),
    lightFg = Color(0xFF586E75), lightPrimary = Color(0xFF268BD2), lightSecondary = Color(0xFF2AA198), lightTertiary = Color(0xFF859900),
)

internal val SolarizedLightColorScheme: BaseColorScheme = CommunityPaletteColorScheme(
    darkBg = Color(0xFF002B36), darkSurfaceLow = Color(0xFF073642), darkSurfaceHigh = Color(0xFF0B4654),
    darkFg = Color(0xFF93A1A1), darkPrimary = Color(0xFF268BD2), darkSecondary = Color(0xFF2AA198), darkTertiary = Color(0xFF859900),
    lightBg = Color(0xFFFDF6E3), lightSurfaceLow = Color(0xFFEEE8D5), lightSurfaceHigh = Color(0xFFE0D9C5),
    lightFg = Color(0xFF073642), lightPrimary = Color(0xFF268BD2), lightSecondary = Color(0xFF2AA198), lightTertiary = Color(0xFF859900),
)
