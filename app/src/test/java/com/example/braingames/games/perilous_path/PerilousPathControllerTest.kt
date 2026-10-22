package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.GameResult
import com.example.braingames.core.GameSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
    fun previewFinished_entersPlayingAndSeedsStart() {
        val controller = PerilousPathController(engine, Random(2))
        val snapshot = controller.startGame(side = 4, bombs = 2)

        val playing = controller.onPreviewFinished(snapshot)
        val level = controller.getLevel()
        assertNotNull(level)
        level!!

        assertEquals(PerilousPhase.Playing, controller.getPhase())
        assertEquals(listOf(level.start), controller.getPath())
        assertEquals("S", playing.boardState.cellAt(level.start.row, level.start.col).value)
        assertEquals("E", playing.boardState.cellAt(level.end.row, level.end.col).value)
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
    }

    @Test
    fun connectionThroughABomb_losesLifeAndGeneratesANewLevel() {
        val controller = PerilousPathController(engine, Random(9))
        var snapshot = startPlaying(controller)
        val oldLevel = controller.getLevel()!!
        val crossing = crossingPath(oldLevel)
        assertNotNull(crossing)

        snapshot = tapPath(controller, snapshot, crossing!!)

        val newLevel = controller.getLevel()
        assertNotNull(newLevel)
        newLevel!!
        assertEquals(engine.initialLives - 1, controller.getLives())
        assertEquals(PerilousPhase.Preview, controller.getPhase())
        assertEquals(true, snapshot.isMistake)
        assertEquals(1, controller.getRound())
        assertNotEquals(oldLevel, newLevel)
        assertTrue(controller.getPath().isEmpty())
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
                snapshot = controller.onPreviewFinished(snapshot)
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
    fun tappingStart_resetsPathForFree() {
        val controller = PerilousPathController(engine, Random(13))
        var snapshot = startPlaying(controller)
        val level = controller.getLevel()!!
        val neighbour = neighbours(level.start, level.side).first()
        snapshot = controller.onCellTap(snapshot, neighbour.row, neighbour.col)
        val moveCount = snapshot.moveCount

        snapshot = controller.onCellTap(snapshot, level.start.row, level.start.col)

        assertEquals(listOf(level.start), controller.getPath())
        assertEquals(moveCount, snapshot.moveCount)
        assertEquals(engine.initialLives, controller.getLives())
        assertEquals(PerilousPhase.Playing, controller.getPhase())
    }

    @Test
    fun highScore_reflectsConfigurationAndClearedLevels() {
        val controller = PerilousPathController(engine, Random(14))
        val snapshot = controller.startGame(side = 6, bombs = 9)
        val playing = controller.onPreviewFinished(snapshot)
        tapPath(controller, playing, safePath(controller.getLevel()!!))

        val highScore = controller.getHighScore()

        assertEquals("PerilousPath", highScore.gameReferenceId)
        assertEquals("6x6 bombs=9", highScore.difficulty)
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

    private fun startPlaying(
        controller: PerilousPathController,
        side: Int = 4,
        bombs: Int = 4
    ): GameSnapshot {
        var snapshot = controller.startGame(side, bombs)
        snapshot = controller.onPreviewFinished(snapshot)
        return snapshot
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
