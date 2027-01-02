package crow.evilo.feature.settings

import androidx.compose.runtime.Composable
import crow.evilo.app.resources.*
import crow.evilo.appearance.GlassStyle
import crow.evilo.appearance.IconTransitionStyle
import crow.evilo.appearance.LayoutTransitionStyle
import crow.evilo.appearance.PageTransitionStyle
import crow.evilo.appearance.PanelTransitionStyle
import crow.evilo.appearance.TextTransitionStyle
import crow.evilo.appearance.ThemeTransitionStyle
import crow.evilo.ui.eviloStringResource as stringResource

// Menus and search share the same localized choices. Presentation order is independent of wire ordinals.
@Composable
internal fun pageMotionChoices() = listOf(
    PageTransitionStyle.SLIDE_FADE to stringResource(Res.string.motion_page_slide_fade),
    PageTransitionStyle.CLASSIC to stringResource(Res.string.motion_page_classic),
    PageTransitionStyle.OFFSET to stringResource(Res.string.motion_page_offset),
    PageTransitionStyle.SLIDE to stringResource(Res.string.motion_page_slide),
    PageTransitionStyle.FADE to stringResource(Res.string.motion_page_fade),
    PageTransitionStyle.RISE to stringResource(Res.string.motion_page_rise),
    PageTransitionStyle.ZOOM to stringResource(Res.string.motion_page_zoom),
    PageTransitionStyle.BLUR to stringResource(Res.string.motion_blur),
    PageTransitionStyle.FLIP to stringResource(Res.string.motion_flip),
    PageTransitionStyle.WIPE to stringResource(Res.string.motion_wipe),
    PageTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun themeMotionChoices() = listOf(
    ThemeTransitionStyle.CIRCLE to stringResource(Res.string.motion_theme_circle),
    ThemeTransitionStyle.DIAMOND to stringResource(Res.string.motion_theme_diamond),
    ThemeTransitionStyle.WIPE to stringResource(Res.string.motion_theme_wipe),
    ThemeTransitionStyle.DIAGONAL to stringResource(Res.string.motion_theme_diagonal),
    ThemeTransitionStyle.DISSOLVE to stringResource(Res.string.motion_theme_dissolve),
    ThemeTransitionStyle.FADE to stringResource(Res.string.motion_page_fade),
    ThemeTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun textMotionChoices() = listOf(
    TextTransitionStyle.ROLL to stringResource(Res.string.motion_text_roll),
    TextTransitionStyle.WIPE to stringResource(Res.string.motion_wipe),
    TextTransitionStyle.DOT_MATRIX to stringResource(Res.string.motion_text_matrix),
    TextTransitionStyle.BLUR to stringResource(Res.string.motion_blur),
    TextTransitionStyle.DECODE to stringResource(Res.string.motion_text_decode),
    TextTransitionStyle.WAVE to stringResource(Res.string.motion_text_wave),
    TextTransitionStyle.FLIP to stringResource(Res.string.motion_flip),
    TextTransitionStyle.ELASTIC to stringResource(Res.string.motion_text_elastic),
    TextTransitionStyle.GLITCH to stringResource(Res.string.motion_text_glitch),
    TextTransitionStyle.FADE to stringResource(Res.string.motion_page_fade),
    TextTransitionStyle.ZOOM to stringResource(Res.string.motion_page_zoom),
    TextTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun iconMotionChoices() = listOf(
    IconTransitionStyle.BOUNCE to stringResource(Res.string.motion_icon_bounce),
    IconTransitionStyle.POP to stringResource(Res.string.motion_icon_pop),
    IconTransitionStyle.ROTATE to stringResource(Res.string.motion_icon_rotate),
    IconTransitionStyle.FLIP to stringResource(Res.string.motion_flip),
    IconTransitionStyle.BLUR to stringResource(Res.string.motion_blur),
    IconTransitionStyle.SLIDE to stringResource(Res.string.motion_page_slide),
    IconTransitionStyle.FADE to stringResource(Res.string.motion_page_fade),
    IconTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun layoutMotionChoices() = listOf(
    LayoutTransitionStyle.SMOOTH to stringResource(Res.string.motion_layout_smooth),
    LayoutTransitionStyle.SNAPPY to stringResource(Res.string.motion_layout_snappy),
    LayoutTransitionStyle.SPRING to stringResource(Res.string.motion_layout_spring),
    LayoutTransitionStyle.GLIDE to stringResource(Res.string.motion_layout_glide),
    LayoutTransitionStyle.LINEAR to stringResource(Res.string.motion_layout_linear),
    LayoutTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun panelMotionChoices() = listOf(
    PanelTransitionStyle.SLIDE_FADE to stringResource(Res.string.motion_page_slide_fade),
    PanelTransitionStyle.FADE to stringResource(Res.string.motion_page_fade),
    PanelTransitionStyle.ZOOM to stringResource(Res.string.motion_page_zoom),
    PanelTransitionStyle.BLUR_RISE to stringResource(Res.string.motion_panel_blur_rise),
    PanelTransitionStyle.NONE to stringResource(Res.string.motion_page_none),
)

@Composable
internal fun glassChoices() = GlassStyle.entries.map { style ->
    style to stringResource(when (style) {
        GlassStyle.SATIN -> Res.string.glass_satin
        GlassStyle.GLOW -> Res.string.glass_glow
        GlassStyle.FROSTED -> Res.string.glass_frosted
        GlassStyle.LIQUID -> Res.string.glass_liquid
        GlassStyle.REFLECTIVE -> Res.string.glass_reflective
        GlassStyle.BLURRED -> Res.string.glass_blurred
        GlassStyle.MICA -> Res.string.glass_mica
        GlassStyle.ACRYLIC -> Res.string.glass_acrylic
        GlassStyle.PRISM -> Res.string.glass_prism
        GlassStyle.CRYSTAL -> Res.string.glass_crystal
    })
}
