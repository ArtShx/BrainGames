package com.example.braingames.games.math

import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MathControllerTest {
    private val engine = MathEngine()

    private fun trueFalseConfig() =
        MathConfig(setOf(MathOperation.Sum), 1, 9, 10, MathAnswerMode.TrueFalse)

    private fun choiceConfig() =
        MathConfig(setOf(MathOperation.Sum), 1, 9, 10, MathAnswerMode.Choice)

    private fun inputConfig() =
        MathConfig(
            setOf(MathOperation.Sum, MathOperation.Subtraction),
            1,
            9,
            10,
            MathAnswerMode.Input
        )

    private fun tapTrueFalse(controller: MathController, snapshot: GameSnapshot, correct: Boolean): GameSnapshot {
        val question = requireNotNull(controller.getQuestion())
        val correctCol = if (question.isTrueStatement) 0 else 1
        val col = if (correct) correctCol else 1 - correctCol
        return controller.onCellTap(snapshot, 0, col)
    }

    private fun digitCell(digit: Char): Pair<Int, Int> {
        val value = digit - '0'
        if (value == 0) return 4 to 1
        val index = value - 1
        return (1 + index / 3) to (index % 3)
    }

    private fun typeNumber(controller: MathController, snapshot: GameSnapshot, number: Int): GameSnapshot {
        var current = snapshot
        for (digit in number.toString()) {
            val (row, col) = digitCell(digit)
            current = controller.onCellTap(current, row, col)
        }
        return current
    }

    @Test
    fun initialState_isSetupWithAnEmptyBoard() {
        val controller = MathController(engine, Random(1))

        assertEquals(MathPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getQuestionNumber())
        assertNull(controller.getQuestion())
        assertTrue(controller.initialBoard().cells.flatten().all { it.value.isNullOrBlank() })
    }

    @Test
    fun startGame_entersPlayingQuestionOne() {
        val controller = MathController(engine, Random(2))

        val snapshot = controller.startGame(trueFalseConfig())

        assertEquals(MathPhase.Playing, controller.getPhase())
        assertEquals(3, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertEquals(1, controller.getQuestionNumber())
        assertNotNull(controller.getQuestion())
        assertTrue(snapshot.gameResult is GameResult.InProgress)
        assertEquals(0, snapshot.moveCount)
        assertEquals(1, snapshot.boardState.rows)
        assertEquals(2, snapshot.boardState.cols)
    }

    @Test
    fun correctTrueFalseAnswerScoresAndAdvancesImmediately() {
        val controller = MathController(engine, Random(3))
        val start = controller.startGame(trueFalseConfig())

        val after = tapTrueFalse(controller, start, correct = true)

        assertEquals(1, controller.getCorrectCount())
        assertEquals(2, controller.getQuestionNumber())
        assertEquals(3, controller.getLives())
        assertEquals(MathPhase.Playing, controller.getPhase())
        assertEquals(1, after.moveCount)
        assertNotEquals(start, after)
    }

    @Test
    fun wrongTrueFalseAnswerFailsThenPausesBeforeTheNextQuestion() {
        val controller = MathController(engine, Random(4))
        val start = controller.startGame(trueFalseConfig())

        val failed = tapTrueFalse(controller, start, correct = false)

        assertEquals(2, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertEquals(MathPhase.Failed, controller.getPhase())
        assertEquals(true, failed.isMistake)
        assertEquals(1, failed.moveCount)

        val question = requireNotNull(controller.getQuestion())
        val correctCol = if (question.isTrueStatement) 0 else 1
        assertTrue(failed.boardState.cellAt(0, correctCol).isHighlighted)

        val next = controller.onFailureFinished(failed)

        assertEquals(MathPhase.Playing, controller.getPhase())
        assertEquals(2, controller.getQuestionNumber())
        assertEquals(2, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertNotEquals(failed, next)
    }

    @Test
    fun choiceCellsMapToTheRightOptionIndex() {
        for (index in 0..3) {
            val controller = MathController(engine, Random(100 + index))
            val start = controller.startGame(choiceConfig())
            val question = requireNotNull(controller.getQuestion())
            val shouldScore = question.options[index] == question.result

            val after = controller.onCellTap(start, index / 2, index % 2)

            if (shouldScore) {
                assertEquals(1, controller.getCorrectCount())
                assertEquals(3, controller.getLives())
                assertEquals(MathPhase.Playing, controller.getPhase())
            } else {
                assertEquals(0, controller.getCorrectCount())
                assertEquals(2, controller.getLives())
                assertEquals(MathPhase.Failed, controller.getPhase())
                assertEquals(true, after.isMistake)
            }
        }
    }

    @Test
    fun inputDigitsAppendAndBackspaceRemovesThem() {
        val controller = MathController(engine, Random(5))
        var snapshot = controller.startGame(inputConfig())

        snapshot = controller.onCellTap(snapshot, digitCell('1').first, digitCell('1').second)
        assertEquals("1", controller.getTypedInput())

        snapshot = controller.onCellTap(snapshot, digitCell('2').first, digitCell('2').second)
        assertEquals("12", controller.getTypedInput())

        snapshot = controller.onCellTap(snapshot, 4, 0)
        assertEquals("1", controller.getTypedInput())
    }

    @Test
    fun inputLeadingZeroIsReplacedByTheNextDigit() {
        val controller = MathController(engine, Random(6))
        var snapshot = controller.startGame(inputConfig())

        snapshot = controller.onCellTap(snapshot, digitCell('0').first, digitCell('0').second)
        assertEquals("0", controller.getTypedInput())

        snapshot = controller.onCellTap(snapshot, digitCell('5').first, digitCell('5').second)
        assertEquals("5", controller.getTypedInput())
    }

    @Test
    fun inputIsCappedAtFiveDigits() {
        val controller = MathController(engine, Random(7))
        var snapshot = controller.startGame(inputConfig())

        repeat(7) {
            snapshot = controller.onCellTap(snapshot, digitCell('7').first, digitCell('7').second)
        }

        assertEquals("77777", controller.getTypedInput())
        assertEquals(5, controller.getTypedInput().length)
    }

    @Test
    fun inputEmptySubmitIsIgnored() {
        val controller = MathController(engine, Random(8))
        val start = controller.startGame(inputConfig())

        val after = controller.onCellTap(start, 4, 2)

        assertTrue(after.earlyReturn)
        assertEquals(3, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertEquals(MathPhase.Playing, controller.getPhase())
    }

    @Test
    fun inputCorrectValueScores() {
        val controller = MathController(engine, Random(9))
        var snapshot = controller.startGame(inputConfig())
        val question = requireNotNull(controller.getQuestion())

        snapshot = typeNumber(controller, snapshot, question.result)
        snapshot = controller.onCellTap(snapshot, 4, 2)

        assertEquals(1, controller.getCorrectCount())
        assertEquals(3, controller.getLives())
        assertEquals(MathPhase.Playing, controller.getPhase())
        assertEquals(2, controller.getQuestionNumber())
    }

    @Test
    fun inputWrongValueLosesLifeAndRevealsTheAnswer() {
        val controller = MathController(engine, Random(10))
        var snapshot = controller.startGame(inputConfig())
        val question = requireNotNull(controller.getQuestion())

        snapshot = typeNumber(controller, snapshot, question.result + 1)
        snapshot = controller.onCellTap(snapshot, 4, 2)

        assertEquals(2, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertEquals(MathPhase.Failed, controller.getPhase())
        assertEquals(true, snapshot.isMistake)
        assertEquals(question.result.toString(), snapshot.boardState.cellAt(0, 0).value)
    }

    @Test
    fun timeoutLosesLifeAndRevealsTheAnswer() {
        val controller = MathController(engine, Random(11))
        val start = controller.startGame(trueFalseConfig())
        val question = requireNotNull(controller.getQuestion())

        val failed = controller.onTimeExpired(start)

        assertEquals(2, controller.getLives())
        assertEquals(MathPhase.Failed, controller.getPhase())
        assertEquals(true, failed.isMistake)
        assertTrue(controller.getStatusText().startsWith("Time's up!"))
        val correctCol = if (question.isTrueStatement) 0 else 1
        assertTrue(failed.boardState.cellAt(0, correctCol).isHighlighted)

        // Outside Playing the call is a no-op.
        assertEquals(failed, controller.onTimeExpired(failed))
        assertEquals(2, controller.getLives())
    }

    @Test
    fun timeoutForAnAlreadyAnsweredQuestionIsIgnored() {
        val controller = MathController(engine, Random(19))
        val start = controller.startGame(trueFalseConfig())
        val answeredQuestion = controller.getQuestionNumber()

        val afterCorrect = tapTrueFalse(controller, start, correct = true)
        val afterStaleTimeout = controller.onTimeExpired(afterCorrect, answeredQuestion)

        assertEquals(afterCorrect, afterStaleTimeout)
        assertEquals(3, controller.getLives())
        assertEquals(2, controller.getQuestionNumber())
        assertEquals(MathPhase.Playing, controller.getPhase())
    }

    @Test
    fun threeMistakesEndTheGame() {
        val controller = MathController(engine, Random(12))
        var snapshot = controller.startGame(trueFalseConfig())

        repeat(3) { attempt ->
            snapshot = tapTrueFalse(controller, snapshot, correct = false)
            if (attempt < 2) {
                assertEquals(MathPhase.Failed, controller.getPhase())
                snapshot = controller.onFailureFinished(snapshot)
            }
        }

        assertEquals(0, controller.getLives())
        assertTrue(controller.isGameOver())
        assertEquals(MathPhase.GameOver, controller.getPhase())
        assertTrue(snapshot.gameResult is GameResult.InvalidMove)

        val question = requireNotNull(controller.getQuestion())
        val correctCol = if (question.isTrueStatement) 0 else 1
        assertTrue(snapshot.boardState.cellAt(0, correctCol).isHighlighted)

        val after = controller.onCellTap(snapshot, 0, 0)
        assertTrue(after.earlyReturn)
        assertTrue(after.gameResult is GameResult.InvalidMove)
    }

    @Test
    fun tapsOutsidePlayingAreIgnored() {
        val controller = MathController(engine, Random(13))
        val setup = GameSnapshot(boardState = controller.initialBoard())

        val setupTap = controller.onCellTap(setup, 0, 0)
        assertTrue(setupTap.earlyReturn)
        assertEquals(MathPhase.Setup, controller.getPhase())

        val start = controller.startGame(trueFalseConfig())
        val failed = tapTrueFalse(controller, start, correct = false)
        val failedTap = controller.onCellTap(failed, 0, 0)
        assertTrue(failedTap.earlyReturn)
        assertEquals(MathPhase.Failed, controller.getPhase())
    }

    @Test
    fun outOfBoundsTapIsInvalidAndCostsNothing() {
        val controller = MathController(engine, Random(14))
        val start = controller.startGame(trueFalseConfig())

        val after = controller.onCellTap(start, 1, 0)

        assertTrue(after.earlyReturn)
        assertTrue(after.gameResult is GameResult.InvalidMove)
        assertEquals(3, controller.getLives())
        assertEquals(MathPhase.Playing, controller.getPhase())
    }

    @Test
    fun resetReturnsToSetupAndKeepsTheConfiguration() {
        val controller = MathController(engine, Random(15))
        val config = inputConfig()
        controller.startGame(config)
        controller.onTimeExpired(controller.startGame(config))

        val snapshot = controller.reset()

        assertEquals(MathPhase.Setup, controller.getPhase())
        assertEquals(3, controller.getLives())
        assertEquals(0, controller.getCorrectCount())
        assertEquals(0, controller.getAnsweredCount())
        assertEquals(0, controller.getQuestionNumber())
        assertFalse(controller.isGameOver())
        assertNull(controller.getQuestion())
        assertEquals(config, controller.getConfig())
        assertTrue(snapshot.boardState.cells.flatten().all { it.value.isNullOrBlank() })
    }

    @Test
    fun highScoreUsesScoreIdAndConfigurationString() {
        val trueFalse = MathController(engine, Random(16))
        trueFalse.startGame(
            MathConfig(
                setOf(MathOperation.Sum, MathOperation.Multiplication),
                1,
                20,
                8,
                MathAnswerMode.TrueFalse
            )
        )
        val tfScore = trueFalse.getHighScore()
        assertEquals("Math", tfScore.gameReferenceId)
        assertEquals(0, tfScore.score)
        assertTrue(tfScore.duration >= 0)
        assertEquals("truefalse ops=+× range=1..20 time=8s", tfScore.difficulty)

        val input = MathController(engine, Random(17))
        input.startGame(
            MathConfig(
                setOf(MathOperation.Subtraction),
                5,
                15,
                12,
                MathAnswerMode.Input
            )
        )
        assertEquals("input ops=- range=5..15 time=12s", input.getHighScore().difficulty)

        val choice = MathController(engine, Random(18))
        var snapshot = choice.startGame(
            MathConfig(
                setOf(MathOperation.Division),
                1,
                10,
                10,
                MathAnswerMode.Choice
            )
        )
        assertEquals("choice ops=÷ range=1..10 time=10s", choice.getHighScore().difficulty)

        val question = requireNotNull(choice.getQuestion())
        val index = question.options.indexOf(question.result)
        snapshot = choice.onCellTap(snapshot, index / 2, index % 2)
        assertEquals(1, choice.getHighScore().score)
    }

    @Test
    fun singleOperationConfigurationsAlwaysGenerateValidQuestions() {
        for (operation in MathOperation.entries) {
            val config = MathConfig(setOf(operation), 5, 15, 10, MathAnswerMode.Choice)
            for (seed in 0 until 40) {
                val controller = MathController(engine, Random(seed))
                val start = controller.startGame(config)
                val question = requireNotNull(controller.getQuestion())
                val index = question.options.indexOf(question.result)
                val after = controller.onCellTap(start, index / 2, index % 2)

                assertEquals(1, controller.getCorrectCount())
                assertEquals(MathPhase.Playing, controller.getPhase())
                assertNotEquals(start, after)
            }
        }
    }
}
