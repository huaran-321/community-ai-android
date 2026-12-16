package com.community.gov.ui.theme

import androidx.compose.ui.graphics.Color

// 主色板取自需求 PDF 中的移动端原型截图（导航栏与主按钮为 #1F5AAA 一系蓝）
val GovBlue = Color(0xFF1F5AAA)
val GovBlueDark = Color(0xFF143F7C)
val GovBlueLight = Color(0xFF3F86E0)
val GovBlueContainer = Color(0xFFE7F2FB)
val GovGreen = Color(0xFF17A34A)
val GovGreenContainer = Color(0xFFE6F6EC)
val GovAmber = Color(0xFFC77700)
val GovAmberContainer = Color(0xFFFDF1DE)
val GovRed = Color(0xFFB3261E)
val GovRedContainer = Color(0xFFF9DEDC)

// 页头与汇总卡的渐变：蓝→浅蓝（原型里绿色只用作"正常/已缴"语义色）
val GovHeaderGradient = listOf(GovBlue, GovBlueLight)

val PageBackground = Color(0xFFF4F8FD)
val CardSurface = Color(0xFFFFFFFF)
val DividerSoft = Color(0xFFE1EAF5)
val TextPrimary = Color(0xFF121927)
val TextSecondary = Color(0xFF55657C)
val TextTertiary = Color(0xFF8494A8)
