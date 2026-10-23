package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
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

class PerilousPathControllerTest {

    private val engine = PerilousPathEngine()

    @Test
    fun initialPhase_isSetupWithEmptyBoard() {
        val controller = PerilousPathController(engine, Random(1))

        assertEquals(PerilousPhase.Setup, controller.getPhase())
        val board = controller.initialBoard()
        assertEquals(4, board.rows)
        assertEquals(4, board.cols)
        assertTrue(board.cells.flatten().all { it.value.isNullOrBlank() })
    }

    @Test
    fun startGame_entersPreviewWithLivesAndRound() {
        val controller = PerilousPathController(engine, Random(1))

        val snapshot = controller.startGame(side = 4, bombs = 2)

        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getRound())
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(2, snapshot.boardState.cells.flatten().count { it.value == "X" })
    }

    @Test
    fun previewFinished_entersPlayingWithEmptyPath() {
        val controller = PerilousPathController(engine, Random(2))
        val snapshot = controller.startGame(side = 4, bombs = 2)

        val playing = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()
        assertNotNull(level)
        level!!

        assertEquals(PerilousPhase.Playing, controller.getPhase())
        assertTrue(controller.getPath().isEmpty())
        assertEquals("S", playing.boardState.cellAt(level.start.row, level.start.col).value)
        assertEquals("E", playing.boardState.cellAt(level.end.row, level.end.col).value)
    }

    @Test
    fun eitherEndpoint_canStartThePath() {
        val controller = PerilousPathController(engine, Random(2))
        var snapshot = controller.startGame(side = 4, bombs = 2)
        snapshot = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()!!

        snapshot = controller.onCellTap(snapshot, level.end.row, level.end.col)

        assertEquals(listOf(level.end), controller.getPath())
        assertEquals(0, snapshot.moveCount)
        assertEquals(PerilousPhase.Playing, controller.getPhase())
    }

    @Test
    fun pathStartedAtEnd_completesAtStart() {
        val controller = PerilousPathController(engine, Random(16))
        var snapshot = controller.startGame(side = 4, bombs = 4)
        snapshot = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()!!
        snapshot = controller.onCellTap(snapshot, level.end.row, level.end.col)

        val reversedPath = safePath(level).reversed()
        snapshot = tapPath(controller, snapshot, reversedPath)

        assertEquals(PerilousPhase.LevelClear, controller.getPhase())
        assertEquals(1, controller.getClearedLevels())
    }

    @Test
    fun nonEndpointTapWhilePathIsEmpty_isIgnored() {
        val controller = PerilousPathController(engine, Random(17))
        var snapshot = controller.startGame(side = 4, bombs = 2)
        snapshot = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()!!
        val nonEndpoint = (0 until level.side).flatMap { row ->
            (0 until level.side).map { col -> BoardCoordinate(row, col) }
        }.first { it != level.start && it != level.end }

        snapshot = controller.onCellTap(snapshot, nonEndpoint.row, nonEndpoint.col)

        assertTrue(snapshot.earlyReturn)
        assertTrue(controller.getPath().isEmpty())
        assertEquals(0, snapshot.moveCount)
    }

    @Test
    fun adjacentTap_extendsPathAndIncrementsMoveCount() {
        val controller = PerilousPathController(engine, Random(3))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val neighbour = neighbours(level.start, level.side).first()

        snapshot = controller.onCellTap(snapshot, neighbour.row, neighbour.col)

        assertEquals(2, controller.getPath().size)
        assertEquals(neighbour, controller.getPath().last())
        assertEquals(1, snapshot.moveCount)
        assertEquals(PerilousPhase.Playing, controller.getPhase())
    }

    @Test
    fun nonAdjacentTap_isInvalidAndCostsNothing() {
        val controller = PerilousPathController(engine, Random(4))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val livesBefore = controller.getLives()

        snapshot = controller.onCellTap(snapshot, level.end.row, level.end.col)

        assertTrue(snapshot.gameResult is GameResult.InvalidMove)
        assertTrue(snapshot.earlyReturn)
        assertEquals(livesBefore, controller.getLives())
        assertEquals(1, controller.getPath().size)
    }

    @Test
    fun outOfBoundsTap_isInvalidAndCostsNothing() {
        val controller = PerilousPathController(engine, Random(5))
        var snapshot = startPlaying(controller)
        val livesBefore = controller.getLives()

        snapshot = controller.onCellTap(snapshot, -1, 0)

        assertTrue(snapshot.gameResult is GameResult.InvalidMove)
        assertTrue(snapshot.earlyReturn)
        assertEquals(livesBefore, controller.getLives())
    }

    @Test
    fun revisitingAVisitedCell_isIgnored() {
        val controller = PerilousPathController(engine, Random(6))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val neighbour = neighbours(level.start, level.side).first()

        snapshot = controller.onCellTap(snapshot, neighbour.row, neighbour.col)
        val moveCount = snapshot.moveCount
        snapshot = controller.onCellTap(snapshot, neighbour.row, neighbour.col)

        assertTrue(snapshot.earlyReturn)
        assertEquals(moveCount, snapshot.moveCount)
        assertEquals(2, controller.getPath().size)
    }

    @Test
    fun drawingOverABombMidPath_isSafeAndHidden() {
        val controller = PerilousPathController(engine, Random(7))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val crossing = crossingPath(level)
        assertNotNull(crossing)

        val bombIndex = crossing!!.indexOfFirst { it in level.bombs }
        assertTrue(bombIndex > 0)

        for (coord in crossing.subList(1, bombIndex + 1)) {
            snapshot = controller.onCellTap(snapshot, coord.row, coord.col)
        }

        val bomb = crossing[bombIndex]
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(PerilousPhase.Playing, controller.getPhase())
        assertEquals("●", snapshot.boardState.cellAt(bomb.row, bomb.col).value)
        assertTrue(snapshot.boardState.cells.flatten().none { it.value == "X" })
    }

    @Test
    fun cleanConnection_clearsTheLevel() {
        val controller = PerilousPathController(engine, Random(8))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val safePath = safePath(level)

        snapshot = tapPath(controller, snapshot, safePath)

        assertEquals(PerilousPhase.LevelClear, controller.getPhase())
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(1, controller.getClearedLevels())
        assertTrue(snapshot.gameResult is GameResult.InProgress)
        assertEquals(
            level.bombs.size,
            snapshot.boardState.cells.flatten().count { it.value == "X" }
        )
    }

    @Test
    fun connectionThroughABomb_revealsBombsThenGeneratesANewLevel() {
        val controller = PerilousPathController(engine, Random(9))
        var snapshot = startPlaying(controller)
        val oldLevel = controller.getLevel()!!
        val crossing = crossingPath(oldLevel)
        assertNotNull(crossing)

        snapshot = tapPath(controller, snapshot, crossing!!)

        assertEquals(engine.initialLives - 1, controller.getLives())
        assertEquals(PerilousPhase.Failed, controller.getPhase())
        assertEquals(oldLevel, controller.getLevel())
        assertEquals(true, snapshot.isMistake)
        assertEquals(1, controller.getRound())
        assertTrue(controller.getPath().any { it in oldLevel.bombs })
        val revealed = snapshot.boardState.cells.flatten().count { it.value == "X" }
        assertEquals(oldLevel.bombs.size, revealed)

        snapshot = controller.onFailureFinished(snapshot)

        val newLevel = controller.getLevel()
        assertNotNull(newLevel)
        newLevel!!
        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertNotEquals(oldLevel, newLevel)
        assertTrue(controller.getPath().isEmpty())
        assertEquals(1, controller.getRound())
    }

    @Test
    fun runningOutOfLives_endsTheGame() {
        val controller = PerilousPathController(engine, Random(10))
        var snapshot = startPlaying(controller)

        repeat(engine.initialLives) {
            val level = controller.getLevel()!!
            val crossing = crossingPath(level)
            assertNotNull(crossing)
            snapshot = tapPath(controller, snapshot, crossing!!)
            if (controller.getLives() > 0) {
                assertEquals(PerilousPhase.Failed, controller.getPhase())
                snapshot = controller.onFailureFinished(snapshot)
                snapshot = controller.onPreviewFinished(snapshot)
                val newLevel = controller.getLevel()!!
                snapshot = controller.onCellTap(snapshot, newLevel.start.row, newLevel.start.col)
            }
        }

        assertTrue(controller.isGameOver())
        assertEquals(PerilousPhase.GameOver, controller.getPhase())
        assertTrue(snapshot.gameResult is GameResult.InvalidMove)

        val blocked = controller.onCellTap(snapshot, 0, 0)
        assertTrue(blocked.earlyReturn)
    }

    @Test
    fun levelClearFinished_advancesRoundAndPreviewsANewLevel() {
        val controller = PerilousPathController(engine, Random(11))
        var snapshot = startPlaying(controller)
        val firstLevel = controller.getLevel()!!
        snapshot = tapPath(controller, snapshot, safePath(firstLevel))

        snapshot = controller.onLevelClearFinished(snapshot)

        assertEquals(2, controller.getRound())
        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertEquals(1, controller.getClearedLevels())
        assertNotNull(controller.getLevel())
        assertEquals(controller.getConfig(), PerilousPathController.Config(side = 4, bombs = 4))
    }

    @Test
    fun clearingTenLevels_solvesTheGame() {
        val controller = PerilousPathController(engine, Random(12))
        var snapshot = startPlaying(controller, side = 3, bombs = 1)

        repeat(engine.maxRound) {
            if (controller.getPhase() == PerilousPhase.Preview) {
                snapshot = controller.onPreviewFinished(snapshot)
                val previewLevel = controller.getLevel()!!
                snapshot = controller.onCellTap(
                    snapshot,
                    previewLevel.start.row,
                    previewLevel.start.col
                )
            }
            val level = controller.getLevel()!!
            snapshot = tapPath(controller, snapshot, safePath(level))
            assertEquals(PerilousPhase.LevelClear, controller.getPhase())
            snapshot = controller.onLevelClearFinished(snapshot)
        }

        assertEquals(PerilousPhase.Solved, controller.getPhase())
        assertEquals(engine.maxRound, controller.getClearedLevels())
        assertTrue(snapshot.gameResult is GameResult.Solved)
    }

    @Test
    fun tappingOriginEndpoint_clearsPathForFree() {
        val controller = PerilousPathController(engine, Random(13))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val neighbour = neighbours(level.start, level.side).first()
        snapshot = controller.onCellTap(snapshot, neighbour.row, neighbour.col)
        val moveCount = snapshot.moveCount

        snapshot = controller.onCellTap(snapshot, level.start.row, level.start.col)

        assertTrue(controller.getPath().isEmpty())
        assertEquals(moveCount, snapshot.moveCount)
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(PerilousPhase.Playing, controller.getPhase())

        // After clearing, the player may start again from either endpoint.
        snapshot = controller.onCellTap(snapshot, level.end.row, level.end.col)
        assertEquals(listOf(level.end), controller.getPath())
    }

    @Test
    fun highScore_reflectsConfigurationAndClearedLevels() {
        val controller = PerilousPathController(engine, Random(14))
        val playing = startPlaying(controller, side = 6, bombs = 9)
        tapPath(controller, playing, safePath(controller.getLevel()!!))

        val highScore = controller.getHighScore()

        assertEquals("PerilousPath", highScore.gameReferenceId)
        assertEquals("fixed 6x6 bombs=9", highScore.difficulty)
        assertEquals(1, highScore.score)
        assertTrue(highScore.duration >= 0)
    }

    @Test
    fun reset_returnsToSetupAndKeepsConfiguration() {
        val controller = PerilousPathController(engine, Random(15))
        startPlaying(controller, side = 5, bombs = 3)

        val snapshot = controller.reset()

        assertEquals(PerilousPhase.Setup, controller.getPhase())
        assertEquals(0, controller.getRound())
        assertFalse(controller.isGameOver())
        assertEquals(PerilousPathController.Config(side = 5, bombs = 3), controller.getConfig())
        assertEquals(4, snapshot.boardState.rows)
    }

    @Test
    fun endless_startsWithSelectedConfigAndNoRoundCap() {
        val controller = PerilousPathController(engine, Random(20))

        controller.startGame(PerilousMode.Endless, side = 5, bombs = 2)

        assertEquals(PerilousMode.Endless, controller.getMode())
        assertTrue(controller.isEndless())
        assertNull(controller.getMaxRound())
        assertEquals(5, controller.getCurrentSide())
        assertEquals(2, controller.getCurrentBombs())
        assertEquals(5, controller.getLevel()!!.side)
        assertEquals(2, controller.getLevel()!!.bombs.size)
        assertEquals(2000L, controller.getPreviewMillis())
    }

    @Test
    fun endless_neverSolvesAndEscalatesOnEveryClearedLevel() {
        val controller = PerilousPathController(engine, Random(21))
        var snapshot = startPlaying(
            controller,
            side = 4,
            bombs = 1,
            mode = PerilousMode.Endless
        )

        repeat(12) { index ->
            if (controller.getPhase() == PerilousPhase.Preview) {
                snapshot = controller.onPreviewFinished(snapshot)
                val previewLevel = controller.getLevel()!!
                snapshot = controller.onCellTap(
                    snapshot,
                    previewLevel.start.row,
                    previewLevel.start.col
                )
            }
            val level = controller.getLevel()!!
            val expectedSide = engine.sideFor(PerilousMode.Endless, 4, index + 1)
            val expectedBombs = engine.bombsFor(PerilousMode.Endless, 4, 1, index + 1)
            assertEquals(expectedSide, level.side)
            assertEquals(expectedBombs, level.bombs.size)

            snapshot = tapPath(controller, snapshot, safePath(level))
            assertEquals(PerilousPhase.LevelClear, controller.getPhase())
            snapshot = controller.onLevelClearFinished(snapshot)
            assertNotEquals(PerilousPhase.Solved, controller.getPhase())
        }

        assertEquals(13, controller.getRound())
        assertEquals(12, controller.getClearedLevels())
        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertEquals(12, controller.getHighScore().score)
        assertEquals("endless start 4x4 bombs=1", controller.getHighScore().difficulty)
    }

    @Test
    fun endless_failureKeepsDifficultyButClearEscalates() {
        val controller = PerilousPathController(engine, Random(22))
        var snapshot = startPlaying(
            controller,
            side = 4,
            bombs = 4,
            mode = PerilousMode.Endless
        )
        val failedLevel = controller.getLevel()!!
        val crossing = crossingPath(failedLevel)
        assertNotNull(crossing)

        snapshot = tapPath(controller, snapshot, crossing!!)
        assertEquals(PerilousPhase.Failed, controller.getPhase())
        assertEquals(1, controller.getRound())

        snapshot = controller.onFailureFinished(snapshot)
        assertEquals(1, controller.getRound())
        assertEquals(failedLevel.side, controller.getLevel()!!.side)
        assertEquals(failedLevel.bombs.size, controller.getLevel()!!.bombs.size)

        snapshot = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()!!
        snapshot = controller.onCellTap(snapshot, level.start.row, level.start.col)
        snapshot = tapPath(controller, snapshot, safePath(level))
        snapshot = controller.onLevelClearFinished(snapshot)

        assertEquals(2, controller.getRound())
        assertEquals(
            engine.sideFor(PerilousMode.Endless, 4, 2),
            controller.getLevel()!!.side
        )
        assertEquals(
            engine.bombsFor(PerilousMode.Endless, 4, 4, 2),
            controller.getLevel()!!.bombs.size
        )
    }

    @Test
    fun previewMillis_isFixedForFixedAndShrinksInEndless() {
        val controller = PerilousPathController(engine, Random(23))
        controller.startGame(PerilousMode.Fixed, side = 5, bombs = 3)
        assertEquals(2000L, controller.getPreviewMillis())

        assertEquals(2000L, engine.previewMillisFor(PerilousMode.Fixed, 30))
        assertEquals(2000L, engine.previewMillisFor(PerilousMode.Endless, 1))
        assertEquals(1850L, engine.previewMillisFor(PerilousMode.Endless, 2))
        assertEquals(800L, engine.previewMillisFor(PerilousMode.Endless, 9))
        assertEquals(800L, engine.previewMillisFor(PerilousMode.Endless, 40))
    }

    @Test
    fun infinite_hasNoLivesAndBombCrossingLowersDifficultyByOneLevel() {
        val controller = PerilousPathController(engine, Random(30))
        var snapshot = startPlaying(
            controller,
            side = 4,
            bombs = 1,
            mode = PerilousMode.Infinite
        )

        assertEquals(PerilousMode.Infinite, controller.getMode())
        assertTrue(controller.isInfinite())
        assertFalse(controller.isEndless())
        assertNull(controller.getMaxRound())

        // Clear three levels so the next level is above the starting difficulty.
        repeat(3) {
            snapshot = tapPath(controller, snapshot, safePath(controller.getLevel()!!))
            snapshot = controller.onLevelClearFinished(snapshot)
            snapshot = controller.onPreviewFinished(snapshot)
            val origin = controller.getLevel()!!.start
            snapshot = controller.onCellTap(snapshot, origin.row, origin.col)
        }
        assertEquals(4, controller.getRound())
        assertEquals(5, controller.getLevel()!!.side)
        val clearedBefore = controller.getClearedLevels()

        val crossing = crossingPath(controller.getLevel()!!)
        assertNotNull(crossing)
        snapshot = tapPath(controller, snapshot, crossing!!)

        assertEquals(PerilousPhase.Failed, controller.getPhase())
        assertFalse(controller.isGameOver())
        assertEquals(3, controller.getRound())
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(clearedBefore, controller.getClearedLevels())

        snapshot = controller.onFailureFinished(snapshot)
        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertEquals(3, controller.getRound())
        assertEquals(
            engine.sideFor(PerilousMode.Infinite, 4, 3),
            controller.getLevel()!!.side
        )
        assertEquals(
            engine.bombsFor(PerilousMode.Infinite, 4, 1, 3),
            controller.getLevel()!!.bombs.size
        )
    }

    @Test
    fun infinite_bombAtFirstLevelKeepsLevelOne() {
        val controller = PerilousPathController(engine, Random(31))
        var snapshot = startPlaying(
            controller,
            side = 4,
            bombs = 4,
            mode = PerilousMode.Infinite
        )
        val crossing = crossingPath(controller.getLevel()!!)
        assertNotNull(crossing)

        snapshot = tapPath(controller, snapshot, crossing!!)
        assertEquals(PerilousPhase.Failed, controller.getPhase())
        assertFalse(controller.isGameOver())
        assertEquals(1, controller.getRound())

        snapshot = controller.onFailureFinished(snapshot)
        assertEquals(1, controller.getRound())
        assertEquals(4, controller.getLevel()!!.side)
        assertEquals(4, controller.getLevel()!!.bombs.size)
    }

    @Test
    fun infinite_highScoreUsesInfiniteDifficultyString() {
        val controller = PerilousPathController(engine, Random(32))
        startPlaying(controller, side = 4, bombs = 1, mode = PerilousMode.Infinite)

        val highScore = controller.getHighScore()

        assertEquals("infinite start 4x4 bombs=1", highScore.difficulty)
        assertEquals(0, highScore.score)
    }

    private fun startPlaying(
        controller: PerilousPathController,
        side: Int = 4,
        bombs: Int = 4,
        mode: PerilousMode = PerilousMode.Fixed
    ): GameSnapshot {
        var snapshot = controller.startGame(mode, side, bombs)
        snapshot = controller.onPreviewFinished(snapshot)
        val origin = controller.getLevel()!!.start
        return controller.onCellTap(snapshot, origin.row, origin.col)
    }

    private fun tapPath(
        controller: PerilousPathController,
        snapshot: GameSnapshot,
        path: List<BoardCoordinate>
    ): GameSnapshot {
        var result = snapshot
        for (coord in path.drop(1)) {
            result = controller.onCellTap(result, coord.row, coord.col)
        }
        return result
    }

    private fun safePath(level: PerilousLevel): List<BoardCoordinate> {
        val previous = mutableMapOf<BoardCoordinate, BoardCoordinate?>(level.start to null)
        val queue = ArrayDeque<BoardCoordinate>()
        queue.addLast(level.start)

        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            if (cell == level.end) break
            for (neighbour in neighbours(cell, level.side)) {
                if (neighbour in level.bombs) continue
                if (previous.containsKey(neighbour)) continue
                previous[neighbour] = cell
                queue.addLast(neighbour)
            }
        }

        val path = mutableListOf<BoardCoordinate>()
        var current: BoardCoordinate? = level.end
        while (current != null) {
            path.add(current)
            current = previous[current]
        }
        return path.reversed()
    }

    private fun crossingPath(level: PerilousLevel): List<BoardCoordinate>? {
        val visited = mutableSetOf(level.start)
        val path = mutableListOf(level.start)
        return findCrossing(level, level.start, visited, path, level.start in level.bombs)
    }

    private fun findCrossing(
        level: PerilousLevel,
        current: BoardCoordinate,
        visited: MutableSet<BoardCoordinate>,
        path: MutableList<BoardCoordinate>,
        usedBomb: Boolean
    ): List<BoardCoordinate>? {
        if (current == level.end) {
            return if (usedBomb) path.toList() else null
        }
        for (neighbour in neighbours(current, level.side)) {
            if (!visited.add(neighbour)) continue
            path.add(neighbour)
            val result = findCrossing(
                level,
                neighbour,
                visited,
                path,
                usedBomb || neighbour in level.bombs
            )
            if (result != null) return result
            path.removeAt(path.lastIndex)
            visited.remove(neighbour)
        }
        return null
    }

    private fun neighbours(cell: BoardCoordinate, side: Int): List<BoardCoordinate> = buildList {
        if (cell.row > 0) add(BoardCoordinate(cell.row - 1, cell.col))
        if (cell.row < side - 1) add(BoardCoordinate(cell.row + 1, cell.col))
        if (cell.col > 0) add(BoardCoordinate(cell.row, cell.col - 1))
        if (cell.col < side - 1) add(BoardCoordinate(cell.row, cell.col + 1))
    }
}
