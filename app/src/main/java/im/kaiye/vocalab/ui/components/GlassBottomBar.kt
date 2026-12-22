package im.kaiye.vocalab.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import im.kaiye.vocalab.ui.theme.GlassBackdropState
import im.kaiye.vocalab.ui.theme.GlassBackdropSurface
import im.kaiye.vocalab.ui.theme.GlassChromeStyle

/**
 * Height of the floating glass bottom bar (including the system navigation bar inset) that
 * overlaps the page. Scrollable pages add it to their bottom content padding, and pinned bottom
 * controls lift by it, so the last content can scroll clear of the bar.
 */
val LocalGlassBottomInset = compositionLocalOf { 0.dp }

/**
 * One frosted container for the primary chrome: an optional player layer on top and the tab
 * layer below. The container height animates as the player layer expands or collapses.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GlassBottomBar(
    backdrop: GlassBackdropState,
    style: GlassChromeStyle,
    showTabs: Boolean,
    playerVisible: Boolean,
    playerContent: @Composable () -> Unit,
    tabsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        GlassBackdropSurface(
            state = backdrop,
            style = style,
            shape = RoundedCornerShape(GlassBottomBarCornerRadius),
            elevation = 10.dp,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .testTag("glass_bottom_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AnimatedVisibility(
                    visible = playerVisible,
                    enter = expandVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        expandFrom = Alignment.Bottom
                    ) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = shrinkVertically(
                        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                        shrinkTowards = Alignment.Bottom
                    ) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
                ) {
                    Column(modifier = Modifier.fillMaxWidth().testTag("glass_bottom_bar_player_layer")) {
                        playerContent()
                        if (showTabs) {
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = style.divider,
                                modifier = Modifier.padding(horizontal = 18.dp)
                            )
                        }
                    }
                }
                if (showTabs) {
                    tabsContent()
                }
            }
        }
    }
}

internal val GlassBottomBarCornerRadius: Dp = 28.dp
