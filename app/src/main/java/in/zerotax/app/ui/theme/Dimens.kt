package `in`.zerotax.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// ============================================================================
// ZEROTAX LAYOUT TOKENS (Figma "ZeroTax · Mobile UI kit")
// 4 / 8 pt spacing, 12 pt controls, 20 pt cards, hairline borders, no shadows.
// ============================================================================

object ZeroTaxDimens {
    val ScreenPadding = 16.dp
    val SectionGap = 16.dp
    val CardGap = 12.dp
    val CardPadding = 16.dp
    val CardRadius = 20.dp
    val InnerRadius = 12.dp
    val PillRadius = 8.dp
    val PillHeight = 24.dp
    val CardBorder = 1.dp
    val IconTile = 40.dp
    val IconSize = 20.dp
    val ButtonHeight = 52.dp
    val OutlinedButtonHeight = 48.dp
    val FieldHeight = 56.dp
    val SegmentHeight = 44.dp
}

/** White card, 20 pt corners. */
val ZeroTaxCardShape = RoundedCornerShape(ZeroTaxDimens.CardRadius)

/** Tiles and panels inside a card, text fields, buttons: 12 pt corners. */
val ZeroTaxInnerShape = RoundedCornerShape(ZeroTaxDimens.InnerRadius)

/** Buttons share the control radius. */
val ZeroTaxButtonShape = ZeroTaxInnerShape

/** Status pills and small chips: 8 pt corners. */
val ZeroTaxPillShape = RoundedCornerShape(ZeroTaxDimens.PillRadius)

/** Card hairline: #D4DAD7 on light, Slate700 on dark. */
@Composable
fun zeroTaxCardBorderColor(): Color = if (isSystemInDarkTheme()) Slate700 else Slate300

/** Divider inside cards (#E5EAE7). */
@Composable
fun zeroTaxDividerColor(): Color = if (isSystemInDarkTheme()) Slate800 else Slate200

/** Neutral inner tile on a white card (canvas tint). */
@Composable
fun zeroTaxInnerTileColor(): Color = if (isSystemInDarkTheme()) Slate800 else CanvasWarm
