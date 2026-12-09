package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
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
                    val level = engine.generateLevel(
                        side = side,
                        bombCount = bombCount,
                        random = Random(seed)
                    )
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
        assertTrue(board.cellAt(start.row, start.col).isSelected)
        assertFalse(board.cellAt(end.row, end.col).isSelected)

        // Starting a path must change the board even though the origin keeps its "S" value,
        // so StateFlow emits and the UI repaints the selection.
        val unstarted = engine.createBoard(
            level = level,
            phase = PerilousPhase.Playing,
            path = emptyList(),
            revealBombs = false
        )
        assertFalse(unstarted.cellAt(start.row, start.col).isSelected)
        assertNotEquals(unstarted, board)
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

    @Test
    fun shortestPathLength_countsCellsAndHandlesBlockedRoutes() {
        val start = BoardCoordinate(0, 0)
        val end = BoardCoordinate(0, 2)

        assertEquals(3, engine.shortestPathLength(4, start, end, emptySet()))
        assertEquals(5, engine.shortestPathLength(4, start, end, setOf(BoardCoordinate(0, 1))))
        assertNull(
            engine.shortestPathLength(
                4,
                start,
                end,
                setOf(BoardCoordinate(0, 1), BoardCoordinate(1, 0))
            )
        )
    }

    @Test
    fun generateLevel_honoursReachableMinDetour() {
        var satisfied = 0

        for (seed in 0 until 50) {
            val level = engine.generateLevel(
                side = 5,
                bombCount = 4,
                minDetour = 1,
                random = Random(seed)
            )
            val label = "seed=$seed"

            assertEquals(label, 4, level.bombs.size)
            assertEquals(label, 5, level.side)
            assertTrue(label, engine.manhattanDistance(level.start, level.end) >= 2)
            assertTrue(label, engine.hasPath(level.side, level.start, level.end, level.bombs))

            val shortest = engine.shortestPathLength(
                level.side,
                level.start,
                level.end,
                level.bombs
            )
            val required = engine.manhattanDistance(level.start, level.end) + 1 + 1
            if (shortest != null && shortest >= required) satisfied += 1
        }

        assertTrue("no seed met the detour target", satisfied > 0)
    }

    @Test
    fun generateLevel_unsatisfiableMinDetourStillReturnsValidLevel() {
        val level = engine.generateLevel(
            side = 4,
            bombCount = 4,
            minDetour = 100,
            random = Random(7)
        )

        assertEquals(4, level.side)
        assertEquals(4, level.bombs.size)
        assertTrue(engine.manhattanDistance(level.start, level.end) >= 2)
        assertTrue(engine.hasPath(level.side, level.start, level.end, level.bombs))
    }

    @Test
    fun escalationSchedule_matchesDocumentedFormulasAndCaps() {
        for (startSide in 4..8) {
            for (startBombs in listOf(1, engine.maxBombsFor(startSide))) {
                var previousSide = 0
                var previousBombs = 0
                var previousPreview = Long.MAX_VALUE

                for (level in 1..40) {
                    val side = engine.sideFor(PerilousMode.Endless, startSide, level)
                    val bombs =
                        engine.bombsFor(PerilousMode.Endless, startSide, startBombs, level)
                    val preview = engine.previewMillisFor(PerilousMode.Endless, level)

                    assertTrue(side in startSide..8)
                    assertTrue(bombs in 1..engine.maxBombsFor(side))
                    assertTrue(side >= previousSide)
                    assertTrue(bombs >= previousBombs)
                    assertTrue(preview <= previousPreview)
                    assertTrue(preview >= 800L)

                    previousSide = side
                    previousBombs = bombs
                    previousPreview = preview
                }
            }
        }

        assertEquals(4, engine.sideFor(PerilousMode.Endless, 4, 1))
        assertEquals(4, engine.sideFor(PerilousMode.Endless, 4, 3))
        assertEquals(5, engine.sideFor(PerilousMode.Endless, 4, 4))
        assertEquals(8, engine.sideFor(PerilousMode.Endless, 8, 1))
        assertEquals(8, engine.sideFor(PerilousMode.Endless, 4, 13))

        assertEquals(1, engine.bombsFor(PerilousMode.Endless, 4, 1, 1))
        assertEquals(4, engine.bombsFor(PerilousMode.Endless, 4, 1, 4))

        assertEquals(0, engine.minDetourFor(PerilousMode.Endless, 1))
        assertEquals(1, engine.minDetourFor(PerilousMode.Endless, 3))
        assertEquals(3, engine.minDetourFor(PerilousMode.Endless, 9))

        assertEquals(2000L, engine.previewMillisFor(PerilousMode.Endless, 1))
        assertEquals(1850L, engine.previewMillisFor(PerilousMode.Endless, 2))
        assertEquals(800L, engine.previewMillisFor(PerilousMode.Endless, 9))

        assertEquals(4, engine.sideFor(PerilousMode.Fixed, 4, 20))
        assertEquals(4, engine.bombsFor(PerilousMode.Fixed, 4, 4, 20))
        assertEquals(0, engine.minDetourFor(PerilousMode.Fixed, 20))
        assertEquals(2000L, engine.previewMillisFor(PerilousMode.Fixed, 20))
    }

    @Test
    fun infiniteMode_escalatesLikeEndless() {
        for (level in 1..40) {
            assertEquals(
                engine.sideFor(PerilousMode.Endless, 4, level),
                engine.sideFor(PerilousMode.Infinite, 4, level)
            )
            assertEquals(
                engine.bombsFor(PerilousMode.Endless, 4, 1, level),
                engine.bombsFor(PerilousMode.Infinite, 4, 1, level)
            )
            assertEquals(
                engine.minDetourFor(PerilousMode.Endless, level),
                engine.minDetourFor(PerilousMode.Infinite, level)
            )
            assertEquals(
                engine.previewMillisFor(PerilousMode.Endless, level),
                engine.previewMillisFor(PerilousMode.Infinite, level)
            )
            assertEquals(
                engine.difficultyRating(PerilousMode.Endless, 4, 1, level),
                engine.difficultyRating(PerilousMode.Infinite, 4, 1, level)
            )
        }
    }

    @Test
    fun difficultyRating_matchesDocumentedExamples() {
        assertEquals(10, engine.difficultyRating(PerilousMode.Fixed, 4, 1, 1))
        assertEquals(60, engine.difficultyRating(PerilousMode.Fixed, 8, 16, 1))
        assertEquals(100, engine.difficultyRating(PerilousMode.Endless, 4, 1, 16))
    }

    @Test
    fun difficultyRating_isConstantAcrossFixedLevels() {
        for (startSide in 4..8) {
            for (startBombs in listOf(1, engine.maxBombsFor(startSide))) {
                val expected = engine.difficultyRating(PerilousMode.Fixed, startSide, startBombs, 1)
                for (level in 1..10) {
                    assertEquals(
                        "side=$startSide bombs=$startBombs level=$level",
                        expected,
                        engine.difficultyRating(PerilousMode.Fixed, startSide, startBombs, level)
                    )
                }
            }
        }
    }

    @Test
    fun difficultyRating_neverDecreasesInEndlessAndReachesCeiling() {
        for (startSide in 4..8) {
            for (startBombs in listOf(1, engine.maxBombsFor(startSide))) {
                var previous = 0
                for (level in 1..40) {
                    val rating =
                        engine.difficultyRating(PerilousMode.Endless, startSide, startBombs, level)
                    val label = "side=$startSide bombs=$startBombs level=$level"
                    assertTrue(label, rating in 1..100)
                    assertTrue(label, rating >= previous)
                    previous = rating
                }
                assertEquals(
                    "side=$startSide bombs=$startBombs did not saturate",
                    100,
                    previous
                )
            }
        }
    }

    @Test
    fun difficultyRating_treatsNonPositiveLevelAsFirstLevel() {
        assertEquals(
            engine.difficultyRating(PerilousMode.Endless, 4, 1, 1),
            engine.difficultyRating(PerilousMode.Endless, 4, 1, 0)
        )
    }

    @Test
    fun mahalanobisDistance_matchesUniformBoardFormula() {
        val variance = (4 * 4 - 1) / 12.0
        val expected = sqrt((3.0 * 3 + 3.0 * 3) / variance)
        assertEquals(
            expected,
            engine.mahalanobisDistance(4, BoardCoordinate(0, 0), BoardCoordinate(3, 3)),
            1e-9
        )
        assertEquals(
            engine.mahalanobisDistance(6, BoardCoordinate(0, 0), BoardCoordinate(5, 5)),
            engine.maxMahalanobisDistance(6),
            1e-9
        )
    }

    @Test
    fun minEndpointSeparationFor_isMonotonicAndBounded() {
        var previous = 0.0
        for (level in 1..20) {
            val ratio = engine.minEndpointSeparationFor(PerilousMode.Endless, 4, 1, level)
            assertTrue(ratio >= previous)
            assertTrue(ratio >= 0.20 - 1e-9)
            assertTrue(ratio <= 0.85 + 1e-9)
            previous = ratio
        }

        val fixed = engine.minEndpointSeparationFor(PerilousMode.Fixed, 4, 1, 1)
        assertEquals(fixed, engine.minEndpointSeparationFor(PerilousMode.Fixed, 4, 1, 10), 1e-9)
    }

    @Test
    fun generatedLevels_honourMahalanobisSeparation() {
        val ratio = 0.85
        for (side in 4..8) {
            val threshold = ratio * engine.maxMahalanobisDistance(side)
            for (bombCount in listOf(1, engine.maxBombsFor(side))) {
                for (seed in 0 until 100) {
                    val level = engine.generateLevel(
                        side = side,
                        bombCount = bombCount,
                        random = Random(seed),
                        minSeparationRatio = ratio
                    )
                    val label = "side=$side bombs=$bombCount seed=$seed"
                    val distance = engine.mahalanobisDistance(side, level.start, level.end)
                    assertTrue("$label D_M=$distance threshold=$threshold", distance >= threshold - 1e-9)
                    assertTrue(label, engine.manhattanDistance(level.start, level.end) >= 2)
                    assertFalse(label, level.start in level.bombs)
                    assertFalse(label, level.end in level.bombs)
                    assertTrue(label, testHasPath(level))
                }
            }
        }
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
