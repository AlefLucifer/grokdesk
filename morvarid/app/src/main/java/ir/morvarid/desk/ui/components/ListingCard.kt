package ir.morvarid.desk.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.morvarid.desk.analytics.FairLabel
import ir.morvarid.desk.analytics.isOpportunity
import ir.morvarid.desk.ui.theme.Format
import ir.morvarid.desk.ui.theme.LocalExtras
import ir.morvarid.desk.vm.ListingRow

/**
 * One file row, used by the dashboard and the project lists alike so a file never looks
 * different in two places. Layout is fixed in three lines: title, structured facts,
 * price + verdict — that rhythm is what makes a long list scannable.
 */
@Composable
fun ListingCard(
    row: ListingRow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showProject: Boolean = false,
    accentHex: String = "#14B8A6"
) {
    val l = row.listing
    val extras = LocalExtras.current
    val accent = runCatching { Color(android.graphics.Color.parseColor(accentHex)) }
        .getOrDefault(extras.teal)

    GlassCard(modifier = modifier, onClick = onClick) {
        Box(Modifier.fillMaxWidth()) {
            Row {
                // Project colour strip: the eye groups files by it before reading a word.
                Box(
                    Modifier
                        .width(3.dp)
                        .height(46.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (l.areaId == null) extras.secondaryText.copy(alpha = 0.5f) else accent)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        l.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        facts(l),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (row.hot >= 60) {
                    Spacer(Modifier.width(8.dp))
                    Pill("داغ", extras.rose)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            PriceLine(total = l.priceTotal, perMeter = l.pricePerMeter, compact = true)
            Column(horizontalAlignment = Alignment.End) {
                if (showProject && l.areaName.isNotBlank()) {
                    Text(
                        l.areaName,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .padding(horizontal = 2.dp)
                    )
                }
                Text(
                    Format.time(l.firstSeen),
                    style = MaterialTheme.typography.labelMedium,
                    color = extras.secondaryText
                )
            }
        }
        row.fair?.label?.takeIf { it != FairLabel.UNKNOWN }?.let { label ->
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(
                    text = label.text,
                    color = when (label) {
                        FairLabel.GOLD -> extras.gold
                        FairLabel.BELOW -> extras.mint
                        FairLabel.FAIR -> extras.teal
                        FairLabel.ABOVE -> extras.amber
                        else -> extras.rose
                    }
                )
                if (label.isOpportunity && row.fair?.diffPercent != null) {
                    Text(
                        PriceEngineDelta(row),
                        style = MaterialTheme.typography.labelMedium,
                        color = extras.secondaryText,
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(bottom = 2.dp)
                    )
                }
                if (l.isBuyerRequest) Pill("خریدار", extras.sky)
                else if (l.isReady) Pill("آماده", extras.mint)
                else if (l.isPreSale) Pill("پیش‌فروش", extras.gold)
            }
        }
        if (l.matchHint.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                l.matchHint,
                style = MaterialTheme.typography.labelMedium,
                color = extras.amber,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun PriceEngineDelta(row: ListingRow): String =
    ir.morvarid.desk.analytics.PriceEngine.deltaText(row.fair?.diffPercent ?: 0.0)

private fun facts(l: ir.morvarid.desk.data.db.ListingEntity): String = listOfNotNull(
    l.meter?.let { Format.meter(it) },
    l.rooms?.let { Format.rooms(it) },
    l.district?.takeIf { it.isNotBlank() }
).joinToString("  ·  ").ifBlank { "جزئیات نامشخص" }
