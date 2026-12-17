package `in`.zerotax.app.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.navigation.OnboardingTap
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.CitizenCategory
import `in`.zerotax.core.model.PanEntityDecoder
import `in`.zerotax.core.model.PanEntityType
import `in`.zerotax.core.model.Rupee

/**
 * Sovereign Brand Logo Component for ZeroTax.
 * Outer Sovereign Shield containing the clean, bold Indian Rupee symbol (₹).
 * Designed with zero overlapping checkmarks or clutter so the Rupee icon is pure and prominent.
 */
@Composable
fun ZeroTaxBrandLogo(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    showText: Boolean = false,
    subtitle: String? = "Private Indian Tax Vault"
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height

                // Outer Sovereign Shield Boundary
                val shieldPath = Path().apply {
                    moveTo(w * 0.5f, h * 0.05f)
                    lineTo(w * 0.90f, h * 0.20f)
                    cubicTo(w * 0.90f, h * 0.58f, w * 0.74f, h * 0.84f, w * 0.5f, h * 0.96f)
                    cubicTo(w * 0.26f, h * 0.84f, w * 0.10f, h * 0.58f, w * 0.10f, h * 0.20f)
                    close()
                }

                // Shield background fill with sovereign teal gradient
                drawPath(
                    path = shieldPath,
                    color = ForestGreenPrimary
                )

                // Shield outer border outline
                drawPath(
                    path = shieldPath,
                    color = ForestGreenDark,
                    style = Stroke(
                        width = w * 0.04f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Clean Indian Rupee symbol inside the shield (zero overlapping lines)
            Text(
                text = "₹",
                style = TextStyle(
                    color = Color.White,
                    fontSize = (size.value * 0.48f).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = InterFontFamily,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                modifier = Modifier.padding(bottom = size * 0.04f)
            )
        }

        if (showText) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Zero",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            letterSpacing = (-0.5).sp
                        )
                    )
                    Text(
                        text = "Tax",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            color = ForestGreenPrimary,
                            letterSpacing = (-0.5).sp
                        )
                    )
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Slate500,
                            fontSize = 10.sp,
                            letterSpacing = 0.3.sp
                        )
                    )
                }
            }
        }
    }
}

enum class BadgeTone {
    SUCCESS,
    WARNING,
    DANGER,
    NEUTRAL,
    STATUTORY
}

/**
 * Status pill from the Figma kit: 8 pt corners, 10 sp semibold label, tinted
 * fill and no border (mint = verified, amber = review needed, rose =
 * discrepancy). Status is always written in words, so the dot is off by default.
 */
@Composable
fun StatutoryBadge(
    text: String,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    showIndicatorDot: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val (bgColor, textColor) = when (tone) {
        BadgeTone.SUCCESS -> Pair(
            if (isDark) EmeraldSuccessBgDark else SageMintPill,
            if (isDark) SageMintLight else ForestGreenPrimary
        )
        BadgeTone.WARNING -> Pair(
            if (isDark) AmberWarningBgDark else AmberPillBg,
            if (isDark) AmberWarningDark else AmberPillText
        )
        BadgeTone.DANGER -> Pair(
            if (isDark) CrimsonDangerBgDark else RosePillBg,
            if (isDark) CrimsonDangerDark else RosePillText
        )
        BadgeTone.STATUTORY -> Pair(
            if (isDark) IndigoStatutoryBgDark else IndigoStatutoryBg,
            if (isDark) IndigoStatutoryDark else IndigoStatutory
        )
        BadgeTone.NEUTRAL -> Pair(
            if (isDark) Slate800 else CanvasWarm,
            if (isDark) Slate300 else Slate700
        )
    }

    Box(
        modifier = modifier
            .heightIn(min = 22.dp)
            .clip(ZeroTaxPillShape)
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showIndicatorDot && tone != BadgeTone.NEUTRAL) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(textColor)
                )
            }
            Text(
                text = text,
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun getSafeStatusBarTopInset(): Dp {
    val statusBarPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cutoutPadding = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    val rawInset = maxOf(statusBarPadding, cutoutPadding)
    return if (rawInset > 0.dp) rawInset else 24.dp
}

@Composable
fun EnterpriseTopHeader(
    pan: String,
    assessmentYear: String = "2026-27",
    isVaultEncrypted: Boolean = true,
    userProfile: `in`.zerotax.core.model.UserAuthProfile? = null,
    onSignOut: (() -> Unit)? = null,
    onOpenChatbot: (() -> Unit)? = null,
    onOpenToolkit: (() -> Unit)? = null,
    onOpenAnalytics: (() -> Unit)? = null,
    onOpenNotices: (() -> Unit)? = null,
    onOpenBusinessAudit: (() -> Unit)? = null,
    onOpenNriSuite: (() -> Unit)? = null,
    onOpenCorporateSuite: (() -> Unit)? = null,
    onOpenTrustShield: (() -> Unit)? = null,
    onOpenThinkLikeCa: (() -> Unit)? = null,
    onOpenCaPortal: (() -> Unit)? = null,
    onLockVault: (() -> Unit)? = null,
    onQuickAdd: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val topInset = getSafeStatusBarTopInset()
    val isTopDark = isSystemInDarkTheme()
    val initials = userProfile?.displayName?.split(" ")?.mapNotNull { it.firstOrNull() }?.take(2)?.joinToString("")
        ?: if (pan.isNotBlank()) "SJ" else "ZT"

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (isTopDark) Slate950 else CanvasWarm,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset + 4.dp, bottom = 6.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: ZeroTax Shield Brand Logo + Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZeroTaxBrandLogo(size = 28.dp, showText = false)
                Text(
                    text = "ZeroTax",
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTopDark) PureWhite else Slate900,
                        letterSpacing = (-0.3).sp
                    )
                )
            }

            // Middle: AY 2026-27 pill tag
            Surface(
                shape = ZeroTaxPillShape,
                color = if (isTopDark) Slate800 else SageMintPill
            ) {
                Text(
                    text = "AY $assessmentYear",
                    style = TextStyle(
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTopDark) SageMintLight else ForestGreenPrimary
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            // Right: Green lock icon + Circular Avatar with initials
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Encrypted Vault",
                    tint = if (isTopDark) SageMintLight else ForestGreenPrimary,
                    modifier = Modifier
                        .size(16.dp)
                        .clickable { onLockVault?.invoke() }
                )

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (isTopDark) Slate700 else Slate800)
                        .clickable { onSignOut?.invoke() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = TextStyle(
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PureWhite
                        )
                    )
                }
            }
        }
    }
}

/**
 * WhatsApp-Style End-to-End Encryption Banner
 * Designed to provide instant, recognizable trust and security reassurance to taxpayers.
 */
@Composable
fun WhatsAppEndToEndEncryptionBanner(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    customText: String? = null
) {
    val isDark = isSystemInDarkTheme()
    val bg = if (isDark) EmeraldSuccessBgDark else SageMintPill
    val textCol = if (isDark) SageMintLight else ForestGreenPrimary
    val iconCol = textCol

    Surface(
        shape = ZeroTaxInnerShape,
        color = bg,
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "End-to-End Encrypted",
                tint = iconCol,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = customText ?: "Your tax return and financial data are end-to-end encrypted. No one outside of this device, not even ZeroTax, can read them. Tap to verify.",
                style = TextStyle(
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = textCol,
                    fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                ),
                modifier = Modifier.weight(1f, fill = false)
            )
        }
    }
}

data class DiscreteStepInfo(
    val tap: OnboardingTap,
    val stepNumber: String,
    val labelText: String
)

/**
 * Four-stage filing stepper from the kit ("Stepper · Filing stages"):
 * 28 pt numbered circles, done stages show a tick on brand green, the current
 * stage is brand green with its label in brand, later stages are grey.
 */
@Composable
fun DiscreteStatutoryStepper(
    currentTap: OnboardingTap,
    onStepClick: (OnboardingTap) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val steps = listOf(
        DiscreteStepInfo(OnboardingTap.Tap1IdentityConsent, "1", "Ingestion"),
        DiscreteStepInfo(OnboardingTap.Tap2LiveDiscovery, "2", "Compute"),
        DiscreteStepInfo(OnboardingTap.Tap3NudgeCards, "3", "Audit"),
        DiscreteStepInfo(OnboardingTap.Tap4RegimeShowdown, "4", "File")
    )
    val idleCircle = if (isDark) Slate800 else Slate200
    val idleText = if (isDark) Slate400 else Slate600
    val idleLine = if (isDark) Slate700 else Slate300
    val activeColor = if (isDark) SageMintLight else ForestGreenPrimary
    val activeOn = if (isDark) Slate950 else PureWhite

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        steps.forEachIndexed { index, item ->
            val isCurrent = item.tap == currentTap
            val isCompleted = item.tap.ordinal < currentTap.ordinal
            val stateLabel = when {
                isCompleted -> "done"
                isCurrent -> "current step"
                else -> "not started"
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(64.dp)
                    .clip(ZeroTaxPillShape)
                    .clickable(onClickLabel = "${item.labelText}, $stateLabel") { onStepClick(item.tap) }
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isCurrent || isCompleted) activeColor else idleCircle),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = activeOn,
                            modifier = Modifier.size(14.dp)
                        )
                    } else {
                        Text(
                            text = item.stepNumber,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCurrent) activeOn else idleText
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = item.labelText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isCurrent || isCompleted) activeColor else idleText
                    )
                )
            }

            if (index < steps.size - 1) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 13.dp)
                        .height(2.dp)
                        .background(if (isCompleted) activeColor else idleLine)
                )
            }
        }
    }
}

/**
 * PAN field with the kit's validation states (Empty, Focused, Verifying,
 * Verified, Invalid). The state shows as a pill at the trailing edge and as
 * the border colour, and is always spelled out in words.
 */
@Composable
fun SmartIndividualPanField(
    panValue: String,
    onPanChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    isReadOnly: Boolean = false,
    isVerifying: Boolean = false
) {
    val isDark = isSystemInDarkTheme()
    val decoded = remember(panValue) { PanEntityDecoder.decode(panValue) }
    val dynamicKeyboardType = if (panValue.length in 5..8) KeyboardType.NumberPassword else KeyboardType.Ascii
    val isComplete = panValue.length == 10
    val isNonPersonal = panValue.length >= 4 && !decoded.entityType.isSupportedInPersonalSuite
    val isInvalid = isNonPersonal || (isComplete && !decoded.isValidFormat)
    val isVerified = isComplete && decoded.isValidFormat && !isNonPersonal && !isVerifying

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = panValue,
            onValueChange = { raw ->
                if (!isReadOnly) {
                    val up = raw.uppercase().take(10)
                    val valid = up.indices.all { i -> if (i in 5..8) up[i].isDigit() else up[i].isLetter() }
                    if (valid) onPanChanged(up)
                }
            },
            readOnly = isReadOnly,
            label = {
                Text(
                    "Permanent Account Number (PAN)",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                )
            },
            placeholder = {
                Text(
                    "ABCDE1234F",
                    style = TextStyle(fontFamily = FigureFontFamily, fontSize = 16.sp, letterSpacing = 1.5.sp, color = Slate400)
                )
            },
            trailingIcon = {
                when {
                    isVerifying && isComplete -> Row(
                        modifier = Modifier.padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = ForestGreenPrimary
                        )
                        StatutoryBadge(text = "VERIFYING", tone = BadgeTone.NEUTRAL)
                    }
                    isVerified -> StatutoryBadge(
                        text = "✓ VALID",
                        tone = BadgeTone.SUCCESS,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    isInvalid -> StatutoryBadge(
                        text = "INVALID",
                        tone = BadgeTone.DANGER,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                    else -> {}
                }
            },
            supportingText = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (isNonPersonal) {
                        Text(
                            "${decoded.entityType.title} detected (Personal suite is for 'P' or 'H')",
                            color = if (isDark) CrimsonDangerDark else RosePillText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else if (panValue.length >= 5) {
                        Text(
                            "Entity: ${decoded.entityType.title} • Surname Initial: '${decoded.surnameInitial}'",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate600,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    } else {
                        Text(
                            "5 letters, 4 digits, 1 letter",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate600,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Text(
                        "${panValue.length}/10",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum", color = Slate600)
                    )
                }
            },
            isError = isInvalid,
            textStyle = TextStyle(
                fontFamily = FigureFontFamily,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = dynamicKeyboardType,
                imeAction = ImeAction.Done
            ),
            shape = ZeroTaxInnerShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = if (isDark) Slate850 else PureWhite,
                unfocusedContainerColor = if (isDark) Slate850 else PureWhite,
                disabledContainerColor = if (isDark) Slate800 else CanvasWarm,
                focusedBorderColor = if (isVerified) ForestGreenPrimary else if (isDark) SageMintLight else ForestGreenPrimary,
                unfocusedBorderColor = if (isVerified) ForestGreenPrimary else zeroTaxCardBorderColor(),
                errorBorderColor = if (isDark) CrimsonDangerDark else RosePillText,
                errorLabelColor = if (isDark) CrimsonDangerDark else RosePillText,
                focusedLabelColor = if (isDark) SageMintLight else ForestGreenPrimary,
                unfocusedLabelColor = Slate600,
                cursorColor = ForestGreenPrimary
            ),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        // Real-time entity and eligibility pills
        if (panValue.length >= 4) {
            Spacer(modifier = Modifier.height(6.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                when (decoded.entityType) {
                    PanEntityType.INDIVIDUAL -> {
                        StatutoryBadge(text = "Individual Taxpayer", tone = BadgeTone.SUCCESS)
                        StatutoryBadge(text = "ITR-1 / ITR-2 / ITR-4 Eligible", tone = BadgeTone.STATUTORY)
                        if (isComplete) {
                            StatutoryBadge(text = "Sec 87A Rebate Eligible", tone = BadgeTone.SUCCESS)
                        }
                    }
                    PanEntityType.HUF -> {
                        StatutoryBadge(text = "HUF Entity", tone = BadgeTone.NEUTRAL)
                        StatutoryBadge(text = "ITR-2 / ITR-3 Eligible", tone = BadgeTone.STATUTORY)
                    }
                    PanEntityType.COMPANY -> {
                        StatutoryBadge(text = "Company Entity", tone = BadgeTone.STATUTORY)
                        StatutoryBadge(text = "ITR-6 / ITR-7 Eligible", tone = BadgeTone.STATUTORY)
                    }
                    PanEntityType.FIRM -> {
                        StatutoryBadge(text = "Partnership / LLP", tone = BadgeTone.STATUTORY)
                        StatutoryBadge(text = "ITR-5 / ITR-4 Eligible", tone = BadgeTone.STATUTORY)
                    }
                    PanEntityType.TRUST -> {
                        StatutoryBadge(text = "Trust / NGO", tone = BadgeTone.STATUTORY)
                        StatutoryBadge(text = "ITR-7 Eligible", tone = BadgeTone.STATUTORY)
                    }
                    PanEntityType.AOP, PanEntityType.BOI, PanEntityType.LOCAL_AUTHORITY, PanEntityType.ARTIFICIAL_JURIDICAL -> {
                        StatutoryBadge(text = decoded.entityType.title, tone = BadgeTone.STATUTORY)
                        StatutoryBadge(text = "ITR-5 Eligible", tone = BadgeTone.STATUTORY)
                    }
                    else -> {
                        StatutoryBadge(text = decoded.entityType.title, tone = BadgeTone.WARNING)
                    }
                }
            }
        }
    }
}

/**
 * Age bracket selector as a segmented control (kit: AgeSelector, 44dp).
 * Updates the old-regime basic exemption limit (₹2.5L / ₹3.0L / ₹5.0L)
 * and unlocks Section 80TTB for senior citizens.
 */
@Composable
fun CitizenCategoryAgeSelector(
    selectedCategory: CitizenCategory,
    onCategoryChanged: (CitizenCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary

    ZeroTaxCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Age category",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            val exemptionText = when (selectedCategory) {
                CitizenCategory.REGULAR_BELOW_60 -> "₹2.5L basic limit"
                CitizenCategory.SENIOR_60_TO_79 -> "₹3.0L basic limit"
                CitizenCategory.SUPER_SENIOR_80_PLUS -> "₹5.0L basic limit"
            }
            StatutoryBadge(
                text = exemptionText,
                tone = if (selectedCategory == CitizenCategory.REGULAR_BELOW_60) BadgeTone.NEUTRAL else BadgeTone.SUCCESS
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        val segments = listOf(
            Triple(CitizenCategory.REGULAR_BELOW_60, "General", "Below 60"),
            Triple(CitizenCategory.SENIOR_60_TO_79, "Senior", "60 to 79"),
            Triple(CitizenCategory.SUPER_SENIOR_80_PLUS, "Super senior", "80 and above")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ZeroTaxDimens.SegmentHeight)
                .clip(ZeroTaxInnerShape)
                .background(zeroTaxInnerTileColor())
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            segments.forEach { (cat, label, ageLabel) ->
                val isSelected = selectedCategory == cat
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) (if (isDark) Slate700 else PureWhite) else Color.Transparent)
                        .then(
                            if (isSelected) Modifier.border(1.dp, zeroTaxCardBorderColor(), RoundedCornerShape(8.dp))
                            else Modifier
                        )
                        .clickable(onClickLabel = "Select $label, age $ageLabel") { onCategoryChanged(cat) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) brand else Slate600,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        val ageCaption = when (selectedCategory) {
            CitizenCategory.REGULAR_BELOW_60 -> "Below 60 years. Basic exemption ₹2,50,000 under the old regime."
            CitizenCategory.SENIOR_60_TO_79 -> "60 to 79 years. Basic exemption ₹3,00,000 under the old regime."
            CitizenCategory.SUPER_SENIOR_80_PLUS -> "80 years and above. Basic exemption ₹5,00,000 under the old regime."
        }
        Text(
            text = ageCaption,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (selectedCategory != CitizenCategory.REGULAR_BELOW_60) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroTaxInnerShape)
                    .background(if (isDark) EmeraldSuccessBgDark else SageMintPill)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = brand,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Enhanced Section 80D limit (₹50,000) & Section 80TTB interest deduction (up to ₹50,000) auto-applied.",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = brand
                )
            }
        }
    }
}

@Composable
fun EnterpriseLedgerRow(
    label: String,
    statutoryRef: String? = null,
    amount: Long,
    isDeduction: Boolean = false,
    isHighlighted: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = label,
                style = if (isHighlighted) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        else MaterialTheme.typography.bodyMedium,
                color = if (isHighlighted) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (statutoryRef != null) {
                Spacer(Modifier.width(6.dp))
                StatutoryBadge(text = statutoryRef, tone = BadgeTone.NEUTRAL)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = (if (isDeduction && amount > 0) "- " else "") + Rupee(amount).toString(),
            style = if (isHighlighted) MonospaceFigureLargeStyle.copy(fontSize = 16.sp)
                    else MonospaceFigureStyle,
            color = if (isHighlighted) (if (isDark) SageMintLight else ForestGreenPrimary)
                    else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun Section270AStatutoryOverrideDialog(
    fieldName: String,
    verifiedSystemValueRupees: Long,
    userProposedValueRupees: Long,
    onConfirmOverrideWithAuditLog: (statutoryReasonCode: String) -> Unit,
    onCancelAndRestoreVerifiedValue: () -> Unit
) {
    var declarationChecked by remember { mutableStateOf(false) }

    ZeroTaxBottomSheet(
        onDismissRequest = onCancelAndRestoreVerifiedValue
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(CrimsonDanger)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Statutory Override Notice (Sec 270A)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = CrimsonDanger
                )
            }
            IconButton(onClick = onCancelAndRestoreVerifiedValue) {
                Icon(Icons.Default.Close, contentDescription = "Close")
            }
        }

        Spacer(Modifier.height(14.dp))

        Text(
            text = "You are reducing $fieldName from the authoritative verified figure of ${Rupee(verifiedSystemValueRupees)} down to ${Rupee(userProposedValueRupees)}.",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(12.dp))
        Card(
            shape = ZeroTaxInnerShape,
            colors = CardDefaults.cardColors(containerColor = CrimsonDangerBg)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = "Statutory Penalties under Income-tax Act, 1961:",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = CrimsonDanger
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "• Section 270A(1): 50% penalty on tax payable on under-reported income.\n• Section 270A(8): 200% penalty for misreporting of income.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CrimsonDanger
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth()
        ) {
            Checkbox(
                checked = declarationChecked,
                onCheckedChange = { declarationChecked = it },
                modifier = Modifier.size(20.dp).padding(top = 2.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "I possess verified documentary evidence justifying this difference and take legal liability under Section 140.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onCancelAndRestoreVerifiedValue,
                shape = ZeroTaxButtonShape,
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("Retain Verified", style = MaterialTheme.typography.labelLarge)
            }
            Button(
                enabled = declarationChecked,
                onClick = { onConfirmOverrideWithAuditLog("USER_DOCUMENTED_OVERRIDE_SEC_140") },
                shape = ZeroTaxButtonShape,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonDanger),
                modifier = Modifier.weight(1.2f).height(48.dp)
            ) {
                Text("Log Reason & Override", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun RegimeComparisonInstitutionalCard(
    newRegimeTax: Long,
    oldRegimeTax: Long,
    newNormalGti: Long,
    oldNormalGti: Long,
    newDeductions: Long,
    oldDeductions: Long,
    newRebate87A: Long,
    oldRebate87A: Long,
    modifier: Modifier = Modifier
) {
    val taxDelta = oldRegimeTax - newRegimeTax
    val isNewBetter = taxDelta >= 0
    val isDark = isSystemInDarkTheme()
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val selectedTile = if (isDark) EmeraldSuccessBgDark else SageMintPill

    ZeroTaxCard(
        modifier = modifier.animateContentSize(
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Regime comparison",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "SEC 115BAC · AY 2026-27",
                    style = SectionCodeStyle,
                    color = Slate600
                )
            }
            StatutoryBadge(
                text = if (isNewBetter) "New regime best" else "Old regime best",
                tone = BadgeTone.SUCCESS
            )
        }

        Spacer(Modifier.height(12.dp))

        @Composable
        fun RegimeTile(
            tileModifier: Modifier,
            label: String,
            tax: Long,
            caption: String,
            isRecommended: Boolean,
            animLabel: String
        ) {
            Column(
                modifier = tileModifier
                    .clip(ZeroTaxInnerShape)
                    .background(if (isRecommended) selectedTile else zeroTaxInnerTileColor())
                    .then(
                        if (isRecommended) Modifier.border(1.dp, brand, ZeroTaxInnerShape) else Modifier
                    )
                    .padding(12.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isRecommended) brand else Slate600
                )
                Spacer(Modifier.height(4.dp))
                AnimatedContent(
                    targetState = tax,
                    transitionSpec = {
                        (slideInVertically(tween(300)) { it / 2 } + fadeIn(tween(250)))
                            .togetherWith(slideOutVertically(tween(200)) { -it / 2 } + fadeOut(tween(150)))
                    },
                    label = animLabel
                ) { value ->
                    Text(
                        text = Rupee(value).toString(),
                        style = TabularCurrencyStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isRecommended) brand else Slate600,
                    maxLines = 2
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RegimeTile(
                tileModifier = Modifier.weight(1f).fillMaxHeight(),
                label = "Old regime",
                tax = oldRegimeTax,
                caption = "Deductions ${Rupee(oldDeductions)}",
                isRecommended = !isNewBetter,
                animLabel = "OldRegimeTaxAnimated"
            )
            RegimeTile(
                tileModifier = Modifier.weight(1f).fillMaxHeight(),
                label = "New regime",
                tax = newRegimeTax,
                caption = if (newRebate87A > 0) "Includes Sec 87A rebate" else "Std deduction ₹75,000",
                isRecommended = isNewBetter,
                animLabel = "NewRegimeTaxAnimated"
            )
        }

        Spacer(Modifier.height(12.dp))

        val savingsText = if (isNewBetter) {
            "Choosing the new regime saves ${Rupee(taxDelta)} under AY 2026-27 rules"
        } else {
            "Choosing the old regime saves ${Rupee(-taxDelta)} through itemised deductions"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = brand,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = savingsText,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = brand
            )
        }
    }
}

// ============================================================================
// STANDARDIZED ZERO TAX ENTERPRISE BRAND COMPONENTS
// ============================================================================

/**
 * Standardized Top App Bar for all secondary and tool screens.
 * Embodies the Sovereign Shield logo, high-contrast titles, and PAN identity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroTaxTopAppBar(
    title: String,
    subtitle: String? = null,
    pan: String? = null,
    onBack: (() -> Unit)? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.STATUTORY,
    actions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier
) {
    val topInset = getSafeStatusBarTopInset()
    TopAppBar(
        modifier = modifier,
        windowInsets = WindowInsets(top = topInset),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                ZeroTaxBrandLogo(size = 28.dp, showText = false)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (badgeText != null) {
                            Spacer(Modifier.width(6.dp))
                            StatutoryBadge(text = badgeText, tone = badgeTone)
                        }
                    }
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            ),
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        },
        actions = {
            if (!pan.isNullOrBlank()) {
                StatutoryBadge(text = "PAN $pan", tone = BadgeTone.STATUTORY)
                Spacer(Modifier.width(8.dp))
            }
            actions()
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (isSystemInDarkTheme()) Slate950 else CanvasWarm,
            scrolledContainerColor = if (isSystemInDarkTheme()) Slate950 else CanvasWarm
        )
    )
}

/**
 * Primary button from the kit: flat forest green, 52dp, 12dp radius.
 * States: default, pressed (darker green), disabled (Slate100 with muted
 * label), loading (spinner beside the label, not clickable).
 */
@Composable
fun ZeroTaxPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    val isDark = isSystemInDarkTheme()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val baseContainer = containerColor ?: if (isDark) ButtonPrimaryBgDark else ButtonPrimaryBg
    val pressedContainer = if (containerColor == null) ForestGreenPressed else baseContainer.copy(alpha = 0.88f)
    val effectiveContentColor = contentColor ?: if (isDark) ButtonPrimaryTextDark else ButtonPrimaryText
    val disabledContainer = if (isDark) Slate800 else Slate100
    val disabledContent = if (isDark) Slate500 else Slate600

    val isInteractive = enabled && !isLoading
    val targetContainer = when {
        !enabled -> disabledContainer
        isPressed -> pressedContainer
        else -> baseContainer
    }
    val animatedContainer by animateColorAsState(targetContainer, tween(120), label = "PrimaryButtonContainer")
    val labelColor = if (enabled) effectiveContentColor else disabledContent

    Surface(
        onClick = onClick,
        enabled = isInteractive,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ZeroTaxDimens.ButtonHeight),
        shape = ZeroTaxButtonShape,
        color = animatedContainer,
        contentColor = labelColor,
        interactionSource = interactionSource
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = labelColor,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                } else if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor
                    )
                )
                if (!isLoading && trailingIcon != null) {
                    Spacer(Modifier.width(8.dp))
                    trailingIcon()
                }
            }
        }
    }
}

/**
 * Outlined button from the kit: white, hairline border, ink label, 48dp.
 * States: default, focused (brand border), pressed (canvas fill),
 * disabled (muted label and border), loading (spinner, not clickable).
 */
@Composable
fun ZeroTaxOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    borderColor: Color? = null,
    contentColor: Color? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    val isDark = isSystemInDarkTheme()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val restingBorder = borderColor ?: if (isDark) ButtonOutlinedBorderDark else ButtonOutlinedBorder
    val effectiveBorder = when {
        !enabled -> if (isDark) Slate800 else Slate200
        isFocused -> brand
        else -> restingBorder
    }
    val effectiveContentColor = contentColor ?: if (isDark) ButtonOutlinedTextDark else ButtonOutlinedText
    val disabledContentColor = if (isDark) Slate500 else Slate400
    val restingSurface = if (isDark) Slate850 else PureWhite
    val pressedSurface = if (isDark) Slate800 else CanvasWarm
    val surfaceColor by animateColorAsState(
        if (enabled && isPressed) pressedSurface else restingSurface,
        tween(120),
        label = "OutlinedButtonSurface"
    )
    val labelColor = if (enabled) effectiveContentColor else disabledContentColor

    Surface(
        onClick = onClick,
        enabled = enabled && !isLoading,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ZeroTaxDimens.OutlinedButtonHeight),
        shape = ZeroTaxButtonShape,
        color = surfaceColor,
        contentColor = labelColor,
        border = BorderStroke(if (isFocused) 2.dp else ZeroTaxDimens.CardBorder, effectiveBorder),
        interactionSource = interactionSource
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = brand,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                } else if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor
                    )
                )
                if (!isLoading && trailingIcon != null) {
                    Spacer(Modifier.width(8.dp))
                    trailingIcon()
                }
            }
        }
    }
}

/**
 * Secondary button from the kit: soft mint fill, brand label, no border.
 */
@Composable
fun ZeroTaxSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null
) {
    val isDark = isSystemInDarkTheme()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val secondaryBg = if (isDark) ButtonSecondaryBgDark else ButtonSecondaryBg
    val pressedBg = if (isDark) Slate700 else SageMintSubtle
    val secondaryText = if (isDark) ButtonSecondaryTextDark else ButtonSecondaryText
    val bg by animateColorAsState(
        when {
            !enabled -> if (isDark) Slate800 else Slate100
            isPressed -> pressedBg
            else -> secondaryBg
        },
        tween(120),
        label = "SecondaryButtonBg"
    )
    val labelColor = if (enabled) secondaryText else if (isDark) Slate500 else Slate600

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ZeroTaxDimens.OutlinedButtonHeight),
        shape = ZeroTaxButtonShape,
        color = bg,
        contentColor = labelColor,
        interactionSource = interactionSource
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor
                    )
                )
            }
        }
    }
}

/**
 * Card with an icon tile, title and optional pill, following the kit's
 * card header pattern.
 */
@Composable
fun ZeroTaxEntityCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.STATUTORY,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    ZeroTaxCard(modifier = modifier, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZeroTaxIconTile(icon = icon)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (badgeText != null) {
                Spacer(Modifier.width(8.dp))
                StatutoryBadge(text = badgeText, tone = badgeTone)
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/**
 * The kit's card: white, 20dp corners, 1dp hairline border, no shadow,
 * 16dp padding.
 */
@Composable
fun ZeroTaxCard(
    modifier: Modifier = Modifier,
    accentBorderColor: Color? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    shape: RoundedCornerShape = ZeroTaxCardShape,
    contentPadding: PaddingValues = PaddingValues(ZeroTaxDimens.CardPadding),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val effectiveBorderColor = accentBorderColor ?: zeroTaxCardBorderColor()
    val border = if (effectiveBorderColor != Color.Transparent) {
        BorderStroke(ZeroTaxDimens.CardBorder, effectiveBorderColor)
    } else null

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = border
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            border = border
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * Action card for one-tap steps (Form 16 upload, portal sync, Account
 * Aggregator). Kit style: icon tile, 15sp title, 12sp description, chevron.
 */
@Composable
fun ZeroTaxActionCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.STATUTORY,
    iconTint: Color? = null,
    iconBgColor: Color? = null,
    accentBorderColor: Color? = null,
    containerColor: Color? = null
) {
    val isDark = isSystemInDarkTheme()
    ZeroTaxCard(
        modifier = modifier,
        accentBorderColor = accentBorderColor,
        containerColor = containerColor ?: MaterialTheme.colorScheme.surface,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ZeroTaxIconTile(icon = icon, tint = iconTint, background = iconBgColor)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeText != null) {
                        StatutoryBadge(text = badgeText, tone = badgeTone)
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isDark) Slate400 else Slate600,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Stat card from the kit ("Net tax payable"): caption, large tabular rupee
 * figure, optional pill (for example a due date) and a supporting line.
 */
@Composable
fun ZeroTaxStatCard(
    title: String,
    amountRupees: Long,
    subtitle: String? = null,
    tone: BadgeTone = BadgeTone.NEUTRAL,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    ZeroTaxCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (badgeText != null) {
                Spacer(Modifier.width(8.dp))
                StatutoryBadge(text = badgeText, tone = tone)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "₹" + Rupee.formatInr(amountRupees),
            style = TabularCurrencyLargeStyle.copy(fontSize = 26.sp),
            color = when (tone) {
                BadgeTone.SUCCESS -> if (isDark) SageMintLight else ForestGreenPrimary
                BadgeTone.DANGER -> if (isDark) CrimsonDangerDark else RosePillText
                BadgeTone.WARNING, BadgeTone.STATUTORY, BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurface
            }
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Section header: icon tile, 15sp title, optional pill and supporting line.
 */
@Composable
fun ZeroTaxSectionHeader(
    title: String,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.STATUTORY,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ZeroTaxIconTile(icon = icon ?: Icons.Default.CorporateFare)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (badgeText != null) {
            Spacer(Modifier.width(8.dp))
            StatutoryBadge(text = badgeText, tone = badgeTone)
        }
    }
}

/**
 * Text field in the kit style: white, 12dp corners, hairline border,
 * brand border when focused, rose border and message on error, canvas fill
 * when read-only or disabled.
 */
@Composable
fun ZeroTaxTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    helperText: String? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle? = null
) {
    val isDark = isSystemInDarkTheme()
    val containerBg = if (isDark) Slate850 else PureWhite
    val mutedBg = if (isDark) Slate800 else CanvasWarm
    val brand = if (isDark) SageMintLight else ForestGreenPrimary
    val danger = if (isDark) CrimsonDangerDark else RosePillText

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = Slate400) } },
            modifier = Modifier.fillMaxWidth(),
            shape = ZeroTaxInnerShape,
            isError = isError,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            prefix = prefix,
            suffix = suffix,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = if (readOnly) mutedBg else containerBg,
                unfocusedContainerColor = if (readOnly) mutedBg else containerBg,
                disabledContainerColor = mutedBg,
                errorContainerColor = containerBg,
                focusedBorderColor = if (readOnly) zeroTaxCardBorderColor() else brand,
                unfocusedBorderColor = zeroTaxCardBorderColor(),
                disabledBorderColor = zeroTaxDividerColor(),
                errorBorderColor = danger,
                focusedLabelColor = brand,
                unfocusedLabelColor = Slate600,
                errorLabelColor = danger,
                cursorColor = brand,
                errorCursorColor = danger
            ),
            textStyle = textStyle ?: MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
        )
        if (isError && errorMessage != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = danger,
                modifier = Modifier.padding(start = 4.dp)
            )
        } else if (helperText != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = helperText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

/**
 * Rupee amount field with the kit's states: empty, focused, filled,
 * out of range (pass maxAmount, or isOutOfRange with a message) and
 * read-only.
 */
@Composable
fun ZeroTaxAmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    helperText: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    maxAmount: Long? = null,
    isOutOfRange: Boolean = false,
    outOfRangeMessage: String? = null
) {
    val isDark = isSystemInDarkTheme()
    val enteredAmount = value.toLongOrNull()
    val exceedsMax = maxAmount != null && enteredAmount != null && enteredAmount > maxAmount
    val showError = isOutOfRange || exceedsMax
    val message = outOfRangeMessage ?: maxAmount?.let { "Up to ₹${Rupee.formatInr(it)} is allowed here" }

    ZeroTaxTextField(
        value = value,
        onValueChange = { input ->
            if (input.all { it.isDigit() }) onValueChange(input)
        },
        label = label,
        modifier = modifier,
        helperText = helperText,
        isError = showError,
        errorMessage = if (showError) message else null,
        enabled = enabled,
        readOnly = readOnly,
        prefix = {
            Text(
                "₹ ",
                fontWeight = FontWeight.SemiBold,
                color = if (isDark) SageMintLight else ForestGreenPrimary
            )
        },
        trailingIcon = if (readOnly) {
            {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Read only",
                    tint = Slate600,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MonospaceFigureStyle.copy(fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
    )
}

/**
 * Key and value row in the kit's ledger style.
 */
@Composable
fun ZeroTaxKeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    sublabel: String? = null,
    isHighlighted: Boolean = false,
    valueColor: Color? = null,
    badgeText: String? = null,
    badgeTone: BadgeTone = BadgeTone.NEUTRAL
) {
    val isDark = isSystemInDarkTheme()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = label,
                    style = if (isHighlighted) MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    else MaterialTheme.typography.bodyMedium,
                    color = if (isHighlighted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (badgeText != null) {
                    StatutoryBadge(text = badgeText, tone = badgeTone)
                }
            }
            if (sublabel != null) {
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = if (isHighlighted) MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
            else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
            color = valueColor ?: if (isHighlighted) (if (isDark) SageMintLight else ForestGreenPrimary) else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End
        )
    }
}

/**
 * Standardized ZeroTax Bottom Sheet Popup.
 * Core Design Invariant:
 * 1. Always opens full-width across the device screen from the bottom (ModalBottomSheet)
 * 2. Top corners have a smooth curve (24.dp)
 * 3. Body content is completely scrollable so no text, input, or button is ever cut off
 * 4. Includes an ergonomic drag handle and safe area navigation bar insets
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroTaxBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    ZeroTaxBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrollable = scrollable,
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroTaxBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                width = 44.dp,
                height = 4.dp
            )
        },
        modifier = modifier.fillMaxWidth()
    ) {
        if (scrollable) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 36.dp)
                    .navigationBarsPadding(),
                content = content
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 36.dp)
                    .navigationBarsPadding(),
                content = content
            )
        }
    }
}

/**
 * The kit's icon tile: 40dp mint square with 12dp corners and a 20dp icon.
 */
@Composable
fun ZeroTaxIconTile(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    background: Color? = null,
    size: Dp = ZeroTaxDimens.IconTile,
    iconSize: Dp = ZeroTaxDimens.IconSize
) {
    val isDark = isSystemInDarkTheme()
    Box(
        modifier = modifier
            .size(size)
            .clip(ZeroTaxInnerShape)
            .background(background ?: if (isDark) EmeraldSuccessBgDark else SageMintPill),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint ?: if (isDark) SageMintLight else ForestGreenPrimary,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Screen intro from the kit: 22sp semibold title with a 13sp supporting line.
 */
@Composable
fun ZeroTaxScreenIntro(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** States of a document in the vault (kit: VaultCard). */
enum class DocumentStatus(val label: String, val tone: BadgeTone) {
    PROCESSING("Processing", BadgeTone.NEUTRAL),
    VERIFIED("✓ Parsed", BadgeTone.SUCCESS),
    NEEDS_REVIEW("Needs review", BadgeTone.WARNING),
    REJECTED("Rejected", BadgeTone.DANGER)
}

/**
 * Document card from the kit's VaultCard: icon tile, document name, a short
 * detail line and a status pill. Processing shows a thin progress bar.
 */
@Composable
fun ZeroTaxDocumentStatusCard(
    title: String,
    status: DocumentStatus,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector = Icons.Default.Description,
    onClick: (() -> Unit)? = null
) {
    val isDark = isSystemInDarkTheme()
    val (tileBg, tileTint) = when (status) {
        DocumentStatus.PROCESSING -> (if (isDark) Slate800 else CanvasWarm) to Slate600
        DocumentStatus.VERIFIED -> (if (isDark) EmeraldSuccessBgDark else SageMintPill) to (if (isDark) SageMintLight else ForestGreenPrimary)
        DocumentStatus.NEEDS_REVIEW -> (if (isDark) AmberWarningBgDark else AmberPillBg) to (if (isDark) AmberWarningDark else AmberPillText)
        DocumentStatus.REJECTED -> (if (isDark) CrimsonDangerBgDark else RosePillBg) to (if (isDark) CrimsonDangerDark else RosePillText)
    }
    ZeroTaxCard(modifier = modifier, onClick = onClick) {
        ZeroTaxIconTile(icon = icon, tint = tileTint, background = tileBg)
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (detail != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        if (status == DocumentStatus.PROCESSING) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (isDark) SageMintLight else ForestGreenPrimary,
                trackColor = if (isDark) Slate800 else Slate200
            )
            Spacer(Modifier.height(8.dp))
        }
        StatutoryBadge(text = status.label, tone = status.tone)
    }
}
