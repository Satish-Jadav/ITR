package `in`.zerotax.app.ui.filing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.zerotax.app.ui.components.ZeroTaxCard
import `in`.zerotax.app.ui.components.ZeroTaxKeyValueRow
import `in`.zerotax.app.ui.components.ZeroTaxOutlinedButton
import `in`.zerotax.app.ui.components.ZeroTaxPrimaryButton
import `in`.zerotax.app.ui.components.ZeroTaxScreenIntro
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.Rupee

// ============================================================================
// FILING, E-VERIFICATION AND TRACKING (Figma screens after "14 · Notice defense":
// Review your return, Verify with Aadhaar OTP, Aadhaar OTP expired, Verify with
// EVC, Filing acknowledgement, Track your return, Your return is processed,
// Track your refund). Shared pieces first, then the screens that are not part
// of the portal filing stages.
// ============================================================================

/** How the return was e-verified. */
enum class EVerificationMethod(val label: String) {
    AADHAAR_OTP("Aadhaar OTP"),
    EVC("EVC")
}

/** Shows only the last six digits of an acknowledgement number. */
fun maskAcknowledgement(ack: String): String {
    val clean = ack.trim()
    return if (clean.length > 6) "•••••••••" + clean.takeLast(6) else clean
}

/** Shows only the last four digits of a bank account. */
fun maskAccount(bankName: String, accountNumber: String): String? {
    val digits = accountNumber.trim()
    if (digits.isEmpty()) return null
    val tail = "A/C **" + digits.takeLast(4)
    return if (bankName.isBlank()) tail else "${bankName.trim()} $tail"
}

private val FilingStages = listOf("Ingestion", "Compute", "Audit", "File")

/**
 * Four filing stages with the given stage current. Stages before it show a
 * tick; [allDone] ticks the current one too, as on the e-verification screens.
 */
@Composable
fun FilingProgressStepper(
    currentStage: Int,
    modifier: Modifier = Modifier,
    allDone: Boolean = false
) {
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val onBrand = if (isDark) Slate950 else PureWhite
    val idleCircle = if (isDark) Slate800 else Slate200
    val idleText = if (isDark) Slate400 else Slate600
    val idleLine = if (isDark) Slate700 else Slate300

    Column(modifier = modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilingStages.forEachIndexed { index, _ ->
                val done = index < currentStage
                val current = index == currentStage
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (done || current) brand else idleCircle),
                    contentAlignment = Alignment.Center
                ) {
                    if (done) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = onBrand, modifier = Modifier.size(16.dp))
                    } else {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (current) onBrand else idleText
                        )
                    }
                }
                if (index < FilingStages.lastIndex) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .background(if (index < currentStage || (allDone && index < FilingStages.lastIndex)) brand else idleLine)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            FilingStages.forEachIndexed { index, label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (index <= currentStage) MaterialTheme.colorScheme.onSurface else idleText,
                    textAlign = when (index) {
                        0 -> TextAlign.Start
                        FilingStages.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    }
                )
            }
        }
    }
}

/** Dark status card at the top of the acknowledgement and tracking screens. */
@Composable
fun FilingStatusHeroCard(
    statusLabel: String,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    showTick: Boolean = false
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = TrustCardDark,
        shape = ZeroTaxCardShape
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .clip(ZeroTaxPillShape)
                    .background(SageMintPill)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showTick) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = ForestGreenPrimary, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = statusLabel.uppercase(),
                    style = SectionCodeStyle,
                    color = ForestGreenPrimary
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = PureWhite
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Slate300
            )
        }
    }
}

enum class FilingNoteTone { INFO, ALERT }

/** Tinted note with a small caps heading ("What happens next", "Keep your code private"). */
@Composable
fun FilingNoteCard(
    heading: String,
    body: String,
    modifier: Modifier = Modifier,
    tone: FilingNoteTone = FilingNoteTone.INFO
) {
    val isDark = isSystemInDarkTheme()
    val (fill, headingColor) = when (tone) {
        FilingNoteTone.INFO -> (if (isDark) EmeraldSuccessBgDark else SageMintPill) to (if (isDark) SageMintLight else ForestGreenPrimary)
        FilingNoteTone.ALERT -> (if (isDark) CrimsonDangerBgDark else RosePillBg) to (if (isDark) CrimsonDangerDark else RosePillText)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ZeroTaxCardShape)
            .background(fill)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = heading.uppercase(), style = SectionCodeStyle, color = headingColor)
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = if (tone == FilingNoteTone.ALERT) headingColor else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Mint panel with an icon and a short explanation (the "Aadhaar OTP" and "EVC" panels). */
@Composable
fun FilingInfoPanel(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Lock
) {
    val isDark = isSystemInDarkTheme()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ZeroTaxCardShape)
            .background(if (isDark) EmeraldSuccessBgDark else SageMintPill)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        Text(text = body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** One step with a tick when done, or its number when still to come. */
@Composable
fun FilingCheckRow(
    title: String,
    detail: String,
    done: Boolean,
    modifier: Modifier = Modifier,
    number: Int? = null
) {
    val isDark = isSystemInDarkTheme()
    Row(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(
                    if (done) (if (isDark) EmeraldSuccessBgDark else SageMintPill)
                    else (if (isDark) AmberWarningBgDark else AmberPillBg)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (done) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Done",
                    tint = if (isDark) SageMintLight else ForestGreenPrimary,
                    modifier = Modifier.size(14.dp)
                )
            } else {
                Text(
                    text = number?.toString() ?: "•",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDark) AmberWarningDark else AmberPillText
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
            Text(text = detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A step on a filing or refund timeline. */
data class FilingTimelineStep(val title: String, val detail: String, val done: Boolean)

/** Card listing timeline steps, divided by hairlines. */
@Composable
fun FilingTimelineCard(title: String, steps: List<FilingTimelineStep>, modifier: Modifier = Modifier) {
    ZeroTaxCard(modifier = modifier) {
        Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        steps.forEachIndexed { index, step ->
            if (index > 0) HorizontalDivider(color = zeroTaxDividerColor(), thickness = 1.dp)
            FilingCheckRow(title = step.title, detail = step.detail, done = step.done, number = index + 1)
        }
    }
}

/**
 * Six boxes for a one-time code. The digits are typed into one hidden field;
 * each box shows a dot once its digit is entered, so the code is never shown.
 */
@Composable
fun OtpCodeBoxes(
    code: String,
    onCodeChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    length: Int = 6,
    enabled: Boolean = true
) {
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    BasicTextField(
        value = code,
        onValueChange = { input ->
            val digits = input.filter { it.isDigit() }.take(length)
            onCodeChange(digits)
        },
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier.fillMaxWidth(),
        decorationBox = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(length) { index ->
                    val filled = index < code.length
                    val focused = enabled && index == code.length
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(ZeroTaxInnerShape)
                            .background(zeroTaxInnerTileColor())
                            .border(
                                width = if (focused) 1.5.dp else 1.dp,
                                color = if (focused) brand else zeroTaxCardBorderColor(),
                                shape = ZeroTaxInnerShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (!enabled) "–" else if (filled) "•" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    )
}

/** Page frame shared by the filing screens: intro, content, then the two buttons. */
@Composable
fun FilingScreenFrame(
    title: String,
    subtitle: String,
    primaryLabel: String?,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    primaryEnabled: Boolean = true,
    primaryLoading: Boolean = false,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ZeroTaxDimens.ScreenPadding, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ZeroTaxDimens.CardGap)
    ) {
        ZeroTaxScreenIntro(title = title, subtitle = subtitle)
        Spacer(Modifier.height(4.dp))
        content()
        Spacer(Modifier.height(8.dp))
        if (primaryLabel != null) {
            ZeroTaxPrimaryButton(
                text = primaryLabel,
                onClick = onPrimary,
                enabled = primaryEnabled,
                isLoading = primaryLoading,
                modifier = Modifier.fillMaxWidth().height(ZeroTaxDimens.ButtonHeight)
            )
        }
        if (secondaryLabel != null) {
            ZeroTaxOutlinedButton(
                text = secondaryLabel,
                onClick = onSecondary,
                modifier = Modifier.fillMaxWidth().height(ZeroTaxDimens.OutlinedButtonHeight)
            )
        }
        Spacer(Modifier.height(96.dp))
    }
}

// ----------------------------------------------------------------------------
// Verify with EVC
// ----------------------------------------------------------------------------

/**
 * "Verify with EVC". An EVC is a 10-character code generated on the Income
 * Tax Department portal. When [onSubmit] is null, the app has no way to send
 * the code itself, so the screen says where to use it instead of offering a
 * button that does nothing.
 */
@Composable
fun EvcVerificationView(
    evcCode: String,
    onEvcCodeChange: (String) -> Unit,
    onBackToAadhaar: () -> Unit,
    modifier: Modifier = Modifier,
    onSubmit: (() -> Unit)? = null,
    isVerifying: Boolean = false,
    error: String? = null
) {
    FilingScreenFrame(
        title = "Verify with EVC",
        subtitle = "Use an Electronic Verification Code to finish filing.",
        primaryLabel = if (onSubmit != null) "Verify and complete filing" else null,
        onPrimary = { onSubmit?.invoke() },
        primaryEnabled = evcCode.length == 10 && !isVerifying,
        primaryLoading = isVerifying,
        secondaryLabel = "Back to Aadhaar OTP",
        onSecondary = onBackToAadhaar,
        modifier = modifier
    ) {
        FilingProgressStepper(currentStage = 3, allDone = true)
        FilingInfoPanel(
            title = "Electronic Verification Code",
            body = "Use a code generated through an eligible method on the Income Tax Department portal."
        )
        ZeroTaxCard {
            Text(text = "Enter your EVC", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = evcCode,
                onValueChange = { input -> onEvcCodeChange(input.filter { it.isLetterOrDigit() }.take(10).uppercase()) },
                label = { Text("Verification code") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                shape = ZeroTaxInnerShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = if (isSystemInDarkTheme()) SageMintLight else ForestGreenPrimary,
                    unfocusedBorderColor = zeroTaxCardBorderColor()
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = error ?: "Your EVC is a 10-character code.",
                style = MaterialTheme.typography.bodySmall,
                color = if (error != null) RosePillText else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FilingNoteCard(
            heading = if (onSubmit != null) "Don't have a code?" else "Where to use it",
            body = if (onSubmit != null) {
                "Generate an EVC through an available method on the ITD portal, then return here."
            } else {
                "Enter this code on the ITD portal under e-File, e-Verify ITR. This app can't send an EVC for you yet."
            }
        )
    }
}

// ----------------------------------------------------------------------------
// Track your return
// ----------------------------------------------------------------------------

/** Where a filed return stands with the Income Tax Department. */
data class ReturnTrackingInfo(
    val assessmentYear: String,
    val acknowledgementNumber: String,
    val verificationMethod: EVerificationMethod?,
    val isProcessed: Boolean
)

/** "Track your return": the filing timeline from submission to processing. */
@Composable
fun ReturnTrackingView(
    tracking: ReturnTrackingInfo,
    onRefresh: (() -> Unit)?,
    onViewAcknowledgement: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false
) {
    val verified = tracking.verificationMethod != null
    FilingScreenFrame(
        title = "Track your return",
        subtitle = "See where your return stands with the ITD.",
        primaryLabel = if (onRefresh != null) "Refresh filing status" else null,
        onPrimary = { onRefresh?.invoke() },
        primaryLoading = isRefreshing,
        secondaryLabel = "View acknowledgment",
        onSecondary = onViewAcknowledgement,
        modifier = modifier
    ) {
        FilingStatusHeroCard(
            statusLabel = when {
                tracking.isProcessed -> "Processed"
                verified -> "Awaiting processing"
                else -> "Awaiting e-verification"
            },
            showTick = tracking.isProcessed,
            title = "AY ${tracking.assessmentYear} return",
            subtitle = "Acknowledgment no. ${maskAcknowledgement(tracking.acknowledgementNumber)}"
        )
        FilingTimelineCard(
            title = "Filing timeline",
            steps = listOf(
                FilingTimelineStep("Return submitted", "Received by the Income Tax Department.", true),
                FilingTimelineStep(
                    if (verified) "Return e-verified" else "E-verification pending",
                    tracking.verificationMethod?.let { "Verified via ${it.label}." }
                        ?: "Verify within 30 days of filing.",
                    verified
                ),
                FilingTimelineStep(
                    if (tracking.isProcessed) "ITD processed" else "ITD processing",
                    if (tracking.isProcessed) "The department has issued an update." else "Awaiting an update from the department.",
                    tracking.isProcessed
                )
            )
        )
        FilingNoteCard(
            heading = if (verified) "No action needed" else "Action needed",
            body = if (verified) {
                "Check back for a processing update or any request from the department."
            } else {
                "E-verify your return so the department can start processing it."
            },
            tone = if (verified) FilingNoteTone.INFO else FilingNoteTone.ALERT
        )
    }
}

// ----------------------------------------------------------------------------
// Your return is processed
// ----------------------------------------------------------------------------

/** What the department's processing (intimation u/s 143(1)) says. */
data class ProcessedReturnInfo(
    val assessmentYear: String,
    val acknowledgementNumber: String,
    val refundDetermined: Long?,
    val refundAccount: String?,
    val refundCredited: Boolean
)

/** "Your return is processed": processing result and the intimation. */
@Composable
fun ReturnProcessedView(
    processed: ProcessedReturnInfo,
    onTrackRefund: () -> Unit,
    onViewIntimation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasRefund = (processed.refundDetermined ?: 0L) > 0L
    FilingScreenFrame(
        title = "Your return is processed",
        subtitle = "The Income Tax Department has issued an update.",
        primaryLabel = if (hasRefund) "Track refund" else null,
        onPrimary = onTrackRefund,
        secondaryLabel = "View ITD intimation",
        onSecondary = onViewIntimation,
        modifier = modifier
    ) {
        FilingStatusHeroCard(
            statusLabel = "Processed",
            showTick = true,
            title = "AY ${processed.assessmentYear} return",
            subtitle = "Acknowledgment no. ${maskAcknowledgement(processed.acknowledgementNumber)}"
        )
        ZeroTaxCard {
            Text(text = "Processing result", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(4.dp))
            ZeroTaxKeyValueRow(label = "Verification", value = "Completed")
            ZeroTaxKeyValueRow(
                label = if (hasRefund) "Refund determined" else "Refund",
                value = processed.refundDetermined?.let { Rupee(it).toString() } ?: "None"
            )
            processed.refundAccount?.let { ZeroTaxKeyValueRow(label = "Refund bank account", value = it) }
        }
        ZeroTaxCard {
            FilingCheckRow(
                title = "Intimation u/s 143(1)",
                detail = "Review the official tax calculation.",
                done = true
            )
        }
        if (hasRefund) {
            FilingNoteCard(
                heading = if (processed.refundCredited) "Refund credited" else "Refund not credited yet",
                body = if (processed.refundCredited) {
                    "Check your bank statement for the credit from the department."
                } else {
                    "Track your refund to see when it's sent."
                }
            )
        }
    }
}

// ----------------------------------------------------------------------------
// Track your refund
// ----------------------------------------------------------------------------

/** Where a determined refund stands. */
data class RefundTrackingInfo(
    val assessmentYear: String,
    val refundAmount: Long,
    val refundAccount: String?,
    val bankTransferDone: Boolean
)

/** "Track your refund": from processing to the bank credit. */
@Composable
fun RefundTrackingView(
    refund: RefundTrackingInfo,
    onRefresh: (() -> Unit)?,
    onViewProcessedReturn: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false
) {
    FilingScreenFrame(
        title = "Track your refund",
        subtitle = "Follow the refund from the ITD to your bank.",
        primaryLabel = if (onRefresh != null) "Refresh refund status" else null,
        onPrimary = { onRefresh?.invoke() },
        primaryLoading = isRefreshing,
        secondaryLabel = "View processed return",
        onSecondary = onViewProcessedReturn,
        modifier = modifier
    ) {
        FilingStatusHeroCard(
            statusLabel = if (refund.bankTransferDone) "Credited" else "Awaiting transfer",
            showTick = refund.bankTransferDone,
            title = Rupee(refund.refundAmount).toString(),
            subtitle = listOfNotNull("AY ${refund.assessmentYear}", refund.refundAccount).joinToString(" · ")
        )
        FilingTimelineCard(
            title = "Refund timeline",
            steps = listOf(
                FilingTimelineStep("Return processed", "Processing complete.", true),
                FilingTimelineStep("Refund determined", "${Rupee(refund.refundAmount)} is due as shown in your intimation.", true),
                FilingTimelineStep(
                    if (refund.bankTransferDone) "Bank transfer done" else "Bank transfer pending",
                    if (refund.bankTransferDone) "The refund has been sent to your bank." else "The refund has not been credited yet.",
                    refund.bankTransferDone
                )
            )
        )
        FilingNoteCard(
            heading = "No action needed",
            body = "Check back for updates. If the transfer fails, confirm your bank details on the ITD portal."
        )
    }
}
