package crow.evilo.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import crow.evilo.ui.EviloCoverPlaceholder
import crow.evilo.ui.rememberCoverMotion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import crow.evilo.app.resources.Res
import crow.evilo.app.resources.source_loading_content
import crow.evilo.model.MediaKind
import crow.evilo.ui.EviloLayout
import crow.evilo.ui.EviloPlaceholder
import crow.evilo.ui.EviloSpacing
import crow.evilo.ui.rememberEviloShimmer

/** The first list request has no titles yet. Loading more never replaces real rows. */
@Composable
internal fun CatalogPlaceholders(display: CatalogDisplaySettings, kind: MediaKind, coverless: Boolean) {
    val shape = RoundedCornerShape(display.coverRadiusDp.dp)
    val loading = org.jetbrains.compose.resources.stringResource(Res.string.source_loading_content)
    val list = display.layout == CatalogLayout.LIST || coverless
    val art = display.coverArt
    val coverPhase = rememberCoverMotion(art, loading = !coverless)
    val phase = when {
        !list && display.cardTitleLayout == CatalogCardTitleLayout.OVERLAY -> null
        !coverless && art.style == CatalogCoverPlaceholder.SHIMMER -> coverPhase
        else -> rememberEviloShimmer()
    }
    Column(Modifier.fillMaxWidth().progressSemantics().semantics { contentDescription = loading },
        verticalArrangement = Arrangement.spacedBy(EviloLayout.CatalogGridGap)) {
        if (list) repeat(5) { index ->
            Row(Modifier.fillMaxWidth().padding(EviloSpacing.Medium), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                if (!coverless) EviloCoverPlaceholder(art, Modifier.width(if (kind == MediaKind.FILM)
                    EviloLayout.CatalogListVideoCoverWidth else EviloLayout.CatalogListCoverWidth)
                    .aspectRatio(catalogCoverRatio(kind)).clip(shape), phase = coverPhase)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(EviloSpacing.Medium)) {
                    EviloPlaceholder(phase, Modifier.fillMaxWidth(if (index % 2 == 0) .78f else .56f).height(EviloSpacing.Large))
                    EviloPlaceholder(phase, Modifier.fillMaxWidth(.4f).height(EviloSpacing.Medium))
                }
            }
        } else repeat(display.columns + 1) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(EviloLayout.CatalogGridGap)) {
                repeat(display.columns) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(EviloSpacing.Small)) {
                        EviloCoverPlaceholder(art, Modifier.fillMaxWidth().aspectRatio(catalogCoverRatio(kind)).clip(shape), phase = coverPhase)
                        if (display.cardTitleLayout == CatalogCardTitleLayout.BELOW) {
                            EviloPlaceholder(phase, Modifier.fillMaxWidth(.74f).height(EviloSpacing.Large))
                            EviloPlaceholder(phase, Modifier.fillMaxWidth(.36f).height(EviloSpacing.Medium))
                        }
                    }
                }
            }
        }
    }
}
