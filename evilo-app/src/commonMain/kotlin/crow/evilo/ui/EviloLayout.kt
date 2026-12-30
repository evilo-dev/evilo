package crow.evilo.ui

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Reserve room for a title and an optional subtitle on every ordinary route. */
@Composable
internal fun eviloOrdinaryAppBarHeight(): Dp {
    val typography = MaterialTheme.typography
    val lines = with(LocalDensity.current) {
        typography.titleLarge.lineHeight.toDp() + maxOf(typography.bodySmall.lineHeight.toDp(), typography.labelSmall.lineHeight.toDp())
    }
    return maxOf(64.dp, lines + EviloSpacing.Large)
}

/** An ordinary body reserves this space even when the published route is immersive. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.eviloOrdinaryAppBarSpace(): Modifier =
    windowInsetsPadding(TopAppBarDefaults.windowInsets.only(WindowInsetsSides.Top))
        .padding(top = eviloOrdinaryAppBarHeight())

object EviloSpacing {
    val ExtraSmall = 4.dp
    val Small = 8.dp
    val Medium = 12.dp
    val Large = 16.dp
    val ExtraLarge = 24.dp
    val Section = 32.dp
}

object EviloRadius {
    val ExtraSmall = 10.dp
    val Small = 14.dp
    val Medium = 18.dp
    val Large = 24.dp
    val ExtraLarge = 28.dp
}

object EviloElevation {
    val Flat = 0.dp
    val AppBar = 3.dp
    val Floating = 6.dp
}

object EviloLayout {
    val RailBreakpoint = 600.dp
    val ExpandedBreakpoint = 840.dp
    val ContentMaxWidth = 1200.dp
    val ReaderMaxWidth = 900.dp
    val PagePadding = EviloSpacing.Large
    val WidePagePadding = EviloSpacing.ExtraLarge
    val PluginCardMinWidth = 300.dp
    val SettingsCardMinWidth = 340.dp
    val MediaCardMinWidth = 152.dp
    val VideoCardMinWidth = 192.dp
    val DetailCoverWidth = 104.dp
    val CatalogListCoverWidth = 84.dp
    val CatalogListVideoCoverWidth = 112.dp
    val CatalogCoverTitleGap = 4.dp
    val CatalogTitleAuthorGap = 4.dp
    val CatalogGridGap = EviloSpacing.Medium
    val AvatarSize = 48.dp
    val IconSize = 24.dp
    val InlineIconSize = 18.dp
    val RowIndicatorSize = 32.dp
    val CoverIndicatorSize = 24.dp
    val CompactActionHeight = 40.dp
    val FloatingActionHeight = 52.dp
    val MinimumTouchTarget = 48.dp
    val BorderWidth = 1.dp
    val RailWidth = 96.dp
    val ContentSelectorSize = 64.dp
    val ContentChoiceMinHeight = 128.dp
    val NavigationCenterSlot = 88.dp
    val NavigationOverlap = 24.dp
    val NavigationFabClearance = 8.dp
    val NavigationShoulderRadius = 12.dp
    val NavigationLabelOffset = ContentSelectorSize + NavigationFabClearance + EviloSpacing.Small
    val PermissionContentMaxHeight = 440.dp
    val SheetMaxWidth = 640.dp
    val ToastMaxWidth = 480.dp
    val PageStateMaxWidth = 480.dp
    val LoadingIndicatorSize = 64.dp
    val InlineLoadingIndicatorSize = 48.dp
    val PageStateIconSize = 32.dp
    val LoadingStateMinHeight = 224.dp
    val RetryStateMinHeight = 256.dp
}
