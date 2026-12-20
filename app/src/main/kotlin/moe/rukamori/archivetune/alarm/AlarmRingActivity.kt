/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

class AlarmRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        setContent {
            val ring by AlarmRingService.state.collectAsStateWithLifecycle()
            MaterialTheme(colorScheme = AlarmColors) {
                ring?.let { state ->
                    AlarmRingScreen(
                        state = state,
                        onSnooze = { AlarmRingService.command(this, AlarmRingService.ACTION_SNOOZE) },
                        onStop = { AlarmRingService.command(this, AlarmRingService.ACTION_DISMISS) },
                    )
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var seenRing = AlarmRingService.state.value != null
                AlarmRingService.state.collect { state ->
                    if (state != null) {
                        seenRing = true
                    } else {
                        if (seenRing) finish() else delay(4_000).also { if (AlarmRingService.state.value == null) finish() }
                    }
                }
            }
        }
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, AlarmRingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

private val Night = Color(0xFF0B1428)
private val NightTop = Color(0xFF060B18)
private val Cyan = Color(0xFF2FD8FF)
private val Pink = Color(0xFFFF4FA3)
private val SunLow = Color(0xFFFF7A45)
private val SunHigh = Color(0xFFFFC46B)
private val SkyDawn = Color(0xFF3B4C8F)

private val AlarmColors =
    darkColorScheme(
        primary = Cyan,
        secondary = Pink,
        background = Night,
        surface = Night,
        onPrimary = Night,
        onSurface = Color.White,
    )

@Composable
private fun AlarmRingScreen(
    state: AlarmRingState,
    onSnooze: () -> Unit,
    onStop: () -> Unit,
) {
    val alarm = state.alarm
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val dawnMs = (alarm.fadeInSec.coerceAtLeast(20) * 1000L).toFloat()
    val dawn = if (alarm.sunrise) ((now - state.startedAt) / dawnMs).coerceIn(0f, 1f) else 0f
    val pulse = rememberInfiniteTransition(label = "alarmPulse")
    val glow by pulse.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1_600, easing = LinearEasing), RepeatMode.Reverse),
        label = "glow",
    )
    var showChallenge by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(NightTop, SkyDawn, dawn),
                            lerp(Night, SunLow, dawn * 0.85f),
                            lerp(Night, SunHigh, dawn),
                        ),
                    ),
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault()).format(Date(now)),
                color = Color.White,
                fontSize = 76.sp,
                fontWeight = FontWeight.Light,
            )
            Text(
                text = DateFormat.getDateInstance(DateFormat.FULL, Locale.getDefault()).format(Date(now)),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.titleMedium,
            )
            if (alarm.label.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = alarm.label,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier =
                        Modifier
                            .size(236.dp)
                            .scale(glow)
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(listOf(Pink.copy(alpha = 0.45f), Cyan.copy(alpha = 0.18f), Color.Transparent)),
                                    radius = size.minDimension * 0.62f,
                                )
                            },
                )
                val artwork = state.artworkUrl ?: alarm.source.thumbnailUrl
                if (artwork != null && !state.backupTone) {
                    AsyncImage(
                        model = artwork,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .size(200.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .border(2.dp, Brush.linearGradient(listOf(Cyan, Pink)), RoundedCornerShape(28.dp)),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(200.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Brush.linearGradient(listOf(Cyan.copy(alpha = 0.35f), Pink.copy(alpha = 0.35f)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.alarm),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(86.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            val headline =
                when {
                    state.backupTone -> stringResource(R.string.alarm_backup_tone_playing)
                    state.title != null -> state.title
                    else -> alarm.source.title.ifBlank { stringResource(R.string.alarm_loading_music) }
                }
            Text(
                text = headline,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            val sub =
                when {
                    state.backupTone -> null
                    state.title != null -> state.artist
                    state.loading -> stringResource(R.string.alarm_loading_music)
                    else -> alarm.source.subtitle
                }
            if (!sub.isNullOrBlank()) {
                Text(
                    text = sub,
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.weight(1f))
            if (showChallenge && alarm.challenge == AlarmChallenge.MATH) {
                MathChallenge(onSolved = onStop, onCancel = { showChallenge = false })
            } else {
                if (state.canSnooze) {
                    OutlinedButton(
                        onClick = onSnooze,
                        modifier = Modifier.fillMaxWidth().height(60.dp),
                        shape = CircleShape,
                        border = androidx.compose.foundation.BorderStroke(1.5.dp, Color.White.copy(alpha = 0.7f)),
                    ) {
                        Icon(painterResource(R.drawable.snooze), null, tint = Color.White)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.alarm_action_snooze_minutes, alarm.snoozeMin),
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }
                when (alarm.challenge) {
                    AlarmChallenge.HOLD -> HoldToStopButton(onStop = onStop)
                    AlarmChallenge.MATH -> StopButton(text = stringResource(R.string.alarm_action_stop), onClick = { showChallenge = true })
                    AlarmChallenge.NONE -> StopButton(text = stringResource(R.string.alarm_action_stop), onClick = onStop)
                }
            }
            if (state.test) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.alarm_test_badge),
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

@Composable
private fun StopButton(
    text: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(68.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Night),
    ) {
        Icon(painterResource(R.drawable.alarm_off), null)
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun HoldToStopButton(onStop: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
                .drawBehind {
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(Cyan, Pink)),
                        size = size.copy(width = size.width * progress.value),
                    )
                }.pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        val job =
                            scope.launch {
                                progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                                onStop()
                            }
                        waitForUpOrCancellation()
                        if (progress.value < 1f) {
                            job.cancel()
                            scope.launch { progress.animateTo(0f, tween(250)) }
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.alarm_off), null, tint = Night)
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.alarm_hold_to_stop),
                color = Night,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun MathChallenge(
    onSolved: () -> Unit,
    onCancel: () -> Unit,
) {
    val first = rememberSaveable { Random.nextInt(12, 60) }
    val second = rememberSaveable { Random.nextInt(11, 40) }
    val third = rememberSaveable { Random.nextInt(2, 6) }
    var answer by rememberSaveable { mutableStateOf("") }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val expected = first + second * third
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Night.copy(alpha = 0.82f))
                .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.alarm_math_prompt),
            color = Color.White.copy(alpha = 0.8f),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = "$first + $second × $third",
            color = Color.White,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        OutlinedTextField(
            value = answer,
            onValueChange = { value ->
                answer = value.filter(Char::isDigit).take(4)
                wrong = false
            },
            singleLine = true,
            isError = wrong,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Cyan,
                ),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f), shape = CircleShape) {
                Text(stringResource(android.R.string.cancel), color = Color.White)
            }
            Button(
                onClick = {
                    if (answer.toIntOrNull() == expected) onSolved() else wrong = true
                },
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night),
            ) {
                Text(stringResource(R.string.alarm_action_stop), fontWeight = FontWeight.Bold)
            }
        }
    }
}

private const val HOLD_MS = 2_000
