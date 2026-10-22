package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PerilousPathEngineTest {

    private val engine = PerilousPathEngine()

    @Test
    fun maxBombsFor_matchesDocumentedCaps() {
        assertEquals(4, engine.maxBombsFor(4))
        assertEquals(6, engine.maxBombsFor(5))
        assertEquals(9, engine.maxBombsFor(6))
        assertEquals(12, engine.maxBombsFor(7))
        assertEquals(16, engine.maxBombsFor(8))
    }

    @Test
    fun invalidConfigurations_throw() {
        assertThrows(IllegalArgumentException::class.java) {
            engine.generateLevel(side = 1, bombCount = 1, random = Random(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.generateLevel(side = 4, bombCount = 0, random = Random(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.generateLevel(side = 4, bombCount = engine.maxBombsFor(4) + 1, random = Random(1))
        }
    }

    @Test
    fun generatedLevels_areAlwaysSolvableAndWellFormed() {
        for (side in 4..8) {
            for (bombCount in listOf(1, engine.maxBombsFor(side))) {
                for (seed in 0 until 100) {
                    val level = engine.generateLevel(side, bombCount, Random(seed))
                    val label = "side=$side bombs=$bombCount seed=$seed"

                    assertEquals(label, bombCount, level.bombs.size)
                    assertEquals(label, side, level.side)
                    assertTrue(label, level.start.row in 0 until side)
                    assertTrue(label, level.start.col in 0 until side)
                    assertTrue(label, level.end.row in 0 until side)
                    assertTrue(label, level.end.col in 0 until side)
                    assertNotEquals(label, level.start, level.end)
                    assertFalse(label, level.start in level.bombs)
                    assertFalse(label, level.end in level.bombs)
                    assertTrue(
                        label,
                        engine.manhattanDistance(level.start, level.end) >= 2
                    )
                    assertTrue(label, testHasPath(level))
                }
            }
        }
    }

    @Test
    fun createBoard_hidesBombsAndEndpointsInPreview() {
        val level = PerilousLevel(
            side = 3,
            bombs = setOf(BoardCoordinate(0, 0)),
            start = BoardCoordinate(0, 2),
            end = BoardCoordinate(2, 2)
        )

        val board = engine.createBoard(
            level = level,
            phase = PerilousPhase.Preview,
            path = emptyList(),
            revealBombs = true
        )

        assertEquals("X", board.cellAt(0, 0).value)
        assertEquals("", board.cellAt(0, 2).value)
        assertEquals("", board.cellAt(2, 2).value)
        assertEquals(3, board.rows)
        assertEquals(3, board.cols)
    }

    @Test
    fun createBoard_rendersPathAndEndpointsWhilePlaying() {
        val start = BoardCoordinate(0, 2)
        val end = BoardCoordinate(2, 2)
        val level = PerilousLevel(
            side = 3,
            bombs = setOf(BoardCoordinate(0, 0)),
            start = start,
            end = end
        )
        val path = listOf(start, BoardCoordinate(0, 1), BoardCoordinate(1, 1), end)

        val board = engine.createBoard(
            level = level,
            phase = PerilousPhase.Playing,
            path = path,
            revealBombs = false
        )

        assertEquals("S", board.cellAt(start.row, start.col).value)
        assertEquals("E", board.cellAt(end.row, end.col).value)
        assertEquals("●", board.cellAt(0, 1).value)
        assertEquals("●", board.cellAt(1, 1).value)
        assertEquals("", board.cellAt(0, 0).value)
        assertTrue(board.cellAt(start.row, start.col).isHighlighted)
        assertTrue(board.cellAt(end.row, end.col).isHighlighted)
    }

    @Test
    fun createBoard_revealsBombsWhenRequested() {
        val level = PerilousLevel(
            side = 3,
            bombs = setOf(BoardCoordinate(0, 0), BoardCoordinate(1, 1)),
            start = BoardCoordinate(0, 2),
            end = BoardCoordinate(2, 2)
        )

        val board = engine.createBoard(
            level = level,
            phase = PerilousPhase.GameOver,
            path = emptyList(),
            revealBombs = true
        )

        assertEquals("X", board.cellAt(0, 0).value)
        assertEquals("X", board.cellAt(1, 1).value)
        assertEquals("S", board.cellAt(0, 2).value)
        assertEquals("E", board.cellAt(2, 2).value)
    }

    private fun testHasPath(level: PerilousLevel): Boolean {
        val visited = mutableSetOf(level.start)
        val queue = ArrayDeque<BoardCoordinate>()
        queue.addLast(level.start)

        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            if (cell == level.end) return true

            val neighbours = listOf(
                BoardCoordinate(cell.row - 1, cell.col),
                BoardCoordinate(cell.row + 1, cell.col),
                BoardCoordinate(cell.row, cell.col - 1),
                BoardCoordinate(cell.row, cell.col + 1)
            )

            for (neighbour in neighbours) {
                if (neighbour.row !in 0 until level.side) continue
                if (neighbour.col !in 0 until level.side) continue
                if (neighbour in level.bombs) continue
                if (visited.add(neighbour)) queue.addLast(neighbour)
            }
        }
        return false
    }
}
