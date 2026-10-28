package com.example.braingames.games.math

import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType
import kotlin.random.Random

enum class MathOperation(val symbol: String) {
    Sum("+"),
    Subtraction("-"),
    Multiplication("×"),
    Division("÷")
}

enum class MathAnswerMode {
    TrueFalse,
    Input,
    Choice
}

enum class MathPhase {
    Setup,
    Playing,
    Failed,
    GameOver
}

data class MathConfig(
    val operations: Set<MathOperation>,
    val minValue: Int,
    val maxValue: Int,
    val thinkingSeconds: Int,
    val answerMode: MathAnswerMode
) {
    companion object {
        val Default = MathConfig(
            operations = setOf(MathOperation.Sum, MathOperation.Subtraction),
            minValue = 1,
            maxValue = 10,
            thinkingSeconds = 10,
            answerMode = MathAnswerMode.Choice
        )
    }
}

data class MathQuestion(
    val operation: MathOperation,
    val left: Int,
    val right: Int,
    val result: Int,
    val displayedResult: Int,
    val isTrueStatement: Boolean,
    val options: List<Int>
)

fun prompt(question: MathQuestion): String =
    "${question.left} ${question.operation.symbol} ${question.right} = ?"

fun statement(question: MathQuestion): String =
    "${question.left} ${question.operation.symbol} ${question.right} = ${question.displayedResult}"

class MathEngine : GameRuleEngine {
    override val gameType: GameType = GameType.Math
    override val meta: GameMeta = GameMeta(title = "Math", boardRows = 5, boardCols = 3)

    val initialLives: Int = 3
    val failureMillis: Long = 1_500L
    val maxInputDigits: Int = 5

    fun thinkingMillis(config: MathConfig): Long = config.thinkingSeconds * 1000L

    fun validateConfig(config: MathConfig) {
        require(config.operations.isNotEmpty()) { "Select at least one operation" }
        require(config.minValue in 1..100) { "minValue must be between 1 and 100" }
        require(config.maxValue in (config.minValue + 1)..100) {
            "maxValue must be greater than minValue and at most 100"
        }
        require(config.thinkingSeconds in 3..60) { "thinkingSeconds must be between 3 and 60" }
    }

    fun generateQuestion(config: MathConfig, random: Random = Random.Default): MathQuestion {
        validateConfig(config)

        val operations = MathOperation.entries.filter { it in config.operations }
        val operation = operations[random.nextInt(operations.size)]
        val (left, right, result) = operandsFor(operation, config, random)

        return when (config.answerMode) {
            MathAnswerMode.Input -> MathQuestion(
                operation = operation,
                left = left,
                right = right,
                result = result,
                displayedResult = result,
                isTrueStatement = true,
                options = emptyList()
            )

            MathAnswerMode.Choice -> MathQuestion(
                operation = operation,
                left = left,
                right = right,
                result = result,
                displayedResult = result,
                isTrueStatement = true,
                options = (distractors(result, random) + result).shuffled(random)
            )

            MathAnswerMode.TrueFalse -> {
                if (random.nextBoolean()) {
                    MathQuestion(
                        operation = operation,
                        left = left,
                        right = right,
                        result = result,
                        displayedResult = result,
                        isTrueStatement = true,
                        options = emptyList()
                    )
                } else {
                    val delta = falseDelta(result, random)
                    MathQuestion(
                        operation = operation,
                        left = left,
                        right = right,
                        result = result,
                        displayedResult = result + delta,
                        isTrueStatement = false,
                        options = emptyList()
                    )
                }
            }
        }
    }

    fun createBoard(
        question: MathQuestion,
        config: MathConfig,
        phase: MathPhase,
        typedInput: String
    ): BoardState {
        val reveal = phase == MathPhase.Failed || phase == MathPhase.GameOver

        return when (config.answerMode) {
            MathAnswerMode.TrueFalse -> {
                val correctCol = if (question.isTrueStatement) 0 else 1
                BoardState(
                    rows = 1,
                    cols = 2,
                    cells = listOf(
                        listOf(
                            CellState(value = "TRUE", isHighlighted = reveal && correctCol == 0),
                            CellState(value = "FALSE", isHighlighted = reveal && correctCol == 1)
                        )
                    )
                )
            }

            MathAnswerMode.Choice -> {
                val cells = List(2) { row ->
                    List(2) { col ->
                        val value = question.options[row * 2 + col]
                        CellState(
                            value = value.toString(),
                            isHighlighted = reveal && value == question.result
                        )
                    }
                }
                BoardState(rows = 2, cols = 2, cells = cells)
            }

            MathAnswerMode.Input -> {
                val display = if (reveal) question.result.toString() else typedInput
                BoardState(
                    rows = 5,
                    cols = 3,
                    cells = listOf(
                        listOf(CellState(value = display), CellState(value = ""), CellState(value = "")),
                        listOf(CellState(value = "1"), CellState(value = "2"), CellState(value = "3")),
                        listOf(CellState(value = "4"), CellState(value = "5"), CellState(value = "6")),
                        listOf(CellState(value = "7"), CellState(value = "8"), CellState(value = "9")),
                        listOf(CellState(value = "⌫"), CellState(value = "0"), CellState(value = "OK"))
                    )
                )
            }
        }
    }

    private fun operandsFor(
        operation: MathOperation,
        config: MathConfig,
        random: Random
    ): Triple<Int, Int, Int> {
        val min = config.minValue
        val max = config.maxValue

        return when (operation) {
            MathOperation.Sum -> {
                val left = random.nextInt(min, max + 1)
                val right = random.nextInt(min, max + 1)
                Triple(left, right, left + right)
            }

            MathOperation.Subtraction -> {
                val pairs = ArrayList<Pair<Int, Int>>()
                for (left in min..max) {
                    for (right in min..left) {
                        pairs.add(left to right)
                    }
                }
                val (left, right) = pairs[random.nextInt(pairs.size)]
                Triple(left, right, left - right)
            }

            MathOperation.Multiplication -> {
                val left = random.nextInt(min, max + 1)
                val right = random.nextInt(min, max + 1)
                Triple(left, right, left * right)
            }

            MathOperation.Division -> {
                val pairs = ArrayList<Triple<Int, Int, Int>>()
                for (divisor in 2..max) {
                    for (quotient in 1..max) {
                        val dividend = divisor * quotient
                        if (dividend in min..max) {
                            pairs.add(Triple(dividend, divisor, quotient))
                        }
                    }
                }
                pairs[random.nextInt(pairs.size)]
            }
        }
    }

    private fun falseDelta(result: Int, random: Random): Int {
        val deltas = listOf(-10, -3, -2, -1, 1, 2, 3, 10)
            .filter { result + it >= 0 }
        if (deltas.isEmpty()) return 1
        return deltas[random.nextInt(deltas.size)]
    }

    private fun distractors(correct: Int, random: Random): List<Int> {
        val pool = ArrayList<Int>()
        for (offset in listOf(1, 2, 3, 4, 5, 10)) {
            pool.add(correct - offset)
            pool.add(correct + offset)
        }

        val chosen = pool
            .filter { it >= 0 && it != correct }
            .distinct()
            .shuffled(random)
            .take(3)
            .toMutableList()

        var step = 0
        while (chosen.size < 3) {
            val value = if (step == 0) 0 else correct + step
            if (value >= 0 && value != correct && value !in chosen) {
                chosen.add(value)
            }
            step += 1
        }

        return chosen
    }
}
