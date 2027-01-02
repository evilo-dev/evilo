package crow.evilo.feature.settings

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import crow.evilo.feature.browse.SettingsSearchTarget
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.LocalEviloAnimatedVisibilityScope
import crow.evilo.ui.LocalEviloPageActive
import kotlinx.coroutines.delay

internal val LocalSettingsSearchTarget = staticCompositionLocalOf<SettingsSearchTarget?> { null }
internal val LocalSettingsSearchItem = staticCompositionLocalOf<SettingsSearchItem?> { null }
@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalSettingsSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** Use the page's visibility, not a nested search/history replacement's visibility. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun settingsSearchItemModifier(itemId: String): Modifier {
    val shared = LocalSettingsSharedTransitionScope.current ?: return Modifier
    val visibility = LocalEviloAnimatedVisibilityScope.current ?: return Modifier
    return with(shared) {
        Modifier.sharedBounds(rememberSharedContentState("settings-item:$itemId"), visibility,
            boundsTransform = { _, _ -> EviloMotion.spatialSpec() })
    }
}

/** Reveal the lazy group before asking its composed row for precise bounds. */
@Composable
internal fun rememberSettingsListState(keys: List<String>): LazyListState {
    val state = rememberLazyListState()
    val target = LocalSettingsSearchItem.current
    val active = LocalEviloPageActive.current
    LaunchedEffect(target?.itemId, active) {
        if (active && target != null) {
            val index = keys.indexOf(target.lazyKey)
            if (index >= 0) state.scrollToItem(index)
        }
    }
    return state
}

/** Scroll first, then briefly paint above the unchanged card instead of replacing its colors. */
@Composable
internal fun SettingsSearchAnchor(itemId: String, tintContent: Boolean = true, content: @Composable () -> Unit) {
    val target = LocalSettingsSearchTarget.current
    val matched = target?.itemId == itemId
    val active = LocalEviloPageActive.current
    val requester = remember { BringIntoViewRequester() }
    var placed by remember { mutableStateOf(false) }
    var revealed by remember(target, itemId) { mutableStateOf(false) }
    val highlight = remember(target, itemId) { Animatable(0f) }
    LaunchedEffect(target, itemId, placed, active) {
        if (active && placed && matched && !revealed) {
            withFrameNanos { }
            requester.bringIntoView()
            revealed = true
            highlight.animateTo(1f, EviloMotion.componentSpec())
            delay(1_200L)
            highlight.animateTo(0f, EviloMotion.componentSpec())
        } else if (!active || !matched) highlight.snapTo(0f)
    }
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.primary
    val shared = if (matched) settingsSearchItemModifier(itemId) else Modifier
    Column(Modifier.fillMaxWidth().then(shared).drawWithContent {
        drawContent()
        val alpha = highlight.value
        if (alpha > 0f) {
            val outline = shape.createOutline(size, layoutDirection, this)
            if (tintContent) drawOutline(outline, color.copy(alpha = alpha * 0.10f))
            drawOutline(outline, color.copy(alpha = alpha), style = Stroke(EviloLayout.BorderWidth.toPx() * 2f))
        }
    }.semantics { selected = matched && highlight.value > 0f }.bringIntoViewRequester(requester)
        .onGloballyPositioned { placed = true }) { content() }
}

internal fun settingsLazyKeys(section: crow.evilo.feature.browse.SettingsSection): List<String> = when (section) {
    crow.evilo.feature.browse.SettingsSection.BROWSE -> listOf("browse.display", "browse.content")
    crow.evilo.feature.browse.SettingsSection.PLUGINS -> listOf("plugins.manage", "plugins.updates")
    crow.evilo.feature.browse.SettingsSection.IMAGES -> listOf("images")
    crow.evilo.feature.browse.SettingsSection.APPEARANCE -> listOf("appearance.theming", "appearance.script", "appearance.fonts", "appearance.motion")
    crow.evilo.feature.browse.SettingsSection.THEMING -> listOf("appearance.theming")
    crow.evilo.feature.browse.SettingsSection.MOTION -> listOf("motion.pace", "motion.page", "motion.theme", "motion.text", "motion.icon", "motion.layout", "motion.panel")
    crow.evilo.feature.browse.SettingsSection.SECURITY -> listOf("security")
    crow.evilo.feature.browse.SettingsSection.ABOUT -> listOf("about", "about.licenses")
    crow.evilo.feature.browse.SettingsSection.FONTS -> listOf("fonts")
    crow.evilo.feature.browse.SettingsSection.DATA -> listOf("data")
    else -> emptyList()
}
