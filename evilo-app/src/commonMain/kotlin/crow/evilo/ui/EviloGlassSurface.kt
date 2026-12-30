package crow.evilo.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import crow.evilo.appearance.GlassStyle

internal val LocalEviloGlassStyle = staticCompositionLocalOf { GlassStyle.SATIN }

internal val GlassStyle.blurRadius get() = when (this) {
    GlassStyle.SATIN -> 16.dp
    GlassStyle.GLOW, GlassStyle.LIQUID -> 20.dp
    GlassStyle.FROSTED -> 28.dp
    GlassStyle.REFLECTIVE, GlassStyle.PRISM -> 14.dp
    GlassStyle.BLURRED -> 36.dp
    GlassStyle.MICA -> 4.dp
    GlassStyle.ACRYLIC -> 24.dp
    GlassStyle.CRYSTAL -> 8.dp
}

/** Cards and the captured navigation backdrop share the same film, behind their content. */
internal data class GlassMaterial(val surface: Color, val edge: Color, val start: Color, val middle: Color, val end: Color) {
    fun highlight(style: GlassStyle, size: Size): Brush = when (style) {
        GlassStyle.GLOW -> Brush.radialGradient(0f to start, .62f to middle, 1f to end,
            center = Offset(size.width * .12f, 0f), radius = maxOf(size.width, size.height, 1f) * .92f)
        GlassStyle.REFLECTIVE -> Brush.linearGradient(.27f to start, .4f to middle, .56f to end,
            end = Offset(size.width, size.height * .65f))
        GlassStyle.PRISM -> Brush.linearGradient(0f to start, .42f to middle, .58f to middle, 1f to end,
            end = Offset(size.width, size.height * .45f))
        else -> Brush.linearGradient(listOf(start, middle, end))
    }
}

@Composable
internal fun eviloGlassMaterial(base: Color, rim: Color, soft: Boolean = false): GlassMaterial {
    val colors = MaterialTheme.colorScheme
    // A dark theme needs a restrained light reflection, not a black stripe or a white wash.
    val white = if (LocalEviloDarkTheme.current) lerp(colors.surface, Color.White, .18f) else colors.surfaceContainerLowest
    val clear = Color.Transparent
    val primary = colors.primary
    val tertiary = colors.tertiary
    val target = when (LocalEviloGlassStyle.current) {
        GlassStyle.SATIN -> if (soft) GlassMaterial(base, rim, primary.copy(alpha = .045f), white.copy(alpha = .02f), tertiary.copy(alpha = .025f))
            else GlassMaterial(base, rim, white.copy(alpha = .12f), white.copy(alpha = .05f), white.copy(alpha = .02f))
        GlassStyle.GLOW -> GlassMaterial(base, primary.copy(alpha = .22f), primary.copy(alpha = .14f), primary.copy(alpha = .025f), clear)
        GlassStyle.FROSTED -> GlassMaterial(lerp(base, colors.surfaceContainer, .68f), rim, white.copy(alpha = .26f), white.copy(alpha = .14f), clear)
        GlassStyle.LIQUID -> GlassMaterial(base.copy(alpha = .80f), primary.copy(alpha = .33f), primary.copy(alpha = .15f), clear, tertiary.copy(alpha = .13f))
        GlassStyle.REFLECTIVE -> GlassMaterial(lerp(base, colors.surfaceContainerHigh, .62f), rim, clear, white.copy(alpha = .75f), clear)
        GlassStyle.BLURRED -> GlassMaterial(lerp(base, colors.surfaceContainerLow, .4f).copy(alpha = .79f), rim, white.copy(alpha = .18f), clear, primary.copy(alpha = .065f))
        GlassStyle.MICA -> GlassMaterial(lerp(colors.surface, colors.secondary, .12f).copy(alpha = .97f), rim, white.copy(alpha = .06f), clear, clear)
        GlassStyle.ACRYLIC -> GlassMaterial(colors.surfaceContainerHigh.copy(alpha = .93f), colors.outlineVariant, white.copy(alpha = .35f), clear, clear)
        GlassStyle.PRISM -> GlassMaterial(base, tertiary.copy(alpha = .46f), tertiary.copy(alpha = .17f), clear, primary.copy(alpha = .16f))
        GlassStyle.CRYSTAL -> GlassMaterial(base.copy(alpha = .76f), colors.outline.copy(alpha = .42f), clear, clear, clear)
    }
    @Composable fun tint(color: Color): Color = animateColorAsState(color, EviloMotion.componentSpec(), label = "material").value
    return GlassMaterial(tint(target.surface), tint(target.edge), tint(target.start), tint(target.middle), tint(target.end))
}

/** Show the real material over the same two-tone backing in every option. */
@Composable
internal fun EviloGlassSwatch(style: GlassStyle) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val backing = Brush.linearGradient(listOf(colors.primary, colors.tertiary))
    CompositionLocalProvider(LocalEviloGlassStyle provides style) {
        EviloGlassSurface(Modifier.size(36.dp, 28.dp).background(backing, shape), shape = shape,
            containerColor = colors.surface.copy(alpha = .8f)) {}
    }
}

/** One tinted surface with an interior highlight; no transparent shadow layer over its own fill. */
@Composable
internal fun EviloGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    softContent: Boolean = false,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    raised: Boolean = false,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val base = if (containerColor != Color.Unspecified) containerColor
        else if (softContent) lerp(colors.surfaceContainerLowest, colors.background, 0.24f).copy(alpha = 0.86f)
        else colors.surfaceContainer.copy(alpha = 0.92f)
    val rim = if (softContent) colors.primary.copy(alpha = 0.12f) else colors.outlineVariant.copy(alpha = 0.45f)
    val material = eviloGlassMaterial(base, rim, softContent)
    val glass = LocalEviloGlassStyle.current
    val action = if (onClick == null) modifier else modifier.clip(shape).clickable(
        enabled = enabled && LocalEviloPageActive.current, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick,
    )
    // A popup may float over text or artwork without a sampled backdrop. Keep its fill dense.
    Surface(
        modifier = action,
        shape = shape,
        color = if (raised) material.surface.copy(alpha = .98f) else material.surface,
        contentColor = contentColor,
        border = BorderStroke(EviloLayout.BorderWidth, material.edge),
        shadowElevation = if (raised) EviloElevation.Floating else EviloElevation.Flat,
    ) {
        Box(Modifier.drawWithCache {
            val film = material.highlight(glass, size)
            onDrawBehind { drawRect(film) }
        }, propagateMinConstraints = true) { content() }
    }
}
