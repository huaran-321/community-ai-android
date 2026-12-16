package com.community.gov.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.community.gov.ui.theme.GovAmber
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovRed

fun moduleIcon(key: String): ImageVector = when (key) {
    "collection" -> Icons.Outlined.QrCode2
    "utility_staff" -> Icons.Outlined.WaterDrop
    "utility_resident" -> Icons.Outlined.Receipt
    "rent" -> Icons.Outlined.Receipt
    "inspection" -> Icons.Outlined.Security
    "patrol" -> Icons.Outlined.Groups
    "agent" -> Icons.Outlined.AutoAwesome
    else -> Icons.Outlined.Widgets
}

fun moduleAccent(key: String): Color = when (key) {
    "collection" -> GovBlue
    "utility_staff", "utility_resident" -> GovGreen
    "rent" -> GovAmber
    "inspection" -> GovRed
    "patrol" -> GovBlue
    "agent" -> GovGreen
    else -> GovBlue
}
