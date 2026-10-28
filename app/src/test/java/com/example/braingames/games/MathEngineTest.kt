package com.example.braingames.games

import com.example.braingames.core.GameType
import com.example.braingames.games.math.MathAnswerMode
import com.example.braingames.games.math.MathConfig
import com.example.braingames.games.math.MathEngine
import com.example.braingames.games.math.MathOperation
import com.example.braingames.games.math.MathPhase
import com.example.braingames.games.math.MathQuestion
import com.example.braingames.games.math.prompt
import com.example.braingames.games.math.statement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class MathEngineTest {
    private val engine = MathEngine()

    private fun configs(mode: MathAnswerMode): List<MathConfig> {
        val operations = MathOperation.entries
        val subsets = (1 until (1 shl operations.size)).map { mask ->
            operations.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 }.toSet()
        }
        val ranges = listOf(1 to 10, 1 to 20, 5 to 15, 1 to 100)
        return subsets.flatMap { ops ->
            ranges.map { (min, max) ->
                MathConfig(
                    operations = ops,
                    minValue = min,
                    maxValue = max,
                    thinkingSeconds = 10,
                    answerMode = mode
                )
            }
        }
    }

    private fun assertInvalid(config: MathConfig) {
        try {
            engine.validateConfig(config)
            fail("Expected IllegalArgumentException for $config")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun validateConfig_acceptsDefaultsAndRejectsOutOfRangeValues() {
        engine.validateConfig(MathConfig.Default)

        val defaults = MathConfig.Default
        assertInvalid(defaults.copy(operations = emptySet()))
        assertInvalid(defaults.copy(minValue = 0))
        assertInvalid(defaults.copy(minValue = 101))
        assertInvalid(defaults.copy(maxValue = defaults.minValue))
        assertInvalid(defaults.copy(maxValue = 101))
        assertInvalid(defaults.copy(thinkingSeconds = 2))
        assertInvalid(defaults.copy(thinkingSeconds = 61))
        assertInvalid(defaults.copy(minValue = 100, maxValue = 100))
    }

    @Test
    fun generatedOperandsStayInRangeAndRespectOperationRules() {
        for (config in configs(MathAnswerMode.Input)) {
            for (seed in 0 until 10) {
                val random = Random(seed)
                repeat(20) {
                    val question = engine.generateQuestion(config, random)
                    assertTrue(question.left in config.minValue..config.maxValue)
                    assertTrue(question.result >= 0)

                    when (question.operation) {
                        MathOperation.Sum -> {
                            assertTrue(question.right in config.minValue..config.maxValue)
                            assertEquals(question.left + question.right, question.result)
                        }

                        MathOperation.Subtraction -> {
                            assertTrue(question.right in config.minValue..config.maxValue)
                            assertTrue(question.left >= question.right)
                            assertEquals(question.left - question.right, question.result)
                        }

                        MathOperation.Multiplication -> {
                            assertTrue(question.right in config.minValue..config.maxValue)
                            assertEquals(question.left * question.right, question.result)
                        }

                        MathOperation.Division -> {
                            assertTrue(question.right in 2..config.maxValue)
                            assertEquals(0, question.left % question.right)
                            assertEquals(question.left / question.right, question.result)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun trueFalse_statementsAreConsistentAndNonNegative() {
        for (config in configs(MathAnswerMode.TrueFalse)) {
            for (seed in 0 until 10) {
                val random = Random(seed)
                repeat(40) {
                    val question = engine.generateQuestion(config, random)
                    assertEquals(
                        question.isTrueStatement,
                        question.displayedResult == question.result
                    )
                    assertTrue(question.displayedResult >= 0)
                    if (question.isTrueStatement) {
                        assertEquals(question.result, question.displayedResult)
                    } else {
                        assertNotEquals(question.result, question.displayedResult)
                    }
                }
            }
        }
    }

    @Test
    fun choice_hasFourDistinctOptionsWithOneCorrect() {
        val positions = mutableSetOf<Int>()
        for (config in configs(MathAnswerMode.Choice)) {
            for (seed in 0 until 50) {
                val question = engine.generateQuestion(config, Random(seed))
                assertEquals(4, question.options.size)
                assertEquals(4, question.options.toSet().size)
                assertEquals(1, question.options.count { it == question.result })
                positions.add(question.options.indexOf(question.result))
            }
        }
        assertEquals(setOf(0, 1, 2, 3), positions)
    }

    @Test
    fun input_hasNoOptionsAndShowsTheResult() {
        for (config in configs(MathAnswerMode.Input)) {
            val question = engine.generateQuestion(config, Random(3))
            assertTrue(question.options.isEmpty())
            assertEquals(question.result, question.displayedResult)
            assertTrue(question.isTrueStatement)
        }
    }

    @Test
    fun promptAndStatement_useOperationSymbols() {
        val base = MathQuestion(
            operation = MathOperation.Sum,
            left = 7,
            right = 8,
            result = 15,
            displayedResult = 15,
            isTrueStatement = true,
            options = emptyList()
        )

        assertEquals("7 + 8 = ?", prompt(base))
        assertEquals("7 + 8 = 15", statement(base))
        assertEquals("7 - 8 = ?", prompt(base.copy(operation = MathOperation.Subtraction)))
        assertEquals("7 × 8 = 15", statement(base.copy(operation = MathOperation.Multiplication)))
        assertEquals("7 ÷ 8 = ?", prompt(base.copy(operation = MathOperation.Division)))
    }

    @Test
    fun createBoard_trueFalseHighlightsTheCorrectButtonOnReveal() {
        val config = MathConfig(setOf(MathOperation.Sum), 1, 10, 10, MathAnswerMode.TrueFalse)
        val trueQuestion = MathQuestion(
            operation = MathOperation.Sum,
            left = 2,
            right = 3,
            result = 5,
            displayedResult = 5,
            isTrueStatement = true,
            options = emptyList()
        )

        val playing = engine.createBoard(trueQuestion, config, MathPhase.Playing, "")
        assertEquals(1, playing.rows)
        assertEquals(2, playing.cols)
        assertEquals("TRUE", playing.cellAt(0, 0).value)
        assertEquals("FALSE", playing.cellAt(0, 1).value)
        assertFalse(playing.cellAt(0, 0).isHighlighted)
        assertFalse(playing.cellAt(0, 1).isHighlighted)

        val failed = engine.createBoard(trueQuestion, config, MathPhase.Failed, "")
        assertTrue(failed.cellAt(0, 0).isHighlighted)
        assertFalse(failed.cellAt(0, 1).isHighlighted)

        val falseQuestion = trueQuestion.copy(displayedResult = 9, isTrueStatement = false)
        val gameOver = engine.createBoard(falseQuestion, config, MathPhase.GameOver, "")
        assertFalse(gameOver.cellAt(0, 0).isHighlighted)
        assertTrue(gameOver.cellAt(0, 1).isHighlighted)
    }

    @Test
    fun createBoard_choiceLaysOutOptionsAndHighlightsTheResult() {
        val config = MathConfig(setOf(MathOperation.Sum), 1, 10, 10, MathAnswerMode.Choice)
        val question = MathQuestion(
            operation = MathOperation.Sum,
            left = 2,
            right = 3,
            result = 5,
            displayedResult = 5,
            isTrueStatement = true,
            options = listOf(1, 5, 7, 9)
        )

        val playing = engine.createBoard(question, config, MathPhase.Playing, "")
        assertEquals(2, playing.rows)
        assertEquals(2, playing.cols)
        assertEquals("1", playing.cellAt(0, 0).value)
        assertEquals("5", playing.cellAt(0, 1).value)
        assertEquals("7", playing.cellAt(1, 0).value)
        assertEquals("9", playing.cellAt(1, 1).value)
        assertTrue(playing.cells.flatten().none { it.isHighlighted })

        val failed = engine.createBoard(question, config, MathPhase.Failed, "")
        assertTrue(failed.cellAt(0, 1).isHighlighted)
        assertFalse(failed.cellAt(0, 0).isHighlighted)
    }

    @Test
    fun createBoard_inputLaysOutKeypadAndRevealsTheResult() {
        val config = MathConfig(setOf(MathOperation.Sum), 1, 10, 10, MathAnswerMode.Input)
        val question = MathQuestion(
            operation = MathOperation.Sum,
            left = 2,
            right = 3,
            result = 5,
            displayedResult = 5,
            isTrueStatement = true,
            options = emptyList()
        )

        val playing = engine.createBoard(question, config, MathPhase.Playing, "12")
        assertEquals(5, playing.rows)
        assertEquals(3, playing.cols)
        assertEquals("12", playing.cellAt(0, 0).value)
        assertEquals("1", playing.cellAt(1, 0).value)
        assertEquals("9", playing.cellAt(3, 2).value)
        assertEquals("⌫", playing.cellAt(4, 0).value)
        assertEquals("0", playing.cellAt(4, 1).value)
        assertEquals("OK", playing.cellAt(4, 2).value)

        val failed = engine.createBoard(question, config, MathPhase.Failed, "12")
        assertEquals("5", failed.cellAt(0, 0).value)
    }

    @Test
    fun engineConstantsMatchTheSpecification() {
        val config = MathConfig.Default.copy(thinkingSeconds = 7)
        assertEquals(7_000L, engine.thinkingMillis(config))
        assertEquals(1_500L, engine.failureMillis)
        assertEquals(5, engine.maxInputDigits)
        assertEquals(3, engine.initialLives)
        assertEquals(GameType.Math, engine.gameType)
        assertEquals("Math", engine.meta.title)
        assertEquals(5, engine.meta.boardRows)
        assertEquals(3, engine.meta.boardCols)
    }
}
