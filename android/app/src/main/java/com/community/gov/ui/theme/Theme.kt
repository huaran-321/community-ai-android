package com.community.gov.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val GovColors = lightColorScheme(
    primary = GovBlue,
    onPrimary = Color.White,
    primaryContainer = GovBlueContainer,
    onPrimaryContainer = GovBlueDark,
    secondary = GovGreen,
    onSecondary = Color.White,
    secondaryContainer = GovGreenContainer,
    onSecondaryContainer = Color(0xFF0B3D2C),
    tertiary = GovAmber,
    onTertiary = Color.White,
    tertiaryContainer = GovAmberContainer,
    onTertiaryContainer = Color(0xFF4A2A00),
    error = GovRed,
    onError = Color.White,
    errorContainer = GovRedContainer,
    onErrorContainer = Color(0xFF410E0B),
    background = PageBackground,
    onBackground = TextPrimary,
    surface = CardSurface,
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFFEDF3FB),
    onSurfaceVariant = TextSecondary,
    outline = DividerSoft,
    outlineVariant = DividerSoft,
)

private val GovTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val GovShapes = Shapes(
    extraSmall = RoundedCornerShape(RadiusTag),
    small = RoundedCornerShape(RadiusChip),
    medium = RoundedCornerShape(RadiusBlock),
    large = RoundedCornerShape(RadiusCard),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun CommunityTheme(
    content: @Composable () -> Unit,
) {
    // 政务场景以浅色为主，深色模式暂不做，避免多一套配色影响评审一致性
    MaterialTheme(
        colorScheme = GovColors,
        typography = GovTypography,
        shapes = GovShapes,
        content = content,
    )
}
