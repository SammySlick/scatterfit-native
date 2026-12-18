package com.scatterbrain.scatterfit.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scatterbrain.scatterfit.ui.theme.BorderDefault
import com.scatterbrain.scatterfit.ui.theme.DarkCardSurface
import com.scatterbrain.scatterfit.ui.theme.TealHighlight
import com.scatterbrain.scatterfit.ui.theme.TextForeground
import com.scatterbrain.scatterfit.ui.theme.TextMuted

/**
 * One food entry, everywhere in the app.
 *
 *     Chicken Caesar Wrap
 *     356 kcal · 100 g · Waitrose · 24g P
 *
 * The name owns the whole first line. The second line starts with the calories
 * (MyFitnessPal does the same) and runs on with the serving, the brand and the
 * protein.
 *
 * The calories were pinned to the right edge until 2026-12-18. Sam: "the second
 * row looks like it would be really cramped". It was: a fixed column on the right
 * costs every row a fifth of its width, and with brand + serving + protein the
 * left side then clipped. Putting the number first spends no column at all, so
 * the line is one left-aligned string across the full card. They also dropped the
 * clock from the logged rows and moved it to the name line, where it reads as a
 * timestamp rather than as one more thing in the nutrition line.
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
                    FoodDetailLine(kcal = kcal, detail = detail)
                }
            }
            if (trailing != null) {
                Box(Modifier.padding(start = 4.dp)) { trailing() }
            }
        }
    }
}

/**
 * One nutrition line: the calories first and heavier, then the rest in muted text.
 *
 *     **356 kcal**  ·  100 g · Waitrose · 24g P
 */
@Composable
fun FoodDetailLine(
    kcal: String?,
    detail: String?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 12.sp,
) {
    val text = buildAnnotatedString {
        if (!kcal.isNullOrBlank()) {
            withStyle(SpanStyle(color = TextForeground, fontWeight = FontWeight.SemiBold)) { append(kcal) }
            if (!detail.isNullOrBlank()) append("  \u00b7  ")
        }
        if (!detail.isNullOrBlank()) {
            withStyle(SpanStyle(color = TextMuted)) { append(detail) }
        }
    }
    Text(
        text = text,
        modifier = modifier,
        fontSize = fontSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * A library entry is not a brand. It used to be saved as "Chicken breast (Generic)";
 * a small shield with a tick says the same thing without spending the name on it.
 *
 * The shield is drawn here rather than loaded from an asset (Sam, 2026-12-18: "a
 * little block colour shield with a tick in it. I can design an SVG for it
 * tomorrow"). When that SVG arrives it replaces the two Paths below and nothing else
 * changes.
 *
 * [tickColor] has to match what the badge sits on - the tick is the surface showing
 * through, not a colour of its own.
 */
@Composable
fun GenericBadge(modifier: Modifier = Modifier, tickColor: Color = DarkCardSurface) {
    Canvas(
        modifier = modifier
            .size(width = 14.dp, height = 16.dp)
            .semantics { contentDescription = "Generic food" }
    ) {
        val w = size.width
        val h = size.height
        val shield = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.55f)
            cubicTo(w, h * 0.80f, w * 0.75f, h * 0.94f, w * 0.5f, h)
            cubicTo(w * 0.25f, h * 0.94f, 0f, h * 0.80f, 0f, h * 0.55f)
            close()
        }
        drawPath(shield, TealHighlight)
        val tick = Path().apply {
            moveTo(w * 0.28f, h * 0.50f)
            lineTo(w * 0.44f, h * 0.66f)
            lineTo(w * 0.74f, h * 0.36f)
        }
        drawPath(
            tick,
            tickColor,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
