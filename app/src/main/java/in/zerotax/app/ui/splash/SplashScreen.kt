package `in`.zerotax.app.ui.splash

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
    onInitializationComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    var stageIndex by remember { mutableIntStateOf(0) }
    var isReadyToExit by remember { mutableStateOf(false) }

    val verificationStages = remember {
        listOf(
            "Initializing Local Engine & E2EE Cloud Vault...",
            "Preparing statutory tax rules (AY 2026-27)...",
            "Ready to file securely!"
        )
    }

    // Animation drivers
    val infiniteTransition = rememberInfiniteTransition(label = "VaultSecurityPulse")

    val outerRingRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "RingRotation"
    )

    val innerPulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "InnerPulse"
    )

    val shieldGlowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ShieldGlow"
    )

    val progressAnim = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progressAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
        )
    }

    LaunchedEffect(Unit) {
        for (i in verificationStages.indices) {
            stageIndex = i
            delay(280)
        }
        delay(150)
        onInitializationComplete()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Slate950 else PureWhite),
        contentAlignment = Alignment.Center
    ) {
        // Ambient radial teal glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = if (isDark) {
                        listOf(
                            EnterpriseTeal600.copy(alpha = 0.15f * shieldGlowAlpha),
                            EnterpriseTeal900.copy(alpha = 0.05f),
                            Color.Transparent
                        )
                    } else {
                        listOf(
                            EnterpriseTeal500.copy(alpha = 0.10f * shieldGlowAlpha),
                            EnterpriseTeal100.copy(alpha = 0.04f),
                            Color.Transparent
                        )
                    },
                    center = center,
                    radius = size.minDimension * 0.75f
                )
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            // Cryptographic Vault Shield Canvas
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(130.dp)
                    .scale(innerPulseScale)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val centerPt = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.minDimension / 2.2f

                    // Rotating segmented cryptographic perimeter ring
                    drawArc(
                        color = EnterpriseTeal500.copy(alpha = if (isDark) 0.85f else 0.90f),
                        startAngle = outerRingRotation,
                        sweepAngle = 70f,
                        useCenter = false,
                        style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = if (isDark) EnterpriseTeal600.copy(alpha = 0.45f) else EnterpriseTeal300.copy(alpha = 0.60f),
                        startAngle = outerRingRotation + 120f,
                        sweepAngle = 60f,
                        useCenter = false,
                        style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = EnterpriseTeal500.copy(alpha = if (isDark) 0.75f else 0.80f),
                        startAngle = outerRingRotation + 240f,
                        sweepAngle = 70f,
                        useCenter = false,
                        style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                    )

                    // Inner static shield outline
                    val shieldPath = Path().apply {
                        val w = size.width
                        val h = size.height
                        moveTo(w * 0.5f, h * 0.22f)
                        lineTo(w * 0.76f, h * 0.32f)
                        lineTo(w * 0.76f, h * 0.58f)
                        cubicTo(w * 0.76f, h * 0.74f, w * 0.5f, h * 0.84f, w * 0.5f, h * 0.84f)
                        cubicTo(w * 0.5f, h * 0.84f, w * 0.24f, h * 0.74f, w * 0.24f, h * 0.58f)
                        lineTo(w * 0.24f, h * 0.32f)
                        close()
                    }

                    // Shield background fill
                    drawPath(
                        path = shieldPath,
                        brush = Brush.verticalGradient(
                            colors = if (isDark) {
                                listOf(
                                    EnterpriseTeal800.copy(alpha = 0.35f),
                                    Slate900.copy(alpha = 0.65f)
                                )
                            } else {
                                listOf(
                                    EnterpriseTeal50.copy(alpha = 0.85f),
                                    Slate100.copy(alpha = 0.95f)
                                )
                            }
                        )
                    )

                    // Shield border stroke
                    drawPath(
                        path = shieldPath,
                        color = EnterpriseTeal500.copy(alpha = 0.8f),
                        style = Stroke(width = 2f, cap = StrokeCap.Round)
                    )

                    // Padlock shackle & body in center
                    val lockCenter = Offset(size.width * 0.5f, size.height * 0.53f)
                    val lockWidth = size.width * 0.20f
                    val lockHeight = size.height * 0.16f

                    // Shackle
                    drawArc(
                        color = if (isDark) PureWhite else Slate800,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(lockCenter.x - lockWidth * 0.35f, lockCenter.y - lockHeight * 0.85f),
                        size = Size(lockWidth * 0.70f, lockHeight * 0.80f),
                        style = Stroke(width = 2.5f, cap = StrokeCap.Round)
                    )

                    // Lock body
                    drawRoundRect(
                        color = EnterpriseTeal500,
                        topLeft = Offset(lockCenter.x - lockWidth / 2f, lockCenter.y - lockHeight * 0.15f),
                        size = Size(lockWidth, lockHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                    )

                    // Keyhole dot
                    drawCircle(
                        color = if (isDark) Slate950 else PureWhite,
                        radius = 2.5f,
                        center = Offset(lockCenter.x, lockCenter.y + lockHeight * 0.25f)
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            // Brand Typography
            Text(
                text = "ZeroTax",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = if (isDark) PureWhite else Slate900,
                    letterSpacing = (-0.5).sp
                )
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Cloud Compute + Encrypted Cloud Vault",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = if (isDark) Slate400 else Slate600,
                    fontWeight = FontWeight.Normal
                )
            )

            Spacer(Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (isDark) EnterpriseTeal900 else EnterpriseTeal50)
                    .border(
                        0.75.dp,
                        if (isDark) EnterpriseTeal600.copy(alpha = 0.5f) else EnterpriseTeal300,
                        RoundedCornerShape(3.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "ASSESSMENT YEAR 2026-27",
                    style = TextStyle(
                        fontFamily = FigureFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDark) EnterpriseTeal500 else EnterpriseTeal800,
                        letterSpacing = 0.8.sp
                    )
                )
            }

            Spacer(Modifier.height(44.dp))

            // Slim Hairline Progress Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(if (isDark) Slate800 else Slate200)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressAnim.value)
                        .fillMaxHeight()
                        .background(
                            Brush.horizontalGradient(
                                colors = if (isDark) {
                                    listOf(EnterpriseTeal700, EnterpriseTeal500)
                                } else {
                                    listOf(EnterpriseTeal600, EnterpriseTeal400)
                                }
                            )
                        )
                )
            }

            Spacer(Modifier.height(14.dp))

            // Dynamic Security Verification Ticker
            AnimatedContent(
                targetState = stageIndex,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) +
                     slideInVertically(animationSpec = tween(220)) { it / 2 })
                        .togetherWith(
                            fadeOut(animationSpec = tween(150)) +
                            slideOutVertically(animationSpec = tween(150)) { -it / 2 }
                        )
                },
                label = "SecurityTicker"
            ) { currentIdx ->
                Text(
                    text = verificationStages.getOrElse(currentIdx) { "" },
                    style = TextStyle(
                        fontFamily = FigureFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (currentIdx == verificationStages.lastIndex) EmeraldSuccess else (if (isDark) Slate400 else Slate600)
                    ),
                    maxLines = 1
                )
            }
        }

        // Reassuring privacy footnote
        Text(
            text = "E2EE Cloud Vault • Private & Secure • Cloud Sync",
            style = TextStyle(fontFamily = InterFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (isDark) Slate500 else Slate500
            ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
        )
    }
}
