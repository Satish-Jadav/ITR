package `in`.zerotax.app.ui.onboarding

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.components.DiscreteStatutoryStepper
import `in`.zerotax.app.ui.components.ZeroTaxPrimaryButton
import `in`.zerotax.app.ui.navigation.OnboardingTap
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.IngestionStreamItem
import `in`.zerotax.core.model.IngestionStreamStatus

/**
 * Screen 3: Data Ingestion & Hydration Radar (Figma 4:380)
 * Exact match to Figma frame:
 * - Stepper: Step 1 active (1. Ingestion -> 2. Compute -> 3. Audit -> 4. File)
 * - Screen introduction: "Your financial picture, unified."
 * - One card per import stream (ITD pre-fill, 26AS, AIS and the plan-specific streams),
 *   with the status and details each stream really returned
 * - Bottom Sticky CTA: "Generate Unified Pre-Filing Dossier"
 */
@Composable
fun AutomatedIngestionRadarView(
    streams: List<IngestionStreamItem>,
    isIngesting: Boolean,
    onProceed: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Screen Introduction (Figma 4:973)
        Column {
            Text(
                text = "Your financial picture, unified.",
                style = TextStyle(fontFamily = InterFontFamily, 
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) PureWhite else Slate900
                )
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Live statutory feeds decrypted directly into secure device memory",
                style = TextStyle(fontFamily = InterFontFamily, 
                    fontSize = 13.5.sp,
                    color = if (isDark) Slate400 else Slate600
                )
            )
        }

        // 2. Stepper Component (Figma 4:976)
        DiscreteStatutoryStepper(
            currentTap = OnboardingTap.Tap1IdentityConsent,
            onStepClick = {}
        )

        // 3. One card per import stream, showing what each source actually returned.
        //    (This used to be a fixed design mock with sample banks and amounts.)
        if (streams.isEmpty()) {
            Text(
                text = if (isIngesting) "Starting your imports..." else "No imports have run yet.",
                style = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, color = if (isDark) Slate400 else Slate600)
            )
        }
        streams.forEach { stream ->
            IngestionStreamCard(stream = stream, isDark = isDark)
        }
        Spacer(Modifier.height(6.dp))

        // 5. Reassurance & Primary CTA Button (Figma 4:1022 & 4:1023)
        Text(
            text = "Data stays on-device. Zero credential caching.",
            style = TextStyle(fontFamily = InterFontFamily, 
                fontSize = 11.5.sp,
                color = if (isDark) Slate500 else Slate500,
                fontWeight = FontWeight.Medium
            ),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        ZeroTaxPrimaryButton(
            text = "Generate Unified Pre-Filing Dossier",
            trailingIcon = {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
            },
            onClick = { onProceed?.invoke() },
            modifier = Modifier.fillMaxWidth().height(52.dp)
        )

        Spacer(Modifier.height(20.dp))
    }
}


@Composable
private fun IngestionStreamCard(stream: IngestionStreamItem, isDark: Boolean) {
    val (statusText, statusColor) = when (stream.status) {
        IngestionStreamStatus.SUCCESS -> stream.badgeText.ifBlank { "Done" } to ForestGreenPrimary
        IngestionStreamStatus.IN_PROGRESS -> "Working" to (if (isDark) Slate400 else Slate600)
        IngestionStreamStatus.IDLE -> "Waiting" to (if (isDark) Slate400 else Slate600)
        IngestionStreamStatus.SKIPPED -> "Skipped" to (if (isDark) Slate400 else Slate600)
        IngestionStreamStatus.FAILED -> "Failed" to (if (isDark) CrimsonDangerDark else RosePillText)
    }
    Card(
        shape = ZeroTaxCardShape,
        colors = CardDefaults.cardColors(containerColor = if (isDark) Slate850 else PureWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            width = 1.dp,
            brush = androidx.compose.ui.graphics.SolidColor(if (isDark) Slate700 else Slate300)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stream.title,
                    style = TextStyle(fontFamily = InterFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (isDark) PureWhite else Slate900),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = statusText,
                    style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = statusColor)
                )
            }
            Text(
                text = stream.subtitle,
                style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = if (isDark) Slate400 else Slate600)
            )
            if (stream.details.isNotBlank()) {
                Text(
                    text = stream.details,
                    style = TextStyle(fontFamily = InterFontFamily, fontSize = 12.sp, color = if (isDark) PureWhite else Slate800)
                )
            }
        }
    }
}
