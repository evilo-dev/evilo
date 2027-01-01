package crow.evilo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import crow.evilo.feature.reader.CatalogCoverArt
import crow.evilo.feature.reader.CatalogCoverPlaceholder
import crow.evilo.feature.reader.CatalogDisplaySettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The initial grid can share one clock. Individual requests only animate while pending. */
@Composable
internal fun rememberCoverMotion(art: CatalogCoverArt, loading: Boolean = true): State<Float>? =
    if (!loading || !art.animated) null else when (art.style) {
        CatalogCoverPlaceholder.SHIMMER -> rememberEviloShimmer()
        CatalogCoverPlaceholder.PEAKS -> rememberPlaceholderLoop(16_000)
        CatalogCoverPlaceholder.ORBIT -> rememberPlaceholderLoop(12_000)
        CatalogCoverPlaceholder.PLAIN -> null
    }

/** Cached vector geometry. A loading card reads its clock only during drawing. */
@Composable
internal fun EviloCoverPlaceholder(art: CatalogCoverArt, modifier: Modifier, loading: Boolean = true,
    phase: State<Float>? = rememberCoverMotion(art, loading)) {
    val colors = MaterialTheme.colorScheme
    val custom = art.colorRgb.takeUnless { it == CatalogDisplaySettings.FollowTheme }?.let { Color(0xFF000000L or it.toLong()) }
    val seed = custom ?: colors.primary
    val ink = if (themeContrast(seed, colors.surface) >= 2.5) seed else lerp(seed, colors.onSurface, .6f)
    val sky = lerp(colors.surface, seed, .18f)
    val horizon = lerp(colors.surface, seed, .38f)
    val accent = if (custom == null) colors.tertiary else lerp(colors.tertiary, ink, .2f)
    val drawing = when (art.style) {
        CatalogCoverPlaceholder.PLAIN -> Modifier.background(custom ?: colors.surfaceContainerHigh)
        CatalogCoverPlaceholder.SHIMMER -> Modifier.background(if (custom == null) colors.surfaceContainerHighest else sky)
            .eviloShimmer(phase, ink.copy(alpha = .15f))
        CatalogCoverPlaceholder.PEAKS -> Modifier.mountainArt(sky, horizon, ink, accent, colors.surface, phase)
        CatalogCoverPlaceholder.ORBIT -> Modifier.orbitArt(sky, horizon, ink, accent, colors.surface, phase)
    }
    Box(modifier.then(drawing))
}

private fun Modifier.mountainArt(sky: Color, horizon: Color, ink: Color, sun: Color, paper: Color,
    phase: State<Float>?) = drawWithCache {
    val w = size.width
    val h = size.height
    val unit = size.minDimension
    val wash = Brush.verticalGradient(listOf(horizon, sky, paper), endY = h.coerceAtLeast(1f))
    val sunCenter = Offset(w * .68f, h * .24f)
    val glow = Brush.radialGradient(listOf(sun.copy(alpha = .42f), sun.copy(alpha = 0f)), sunCenter,
        (unit * .28f).coerceAtLeast(1f))
    fun ridge(vararg points: Float) = Path().apply {
        moveTo(0f, h)
        for (i in points.indices step 2) lineTo(w * points[i], h * points[i + 1])
        lineTo(w, h); close()
    }
    val distant = ridge(0f, .52f, .17f, .38f, .29f, .45f, .43f, .33f, .55f, .42f,
        .75f, .30f, .88f, .41f, .94f, .39f, 1f, .45f)
    val mountain = ridge(0f, .55f, .12f, .48f, .16f, .49f, .34f, .29f, .57f, .53f,
        .61f, .51f, .74f, .59f, .92f, .46f, 1f, .52f)
    val snow = Path().apply {
        moveTo(.215f * w, .43f * h); lineTo(.34f * w, .29f * h); lineTo(.48f * w, .435f * h)
        lineTo(.37f * w, .38f * h); lineTo(.33f * w, .425f * h); lineTo(.30f * w, .38f * h); close()
    }
    val bank = Path().apply {
        moveTo(0f, .55f * h); quadraticTo(w * .16f, h * .56f, w * .48f, h * .66f)
        lineTo(0f, .79f * h); close()
        moveTo(w, .50f * h); quadraticTo(.84f * w, .54f * h, .54f * w, .68f * h)
        lineTo(w, .85f * h); close()
    }
    val foreground = ridge(0f, .72f, .11f, .74f, .32f, .82f, .47f, .81f, .77f, .71f, 1f, .69f)
    val lake = Brush.verticalGradient(listOf(sky, horizon, ink), startY = h * .60f, endY = h.coerceAtLeast(1f))
    val stroke = (unit * .012f).coerceAtLeast(1f)
    val pines = Path().apply {
        for ((x, height) in listOf(.06f to .17f, .14f to .11f, .20f to .08f, .87f to .11f, .93f to .18f)) {
            val base = if (x > .5f) .74f else .79f
            for (i in 0..2) {
                val y = (base - height + height * .23f * i) * h
                val reach = unit * (.023f + .012f * i)
                moveTo(x * w, y); lineTo(x * w - reach, y + height * h * .54f)
                lineTo(x * w + reach, y + height * h * .54f); close()
            }
        }
    }
    onDrawBehind {
        val angle = (phase?.value ?: 0f) * (2f * PI.toFloat())
        drawRect(wash)
        drawCircle(glow, unit * .28f, sunCenter)
        drawCircle(sun, unit * .096f, sunCenter)
        translate(left = w * .048f * sin(angle)) {
            fun cloud(x: Float, y: Float, length: Float) = drawLine(paper, Offset(x * w, y * h),
                Offset((x + length) * w, y * h), stroke * 1.65f, StrokeCap.Round, alpha = .8f)
            cloud(.13f, .18f, .17f); cloud(.22f, .215f, .20f); cloud(.58f, .29f, .26f)
        }
        drawPath(distant, ink, alpha = .32f)
        drawPath(mountain, ink, alpha = .64f)
        drawPath(snow, paper, alpha = .86f)
        drawRect(lake, Offset(0f, h * .60f), Size(w, h * .40f))
        for (i in 0..4) {
            val x = w * (.52f + .03f * sin(angle + i))
            val y = h * (.62f + i * .036f)
            drawLine(paper, Offset(x - w * .064f, y), Offset(x + w * .064f, y), stroke,
                StrokeCap.Round, alpha = .7f - i * .10f)
        }
        drawPath(bank, ink, alpha = .82f)
        drawPath(foreground, ink)
        drawPath(pines, ink)
    }
}

private fun Modifier.orbitArt(sky: Color, horizon: Color, ink: Color, accent: Color, paper: Color,
    phase: State<Float>?) = drawWithCache {
    val unit = size.minDimension
    val center = Offset(size.width * .5f, size.height * .42f)
    val wash = Brush.radialGradient(listOf(sky, horizon), center, (unit * .78f).coerceAtLeast(1f))
    val planet = Brush.linearGradient(listOf(lerp(ink, sky, .52f), ink),
        center - Offset(unit * .14f, unit * .15f), center + Offset(unit * .13f, unit * .16f))
    val line = Stroke((unit * .009f).coerceAtLeast(.8f), cap = StrokeCap.Round)
    val ringStart = center - Offset(.366f * unit, .114f * unit)
    val ringSize = Size(.732f * unit, .228f * unit)
    val stars = listOf(-.29f to -.22f, .26f to -.26f, .32f to .17f, -.13f to .31f, .04f to -.36f,
        -.35f to .025f, .12f to .34f, -.24f to .09f)
    onDrawBehind {
        val angle = (phase?.value ?: .125f) * 2f * PI.toFloat()
        drawRect(wash)
        for ((index, point) in stars.withIndex()) {
            val p = center + Offset(point.first * unit, point.second * unit)
            val twinkle = .67f + .24f * sin(2f * angle + index)
            if (index < 3) {
                val dx = Offset(unit * .024f, 0f)
                val dy = Offset(0f, unit * .032f)
                drawLine(ink, p - dx, p + dx, line.width, StrokeCap.Round, alpha = twinkle)
                drawLine(ink, p - dy, p + dy, line.width, StrokeCap.Round, alpha = twinkle)
            } else drawCircle(ink, unit * .009f, p, alpha = twinkle)
        }
        drawCircle(ink, unit * .302f, center, alpha = .38f, style = line)
        rotate(-28f, center) {
            drawOval(ink, ringStart, ringSize, alpha = .66f, style = line)
            drawCircle(planet, unit * .181f, center)
            drawArc(paper, 20f, 134f, false, center - Offset(.15f * unit, .18f * unit),
                Size(.30f * unit, .18f * unit), alpha = .48f, style = line)
            drawArc(accent, 0f, 180f, false, ringStart, ringSize, style = Stroke(line.width * 1.8f, cap = StrokeCap.Round))
        }
        val offset = Offset(cos(angle), sin(angle)) * (unit * .302f)
        drawCircle(paper, unit * .045f, center + offset)
        drawCircle(accent, unit * .032f, center + offset)
        drawCircle(ink, unit * .017f, center - offset)
    }
}
