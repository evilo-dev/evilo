package crow.evilo.feature.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import crow.evilo.app.resources.*
import crow.evilo.appearance.AppearanceSettings
import crow.evilo.appearance.ThemePreset
import crow.evilo.ui.EviloChangingText
import crow.evilo.ui.EviloIcons
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloMotion
import crow.evilo.ui.EviloSpacing
import kotlinx.coroutines.launch
import crow.evilo.ui.eviloStringResource as stringResource
import kotlin.math.abs

@Composable
internal fun AppearanceThemeCarousel(
    settings: AppearanceSettings,
    enabled: Boolean,
    onSelect: (ThemePreset, Offset?) -> Unit,
    onViewAll: (ThemePreset) -> Unit,
) {
    val presets = availableThemePresets()
    // An unsupported saved dynamic preference stays intact, but its teal fallback is previewed.
    val appliedPage = presets.indexOf(settings.preset).coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = appliedPage) { presets.size }
    val scope = rememberCoroutineScope()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    LaunchedEffect(settings.preset, presets) {
        if (pager.currentPage != appliedPage) pager.animateScrollToPage(appliedPage, animationSpec = EviloMotion.spatialSpec())
    }
    Column(Modifier.fillMaxWidth().padding(top = EviloSpacing.Small, bottom = EviloSpacing.Small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(0.dp)) {
        BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxWidth(), propagateMinConstraints = true) {
            val cardWidth = minOf(160.dp, maxWidth * 0.55f)
            val inset = ((maxWidth - cardWidth) / 2).coerceAtLeast(0.dp)
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().appearanceCarouselEdgeFade().selectableGroup(),
                pageSize = PageSize.Fixed(cardWidth),
                contentPadding = PaddingValues(start = inset, end = inset,
                    top = EviloSpacing.ExtraSmall, bottom = EviloSpacing.ExtraSmall),
                pageSpacing = 0.dp,
                beyondViewportPageCount = 1,
                snapPosition = SnapPosition.Center,
                flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = EviloMotion.spatialSpec()),
                userScrollEnabled = enabled,
                key = { presets[it].name },
            ) { page ->
                val signedDistance = (pager.currentPage - page) + pager.currentPageOffsetFraction
                val distance = abs(signedDistance).coerceIn(0f, 1f)
                val scale = 1f - distance * 0.22f
                Box(Modifier.width(cardWidth).zIndex(1f - distance).graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = signedDistance.coerceIn(-1f, 1f) * cardWidth.toPx() * 0.38f * direction
                    translationY = distance * (EviloSpacing.ExtraLarge + EviloSpacing.Small).toPx()
                }) {
                    AppearanceThemeCard(
                        settings = settings.copy(preset = presets[page]),
                        title = presetTitle(presets[page]),
                        selected = settings.preset == presets[page],
                        focused = distance < 0.5f,
                        focusFraction = 1f - distance,
                        opacity = 1f - distance * 0.4f,
                        elevation = (2f + (1f - distance) * 8f).dp,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                        onSelect = { origin ->
                            if (!pager.isScrollInProgress) onSelect(presets[page], origin)
                        },
                        viewAllVisible = distance < 0.5f,
                        viewAllEnabled = !pager.isScrollInProgress,
                        onViewAll = {
                            if (!pager.isScrollInProgress && page == pager.currentPage) onViewAll(presets[page])
                        },
                    )
                }
            }
        }
        val previous = stringResource(Res.string.appearance_previous_theme)
        val next = stringResource(Res.string.appearance_next_theme)
        Row(Modifier.widthIn(max = 420.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EviloSpacing.ExtraSmall)) {
            AppearanceCarouselArrow(
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1, animationSpec = EviloMotion.spatialSpec()) } },
                enabled = enabled && !pager.isScrollInProgress && pager.currentPage > 0,
                description = previous,
                rotation = if (direction > 0f) 180f else 0f,
            )
            AppearanceCarouselIndicator(presets.size, direction,
                Modifier.weight(1f)) {
                pager.currentPage + pager.currentPageOffsetFraction
            }
            AppearanceCarouselArrow(
                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1, animationSpec = EviloMotion.spatialSpec()) } },
                enabled = enabled && !pager.isScrollInProgress && pager.currentPage < presets.lastIndex,
                description = next,
                rotation = if (direction > 0f) 0f else 180f,
            )
        }
        val position = stringResource(Res.string.appearance_theme_position, pager.currentPage + 1, presets.size)
        EviloChangingText(
            text = position,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AppearanceCarouselArrow(onClick: () -> Unit, enabled: Boolean, description: String, rotation: Float) {
    val colors = MaterialTheme.colorScheme
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.38f,
        animationSpec = EviloMotion.componentSpec(),
        label = "carousel-arrow-alpha",
    )
    val diameter = EviloLayout.RowIndicatorSize
    Box(
        Modifier.size(EviloLayout.MinimumTouchTarget)
            .appearanceArrowRippleClip(diameter)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // The whole 48dp cell receives pointer input while the ripple stays clipped to
        // the centered 32dp painted circle.
        Surface(Modifier.size(diameter),
            shape = CircleShape, color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface.copy(alpha = contentAlpha)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (rotation == 180f) EviloIcons.ChevronLeft else EviloIcons.ChevronRight,
                    description, Modifier.size(18.dp))
            }
        }
    }
}

private fun Modifier.appearanceArrowRippleClip(diameter: Dp): Modifier = drawWithCache {
    val radius = minOf(diameter.toPx(), minOf(size.width, size.height)) / 2f
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    val path = Path().apply {
        addOval(Rect(centerX - radius, centerY - radius, centerX + radius, centerY + radius))
    }
    onDrawWithContent { clipPath(path) { this@onDrawWithContent.drawContent() } }
}

@Composable
private fun AppearanceCarouselIndicator(pageCount: Int, direction: Float, modifier: Modifier, position: () -> Float) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.height(EviloSpacing.Small).clearAndSetSemantics {}.drawBehind {
        // Fit every preset between the fixed-size arrow targets, including on narrow windows.
        val gap = minOf(3.dp.toPx(), size.width / (pageCount * 3f))
        val width = minOf(EviloSpacing.Medium.toPx(),
            ((size.width - gap * (pageCount - 1)) / pageCount).coerceAtLeast(0f))
        val height = EviloSpacing.ExtraSmall.toPx()
        val step = width + gap
        val left = (size.width - (width * pageCount + gap * (pageCount - 1))) / 2f
        val top = (size.height - height) / 2f
        val radius = CornerRadius(minOf(height, width) / 2f)
        repeat(pageCount) { index ->
            drawRoundRect(colors.outlineVariant, Offset(left + index * step, top), Size(width, height), radius)
        }
        val page = position().coerceIn(0f, (pageCount - 1).toFloat())
        val visualPage = if (direction > 0f) page else pageCount - 1 - page
        drawRoundRect(colors.primary, Offset(left + visualPage * step, top), Size(width, height), radius)
    })
}

private fun Modifier.appearanceCarouselEdgeFade(): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithContent {
    drawContent()
    val edge = minOf(EviloSpacing.ExtraLarge.toPx(), size.width * 0.1f)
    if (edge > 0f) {
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, edge),
            size = Size(edge, size.height), blendMode = BlendMode.DstIn)
        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - edge, size.width),
            topLeft = Offset(size.width - edge, 0f), size = Size(edge, size.height), blendMode = BlendMode.DstIn)
    }
}

