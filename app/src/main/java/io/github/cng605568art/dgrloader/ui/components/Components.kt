package io.github.cng605568art.dgrloader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.cng605568art.dgrloader.R
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import kotlin.math.cos
import kotlin.math.sin

/** Wraps a lambda so it is typed as a composable slot (useful inside if/when expressions). */
fun composableBlock(content: @Composable () -> Unit): @Composable () -> Unit = content

@Composable
fun SectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accent: Color = DgrColors.Secondary,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = DgrColors.Surface),
        border = BorderStroke(1.dp, DgrColors.Outline),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
fun StatusIcon(status: CheckStatus?, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    val color by animateColorAsState(
        targetValue = when (status) {
            CheckStatus.OK -> DgrColors.Success
            CheckStatus.WARNING -> DgrColors.Warning
            CheckStatus.ERROR -> DgrColors.Error
            null -> DgrColors.Muted
        },
        animationSpec = tween(350),
        label = "statusColor",
    )
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = status,
            transitionSpec = { (scaleIn(tween(300)) + fadeIn(tween(300))) togetherWith fadeOut(tween(150)) },
            label = "statusIcon",
        ) { target ->
            val icon = when (target) {
                CheckStatus.OK -> DgrIcons.Check
                CheckStatus.WARNING -> DgrIcons.Warning
                CheckStatus.ERROR -> DgrIcons.Close
                null -> DgrIcons.Info
            }
            Icon(icon, contentDescription = target?.name, tint = color, modifier = Modifier.size(size * 0.62f))
        }
    }
}

@Composable
fun CheckRow(title: String, detail: String, status: CheckStatus?, action: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.Top) {
        StatusIcon(status, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) {
                Spacer(Modifier.size(6.dp))
                action()
            }
        }
    }
}

@Composable
fun DisclaimerCard(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(DgrColors.Warning.copy(alpha = 0.16f), DgrColors.Primary.copy(alpha = 0.10f)),
                ),
            )
            .border(1.dp, DgrColors.Warning.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(DgrIcons.Shield, contentDescription = null, tint = DgrColors.Warning, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    stringResource(R.string.disclaimer_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = DgrColors.Warning,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.size(4.dp))
                Text(stringResource(R.string.disclaimer_text), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun FirstLaunchDisclaimerDialog(onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        icon = { Icon(DgrIcons.Shield, contentDescription = null, tint = DgrColors.Warning) },
        title = { Text(stringResource(R.string.disclaimer_title)) },
        text = { Text(stringResource(R.string.disclaimer_text)) },
        confirmButton = { Button(onClick = onAccept) { Text(stringResource(R.string.disclaimer_accept)) } },
    )
}

@Composable
fun LabeledSwitch(title: String, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = DgrColors.Primary.copy(alpha = 0.22f),
                    selectedLabelColor = Color.White,
                ),
            )
        }
    }
}

@Composable
fun SmallActionButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(12.dp)) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text)
    }
}

/** Original app mark: neon hexagon with a play glyph. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f * 0.86f
        val c = center
        fun hexagon(radius: Float): Path = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((60.0 * i) - 90.0)
                val p = Offset(c.x + radius * cos(angle).toFloat(), c.y + radius * sin(angle).toFloat())
                if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
            }
            close()
        }
        drawPath(hexagon(r), DgrColors.Surface)
        drawPath(
            hexagon(r),
            brush = Brush.linearGradient(listOf(DgrColors.Primary, DgrColors.Secondary)),
            style = Stroke(width = r * 0.14f, join = StrokeJoin.Round),
        )
        val t = r * 0.42f
        val play = Path().apply {
            moveTo(c.x - t * 0.55f, c.y - t)
            lineTo(c.x + t, c.y)
            lineTo(c.x - t * 0.55f, c.y + t)
            close()
        }
        drawPath(play, Color.White)
    }
}
