package com.example.braingames.games.memory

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

class MemoryGameControllerTest {

    private val engine = MemoryEngine()

    private fun highlighted(board: BoardState): Set<BoardCoordinate> {
        val result = mutableSetOf<BoardCoordinate>()
        board.cells.forEachIndexed { row, cells ->
            cells.forEachIndexed { col, cell ->
                if (cell.isHighlighted) result.add(BoardCoordinate(row, col))
            }
        }
        return result
    }

    private fun allCells(side: Int): List<BoardCoordinate> =
        (0 until side).flatMap { row ->
            (0 until side).map { col -> BoardCoordinate(row, col) }
        }

    private fun missFor(side: Int, targets: Set<BoardCoordinate>): BoardCoordinate =
        allCells(side).first { it !in targets }

    private fun clearRound(
        controller: MemoryGameController,
        preview: GameSnapshot
    ): GameSnapshot {
        val targets = highlighted(preview.boardState)
        var snapshot = controller.onPreviewFinished(preview)
        targets.forEach { target ->
            snapshot = controller.onCellTap(snapshot, target.row, target.col)
        }
        return snapshot
    }

    @Test
    fun initialState_isSetupWithEmptyBoard() {
        val controller = MemoryGameController(engine, Random(1))

        assertEquals(MemoryPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getRound())
        assertTrue(controller.initialBoard().cells.flatten().all { it.value.isNullOrBlank() })
    }

    @Test
    fun startGame_entersPreviewWithConfig() {
        val controller = MemoryGameController(engine, Random(1))

        val snapshot = controller.startGame(MemoryMode.Fixed, 4, 2)

        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(engine.initialHearts, controller.getHearts())
        assertEquals(2, highlighted(snapshot.boardState).size)
        assertEquals(4, snapshot.boardState.rows)
    }

    @Test
    fun previewFinished_entersPlayingWithoutHighlights() {
        val controller = MemoryGameController(engine, Random(2))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)

        val playing = controller.onPreviewFinished(preview)

        assertEquals(MemoryPhase.Playing, controller.getPhase())
        assertTrue(highlighted(playing.boardState).isEmpty())
        assertTrue(playing.boardState.cells.flatten().none { it.value == "●" })
    }

    @Test
    fun correctTapsClearTheRoundAndAdvance() {
        val controller = MemoryGameController(engine, Random(3))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)

        val after = clearRound(controller, preview)

        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertEquals(2, controller.getRound())
        assertEquals(1, controller.getClearedLevels())
        assertEquals(1, controller.getHighScore().score)
        assertEquals(2, highlighted(after.boardState).size)
    }

    @Test
    fun missCostsAHeartAndReplaysTheSameTargets() {
        val controller = MemoryGameController(engine, Random(4))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)
        val targets = highlighted(preview.boardState)
        val miss = missFor(4, targets)

        var snapshot = controller.onPreviewFinished(preview)
        snapshot = controller.onCellTap(snapshot, miss.row, miss.col)

        assertEquals(2, controller.getHearts())
        assertEquals(1, controller.getRound())
        assertEquals(MemoryPhase.Failed, controller.getPhase())
        assertEquals(targets, highlighted(snapshot.boardState))
        assertEquals(true, snapshot.isMistake)
        val failedSnapshot = snapshot

        snapshot = controller.onFailureFinished(snapshot)

        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2, controller.getHearts())
        assertEquals(targets, highlighted(snapshot.boardState))
        // Must differ from the Failed snapshot or MutableStateFlow would suppress the update.
        assertNotEquals(failedSnapshot, snapshot)
    }

    @Test
    fun thirdMissEndsTheGame() {
        val controller = MemoryGameController(engine, Random(5))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)
        val targets = highlighted(preview.boardState)
        val miss = missFor(4, targets)

        var snapshot = preview
        repeat(3) { attempt ->
            snapshot = controller.onPreviewFinished(snapshot)
            snapshot = controller.onCellTap(snapshot, miss.row, miss.col)
            if (attempt < 2) {
                assertEquals(MemoryPhase.Failed, controller.getPhase())
                snapshot = controller.onFailureFinished(snapshot)
            }
        }

        assertEquals(0, controller.getHearts())
        assertTrue(controller.isGameOver())
        assertEquals(MemoryPhase.GameOver, controller.getPhase())
        assertTrue(snapshot.gameResult is GameResult.InvalidMove)
    }

    @Test
    fun tapDuringPreviewIsIgnored() {
        val controller = MemoryGameController(engine, Random(6))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)

        val result = controller.onCellTap(preview, 0, 0)

        assertTrue(result.earlyReturn)
        assertEquals(3, controller.getHearts())
        assertEquals(MemoryPhase.Preview, controller.getPhase())
    }

    @Test
    fun outOfBoundsTapIsInvalidAndCostsNothing() {
        val controller = MemoryGameController(engine, Random(7))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)
        val playing = controller.onPreviewFinished(preview)

        val result = controller.onCellTap(playing, -1, 0)

        assertTrue(result.earlyReturn)
        assertTrue(result.gameResult is GameResult.InvalidMove)
        assertEquals(3, controller.getHearts())
        assertEquals(MemoryPhase.Playing, controller.getPhase())
    }

    @Test
    fun retappingATargetIsAccepted() {
        val controller = MemoryGameController(engine, Random(8))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 3)
        val firstTarget = highlighted(preview.boardState).first()

        var snapshot = controller.onPreviewFinished(preview)
        snapshot = controller.onCellTap(snapshot, firstTarget.row, firstTarget.col)
        val afterFirstTap = snapshot.moveCount
        snapshot = controller.onCellTap(snapshot, firstTarget.row, firstTarget.col)

        assertEquals(afterFirstTap + 1, snapshot.moveCount)
        assertEquals(MemoryPhase.Playing, controller.getPhase())
    }

    @Test
    fun fixedTenClearsSolveTheGame() {
        val controller = MemoryGameController(engine, Random(9))
        var snapshot = controller.startGame(MemoryMode.Fixed, 4, 2)

        repeat(10) {
            snapshot = clearRound(controller, snapshot)
        }

        assertEquals(MemoryPhase.Solved, controller.getPhase())
        assertEquals(10, controller.getClearedLevels())
        assertEquals(10, controller.getHighScore().score)
        assertTrue(snapshot.gameResult is GameResult.Solved)
    }

    @Test
    fun tapsAfterSolvedDoNotReplaceTheResult() {
        val controller = MemoryGameController(engine, Random(10))
        var snapshot = controller.startGame(MemoryMode.Fixed, 4, 2)

        repeat(10) {
            snapshot = clearRound(controller, snapshot)
        }

        val after = controller.onCellTap(snapshot, 0, 0)

        assertTrue(after.earlyReturn)
        assertTrue(after.gameResult is GameResult.Solved)
        assertEquals(MemoryPhase.Solved, controller.getPhase())
    }

    @Test
    fun fixedKeepsTheChosenConfiguration() {
        val controller = MemoryGameController(engine, Random(11))
        var snapshot = controller.startGame(MemoryMode.Fixed, 5, 3)

        snapshot = clearRound(controller, snapshot)

        assertEquals(2, controller.getRound())
        assertEquals(5, controller.getCurrentSide())
        assertEquals(3, controller.getCurrentTargets())
        assertEquals(engine.maxRound, controller.getMaxRound())
    }

    @Test
    fun endlessEscalatesAndNeverSolves() {
        val controller = MemoryGameController(engine, Random(12))
        var snapshot = controller.startGame(MemoryMode.Endless, 4, 2)

        repeat(12) {
            snapshot = clearRound(controller, snapshot)
        }

        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertNotEquals(MemoryPhase.Solved, controller.getPhase())
        assertEquals(13, controller.getRound())
        assertEquals(8, controller.getCurrentSide())
        assertEquals(14, controller.getCurrentTargets())
        assertEquals(800L, controller.getPreviewMillis())
        assertEquals(12, controller.getClearedLevels())
        assertEquals(12, controller.getHighScore().score)
        assertNull(controller.getMaxRound())
    }

    @Test
    fun endlessMissDoesNotEscalate() {
        val controller = MemoryGameController(engine, Random(13))
        val preview = controller.startGame(MemoryMode.Endless, 4, 2)
        val targets = highlighted(preview.boardState)
        val miss = missFor(4, targets)

        var snapshot = controller.onPreviewFinished(preview)
        snapshot = controller.onCellTap(snapshot, miss.row, miss.col)

        assertEquals(MemoryPhase.Failed, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2, controller.getHearts())
        assertEquals(targets, highlighted(snapshot.boardState))

        snapshot = controller.onFailureFinished(snapshot)

        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(2000L, controller.getPreviewMillis())
        assertEquals(targets, highlighted(snapshot.boardState))
    }

    @Test
    fun infiniteMissLowersDifficultyWithoutEndingTheRun() {
        val controller = MemoryGameController(engine, Random(14))
        var snapshot = controller.startGame(MemoryMode.Infinite, 4, 2)

        snapshot = clearRound(controller, snapshot)
        assertEquals(2, controller.getRound())
        assertEquals(1, controller.getClearedLevels())

        val targets = highlighted(snapshot.boardState)
        val miss = missFor(snapshot.boardState.rows, targets)
        snapshot = controller.onPreviewFinished(snapshot)
        snapshot = controller.onCellTap(snapshot, miss.row, miss.col)

        assertEquals(1, controller.getRound())
        assertEquals(MemoryPhase.Failed, controller.getPhase())
        assertFalse(controller.isGameOver())
        assertEquals(1, controller.getHighScore().score)
        assertNull(controller.getMaxRound())
        assertEquals("Missed! Difficulty fell to level 1.", controller.getStatusText())

        snapshot = controller.onFailureFinished(snapshot)
        assertEquals(MemoryPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())

        // The difficulty never falls below the starting configuration.
        val secondTargets = highlighted(snapshot.boardState)
        val secondMiss = missFor(snapshot.boardState.rows, secondTargets)
        snapshot = controller.onPreviewFinished(snapshot)
        controller.onCellTap(snapshot, secondMiss.row, secondMiss.col)

        assertEquals(1, controller.getRound())
        assertEquals(MemoryPhase.Failed, controller.getPhase())
        assertEquals(1, controller.getHighScore().score)
    }

    @Test
    fun onFailureFinishedIsIgnoredOutsideFailed() {
        val controller = MemoryGameController(engine, Random(19))
        val preview = controller.startGame(MemoryMode.Fixed, 4, 2)

        val unchanged = controller.onFailureFinished(preview)

        assertEquals(preview, unchanged)
        assertEquals(MemoryPhase.Preview, controller.getPhase())
    }

    @Test
    fun failureDurationIsConfigured() {
        val controller = MemoryGameController(engine, Random(20))
        controller.startGame(MemoryMode.Fixed, 4, 2)

        assertEquals(1500L, controller.getFailureMillis())
    }

    @Test
    fun highScoreUsesClearedLevelsAndModeAwareDifficulty() {
        val fixed = MemoryGameController(engine, Random(15))
        fixed.startGame(MemoryMode.Fixed, 5, 3)
        assertEquals("Memory", fixed.getHighScore().gameReferenceId)
        assertEquals("fixed 5x5 targets=3", fixed.getHighScore().difficulty)
        assertEquals(0, fixed.getHighScore().score)

        val endless = MemoryGameController(engine, Random(16))
        endless.startGame(MemoryMode.Endless, 5, 3)
        assertEquals("endless start 5x5 targets=3", endless.getHighScore().difficulty)

        val infinite = MemoryGameController(engine, Random(17))
        infinite.startGame(MemoryMode.Infinite, 5, 3)
        assertEquals("infinite start 5x5 targets=3", infinite.getHighScore().difficulty)
    }

    @Test
    fun resetReturnsToSetupAndKeepsTheConfig() {
        val controller = MemoryGameController(engine, Random(18))
        controller.startGame(MemoryMode.Endless, 5, 3)

        controller.reset()

        assertEquals(MemoryPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getRound())
        assertEquals(MemoryMode.Endless, controller.getMode())
        assertEquals(5, controller.getConfig()?.side)
        assertEquals(3, controller.getConfig()?.targets)
    }
}
