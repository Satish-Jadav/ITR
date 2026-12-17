package `in`.zerotax.app.ui.timeline

import `in`.zerotax.app.ui.components.ZeroTaxPrimaryButton
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.components.*
import `in`.zerotax.app.ui.components.*
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.security.network.ZeroTaxCloudApiBridge
import `in`.zerotax.core.taxengine.calendar.DeadlineKind
import `in`.zerotax.core.taxengine.calendar.TaxDeadlineCalendar
import `in`.zerotax.app.reminders.DeadlineReminders
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Month
import java.time.temporal.ChronoUnit

/**
 * Statutory Indian Tax Timeline Milestone.
 */
data class TaxMilestone(
    val title: String,
    val dateText: String,
    val targetDate: LocalDate,
    val description: String,
    val statutorySection: String,
    val isCritical: Boolean = false
)

object StatutoryTaxTimelineManager {
    val currentAssessmentYear = "AY 2026-27"
    val currentFinancialYear = "FY 2025-26"

    private val dynamicMilestones = mutableListOf<TaxMilestone>()

    fun updateMilestones(newMilestones: List<TaxMilestone>) {
        synchronized(this) {
            dynamicMilestones.clear()
            dynamicMilestones.addAll(newMilestones)
        }
    }

    suspend fun syncDynamicTimelineFromCloud(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val json = ZeroTaxCloudApiBridge.fetchStatutoryTimeline().getOrNull() ?: return@withContext false
            val array = json.optJSONArray("milestones") ?: return@withContext false
            val parsedList = mutableListOf<TaxMilestone>()
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val targetIso = item.optString("targetDateIso")
                val targetDate = if (targetIso.isNotBlank()) LocalDate.parse(targetIso) else LocalDate.now()
                parsedList.add(
                    TaxMilestone(
                        title = item.optString("title", "Statutory Milestone"),
                        dateText = item.optString("dateText", ""),
                        targetDate = targetDate,
                        description = item.optString("description", ""),
                        statutorySection = item.optString("statutorySection", "Income-tax Act"),
                        isCritical = item.optBoolean("isCritical", false)
                    )
                )
            }
            if (parsedList.isNotEmpty()) {
                updateMilestones(parsedList)
                true
            } else false
        }.getOrDefault(false)
    }

    // Statutory CBDT Milestones for Individuals (ITR-1 SAHAJ & ITR-4 SUGAM)
    fun getMilestones(referenceDate: LocalDate = LocalDate.now()): List<TaxMilestone> {
        synchronized(this) {
            if (dynamicMilestones.isNotEmpty()) {
                return dynamicMilestones.toList()
            }
        }
        // Worked out from the rules, so the list stays right after this season ends.
        return TaxDeadlineCalendar.upcoming(referenceDate, count = 8).map { d ->
            TaxMilestone(
                title = d.title,
                dateText = d.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy")),
                targetDate = d.date,
                description = d.detail,
                statutorySection = when (d.kind) {
                    DeadlineKind.ADVANCE_TAX -> "Sec 208 / 211"
                    DeadlineKind.RETURN_DUE -> "Sec 139(1)"
                    DeadlineKind.BELATED_LAST_DAY -> "Sec 139(4)"
                    DeadlineKind.REVISED_LAST_DAY -> "Sec 139(5)"
                },
                isCritical = d.kind != DeadlineKind.ADVANCE_TAX
            )
        }
    }

    fun daysUntilJuly31(referenceDate: LocalDate = LocalDate.now()): Long {
        val targetYear = if (referenceDate.month > Month.JULY || (referenceDate.month == Month.JULY && referenceDate.dayOfMonth > 31)) {
            referenceDate.year + 1
        } else {
            referenceDate.year
        }
        val target = LocalDate.of(targetYear, Month.JULY, 31)
        return ChronoUnit.DAYS.between(referenceDate, target).coerceAtLeast(0)
    }
}

/**
 * Statutory Timeline Banner with real-time countdown and reminder scheduler modal.
 */
@Composable
fun StatutoryTimelineBanner(
    modifier: Modifier = Modifier,
    onOpenReminderModal: () -> Unit = {}
) {
    val context = LocalContext.current
    var showReminderModal by remember { mutableStateOf(false) }
    var remindersSubscribed by remember { mutableStateOf(DeadlineReminders.isEnabled(context)) }
    var permissionRefused by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionRefused = !granted
        if (granted) {
            DeadlineReminders.setEnabled(context, true)
            remindersSubscribed = true
        }
    }
    val today = remember { java.time.LocalDate.now() }
    val nextDeadline = remember { TaxDeadlineCalendar.next(today) }
    val daysLeft = nextDeadline?.let { TaxDeadlineCalendar.daysUntil(today, it) } ?: 0L

    LaunchedEffect(Unit) {
        StatutoryTaxTimelineManager.syncDynamicTimelineFromCloud()
    }

    val isDark = isSystemInDarkTheme()

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { showReminderModal = true },
        shape = ZeroTaxCardShape,
        color = if (isDark) Slate850 else PureWhite,
        border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else Slate300),
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (daysLeft <= 15) AmberPillBg else SageMintPill),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (daysLeft <= 15) Icons.Default.Warning else Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = if (daysLeft <= 15) AmberPillText else ForestGreenPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = nextDeadline?.let { "${it.title}: " + it.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")) } ?: "Tax calendar",
                            style = TextStyle(fontFamily = InterFontFamily, 
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) PureWhite else Slate900
                            )
                        )
                    }
                    Text(
                        text = nextDeadline?.let { "AY ${it.assessmentYear}" } ?: "",
                        style = TextStyle(fontFamily = InterFontFamily, 
                            color = Slate500,
                            fontSize = 11.sp
                        )
                    )
                }
            }

            // Countdown Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = if (daysLeft <= 15) AmberPillBg else SageMintPill
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (daysLeft == 0L) "Today" else if (daysLeft == 1L) "1 day left" else "$daysLeft days left",
                        style = TextStyle(fontFamily = InterFontFamily, 
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (daysLeft <= 15) AmberPillText else ForestGreenPrimary
                        )
                    )
                }
            }
        }
    }

    if (showReminderModal) {
        StatutoryReminderModal(
            remindersEnabled = remindersSubscribed,
            permissionRefused = permissionRefused,
            onToggleReminders = { on ->
                if (on && !DeadlineReminders.canNotify(context) && Build.VERSION.SDK_INT >= 33) {
                    permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    DeadlineReminders.setEnabled(context, on)
                    remindersSubscribed = on
                }
            },
            onDismiss = { showReminderModal = false }
        )
    }
}

/**
 * Detailed Statutory Milestones & Notification Schedule Modal.
 */
@Composable
fun StatutoryReminderModal(
    remindersEnabled: Boolean,
    onToggleReminders: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    permissionRefused: Boolean = false
) {
    val milestones = remember { StatutoryTaxTimelineManager.getMilestones() }

    ZeroTaxBottomSheet(
        onDismissRequest = onDismiss
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = null,
                    tint = EnterpriseTeal600,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Tax calendar & reminders",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        "Upcoming income-tax dates",
                        style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Close")
            }
        }

        Spacer(Modifier.height(14.dp))

        // Toggle notification switch
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = EnterpriseTeal50,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Deadline reminders",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = EnterpriseTeal900)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        if (permissionRefused) "Notifications are off for ZeroTax. You can allow them in your phone's settings."
                        else "A reminder 3 days before each date below and on the day, at 9 am. Set on this phone only.",
                        style = MaterialTheme.typography.bodySmall.copy(color = Slate600, fontSize = 11.sp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = remindersEnabled,
                    onCheckedChange = onToggleReminders,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = PureWhite,
                        checkedTrackColor = EnterpriseTeal600
                    )
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = "Key Statutory Due Dates:",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, color = Slate700)
        )

        Spacer(Modifier.height(10.dp))

        milestones.forEach { milestone ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (milestone.isCritical) CrimsonDanger else IndigoStatutory)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = milestone.title,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        )
                        Text(
                            text = milestone.dateText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = if (milestone.isCritical) CrimsonDanger else EnterpriseTeal700
                            )
                        )
                    }
                    Text(
                        text = milestone.description,
                        style = MaterialTheme.typography.bodySmall.copy(color = Slate500, fontSize = 11.sp)
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        ZeroTaxPrimaryButton(
            text = "Got It",
            onClick = onDismiss
        )
    }
}

