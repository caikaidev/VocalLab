package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder

/** Keep one peer destination mounted; its saved state survives tab switches and opening Settings. */
@Composable
internal fun MainTabPage(holder: SaveableStateHolder, tab: MainTab, content: @Composable () -> Unit) {
    holder.SaveableStateProvider(tab, content)
}
