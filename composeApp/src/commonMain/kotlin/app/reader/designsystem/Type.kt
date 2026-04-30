package app.reader.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Display = TextStyle(
    fontWeight = FontWeight.SemiBold,
    fontSize = 32.sp,
    lineHeight = 38.sp,
    letterSpacing = (-0.5).sp,
)

private val Title = TextStyle(
    fontWeight = FontWeight.SemiBold,
    fontSize = 22.sp,
    lineHeight = 28.sp,
    letterSpacing = 0.sp,
)

private val Body = TextStyle(
    fontWeight = FontWeight.Normal,
    fontSize = 16.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.15.sp,
)

private val Label = TextStyle(
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.2.sp,
)

internal val ReaderTypography: Typography = Typography(
    displayLarge = Display.copy(fontSize = 40.sp, lineHeight = 48.sp),
    displayMedium = Display,
    displaySmall = Display.copy(fontSize = 26.sp, lineHeight = 32.sp),
    headlineLarge = Title.copy(fontSize = 26.sp, lineHeight = 32.sp),
    headlineMedium = Title,
    headlineSmall = Title.copy(fontSize = 18.sp, lineHeight = 24.sp),
    titleLarge = Title.copy(fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = Title.copy(fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = Title.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = Body.copy(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = Body,
    bodySmall = Body.copy(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = Label.copy(fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = Label,
    labelSmall = Label.copy(fontSize = 11.sp, lineHeight = 14.sp),
)
