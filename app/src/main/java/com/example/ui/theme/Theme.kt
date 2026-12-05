package com.example.ui.theme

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

val VocaLabShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VocaLabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) VocaLabDarkColorScheme else VocaLabLightColorScheme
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

    CompositionLocalProvider(LocalSemanticScoreColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = VocaLabTypography,
            shapes = VocaLabShapes,
            content = content
        )
    }
}
