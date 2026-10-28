package com.example.braingames.games.math

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.braingames.core.BoardState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val TAP_TONE_MILLIS = 60
private const val CORRECT_TONE_MILLIS = 150
private const val WRONG_TONE_MILLIS = 250

@Composable
fun MathBoard(
    boardState: BoardState,
    phase: MathPhase,
    answerMode: MathAnswerMode,
    prompt: String,
    statement: String,
    config: MathConfig?,
    lives: Int,
    correctCount: Int,
    questionNumber: Int,
    statusText: String,
    elapsedTime: String,
    thinkingMillis: Long,
    failureMillis: Long,
    onStart: (MathConfig) -> Unit,
    onCellTap: (Int, Int) -> Unit,
    onTimeExpired: (Int) -> Unit,
    onFailureFinished: () -> Unit,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // System keypress effects are gated by the "Touch sounds" setting, so play on the
    // media stream instead. Same approach as the other games.
    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()
    }

    DisposableEffect(Unit) {
        onDispose { toneGenerator?.release() }
    }

    fun playTone(tone: Int, durationMillis: Int) {
        val generator = toneGenerator
        if (generator == null || !generator.startTone(tone, durationMillis)) {
            val effect = if (tone == ToneGenerator.TONE_PROP_ACK) {
                AudioManager.FX_KEYPRESS_STANDARD
            } else {
                AudioManager.FX_KEYPRESS_INVALID
            }
            audioManager.playSoundEffect(effect)
        }
    }

    LaunchedEffect(correctCount) {
        if (correctCount > 0) {
            playTone(ToneGenerator.TONE_PROP_ACK, CORRECT_TONE_MILLIS)
        }
    }

    if (phase == MathPhase.Setup) {
        MathSetup(
            initialConfig = config ?: MathConfig.Default,
            onStart = onStart,
            modifier = modifier
        )
        return
    }

    var remainingMillis by remember(questionNumber) { mutableStateOf(thinkingMillis) }

    LaunchedEffect(phase, questionNumber) {
        when (phase) {
            MathPhase.Playing -> {
                remainingMillis = thinkingMillis
                while (remainingMillis > 0) {
                    delay(100)
                    remainingMillis -= 100
                }
                // Pass the formula number: the controller ignores an expiry that belongs to
                // a formula the player already answered.
                onTimeExpired(questionNumber)
            }

            MathPhase.Failed -> {
                playTone(ToneGenerator.TONE_PROP_NACK, WRONG_TONE_MILLIS)
                delay(failureMillis)
                onFailureFinished()
            }

            MathPhase.GameOver ->
                playTone(ToneGenerator.TONE_PROP_NACK, WRONG_TONE_MILLIS)

            MathPhase.Setup -> Unit
        }
    }

    if (phase == MathPhase.GameOver) {
        MathResultScreen(
            correctCount = correctCount,
            elapsedTime = elapsedTime,
            onRestart = onRestart,
            onMenu = onMenu,
            modifier = modifier
        )
        return
    }

    fun tap(row: Int, col: Int) {
        if (phase != MathPhase.Playing) return
        playTone(ToneGenerator.TONE_PROP_BEEP, TAP_TONE_MILLIS)
        onCellTap(row, col)
    }

    val fraction = if (thinkingMillis <= 0L) {
        0f
    } else {
        (remainingMillis.toFloat() / thinkingMillis).coerceIn(0f, 1f)
    }
    val secondsLeft = ((remainingMillis + 999) / 1000).coerceAtLeast(0L)
    val countdownColor = if (remainingMillis <= 3_000L) CellFailure else CellPathBlue

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SceneTop, SceneBottom)))
            .padding(horizontal = 8.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Score: $correctCount",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
            Text(
                text = elapsedTime,
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
            Text(
                text = "Lives: $lives",
                style = MaterialTheme.typography.labelLarge,
                color = TextDim
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        Text(
            text = if (answerMode == MathAnswerMode.TrueFalse) statement else prompt,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("math_formula")
        )

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(BoardBackground)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(countdownColor)
            )
        }
        Text(
            text = "$secondsLeft s",
            style = MaterialTheme.typography.labelSmall,
            color = TextDim,
            textAlign = TextAlign.End,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        )

        Spacer(modifier = Modifier.weight(1f))

        MathAnswerArea(
            boardState = boardState,
            phase = phase,
            answerMode = answerMode,
            onTap = ::tap
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = TextDim.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MathResultScreen(
    correctCount: Int,
    elapsedTime: String,
    onRestart: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SceneTop, SceneBottom)))
            .padding(horizontal = 14.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Game over",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(20.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(BoardBackground)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ResultRow(
                label = "Score",
                value = "$correctCount",
                valueTag = "result_score"
            )
            ResultRow(
                label = "Time",
                value = elapsedTime,
                valueTag = "result_time"
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onRestart,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .testTag("restart_button"),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentTeal,
                    contentColor = ButtonText
                )
            ) {
                Text(
                    text = "RESTART",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Button(
                onClick = onMenu,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .testTag("menu_button"),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CircleIdle,
                    contentColor = TextPrimary
                )
            ) {
                Text(
                    text = "MENU",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ResultRow(
    label: String,
    value: String,
    valueTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextDim
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier.testTag(valueTag)
        )
    }
}

@Composable
private fun MathAnswerArea(
    boardState: BoardState,
    phase: MathPhase,
    answerMode: MathAnswerMode,
    onTap: (Int, Int) -> Unit
) {
    val enabled = phase == MathPhase.Playing

    when (answerMode) {
        MathAnswerMode.TrueFalse -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AnswerButton(
                    text = boardState.cellAt(0, 0).value ?: "TRUE",
                    highlighted = boardState.cellAt(0, 0).isHighlighted,
                    enabled = enabled,
                    tag = "answer_true",
                    modifier = Modifier
                        .weight(1f)
                        .height(120.dp)
                ) { onTap(0, 0) }
                AnswerButton(
                    text = boardState.cellAt(0, 1).value ?: "FALSE",
                    highlighted = boardState.cellAt(0, 1).isHighlighted,
                    enabled = enabled,
                    tag = "answer_false",
                    modifier = Modifier
                        .weight(1f)
                        .height(120.dp)
                ) { onTap(0, 1) }
            }
        }

        MathAnswerMode.Choice -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(2) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        repeat(2) { col ->
                            val cell = boardState.cellAt(row, col)
                            AnswerButton(
                                text = cell.value ?: "",
                                highlighted = cell.isHighlighted,
                                enabled = enabled,
                                tag = "option_${row * 2 + col}",
                                modifier = Modifier
                                    .weight(1f)
                                    .height(84.dp)
                            ) { onTap(row, col) }
                        }
                    }
                }
            }
        }

        MathAnswerMode.Input -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = boardState.cellAt(0, 0).value.orEmpty().ifEmpty { " " },
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("answer_display"),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (row in 1..4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (col in 0..2) {
                                val value = boardState.cellAt(row, col).value ?: ""
                                val tag = when (value) {
                                    "⌫" -> "keypad_backspace"
                                    "OK" -> "keypad_ok"
                                    else -> "keypad_$value"
                                }
                                AnswerButton(
                                    text = value,
                                    highlighted = false,
                                    enabled = enabled,
                                    tag = tag,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp)
                                ) { onTap(row, col) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerButton(
    text: String,
    highlighted: Boolean,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val container = when {
        highlighted -> CellSuccess
        enabled -> CellSteelBlue
        else -> CellSteelBlue.copy(alpha = 0.55f)
    }
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(6.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = TextPrimary,
            disabledContainerColor = container,
            disabledContentColor = TextPrimary.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(0.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

private val OperationDisplayOrder = listOf(
    MathOperation.Sum,
    MathOperation.Subtraction,
    MathOperation.Division,
    MathOperation.Multiplication
)

@Composable
private fun MathSetup(
    initialConfig: MathConfig,
    onStart: (MathConfig) -> Unit,
    modifier: Modifier
) {
    var operations by remember(initialConfig) { mutableStateOf(initialConfig.operations) }
    var minText by remember(initialConfig) { mutableStateOf(initialConfig.minValue.toString()) }
    var maxText by remember(initialConfig) { mutableStateOf(initialConfig.maxValue.toString()) }
    var thinkingSeconds by remember(initialConfig) { mutableStateOf(initialConfig.thinkingSeconds) }
    var answerMode by remember(initialConfig) { mutableStateOf(initialConfig.answerMode) }

    val minValue = minText.toIntOrNull()
    val maxValue = maxText.toIntOrNull()
    val rangeValid = minValue != null && maxValue != null &&
        minValue in 1..100 && maxValue in (minValue + 1)..100

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(SceneTop, SceneBottom)))
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            SetupSection(title = "Time (seconds)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Slider(
                        value = thinkingSeconds.toFloat(),
                        onValueChange = { thinkingSeconds = it.roundToInt() },
                        valueRange = 3f..60f,
                        steps = 56,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = AccentTeal,
                            activeTrackColor = AccentTeal,
                            inactiveTrackColor = CircleIdle
                        )
                    )
                    Text(
                        text = "$thinkingSeconds",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(36.dp)
                            .testTag("thinking_time")
                    )
                }
            }
            SetupDivider()

            SetupSection(title = "What would you like to train?") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    OperationDisplayOrder.forEach { operation ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            OperationCircle(
                                operation = operation,
                                selected = operation in operations,
                                onClick = {
                                    operations = toggleOperation(operations, operation)
                                }
                            )
                        }
                    }
                }
            }
            SetupDivider()

            SetupSection(title = "Difficulty (Max number = 100)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RangeBox(
                        value = minText,
                        tag = "min_value",
                        onValueChange = { minText = it },
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "−",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextDim
                    )
                    RangeBox(
                        value = maxText,
                        tag = "max_value",
                        onValueChange = { maxText = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!rangeValid) {
                    Text(
                        text = "Min 1–100, and max must be greater than min.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WarningText
                    )
                }
            }
            SetupDivider()

            SetupSection(title = "Type of game") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    MathAnswerMode.entries.forEach { mode ->
                        val selected = mode == answerMode
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { answerMode = mode }
                                .testTag(answerModeTag(mode))
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) AccentTeal else CircleIdle),
                                contentAlignment = Alignment.Center
                            ) {
                                ModeGlyph(
                                    mode = mode,
                                    color = if (selected) TextPrimary else TextDim
                                )
                            }
                            Text(
                                text = answerModeLabel(mode),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Text(
                    text = answerModeDescription(answerMode),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim
                )
            }
        }

        Button(
            onClick = {
                onStart(
                    MathConfig(
                        operations = operations,
                        minValue = minValue ?: initialConfig.minValue,
                        maxValue = maxValue ?: initialConfig.maxValue,
                        thinkingSeconds = thinkingSeconds,
                        answerMode = answerMode
                    )
                )
            },
            enabled = operations.isNotEmpty() && rangeValid,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .height(44.dp)
                .testTag("start_button"),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentTeal,
                contentColor = ButtonText,
                disabledContainerColor = AccentTeal.copy(alpha = 0.4f),
                disabledContentColor = ButtonText.copy(alpha = 0.5f)
            )
        ) {
            Text(
                text = "START",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun SetupSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        content()
    }
}

@Composable
private fun SetupDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(DividerLine)
    )
}

@Composable
private fun OperationCircle(
    operation: MathOperation,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(if (selected) AccentTeal else CircleIdle)
            .clickable(onClick = onClick)
            .testTag(operationTag(operation)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = operationGlyph(operation),
            color = if (selected) TextPrimary else TextDim,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ModeGlyph(
    mode: MathAnswerMode,
    color: Color
) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val strokeWidth = 2.dp.toPx()
        when (mode) {
            MathAnswerMode.TrueFalse -> {
                drawCircle(
                    color = color,
                    radius = size.minDimension / 2f - strokeWidth,
                    style = Stroke(width = strokeWidth)
                )
                drawLine(
                    color = color,
                    start = Offset(size.width * 0.28f, size.height * 0.28f),
                    end = Offset(size.width * 0.72f, size.height * 0.72f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }

            MathAnswerMode.Input -> {
                val radius = 2.2.dp.toPx()
                val spacing = size.width / 4f
                for (row in 1..3) {
                    for (col in 1..3) {
                        drawCircle(
                            color = color,
                            radius = radius,
                            center = Offset(spacing * col, spacing * row)
                        )
                    }
                }
            }

            MathAnswerMode.Choice -> {
                val boxSize = size.width * 0.32f
                val gap = size.width * 0.12f
                val start = (size.width - (boxSize * 2f + gap)) / 2f
                for (row in 0..1) {
                    for (col in 0..1) {
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(
                                start + col * (boxSize + gap),
                                start + row * (boxSize + gap)
                            ),
                            size = Size(boxSize, boxSize),
                            cornerRadius = CornerRadius(2.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RangeBox(
    value: String,
    tag: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(BoardBackground)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = { input ->
                if (input.length <= 3 && input.all(Char::isDigit)) {
                    onValueChange(input)
                }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
            cursorBrush = SolidColor(AccentTeal),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

private fun toggleOperation(
    operations: Set<MathOperation>,
    operation: MathOperation
): Set<MathOperation> {
    return if (operation in operations) {
        if (operations.size > 1) operations - operation else operations
    } else {
        operations + operation
    }
}

private fun operationTag(operation: MathOperation): String = when (operation) {
    MathOperation.Sum -> "op_sum"
    MathOperation.Subtraction -> "op_sub"
    MathOperation.Multiplication -> "op_mul"
    MathOperation.Division -> "op_div"
}

private fun operationGlyph(operation: MathOperation): String = when (operation) {
    MathOperation.Sum -> "+"
    MathOperation.Subtraction -> "−"
    MathOperation.Division -> "÷"
    MathOperation.Multiplication -> "×"
}

private fun answerModeTag(mode: MathAnswerMode): String = when (mode) {
    MathAnswerMode.TrueFalse -> "mode_truefalse"
    MathAnswerMode.Input -> "mode_input"
    MathAnswerMode.Choice -> "mode_choice"
}

private fun answerModeLabel(mode: MathAnswerMode): String = when (mode) {
    MathAnswerMode.TrueFalse -> "True / False"
    MathAnswerMode.Input -> "Input"
    MathAnswerMode.Choice -> "Choice"
}

private fun answerModeDescription(mode: MathAnswerMode): String = when (mode) {
    MathAnswerMode.TrueFalse -> "Is the displayed result correct?"
    MathAnswerMode.Input -> "Type the result."
    MathAnswerMode.Choice -> "Pick the correct result from four suggestions."
}

private val SceneTop = Color(0xFF1B2A48)
private val SceneBottom = Color(0xFF2C4067)
private val AccentTeal = Color(0xFF1E7396)
private val CircleIdle = Color(0xFF3D4A57)
private val DividerLine = Color(0xFF101D33)
private val ButtonText = Color(0xFFF2F7FB)
private val WarningText = Color(0xFFE8A3AD)
private val BoardBackground = Color(0xFF122039)
private val CellSteelBlue = Color(0xFF3A5A74)
private val CellPathBlue = Color(0xFF4F7A98)
private val CellSuccess = Color(0xFF4E8A5F)
private val CellFailure = Color(0xFF9E2437)
private val TextPrimary = Color(0xFFE6EEFB)
private val TextDim = Color(0xFFB7C7E0)
