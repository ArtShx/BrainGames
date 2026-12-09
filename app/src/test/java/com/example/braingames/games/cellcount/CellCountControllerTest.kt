package com.example.braingames.games.cellcount

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CellCountControllerTest {

    private val engine = CellCountEngine()

    private fun highlighted(board: BoardState): Set<BoardCoordinate> {
        val result = mutableSetOf<BoardCoordinate>()
        board.cells.forEachIndexed { row, cells ->
            cells.forEachIndexed { col, cell ->
                if (cell.isHighlighted) result.add(BoardCoordinate(row, col))
            }
        }
        return result
    }

    private fun typeCount(
        controller: CellCountController,
        snapshot: GameSnapshot,
        value: Int
    ): GameSnapshot {
        var result = snapshot
        value.toString().forEach { digit ->
            result = controller.onDigit(result, digit.digitToInt())
        }
        return result
    }

    private fun submitCount(
        controller: CellCountController,
        snapshot: GameSnapshot,
        value: Int
    ): GameSnapshot {
        return controller.onSubmit(typeCount(controller, snapshot, value))
    }

    private fun clearRound(
        controller: CellCountController,
        preview: GameSnapshot
    ): GameSnapshot {
        val answering = controller.onPreviewFinished(preview)
        return submitCount(controller, answering, controller.getCurrentTargets())
    }

    private fun wrongAnswer(targetCount: Int): Int = if (targetCount == 1) 2 else 1

    @Test
    fun initialState_isSetupWithEmptyBoard() {
        val controller = CellCountController(engine, Random(1))

        assertEquals(CellCountPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getRound())
        assertTrue(controller.initialBoard().cells.flatten().all { it.value.isNullOrBlank() })
        assertEquals("", controller.getInput())
    }

    @Test
    fun startGame_entersPreviewWithConfig() {
        val controller = CellCountController(engine, Random(1))

        val snapshot = controller.startGame(CellCountMode.Fixed, 4, 2)

        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(engine.initialHearts, controller.getHearts())
        assertTrue(controller.getCurrentTargets() in 1..2)
        assertEquals(controller.getCurrentTargets(), highlighted(snapshot.boardState).size)
        assertEquals(4, snapshot.boardState.rows)
        assertEquals("", controller.getInput())
    }

    @Test
    fun previewFinished_entersAnsweringWithoutHighlights() {
        val controller = CellCountController(engine, Random(2))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)

        val answering = controller.onPreviewFinished(preview)

        assertEquals(CellCountPhase.Answering, controller.getPhase())
        assertTrue(highlighted(answering.boardState).isEmpty())
        assertTrue(answering.boardState.cells.flatten().none { it.value == "●" })
    }

    @Test
    fun keypadEditing_appendsCapsAndBackspaces() {
        val controller = CellCountController(engine, Random(3))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)
        var snapshot = controller.onPreviewFinished(preview)

        snapshot = controller.onDigit(snapshot, 1)
        assertEquals("1", controller.getInput())
        snapshot = controller.onDigit(snapshot, 2)
        assertEquals("12", controller.getInput())
        snapshot = controller.onDigit(snapshot, 3)
        assertEquals("12", controller.getInput())

        snapshot = controller.onBackspace(snapshot)
        assertEquals("1", controller.getInput())
        snapshot = controller.onBackspace(snapshot)
        assertEquals("", controller.getInput())
        snapshot = controller.onBackspace(snapshot)
        assertEquals("", controller.getInput())
    }

    @Test
    fun leadingZeroIsIgnored() {
        val controller = CellCountController(engine, Random(4))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)
        var snapshot = controller.onPreviewFinished(preview)

        snapshot = controller.onDigit(snapshot, 0)
        assertEquals("", controller.getInput())
        snapshot = controller.onDigit(snapshot, 3)
        assertEquals("3", controller.getInput())
    }

    @Test
    fun correctSubmitClearsTheRoundAndAdvances() {
        val controller = CellCountController(engine, Random(5))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)

        val after = clearRound(controller, preview)

        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertEquals(2, controller.getRound())
        assertEquals(1, controller.getClearedLevels())
        assertEquals(1, controller.getHighScore().score)
        assertTrue(controller.getCurrentTargets() in 1..2)
        assertEquals(controller.getCurrentTargets(), highlighted(after.boardState).size)
        assertEquals(1, after.moveCount)
        assertEquals(1, controller.getCorrectSubmissions())
    }

    @Test
    fun wrongSubmitCostsAHeartAndGeneratesANewLayoutAtTheSameLevel() {
        val controller = CellCountController(engine, Random(6))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)
        val targets = highlighted(preview.boardState)
        val wrong = wrongAnswer(targets.size)

        var snapshot = controller.onPreviewFinished(preview)
        snapshot = submitCount(controller, snapshot, wrong)

        assertEquals(2, controller.getHearts())
        assertEquals(1, controller.getRound())
        assertEquals(CellCountPhase.Failed, controller.getPhase())
        assertEquals(targets, highlighted(snapshot.boardState))
        assertEquals(targets.size, controller.getRevealedCount())
        assertEquals(true, snapshot.isMistake)
        assertEquals(1, snapshot.moveCount)
        assertEquals("", controller.getInput())
        val failedSnapshot = snapshot
        val sequenceBefore = controller.getLayoutSequence()

        snapshot = controller.onFailureFinished(snapshot)

        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2, controller.getHearts())
        assertTrue(controller.getLayoutSequence() > sequenceBefore)
        assertTrue(controller.getCurrentTargets() in 1..2)
        assertEquals(controller.getCurrentTargets(), highlighted(snapshot.boardState).size)
        assertEquals(0, controller.getRevealedCount())
        assertNull(snapshot.isMistake)
        // Must differ from the Failed snapshot or MutableStateFlow would suppress the update.
        assertNotEquals(failedSnapshot, snapshot)
    }

    @Test
    fun thirdWrongSubmitEndsTheGame() {
        val controller = CellCountController(engine, Random(7))
        var snapshot = controller.startGame(CellCountMode.Fixed, 4, 2)

        repeat(3) { attempt ->
            snapshot = controller.onPreviewFinished(snapshot)
            val wrong = wrongAnswer(controller.getCurrentTargets())
            snapshot = submitCount(controller, snapshot, wrong)
            if (attempt < 2) {
                assertEquals(CellCountPhase.Failed, controller.getPhase())
                snapshot = controller.onFailureFinished(snapshot)
            }
        }

        assertEquals(0, controller.getHearts())
        assertTrue(controller.isGameOver())
        assertEquals(CellCountPhase.GameOver, controller.getPhase())
        assertTrue(snapshot.gameResult is GameResult.InvalidMove)
    }

    @Test
    fun inputIsIgnoredOutsideAnswering() {
        val controller = CellCountController(engine, Random(8))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)

        val afterDigit = controller.onDigit(preview, 5)
        assertEquals("", controller.getInput())
        assertEquals(preview, afterDigit)

        val afterSubmit = controller.onSubmit(preview)
        assertEquals(preview, afterSubmit)
        assertEquals(3, controller.getHearts())
        assertEquals(CellCountPhase.Preview, controller.getPhase())
    }

    @Test
    fun emptySubmitIsIgnored() {
        val controller = CellCountController(engine, Random(9))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)
        val answering = controller.onPreviewFinished(preview)

        val after = controller.onSubmit(answering)

        assertEquals(answering, after)
        assertEquals(CellCountPhase.Answering, controller.getPhase())
        assertEquals(3, controller.getHearts())
    }

    @Test
    fun fixedTenRoundsSolveTheGame() {
        val controller = CellCountController(engine, Random(10))
        var snapshot = controller.startGame(CellCountMode.Fixed, 4, 2)

        repeat(10) {
            snapshot = clearRound(controller, snapshot)
        }

        assertEquals(CellCountPhase.Solved, controller.getPhase())
        assertEquals(10, controller.getClearedLevels())
        assertEquals(10, controller.getHighScore().score)
        assertTrue(snapshot.gameResult is GameResult.Solved)

        val after = controller.onSubmit(snapshot)
        assertEquals(snapshot, after)
        assertEquals(CellCountPhase.Solved, controller.getPhase())
    }

    @Test
    fun fixedKeepsTheChosenConfiguration() {
        val controller = CellCountController(engine, Random(11))
        var snapshot = controller.startGame(CellCountMode.Fixed, 5, 3)

        snapshot = clearRound(controller, snapshot)

        assertEquals(2, controller.getRound())
        assertEquals(5, controller.getCurrentSide())
        assertTrue(controller.getCurrentTargets() in 1..3)
        assertEquals(3, controller.getConfig()?.maxTargets)
        assertEquals(engine.maxRound, controller.getMaxRound())
    }

    @Test
    fun endlessEscalatesAndNeverSolves() {
        val controller = CellCountController(engine, Random(12))
        var snapshot = controller.startGame(CellCountMode.Endless, 4, 2)

        repeat(12) {
            snapshot = clearRound(controller, snapshot)
        }

        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertNotEquals(CellCountPhase.Solved, controller.getPhase())
        assertEquals(13, controller.getRound())
        assertEquals(8, controller.getCurrentSide())
        assertTrue(controller.getCurrentTargets() in 12..14)
        assertEquals(800L, controller.getPreviewMillis())
        assertEquals(12, controller.getClearedLevels())
        assertEquals(12, controller.getHighScore().score)
        assertNull(controller.getMaxRound())
    }

    @Test
    fun endlessWrongDoesNotEscalate() {
        val controller = CellCountController(engine, Random(13))
        val preview = controller.startGame(CellCountMode.Endless, 4, 2)
        val targets = highlighted(preview.boardState)
        val wrong = wrongAnswer(targets.size)

        var snapshot = controller.onPreviewFinished(preview)
        snapshot = submitCount(controller, snapshot, wrong)

        assertEquals(CellCountPhase.Failed, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2, controller.getHearts())
        assertEquals(targets, highlighted(snapshot.boardState))
        val sequenceBefore = controller.getLayoutSequence()

        snapshot = controller.onFailureFinished(snapshot)

        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2000L, controller.getPreviewMillis())
        assertTrue(controller.getLayoutSequence() > sequenceBefore)
        assertTrue(controller.getCurrentTargets() in 1..2)
        assertEquals(controller.getCurrentTargets(), highlighted(snapshot.boardState).size)
    }

    @Test
    fun infiniteWrongLowersDifficultyWithoutEndingTheRun() {
        val controller = CellCountController(engine, Random(14))
        var snapshot = controller.startGame(CellCountMode.Infinite, 4, 2)

        snapshot = clearRound(controller, snapshot)
        assertEquals(2, controller.getRound())
        assertEquals(1, controller.getClearedLevels())

        val targetCount = controller.getCurrentTargets()
        val wrong = wrongAnswer(targetCount)
        val targets = highlighted(snapshot.boardState)
        snapshot = controller.onPreviewFinished(snapshot)
        snapshot = submitCount(controller, snapshot, wrong)

        assertEquals(1, controller.getRound())
        assertEquals(CellCountPhase.Failed, controller.getPhase())
        assertFalse(controller.isGameOver())
        assertEquals(1, controller.getHighScore().score)
        assertNull(controller.getMaxRound())
        assertEquals(targets, highlighted(snapshot.boardState))
        assertEquals(
            "Wrong! There were $targetCount. Difficulty fell to level 1.",
            controller.getStatusText()
        )

        snapshot = controller.onFailureFinished(snapshot)
        assertEquals(CellCountPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertTrue(controller.getCurrentTargets() in 1..2)

        // The difficulty never falls below the starting configuration.
        val secondTargets = highlighted(snapshot.boardState)
        val secondWrong = wrongAnswer(secondTargets.size)
        snapshot = controller.onPreviewFinished(snapshot)
        controller.onSubmit(typeCount(controller, snapshot, secondWrong))

        assertEquals(1, controller.getRound())
        assertEquals(CellCountPhase.Failed, controller.getPhase())
        assertEquals(1, controller.getHighScore().score)
    }

    @Test
    fun onFailureFinishedIsIgnoredOutsideFailed() {
        val controller = CellCountController(engine, Random(15))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)

        val unchanged = controller.onFailureFinished(preview)

        assertEquals(preview, unchanged)
        assertEquals(CellCountPhase.Preview, controller.getPhase())
    }

    @Test
    fun failureDurationIsConfigured() {
        val controller = CellCountController(engine, Random(16))
        controller.startGame(CellCountMode.Fixed, 4, 2)

        assertEquals(1500L, controller.getFailureMillis())
    }

    @Test
    fun highScoreUsesClearedLevelsAndModeAwareDifficulty() {
        val fixed = CellCountController(engine, Random(17))
        fixed.startGame(CellCountMode.Fixed, 5, 3)
        assertEquals("CellCount", fixed.getHighScore().gameReferenceId)
        assertEquals("fixed 5x5 maxTargets=3", fixed.getHighScore().difficulty)
        assertEquals(0, fixed.getHighScore().score)

        val endless = CellCountController(engine, Random(18))
        endless.startGame(CellCountMode.Endless, 5, 3)
        assertEquals("endless start 5x5 maxTargets=3", endless.getHighScore().difficulty)

        val infinite = CellCountController(engine, Random(19))
        infinite.startGame(CellCountMode.Infinite, 5, 3)
        assertEquals("infinite start 5x5 maxTargets=3", infinite.getHighScore().difficulty)
    }

    @Test
    fun resetReturnsToSetupAndKeepsTheConfig() {
        val controller = CellCountController(engine, Random(20))
        controller.startGame(CellCountMode.Endless, 5, 3)

        controller.reset()

        assertEquals(CellCountPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getRound())
        assertEquals(CellCountMode.Endless, controller.getMode())
        assertEquals(5, controller.getConfig()?.side)
        assertEquals(3, controller.getConfig()?.maxTargets)
        assertEquals("", controller.getInput())
    }

    @Test
    fun endRunEntersRunEndedAndForcesASnapshotChange() {
        val controller = CellCountController(engine, Random(21))
        val preview = controller.startGame(CellCountMode.Infinite, 4, 2)

        val ended = controller.endRun(preview)

        assertEquals(CellCountPhase.RunEnded, controller.getPhase())
        assertTrue(ended.gameResult is GameResult.InvalidMove)
        assertNotEquals(preview, ended)
    }

    @Test
    fun endRunIsIgnoredInSetup() {
        val controller = CellCountController(engine, Random(22))
        val initial = GameSnapshot(boardState = controller.initialBoard())

        val after = controller.endRun(initial)

        assertEquals(initial, after)
        assertEquals(CellCountPhase.Setup, controller.getPhase())
    }

    @Test
    fun gridTapsAreNeverAccepted() {
        val controller = CellCountController(engine, Random(23))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 2)
        val answering = controller.onPreviewFinished(preview)

        val after = controller.onCellTap(answering, 0, 0)

        assertTrue(after.earlyReturn)
        assertEquals(CellCountPhase.Answering, controller.getPhase())
        assertEquals(3, controller.getHearts())
    }

    @Test
    fun everySubmissionCountsAsAMove() {
        val controller = CellCountController(engine, Random(24))
        val preview = controller.startGame(CellCountMode.Fixed, 4, 3)
        val wrong = wrongAnswer(controller.getCurrentTargets())

        var snapshot = controller.onPreviewFinished(preview)
        val typed = typeCount(controller, snapshot, wrong)
        snapshot = controller.onSubmit(typed)
        assertEquals(1, snapshot.moveCount)

        snapshot = controller.onFailureFinished(snapshot)
        snapshot = controller.onPreviewFinished(snapshot)
        snapshot = submitCount(controller, snapshot, controller.getCurrentTargets())
        assertEquals(2, snapshot.moveCount)
    }
}
