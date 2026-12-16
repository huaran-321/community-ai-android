package com.community.gov.ui.components

import com.community.gov.ui.theme.RadiusCard
import com.community.gov.ui.theme.RadiusBlock
import com.community.gov.ui.theme.RadiusChip
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.community.gov.core.media.QrEncoder
import androidx.compose.ui.unit.sp
import com.community.gov.ui.theme.DividerSoft
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary

@Composable
fun AmountText(amount: Double, color: Color = MaterialTheme.colorScheme.onSurface, size: Int = 20) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text("¥", style = MaterialTheme.typography.bodyMedium, color = color)
        Spacer(Modifier.width(2.dp))
        Text(
            String.format("%.2f", amount),
            fontSize = size.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                if (selected) GovBlue else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(RadiusChip),
            )
            .border(1.dp, if (selected) GovBlue else DividerSoft, RoundedCornerShape(RadiusChip))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else TextSecondary,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun PhotoStrip(count: Int, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(count) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(RadiusChip)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(18.dp))
            }
        }
        Box(
            modifier = Modifier
                .size(56.dp)
                .border(1.dp, DividerSoft, RoundedCornerShape(RadiusChip)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.AddAPhoto, contentDescription = "拍照", tint = TextTertiary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun LocationTimeRow(location: String, time: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(location, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        Spacer(Modifier.weight(1f))
        Text(time, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
    }
}

@Composable
fun QrPlaceholder(code: String, title: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(RadiusCard))
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(200.dp)
                .background(Color.White, RoundedCornerShape(RadiusBlock))
                .border(1.dp, DividerSoft, RoundedCornerShape(RadiusBlock)),
            contentAlignment = Alignment.Center,
        ) {
            val qr = remember(code) { QrEncoder.encode(code, 640) }
            if (qr != null) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = "收款码",
                    modifier = Modifier.size(186.dp),
                )
            } else {
                Text(
                    "二维码生成失败，请直接出示事项编码",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(code, style = MaterialTheme.typography.labelLarge, color = TextSecondary)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(2.dp))
        Text("出示给缴费人扫码 · 一事项一码", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
    }
}

@Composable
fun PayModeRow(modes: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        modes.forEach { mode ->
            ChoiceChip(text = mode, selected = mode == selected, onClick = { onSelect(mode) })
        }
    }
}

@Composable
fun TimelineDot(active: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .background(if (active) GovGreen else DividerSoft, RoundedCornerShape(4.dp)),
    )
}

@Composable
fun FieldLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = TextTertiary)
}
