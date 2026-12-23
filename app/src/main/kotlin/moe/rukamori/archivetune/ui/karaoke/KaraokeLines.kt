/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.ui.karaoke

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.karaoke.KaraokeTimeline
import moe.rukamori.archivetune.karaoke.SungLine

internal val KaraokeCyan = Color(0xFF2DE2FF)
internal val KaraokePink = Color(0xFFFF4FD8)
private val KaraokeAmber = Color(0xFFFFC65C)

private val FirstVoice = Brush.horizontalGradient(listOf(KaraokeCyan, KaraokePink))
private val SecondVoice = Brush.horizontalGradient(listOf(KaraokePink, KaraokeAmber))

/** The part of the cue that changes what is composed; the rest is only read while drawing. */
private data class ShownCue(
    val line: Int,
    val countdown: Int,
    /** Whole seconds before the voice comes back, 0 outside of a break. */
    val pauseSeconds: Int,
)

/**
 * The line to sing, what comes next, and the countdown of the breaks. [position] is only read in
 * derived state and in the draw phase, so nothing recomposes between two lines.
 */
@Composable
internal fun KaraokeLines(
    timeline: KaraokeTimeline,
    position: State<Long>,
    big: Boolean,
    animate: Boolean,
    onLineClick: ((SungLine) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shown by remember(timeline) {
        derivedStateOf {
            val cue = timeline.cueAt(position.value)
            ShownCue(
                line = cue.line,
                countdown = KaraokeTimeline.countdown(cue),
                pauseSeconds = if (cue.breakMs > 0) ((cue.waitMs + 999) / 1_000).toInt() else 0,
            )
        }
    }
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        KaraokePause(seconds = shown.pauseSeconds, countdown = shown.countdown, big = big)
        AnimatedContent(
            targetState = shown.line,
            transitionSpec = {
                if (animate) {
                    (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 5 }) togetherWith
                        (fadeOut(tween(160)) + slideOutVertically(tween(320)) { -it / 5 })
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
            },
            label = "karaokeLine",
        ) { index ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (big) 22.dp else 26.dp),
            ) {
                timeline.lines.getOrNull(index)?.let { line ->
                    CurrentLine(line = line, position = position, big = big, onClick = onLineClick)
                }
                for (step in 1..if (big) 2 else 3) {
                    timeline.lines.getOrNull(index + step)?.let { line ->
                        NextLine(line = line, step = step, big = big, onClick = onLineClick)
                    }
                }
            }
        }
    }
}

@Composable
private fun KaraokePause(
    seconds: Int,
    countdown: Int,
    big: Boolean,
) {
    Column(
        modifier = Modifier.height(if (big) 64.dp else 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (seconds <= 0) return@Column
        Text(
            text = stringResource(R.string.karaoke_next_line_in, seconds),
            color = Color.White.copy(alpha = 0.7f),
            fontSize = if (big) 16.sp else 15.sp,
            fontWeight = FontWeight.Medium,
        )
        Canvas(Modifier.size(width = 92.dp, height = 18.dp)) {
            repeat(KaraokeTimeline.COUNTDOWN_STEPS) { dot ->
                val lit = countdown in 1..(KaraokeTimeline.COUNTDOWN_STEPS - dot)
                drawCircle(
                    color = if (lit) KaraokeCyan else Color.White.copy(alpha = 0.22f),
                    radius = if (lit) 8.dp.toPx() else 5.dp.toPx(),
                    center = Offset(size.width / 2 + (dot - 1) * 34.dp.toPx(), size.height / 2),
                )
            }
        }
    }
}

@Composable
private fun CurrentLine(
    line: SungLine,
    position: State<Long>,
    big: Boolean,
    onClick: ((SungLine) -> Unit)?,
) {
    var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    val brush = if (line.secondVoice) SecondVoice else FirstVoice
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = line.text,
            color = Color.White.copy(alpha = 0.92f),
            style = currentStyle(line.text.length, big),
            textAlign = TextAlign.Center,
            onTextLayout = { layout = it },
            modifier =
                Modifier
                    .lineClick(line, onClick)
                    .drawWithContent {
                        drawContent()
                        layout?.let { drawSung(it, KaraokeTimeline.sungLetters(line, position.value), brush) }
                    },
        )
        line.translation?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                color = Color.White.copy(alpha = 0.7f),
                fontSize = if (big) 20.sp else 17.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun NextLine(
    line: SungLine,
    step: Int,
    big: Boolean,
    onClick: ((SungLine) -> Unit)?,
) {
    Text(
        text = line.text,
        color = Color.White.copy(alpha = if (step == 1) 0.6f else 0.34f),
        style =
            TextStyle(
                fontSize = if (big) 26.sp else 21.sp,
                lineHeight = if (big) 32.sp else 27.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        textAlign = TextAlign.Center,
        maxLines = if (big) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.lineClick(line, onClick),
    )
}

private fun Modifier.lineClick(
    line: SungLine,
    onClick: ((SungLine) -> Unit)?,
): Modifier =
    if (onClick == null) this else clickable(interactionSource = null, indication = null) { onClick(line) }

/** Long lines get smaller letters so they never push the next ones off the screen. */
private fun currentStyle(
    letters: Int,
    big: Boolean,
): TextStyle {
    val size =
        when {
            letters <= 28 -> if (big) 46 else 38
            letters <= 56 -> if (big) 38 else 32
            else -> if (big) 30 else 26
        }
    return TextStyle(fontSize = size.sp, lineHeight = (size * 1.18f).sp, fontWeight = FontWeight.ExtraBold)
}

/** Repaints the first [letters] letters in colour, cutting through the one being sung. */
private fun DrawScope.drawSung(
    layout: TextLayoutResult,
    letters: Float,
    brush: Brush,
) {
    if (letters <= 0f) return
    val length = layout.layoutInput.text.length
    for (row in 0 until layout.lineCount) {
        val start = layout.getLineStart(row)
        val end = layout.getLineEnd(row, visibleEnd = true)
        if (letters <= start) return
        val left = layout.getLineLeft(row)
        val right = layout.getLineRight(row)
        val rightToLeft = start < length && layout.getParagraphDirection(start) == ResolvedTextDirection.Rtl
        val edge =
            if (letters >= end) {
                if (rightToLeft) left else right
            } else {
                val letter = letters.toInt()
                val from = layout.getHorizontalPosition(letter, usePrimaryDirection = true)
                val to =
                    if (letter + 1 >= end) {
                        if (rightToLeft) left else right
                    } else {
                        layout.getHorizontalPosition(letter + 1, usePrimaryDirection = true)
                    }
                from + (to - from) * (letters - letter)
            }
        clipRect(
            left = if (rightToLeft) edge else left,
            top = layout.getLineTop(row),
            right = if (rightToLeft) right else edge,
            bottom = layout.getLineBottom(row),
        ) {
            drawText(layout, brush = brush)
        }
    }
}
