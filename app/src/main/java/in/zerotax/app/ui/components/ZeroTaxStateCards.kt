package `in`.zerotax.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.Rupee

// ============================================================================
// REVIEW AND SECURITY STATES (Figma "Review and security states", extension 02)
// Regime selection, ledger reconciliation and vault access, each with its
// state written in words next to the colour.
// ============================================================================

/** Which regime the taxpayer picked on the regime comparison card. */
enum class TaxRegimeChoice { OLD, NEW }

/**
 * Regime comparison with a selection (kit: "RegimeComparisonCard · Selection").
 *
 * Pass null tax figures while income and deduction data is still coming in;
 * the tiles then read "Awaiting data". The picked tile carries a tick before
 * its label and a brand border, and the line under the card says what the
 * pick means in words.
 */
@Composable
fun ZeroTaxRegimeSelectionCard(
    oldRegimeTax: Long?,
    newRegimeTax: Long?,
    oldRegimeDeductions: Long?,
    selected: TaxRegimeChoice?,
    modifier: Modifier = Modifier,
    onSelect: ((TaxRegimeChoice) -> Unit)? = null
) {
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val awaiting = oldRegimeTax == null || newRegimeTax == null
    val saving = if (!awaiting) (oldRegimeTax!! - newRegimeTax!!) else 0L

    Column(modifier = modifier.fillMaxWidth()) {
        ZeroTaxCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Regime comparison",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(text = "SEC 115BAC", style = SectionCodeStyle, color = Slate600)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RegimeChoiceTile(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    label = "Old regime",
                    tax = oldRegimeTax,
                    caption = when {
                        oldRegimeTax == null -> "Awaiting data"
                        oldRegimeDeductions != null -> "Claimed ${Rupee(oldRegimeDeductions)}"
                        else -> "Itemised deductions"
                    },
                    captionHasTick = false,
                    isSelected = selected == TaxRegimeChoice.OLD && !awaiting,
                    onClick = if (onSelect != null && !awaiting) ({ onSelect(TaxRegimeChoice.OLD) }) else null
                )
                RegimeChoiceTile(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    label = "New regime",
                    tax = newRegimeTax,
                    caption = when {
                        newRegimeTax == null -> "Awaiting data"
                        saving > 0 -> "Save ${Rupee(saving)}"
                        saving < 0 -> "Costs ${Rupee(-saving)} more"
                        else -> "Same tax"
                    },
                    captionHasTick = !awaiting && saving > 0,
                    isSelected = selected == TaxRegimeChoice.NEW && !awaiting,
                    onClick = if (onSelect != null && !awaiting) ({ onSelect(TaxRegimeChoice.NEW) }) else null
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val statusLine = when {
            awaiting -> "Awaiting income and deduction data"
            selected == TaxRegimeChoice.NEW && saving > 0 -> "Selected · Saves ${Rupee(saving)}"
            selected == TaxRegimeChoice.NEW -> "Selected · New regime"
            selected == TaxRegimeChoice.OLD && oldRegimeDeductions != null ->
                "Selected · Claimed ${Rupee(oldRegimeDeductions)}"
            selected == TaxRegimeChoice.OLD -> "Selected · Old regime"
            else -> "No regime selected yet"
        }
        Text(
            text = statusLine,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (awaiting || selected == null) MaterialTheme.colorScheme.onSurfaceVariant else brand,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun RegimeChoiceTile(
    modifier: Modifier,
    label: String,
    tax: Long?,
    caption: String,
    captionHasTick: Boolean,
    isSelected: Boolean,
    onClick: (() -> Unit)?
) {
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val selectedFill = if (isDark) EmeraldSuccessBgDark else SageMintPill
    Column(
        modifier = modifier
            .clip(ZeroTaxInnerShape)
            .background(if (isSelected) selectedFill else zeroTaxInnerTileColor())
            .then(if (isSelected) Modifier.border(1.dp, brand, ZeroTaxInnerShape) else Modifier)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isSelected) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = brand, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isDark) Slate300 else ForestGreenPrimary
            )
        }
        Spacer(Modifier.height(6.dp))
        if (tax != null) {
            Text(
                text = Rupee(tax).toString(),
                style = TabularCurrencyStyle,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        } else {
            Box(
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .width(18.dp)
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant)
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (captionHasTick) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = brand, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = if (tax == null) MaterialTheme.colorScheme.onSurfaceVariant else brand,
                maxLines = 2
            )
        }
    }
}

/** Whether a figure agrees across its sources (kit: "LedgerRow · Reconciliation"). */
enum class ReconciliationStatus { MATCHED, PENDING, MISMATCH, MISSING }

/**
 * A ledger row that says whether its sources agree. [detail] names the
 * sources ("Form 16 agrees with Form 26AS"); [missingSourceName] is the
 * document to add when a source is missing. With a mismatch, pass the
 * difference as [amount] and it shows in the danger colour.
 */
@Composable
fun ZeroTaxReconciliationRow(
    label: String,
    detail: String,
    amount: Long?,
    status: ReconciliationStatus,
    modifier: Modifier = Modifier,
    missingSourceName: String = "Form 16"
) {
    val isDark = isSystemInDarkTheme()
    val amountColor = when (status) {
        ReconciliationStatus.MISMATCH -> if (isDark) CrimsonDangerDark else RosePillText
        ReconciliationStatus.MISSING -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> if (isDark) SageMintLight else ForestGreenPrimary
    }
    val (pillText, pillTone) = when (status) {
        ReconciliationStatus.MATCHED -> "✓ Matched" to BadgeTone.SUCCESS
        ReconciliationStatus.PENDING -> "Pending source sync" to BadgeTone.WARNING
        ReconciliationStatus.MISMATCH -> "Discrepancy · Review source records" to BadgeTone.DANGER
        ReconciliationStatus.MISSING -> "Missing source · Add $missingSourceName" to BadgeTone.NEUTRAL
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (amount != null && status != ReconciliationStatus.MISSING) Rupee(amount).toString() else "—",
                style = MonospaceFigureStyle.copy(fontWeight = FontWeight.SemiBold),
                color = amountColor
            )
        }
        StatutoryBadge(text = pillText, tone = pillTone)
    }
}

/** Access state of the encrypted document vault (kit: "HardwareVaultStatusCard · Access"). */
enum class VaultAccessState(val title: String, val subtitle: String, val statusLabel: String) {
    PROTECTED("Hardware Keystore Secured", "Documents are encrypted on this device", "BIOMETRIC GUARD ON"),
    LOCKED("Vault locked", "Authenticate to open your documents", "AUTHENTICATION REQUIRED"),
    PIN_REQUIRED("Biometrics unavailable", "Use your device PIN to open the vault", "PIN REQUIRED"),
    UNAVAILABLE("Vault unavailable", "Secure storage could not be reached", "TRY AGAIN")
}

/**
 * Dark trust card for the vault. Every state names what to do next in its
 * status line, so access never depends on colour alone.
 */
@Composable
fun ZeroTaxVaultAccessCard(
    state: VaultAccessState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val dotColor = when (state) {
        VaultAccessState.PROTECTED -> SageMintLight
        VaultAccessState.UNAVAILABLE -> RosePillBg
        else -> PureWhite
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(ZeroTaxCardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        color = TrustCardDark,
        shape = ZeroTaxCardShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = null,
                tint = SageMintSubtle,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = PureWhite
                )
                Text(
                    text = state.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Slate300
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = state.statusLabel,
                        style = SectionCodeStyle,
                        color = Slate100
                    )
                }
            }
        }
    }
}
