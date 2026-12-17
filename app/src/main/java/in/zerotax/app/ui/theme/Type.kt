package `in`.zerotax.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.R

// ============================================================================
// ZEROTAX TYPE SYSTEM (Figma "ZeroTax · Mobile UI kit")
// Inter, on a 28 / 22 / 18 / 15 / 14 / 13 / 11 / 9 scale.
// Figures use Inter's tabular numerals ("tnum") so rupee columns line up
// without switching to a monospace face.
// ============================================================================

/** Inter, bundled under res/font (SIL Open Font License 1.1, see docs/licenses). */
val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_bold, FontWeight.ExtraBold),
    Font(R.font.inter_bold, FontWeight.Black)
)

/**
 * Font for amounts, PANs and statutory codes. Screens that used a monospace
 * face now use this, so there is one place to change it.
 */
val FigureFontFamily = InterFontFamily

private const val Tabular = "tnum"

val EnterpriseTypography = Typography(
    // 28 · large display figures and the splash title
    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = Tabular
    ),
    // 28 · screen hero titles
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp
    ),
    // 22 · screen introduction titles
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    // 18 · amounts inside cards, sheet titles
    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = Tabular
    ),
    // 16 · top bar titles
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    // 15 · card titles
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    // 14 · compact card titles
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    // 13 · supporting copy
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    // 12 · card subtitles and helper text
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    ),
    // 14 · text buttons and tabs
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    // 11 · ledger labels, stepper labels
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.1.sp
    ),
    // 10 · pills and nav labels (9 is SectionCodeStyle)
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    )
)

/** 9 sp bold caption for statute references ("SEC 115BAC"). */
val SectionCodeStyle = TextStyle(
    fontFamily = InterFontFamily,
    fontWeight = FontWeight.Bold,
    fontSize = 9.sp,
    lineHeight = 12.sp,
    letterSpacing = 0.4.sp
)

// Tabular figure styles for currency, statutory codes and ledger tables
val MonospaceFigureStyle = TextStyle(
    fontFamily = FigureFontFamily,
    fontWeight = FontWeight.SemiBold,
    fontFeatureSettings = Tabular,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.sp
)

val MonospaceFigureLargeStyle = TextStyle(
    fontFamily = FigureFontFamily,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = Tabular,
    fontSize = 22.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.2).sp
)

val TabularCurrencyStyle = TextStyle(
    fontFamily = FigureFontFamily,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = Tabular,
    fontSize = 18.sp,
    lineHeight = 24.sp
)

val TabularCurrencyLargeStyle = TextStyle(
    fontFamily = FigureFontFamily,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = Tabular,
    fontSize = 28.sp,
    lineHeight = 34.sp,
    letterSpacing = (-0.4).sp
)
