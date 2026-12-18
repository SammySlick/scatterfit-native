package com.scatterbrain.scatterfit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scatterbrain.scatterfit.ui.theme.BorderDefault
import com.scatterbrain.scatterfit.ui.theme.DarkCardSurface
import com.scatterbrain.scatterfit.ui.theme.TealHighlight
import com.scatterbrain.scatterfit.ui.theme.TextForeground
import com.scatterbrain.scatterfit.ui.theme.TextMuted

/**
 * One food entry, everywhere in the app (Sam, 2026-12-17):
 *
 *     Chicken Caesar Wrap
 *     100 g · Waitrose · 24g P                 356 kcal
 *
 * The name owns the whole first line, the numbers sit under it with the calories
 * pinned to the right edge, so a long name is no longer cut short to make room
 * for a number a second line reads just as well.
 *
 * Used by the search results and by the day's logged list, which is why it lives
 * here rather than inside one screen.
 */
@Composable
fun FoodEntryCard(
    name: String,
    kcal: String?,
    detail: String? = null,
    generic: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val cardModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        Modifier.fillMaxWidth()
    }
    Card(
        modifier = cardModifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f, fill = false),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (generic) GenericBadge(Modifier.padding(start = 6.dp))
                }
                if (!detail.isNullOrBlank() || !kcal.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = detail.orEmpty(),
                            modifier = Modifier.weight(1f),
                            fontSize = 12.sp,
                            color = TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!kcal.isNullOrBlank()) {
                            Text(
                                text = kcal,
                                modifier = Modifier.padding(start = 8.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextForeground,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            if (trailing != null) {
                Box(Modifier.padding(start = 4.dp)) { trailing() }
            }
        }
    }
}

/**
 * A library entry is not a brand. It used to be saved as "Chicken breast (Generic)";
 * the small cyan tag says the same thing without spending the name on it.
 */
@Composable
fun GenericBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(TealHighlight.copy(alpha = 0.16f))
            .border(BorderStroke(1.dp, TealHighlight.copy(alpha = 0.55f)), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text("GENERIC", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TealHighlight)
    }
}
