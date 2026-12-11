package im.kaiye.vocalab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VocaLabLightColorScheme = lightColorScheme(
    primary = DeepTealPrimary,
    onPrimary = OnDeepTeal,
    primaryContainer = SoftTealContainer,
    onPrimaryContainer = OnSoftTealContainer,
    secondary = WarmAmberSecondary,
    onSecondary = OnWarmAmber,
    secondaryContainer = WarmHoneyContainer,
    onSecondaryContainer = OnWarmHoneyContainer,
    tertiary = TerracottaTertiary,
    onTertiary = OnTerracotta,
    tertiaryContainer = SoftClayContainer,
    onTertiaryContainer = OnSoftClayContainer,
    background = IvoryBackground,
    onBackground = InkOnSurface,
    surface = IvoryBackground,
    onSurface = InkOnSurface,
    surfaceVariant = ParchmentContainer,
    onSurfaceVariant = MutedInkOnSurfaceVariant,
    surfaceContainerLowest = ParchmentLowest,
    surfaceContainerLow = ParchmentLow,
    surfaceContainer = ParchmentContainer,
    surfaceContainerHigh = ParchmentHigh,
    surfaceContainerHighest = ParchmentHighest,
    outline = SubtleOutline,
    outlineVariant = SoftOutlineVariant,
    error = ScoreNeedsWorkLight,
    onError = Color.White,
    errorContainer = ScoreNeedsWorkContainerLight,
    onErrorContainer = OnSoftClayContainer
)

private val VocaLabDarkColorScheme = darkColorScheme(
    primary = MintTealDarkPrimary,
    onPrimary = OnMintTealDark,
    primaryContainer = DeepTealDarkContainer,
    onPrimaryContainer = OnDeepTealDarkContainer,
    secondary = AmberGoldDarkSecondary,
    onSecondary = OnAmberGoldDark,
    secondaryContainer = WarmBronzeDarkContainer,
    onSecondaryContainer = OnWarmBronzeDarkContainer,
    tertiary = SoftCoralDarkTertiary,
    onTertiary = OnSoftCoralDark,
    tertiaryContainer = DeepClayDarkContainer,
    onTertiaryContainer = OnDeepClayDarkContainer,
    background = WalnutDarkBackground,
    onBackground = ParchmentOnDark,
    surface = WalnutDarkBackground,
    onSurface = ParchmentOnDark,
    surfaceVariant = WalnutSurface,
    onSurfaceVariant = MutedParchmentOnDark,
    surfaceContainerLowest = WalnutSurfaceLow,
    surfaceContainerLow = WalnutSurfaceLow,
    surfaceContainer = WalnutSurface,
    surfaceContainerHigh = WalnutSurfaceHigh,
    surfaceContainerHighest = WalnutSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = ScoreNeedsWorkDark,
    onError = OnSoftCoralDark,
    errorContainer = ScoreNeedsWorkContainerDark,
    onErrorContainer = OnDeepClayDarkContainer
)

@Immutable
data class SemanticScoreColors(
    val good: Color,
    val goodContainer: Color,
    val fair: Color,
    val fairContainer: Color,
    val needsWork: Color,
    val needsWorkContainer: Color
)

@Immutable
data class OpticalSurfaceTokens(
    val isDark: Boolean,
    val ambientZenith: Color,
    val ambientWarmWash: Color,
    val glassFill: Color,
    val dockFill: Color,
    val specularTop: Color,
    val specularMid: Color,
    val specularBottom: Color,
    val innerBevelTop: Color,
    val innerSheen: Color,
    val outerAnchor: Color,
    val activePill: Color,
    val shadowContact: Color,
    val shadowAmbient: Color,
    val shadowTint: Color
)

private val LightOpticalTokens = OpticalSurfaceTokens(
    isDark = false,
    ambientZenith = OpticalAmbientZenithLight,
    ambientWarmWash = OpticalAmbientWarmWashLight,
    glassFill = OpticalGlassFillLight,
    dockFill = OpticalGlassDockFillLight,
    specularTop = OpticalSpecularTopLight,
    specularMid = OpticalSpecularMidLight,
    specularBottom = OpticalSpecularBottomLight,
    innerBevelTop = OpticalInnerBevelTopLight,
    innerSheen = OpticalInnerSheenLight,
    outerAnchor = OpticalOuterAnchorLight,
    activePill = OpticalActivePillLight,
    shadowContact = OpticalShadowContactLight,
    shadowAmbient = OpticalShadowAmbientLight,
    shadowTint = OpticalShadowTintLight
)

private val DarkOpticalTokens = OpticalSurfaceTokens(
    isDark = true,
    ambientZenith = OpticalAmbientZenithDark,
    ambientWarmWash = OpticalAmbientWarmWashDark,
    glassFill = OpticalGlassFillDark,
    dockFill = OpticalGlassDockFillDark,
    specularTop = OpticalSpecularTopDark,
    specularMid = OpticalSpecularMidDark,
    specularBottom = OpticalSpecularBottomDark,
    innerBevelTop = OpticalInnerBevelTopDark,
    innerSheen = OpticalInnerSheenDark,
    outerAnchor = OpticalOuterAnchorDark,
    activePill = OpticalActivePillDark,
    shadowContact = OpticalShadowContactDark,
    shadowAmbient = OpticalShadowAmbientDark,
    shadowTint = OpticalShadowTintDark
)

val LocalSemanticScoreColors = staticCompositionLocalOf {
    SemanticScoreColors(
        good = ScoreExcellentLight,
        goodContainer = ScoreExcellentContainerLight,
        fair = ScoreFairLight,
        fairContainer = ScoreFairContainerLight,
        needsWork = ScoreNeedsWorkLight,
        needsWorkContainer = ScoreNeedsWorkContainerLight
    )
}

val LocalOpticalSurfaceTokens = staticCompositionLocalOf { LightOpticalTokens }

val VocaLabShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VocaLabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) VocaLabDarkColorScheme else VocaLabLightColorScheme
    val opticalTokens = if (darkTheme) DarkOpticalTokens else LightOpticalTokens
    val semanticColors = if (darkTheme) {
        SemanticScoreColors(
            good = ScoreExcellentDark,
            goodContainer = ScoreExcellentContainerDark,
            fair = ScoreFairDark,
            fairContainer = ScoreFairContainerDark,
            needsWork = ScoreNeedsWorkDark,
            needsWorkContainer = ScoreNeedsWorkContainerDark
        )
    } else {
        SemanticScoreColors(
            good = ScoreExcellentLight,
            goodContainer = ScoreExcellentContainerLight,
            fair = ScoreFairLight,
            fairContainer = ScoreFairContainerLight,
            needsWork = ScoreNeedsWorkLight,
            needsWorkContainer = ScoreNeedsWorkContainerLight
        )
    }

    CompositionLocalProvider(
        LocalSemanticScoreColors provides semanticColors,
        LocalOpticalSurfaceTokens provides opticalTokens
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = VocaLabTypography,
            shapes = VocaLabShapes,
            content = content
        )
    }
}
