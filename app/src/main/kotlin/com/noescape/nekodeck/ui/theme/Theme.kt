/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package com.noescape.nekodeck.ui.theme

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.Base64
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.toHct
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.noescape.nekodeck.constants.AppFontPreference
import com.noescape.nekodeck.ui.component.NekoDeckContinuousShape
import kotlin.math.abs
import kotlin.math.min

val NekoDeckCream = Color(0xFFFFF4E0)
val NekoDeckSoftPink = Color(0xFFF4B6C2)
val NekoDeckDeepPink = Color(0xFFC9566F)
val NekoDeckContrastPink = Color(0xFF9E354D)
val NekoDeckTapeBrown = Color(0xFF7A5236)
val NekoDeckDarkBrown = Color(0xFF3B2A20)
val NekoDeckMutedTeal = Color(0xFF4E9A96)
val NekoDeckContrastTeal = Color(0xFF275E5B)

val DefaultThemeColor = NekoDeckDeepPink
val NekoDeckDefaultSeedPalette =
    ThemeSeedPalette(
        primary = NekoDeckSoftPink,
        secondary = NekoDeckTapeBrown,
        tertiary = NekoDeckMutedTeal,
        neutral = NekoDeckDarkBrown,
    )
val LocalArchiveTuneFontPreference = staticCompositionLocalOf { AppFontPreference.DEFAULT }
val LocalArchiveTuneFontFamily = staticCompositionLocalOf { AppFontFamily }

@Composable
fun rememberArchiveTuneLyricsFontFamily(): FontFamily {
    val fontPreference = LocalArchiveTuneFontPreference.current
    val fontFamily = LocalArchiveTuneFontFamily.current
    return remember(fontPreference, fontFamily) {
        if (fontPreference == AppFontPreference.DEFAULT) LyricsFontFamily else fontFamily
    }
}

data class ThemeSeedPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val neutral: Color,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ArchiveTuneTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    themeColor: Color = DefaultThemeColor,
    seedPalette: ThemeSeedPalette? = null,
    dynamicColor: Boolean = false,
    disableAnimations: Boolean = false,
    fontPreference: AppFontPreference = AppFontPreference.DEFAULT,
    customFontUri: String = "",
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useSystemDynamicColor =
        (dynamicColor && seedPalette == null && themeColor == DefaultThemeColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)

    val customFontFamily =
        produceState<FontFamily?>(
            initialValue = null,
            context,
            fontPreference,
            customFontUri,
        ) {
            value =
                if (fontPreference == AppFontPreference.CUSTOM && customFontUri.isNotBlank()) {
                    CustomFontLoader.loadFontFamily(context.applicationContext, customFontUri)
                } else {
                    null
                }
        }.value
    val resolvedFontFamily =
        remember(fontPreference, customFontFamily) {
            when (fontPreference) {
                AppFontPreference.DEFAULT -> AppFontFamily
                AppFontPreference.SYSTEM -> FontFamily.Default
                AppFontPreference.CUSTOM -> customFontFamily ?: AppFontFamily
            }
        }
    val typography =
        remember(resolvedFontFamily) {
            when (resolvedFontFamily) {
                AppFontFamily -> AppTypography
                FontFamily.Default -> SystemTypography
                else -> typographyFor(resolvedFontFamily)
            }
        }
    val motionScheme =
        remember(disableAnimations) {
            if (disableAnimations) DisabledMotionScheme else MotionScheme.expressive()
        }
    val paletteStyle =
        remember(themeColor, seedPalette) {
            paletteStyleFor(seedPalette?.primary ?: themeColor)
        }

    val appColorScheme =
        remember(seedPalette, themeColor, darkTheme) {
            when {
                seedPalette == NekoDeckDefaultSeedPalette -> nekodeckDefaultColorScheme(isDark = darkTheme)
                seedPalette != null -> {
                    exactPaletteColorScheme(
                        palette = seedPalette,
                        isDark = darkTheme,
                    )
                }
                themeColor == DefaultThemeColor -> nekodeckDefaultColorScheme(isDark = darkTheme)
                else -> {
                    materialKolorDynamicColorScheme(
                        keyColor = themeColor,
                        isDark = darkTheme,
                        style = paletteStyle,
                    )
                }
            }
        }

    val baseColorScheme =
        if (useSystemDynamicColor) {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            appColorScheme
        }

    val colorScheme =
        remember(baseColorScheme, pureBlack, darkTheme) {
            when {
                darkTheme && pureBlack -> baseColorScheme.nekodeckTapeDarkSurfaces().pureBlack(true)
                darkTheme -> baseColorScheme.nekodeckTapeDarkSurfaces()
                else -> baseColorScheme.nekodeckCreamSurfaces()
            }
        }

    val animatedColorScheme =
        if (disableAnimations) {
            colorScheme
        } else {
            animateColorScheme(
                targetColorScheme = colorScheme,
                animationSpec = motionScheme.defaultEffectsSpec(),
            )
        }

    val expressiveShapes =
        remember {
            Shapes(
                extraSmall = NekoDeckContinuousShape(10.dp),
                small = NekoDeckContinuousShape(16.dp),
                medium = NekoDeckContinuousShape(22.dp),
                large = NekoDeckContinuousShape(28.dp),
                extraLarge = NekoDeckContinuousShape(36.dp),
            )
        }

    CompositionLocalProvider(
        LocalArchiveTuneFontPreference provides fontPreference,
        LocalArchiveTuneFontFamily provides resolvedFontFamily,
    ) {
        MaterialExpressiveTheme(
            colorScheme = animatedColorScheme,
            motionScheme = motionScheme,
            typography = typography,
            shapes = expressiveShapes,
            content = content,
        )
    }
}

internal object SonoraSpacing {
    val ExtraSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val ExtraLarge = 24.dp
    val ExtraExtraLarge = 32.dp
}

internal val PlayerDarkAccent = Color(0xFF171C29)

@Composable
private fun animateColorScheme(
    targetColorScheme: ColorScheme,
    animationSpec: FiniteAnimationSpec<Float>,
): ColorScheme {
    var previousScheme by remember { mutableStateOf(targetColorScheme) }
    var activeTarget by remember { mutableStateOf(targetColorScheme) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(targetColorScheme) {
        if (targetColorScheme != activeTarget) {
            previousScheme = lerpColorScheme(previousScheme, activeTarget, progress.value)
            activeTarget = targetColorScheme
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = animationSpec)
        }
    }

    val fraction = progress.value
    return if (fraction >= 0.999f) {
        activeTarget
    } else {
        lerpColorScheme(previousScheme, activeTarget, fraction)
    }
}

private fun lerpColorScheme(
    start: ColorScheme,
    stop: ColorScheme,
    fraction: Float,
): ColorScheme =
    ColorScheme(
        primary = lerp(start.primary, stop.primary, fraction),
        onPrimary = lerp(start.onPrimary, stop.onPrimary, fraction),
        primaryContainer = lerp(start.primaryContainer, stop.primaryContainer, fraction),
        onPrimaryContainer = lerp(start.onPrimaryContainer, stop.onPrimaryContainer, fraction),
        inversePrimary = lerp(start.inversePrimary, stop.inversePrimary, fraction),
        secondary = lerp(start.secondary, stop.secondary, fraction),
        onSecondary = lerp(start.onSecondary, stop.onSecondary, fraction),
        secondaryContainer = lerp(start.secondaryContainer, stop.secondaryContainer, fraction),
        onSecondaryContainer = lerp(start.onSecondaryContainer, stop.onSecondaryContainer, fraction),
        tertiary = lerp(start.tertiary, stop.tertiary, fraction),
        onTertiary = lerp(start.onTertiary, stop.onTertiary, fraction),
        tertiaryContainer = lerp(start.tertiaryContainer, stop.tertiaryContainer, fraction),
        onTertiaryContainer = lerp(start.onTertiaryContainer, stop.onTertiaryContainer, fraction),
        background = lerp(start.background, stop.background, fraction),
        onBackground = lerp(start.onBackground, stop.onBackground, fraction),
        surface = lerp(start.surface, stop.surface, fraction),
        onSurface = lerp(start.onSurface, stop.onSurface, fraction),
        surfaceVariant = lerp(start.surfaceVariant, stop.surfaceVariant, fraction),
        onSurfaceVariant = lerp(start.onSurfaceVariant, stop.onSurfaceVariant, fraction),
        surfaceTint = lerp(start.surfaceTint, stop.surfaceTint, fraction),
        inverseSurface = lerp(start.inverseSurface, stop.inverseSurface, fraction),
        inverseOnSurface = lerp(start.inverseOnSurface, stop.inverseOnSurface, fraction),
        error = lerp(start.error, stop.error, fraction),
        onError = lerp(start.onError, stop.onError, fraction),
        errorContainer = lerp(start.errorContainer, stop.errorContainer, fraction),
        onErrorContainer = lerp(start.onErrorContainer, stop.onErrorContainer, fraction),
        outline = lerp(start.outline, stop.outline, fraction),
        outlineVariant = lerp(start.outlineVariant, stop.outlineVariant, fraction),
        scrim = lerp(start.scrim, stop.scrim, fraction),
        surfaceBright = lerp(start.surfaceBright, stop.surfaceBright, fraction),
        surfaceDim = lerp(start.surfaceDim, stop.surfaceDim, fraction),
        surfaceContainer = lerp(start.surfaceContainer, stop.surfaceContainer, fraction),
        surfaceContainerLow = lerp(start.surfaceContainerLow, stop.surfaceContainerLow, fraction),
        surfaceContainerLowest = lerp(start.surfaceContainerLowest, stop.surfaceContainerLowest, fraction),
        surfaceContainerHigh = lerp(start.surfaceContainerHigh, stop.surfaceContainerHigh, fraction),
        surfaceContainerHighest = lerp(start.surfaceContainerHighest, stop.surfaceContainerHighest, fraction),
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private object DisabledMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

private fun exactPaletteColorScheme(
    palette: ThemeSeedPalette,
    isDark: Boolean,
): ColorScheme =
    mergedSeedColorScheme(
        primarySeed = palette.primary,
        secondarySeed = palette.secondary,
        tertiarySeed = palette.tertiary,
        neutralSeed = palette.neutral,
        isDark = isDark,
    )

private fun materialKolorDynamicColorScheme(
    keyColor: Color,
    isDark: Boolean,
    contrastLevel: Double = 0.0,
    style: PaletteStyle,
): ColorScheme =
    mergedSeedColorScheme(
        primarySeed = keyColor,
        secondarySeed = keyColor,
        tertiarySeed = keyColor,
        neutralSeed = keyColor,
        isDark = isDark,
        contrastLevel = contrastLevel,
        style = style,
    )

private fun mergedSeedColorScheme(
    primarySeed: Color,
    secondarySeed: Color,
    tertiarySeed: Color,
    neutralSeed: Color,
    isDark: Boolean,
    contrastLevel: Double = 0.0,
    style: PaletteStyle = paletteStyleFor(primarySeed),
): ColorScheme {
    val primaryScheme = materialKolorScheme(primarySeed, isDark, contrastLevel, style)
    val secondaryScheme = materialKolorScheme(secondarySeed, isDark, contrastLevel, paletteStyleFor(secondarySeed))
    val tertiaryScheme = materialKolorScheme(tertiarySeed, isDark, contrastLevel, paletteStyleFor(tertiarySeed))
    val neutralScheme = materialKolorScheme(neutralSeed, isDark, contrastLevel, paletteStyleFor(neutralSeed))

    return ColorScheme(
        primary = primaryScheme.primary,
        onPrimary = primaryScheme.onPrimary,
        primaryContainer = primaryScheme.primaryContainer,
        onPrimaryContainer = primaryScheme.onPrimaryContainer,
        inversePrimary = primaryScheme.inversePrimary,
        secondary = secondaryScheme.primary,
        onSecondary = secondaryScheme.onPrimary,
        secondaryContainer = secondaryScheme.primaryContainer,
        onSecondaryContainer = secondaryScheme.onPrimaryContainer,
        tertiary = tertiaryScheme.primary,
        onTertiary = tertiaryScheme.onPrimary,
        tertiaryContainer = tertiaryScheme.primaryContainer,
        onTertiaryContainer = tertiaryScheme.onPrimaryContainer,
        background = neutralScheme.background,
        onBackground = neutralScheme.onBackground,
        surface = neutralScheme.surface,
        onSurface = neutralScheme.onSurface,
        surfaceVariant = neutralScheme.surfaceVariant,
        onSurfaceVariant = neutralScheme.onSurfaceVariant,
        inverseSurface = neutralScheme.inverseSurface,
        inverseOnSurface = neutralScheme.inverseOnSurface,
        surfaceBright = neutralScheme.surfaceBright,
        surfaceDim = neutralScheme.surfaceDim,
        surfaceContainer = neutralScheme.surfaceContainer,
        surfaceContainerLow = neutralScheme.surfaceContainerLow,
        surfaceContainerLowest = neutralScheme.surfaceContainerLowest,
        surfaceContainerHigh = neutralScheme.surfaceContainerHigh,
        surfaceContainerHighest = neutralScheme.surfaceContainerHighest,
        outline = neutralScheme.outline,
        outlineVariant = neutralScheme.outlineVariant,
        error = primaryScheme.error,
        onError = primaryScheme.onError,
        errorContainer = primaryScheme.errorContainer,
        onErrorContainer = primaryScheme.onErrorContainer,
        scrim = neutralScheme.scrim,
        surfaceTint = primaryScheme.surfaceTint,
    )
}

private fun materialKolorScheme(
    seedColor: Color,
    isDark: Boolean,
    contrastLevel: Double,
    style: PaletteStyle,
): ColorScheme =
    dynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        contrastLevel = contrastLevel,
        style = style,
    )

private fun paletteStyleFor(seedColor: Color): PaletteStyle {
    val chroma = seedColor.toHct().chroma
    return when {
        chroma < 4.0 -> PaletteStyle.Monochrome
        chroma < 12.0 -> PaletteStyle.Neutral
        else -> PaletteStyle.TonalSpot
    }
}

private fun Int.toComposeColor(): Color = Color(this.toLong() and 0xFFFFFFFFL)

fun Bitmap.extractThemeColor(): Color {
    val palette =
        Palette
            .from(this)
            .maximumColorCount(16)
            .generate()

    val swatch =
        palette.vibrantSwatch
            ?: palette.dominantSwatch
            ?: palette.mutedSwatch
            ?: palette.lightVibrantSwatch
            ?: palette.darkVibrantSwatch
            ?: palette.lightMutedSwatch
            ?: palette.darkMutedSwatch

    return swatch?.rgb?.toComposeColor() ?: DefaultThemeColor
}

fun Bitmap.extractGradientColors(): List<Color> {
    val palette =
        Palette
            .from(this)
            .maximumColorCount(48)
            .generate()

    val swatches =
        palette.swatches
            .filter { it.population > 0 }
            .sortedByDescending { it.population }

    if (swatches.isEmpty()) {
        return listOf(Color(0xFF595959), Color(0xFF0D0D0D))
    }

    val first = swatches.first()
    val firstHsv = FloatArray(3)
    android.graphics.Color.colorToHSV(first.rgb, firstHsv)

    val second =
        swatches
            .drop(1)
            .maxByOrNull { candidate ->
                val hsv = FloatArray(3)
                android.graphics.Color.colorToHSV(candidate.rgb, hsv)

                val hueDiffRaw = abs(hsv[0] - firstHsv[0])
                val hueDiff = min(hueDiffRaw, 360f - hueDiffRaw) / 180f
                val satDiff = abs(hsv[1] - firstHsv[1])
                val valueDiff = abs(hsv[2] - firstHsv[2])

                hueDiff * 0.65f + satDiff * 0.2f + valueDiff * 0.15f
            }
            ?: first

    return listOf(first.rgb.toComposeColor(), second.rgb.toComposeColor())
        .sortedByDescending { it.luminance() }
}

fun extractWallpaperThemeColor(context: Context): Color? {
    return try {
        val wallpaperManager = WallpaperManager.getInstance(context)
        val drawable = wallpaperManager.drawable ?: return null
        val bitmap =
            if (drawable is BitmapDrawable) {
                drawable.bitmap
            } else {
                val bmp =
                    Bitmap.createBitmap(
                        drawable.intrinsicWidth.coerceAtLeast(1),
                        drawable.intrinsicHeight.coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                val canvas = android.graphics.Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            }
        bitmap.extractThemeColor()
    } catch (e: Exception) {
        null
    }
}

fun ColorScheme.pureBlack(apply: Boolean) =
    if (apply) {
        copy(
            surface = Color.Black,
            background = Color.Black,
        )
    } else {
        this
    }

private fun nekodeckDefaultColorScheme(isDark: Boolean): ColorScheme =
    if (isDark) {
        ColorScheme(
            primary = NekoDeckSoftPink,
            onPrimary = NekoDeckDarkBrown,
            primaryContainer = Color(0xFF6E3342),
            onPrimaryContainer = NekoDeckCream,
            inversePrimary = NekoDeckContrastPink,
            secondary = Color(0xFFD7A986),
            onSecondary = NekoDeckDarkBrown,
            secondaryContainer = Color(0xFF593C28),
            onSecondaryContainer = NekoDeckCream,
            tertiary = Color(0xFF7DC4BF),
            onTertiary = Color(0xFF183331),
            tertiaryContainer = Color(0xFF295451),
            onTertiaryContainer = Color(0xFFE0F5F3),
            background = Color(0xFF1E1510),
            onBackground = NekoDeckCream,
            surface = Color(0xFF261B15),
            onSurface = NekoDeckCream,
            surfaceVariant = Color(0xFF3A2A20),
            onSurfaceVariant = Color(0xFFD7C0A8),
            surfaceTint = NekoDeckSoftPink,
            inverseSurface = NekoDeckCream,
            inverseOnSurface = NekoDeckDarkBrown,
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            outline = Color(0xFF9C7D66),
            outlineVariant = Color(0xFF4D382B),
            scrim = Color.Black,
            surfaceBright = Color(0xFF433126),
            surfaceDim = Color(0xFF17100C),
            surfaceContainer = Color(0xFF31241C),
            surfaceContainerHigh = Color(0xFF3A2A20),
            surfaceContainerHighest = Color(0xFF433126),
            surfaceContainerLow = Color(0xFF2B2019),
            surfaceContainerLowest = Color(0xFF17100C),
        )
    } else {
        ColorScheme(
            primary = NekoDeckContrastPink,
            onPrimary = NekoDeckCream,
            primaryContainer = Color(0xFFFADCE2),
            onPrimaryContainer = NekoDeckDarkBrown,
            inversePrimary = NekoDeckSoftPink,
            secondary = NekoDeckTapeBrown,
            onSecondary = NekoDeckCream,
            secondaryContainer = Color(0xFFEAD4BD),
            onSecondaryContainer = NekoDeckDarkBrown,
            tertiary = NekoDeckContrastTeal,
            onTertiary = NekoDeckCream,
            tertiaryContainer = Color(0xFFCBE3E1),
            onTertiaryContainer = Color(0xFF1B3B39),
            background = NekoDeckCream,
            onBackground = NekoDeckDarkBrown,
            surface = NekoDeckCream,
            onSurface = NekoDeckDarkBrown,
            surfaceVariant = Color(0xFFF0E1C6),
            onSurfaceVariant = Color(0xFF5A4234),
            surfaceTint = NekoDeckDeepPink,
            inverseSurface = NekoDeckDarkBrown,
            inverseOnSurface = NekoDeckCream,
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            outline = NekoDeckTapeBrown,
            outlineVariant = Color(0xFFD6C0A4),
            scrim = Color.Black,
            surfaceBright = Color(0xFFFFFBF2),
            surfaceDim = Color(0xFFEFE0C6),
            surfaceContainer = Color(0xFFF5E9D1),
            surfaceContainerHigh = Color(0xFFF0E1C6),
            surfaceContainerHighest = Color(0xFFEBDAC0),
            surfaceContainerLow = Color(0xFFFAF0DC),
            surfaceContainerLowest = Color(0xFFFFFDF7),
        )
    }

private fun ColorScheme.nekodeckTapeDarkSurfaces(): ColorScheme =
    copy(
        background = Color(0xFF1E1510),
        onBackground = NekoDeckCream,
        surface = Color(0xFF261B15),
        onSurface = NekoDeckCream,
        surfaceDim = Color(0xFF17100C),
        surfaceBright = Color(0xFF433126),
        surfaceVariant = Color(0xFF3A2A20),
        onSurfaceVariant = Color(0xFFD7C0A8),
        surfaceContainerLowest = Color(0xFF17100C),
        surfaceContainerLow = Color(0xFF2B2019),
        surfaceContainer = Color(0xFF31241C),
        surfaceContainerHigh = Color(0xFF3A2A20),
        surfaceContainerHighest = Color(0xFF433126),
        outline = Color(0xFF9C7D66),
        outlineVariant = Color(0xFF4D382B),
        inverseSurface = NekoDeckCream,
        inverseOnSurface = NekoDeckDarkBrown,
    )

private fun ColorScheme.nekodeckCreamSurfaces(): ColorScheme =
    copy(
        background = NekoDeckCream,
        onBackground = NekoDeckDarkBrown,
        surface = NekoDeckCream,
        onSurface = NekoDeckDarkBrown,
        surfaceDim = Color(0xFFEFE0C6),
        surfaceBright = Color(0xFFFFFBF2),
        surfaceVariant = Color(0xFFF0E1C6),
        onSurfaceVariant = Color(0xFF5A4234),
        surfaceContainerLowest = Color(0xFFFFFDF7),
        surfaceContainerLow = Color(0xFFFAF0DC),
        surfaceContainer = Color(0xFFF5E9D1),
        surfaceContainerHigh = Color(0xFFF0E1C6),
        surfaceContainerHighest = Color(0xFFEBDAC0),
        outline = NekoDeckTapeBrown,
        outlineVariant = Color(0xFFD6C0A4),
        inverseSurface = NekoDeckDarkBrown,
        inverseOnSurface = NekoDeckCream,
    )

val ColorSaver =
    object : Saver<Color, Int> {
        override fun restore(value: Int): Color = value.toComposeColor()

        override fun SaverScope.save(value: Color): Int = value.toArgb()
    }

@Serializable
data class ThemeExportV1(
    val version: Int = 1,
    val name: String? = null,
    val primary: String,
    val secondary: String,
    val tertiary: String,
    val neutral: String,
)

object ThemeSeedPaletteCodec {
    private const val PreferencePrefix = "seedPalette:"
    private val json =
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            isLenient = true
        }

    fun encodeForPreference(
        palette: ThemeSeedPalette,
        name: String? = null,
    ): String {
        val payload =
            json.encodeToString(
                ThemeExportV1(
                    name = name,
                    primary = palette.primary.toHexArgbString(),
                    secondary = palette.secondary.toHexArgbString(),
                    tertiary = palette.tertiary.toHexArgbString(),
                    neutral = palette.neutral.toHexArgbString(),
                ),
            )
        val b64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP)
        return PreferencePrefix + b64
    }

    fun decodeFromPreference(value: String): ThemeSeedPalette? {
        if (!value.startsWith(PreferencePrefix)) return null
        val b64 = value.removePrefix(PreferencePrefix)
        val decoded =
            runCatching {
                val bytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP)
                bytes.toString(Charsets.UTF_8)
            }.getOrNull()
                ?: return null
        return decodeFromJson(decoded)
    }

    fun encodeAsJson(
        palette: ThemeSeedPalette,
        name: String? = null,
    ): String =
        json.encodeToString(
            ThemeExportV1(
                name = name,
                primary = palette.primary.toHexArgbString(),
                secondary = palette.secondary.toHexArgbString(),
                tertiary = palette.tertiary.toHexArgbString(),
                neutral = palette.neutral.toHexArgbString(),
            ),
        )

    fun decodeFromJson(text: String): ThemeSeedPalette? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val element = json.parseToJsonElement(trimmed)
            val obj = element.jsonObject

            val version = obj["version"]?.jsonPrimitive?.content?.toIntOrNull() ?: 1
            if (version != 1) return@runCatching null

            fun getColor(key: String): Color? =
                obj[key]
                    ?.jsonPrimitive
                    ?.content
                    ?.toColorOrNull()

            val primary = getColor("primary") ?: return@runCatching null
            val secondary = getColor("secondary") ?: primary
            val tertiary = getColor("tertiary") ?: primary
            val neutral = getColor("neutral") ?: primary

            ThemeSeedPalette(
                primary = primary,
                secondary = secondary,
                tertiary = tertiary,
                neutral = neutral,
            )
        }.getOrNull()
            ?: decodeFromLegacyObject(trimmed)
    }

    fun extractNameFromJsonOrNull(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            val element: JsonElement = json.parseToJsonElement(trimmed)
            element.jsonObject["name"]
                ?.jsonPrimitive
                ?.content
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun extractNameFromPreference(value: String): String? {
        if (!value.startsWith(PreferencePrefix)) return null
        val b64 = value.removePrefix(PreferencePrefix)
        val decoded =
            runCatching {
                val bytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP)
                bytes.toString(Charsets.UTF_8)
            }.getOrNull()
                ?: return null
        return extractNameFromJsonOrNull(decoded)
    }

    private fun decodeFromLegacyObject(text: String): ThemeSeedPalette? {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val element = json.parseToJsonElement(trimmed)
            val obj = element.jsonObject

            fun getHex(key: String): String? =
                obj[key]
                    ?.jsonPrimitive
                    ?.content
                    ?.takeIf { it.isNotBlank() }

            val primary = getHex("primary")?.toColorOrNull() ?: return@runCatching null
            val secondary = getHex("secondary")?.toColorOrNull() ?: primary
            val tertiary = getHex("tertiary")?.toColorOrNull() ?: primary
            val neutral = getHex("neutral")?.toColorOrNull() ?: primary

            ThemeSeedPalette(primary, secondary, tertiary, neutral)
        }.getOrNull()
    }

    private fun Color.toHexArgbString(): String = String.format("#%08X", this.toArgb())

    private fun String.toColorOrNull(): Color? {
        val normalized = trim()
        if (normalized.isEmpty()) return null
        return runCatching {
            val withHash = if (normalized.startsWith("#")) normalized else "#$normalized"
            Color(android.graphics.Color.parseColor(withHash))
        }.getOrNull()
    }
}
