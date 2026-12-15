package com.blupie.app.ui.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BlupieColorPalette(
    // Atmospheric cerulean-to-midnight gradient stops (moody, dark ambience)
    val skyHighlight: Color = Color(0xFFB4CEF0),
    val skyIce: Color = Color(0xFF7CA7DC),
    val skyCeruleanLight: Color = Color(0xFF4778BC),
    val skyCeruleanMid: Color = Color(0xFF1F4788),
    val skyCeruleanDeep: Color = Color(0xFF08183A),

    // Ink & text hierarchy
    val inkPrimary: Color = Color(0xFF0B1A36),
    val inkSecondary: Color = Color(0xFF3D5272),
    val inkMuted: Color = Color(0xFF6A7D9B),
    val inkOnPrimary: Color = Color(0xFFFFFFFF),

    // Brand cobalt actions
    val cobaltPrimary: Color = Color(0xFF0D4FD6),
    val cobaltPressed: Color = Color(0xFF093CA8),
    val cobaltSoft: Color = Color(0xFFDCE8FF),

    // Frosted glass surfaces & specular borders
    val glassFillTop: Color = Color(0xAAFFFFFF),
    val glassFillBottom: Color = Color(0x70EEF4FC),
    val glassFillSubtleTop: Color = Color(0x7AFFFFFF),
    val glassFillSubtleBottom: Color = Color(0x47E6EFFA),
    val glassBorderTopLeft: Color = Color(0xCCFFFFFF),
    val glassBorderBottomRight: Color = Color(0x38FFFFFF),
    val glassShadow: Color = Color(0x2A1A3B73),

    // Rangoli & silver coin metallic palette
    val rangoliStroke: Color = Color(0x78FFFFFF),
    val rangoliDot: Color = Color(0x8CFFFFFF),
    val coinHighlight: Color = Color(0xFFF7FAFE),
    val coinLightSilver: Color = Color(0xFFD5E0EE),
    val coinMidSilver: Color = Color(0xFF9EB2CA),
    val coinDarkRim: Color = Color(0xFF5D7390),
    val coinEngravingDark: Color = Color(0xFF6B7F99),

    // Semantic status pills (Screens 7 & 10)
    val successContainer: Color = Color(0xFFD9F3E4),
    val successContent: Color = Color(0xFF137345),
    val pendingContainer: Color = Color(0xFFFDECC8),
    val pendingContent: Color = Color(0xFF9E5B00),
    val failureContainer: Color = Color(0xFFFADCD9),
    val failureContent: Color = Color(0xFFB92E27),
    val pausedContainer: Color = Color(0xFFD9E4FF),
    val pausedContent: Color = Color(0xFF2850B8),
)

val LocalBlupieColors = staticCompositionLocalOf { BlupieColorPalette() }

