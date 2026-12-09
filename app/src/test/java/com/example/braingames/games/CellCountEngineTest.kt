package com.example.braingames.games

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.games.cellcount.CellCountEngine
import com.example.braingames.games.cellcount.CellCountMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

class CellCountEngineTest {
    private val engine = CellCountEngine()

    @Test
    fun fixedSchedule_isConstant() {
        assertEquals(6, engine.sideFor(CellCountMode.Fixed, 6, 9))
        assertEquals(5, engine.targetUpperBoundFor(CellCountMode.Fixed, 6, 5, 9))
        assertEquals(2000L, engine.previewMillisFor(CellCountMode.Fixed, 40))
    }

    @Test
    fun endlessSchedule_escalates() {
        assertEquals(4, engine.sideFor(CellCountMode.Endless, 4, 1))
        assertEquals(5, engine.sideFor(CellCountMode.Endless, 4, 4))
        assertEquals(6, engine.sideFor(CellCountMode.Endless, 4, 7))
        assertEquals(8, engine.sideFor(CellCountMode.Endless, 4, 40))

        assertEquals(2, engine.targetUpperBoundFor(CellCountMode.Endless, 4, 2, 1))
        assertEquals(5, engine.targetUpperBoundFor(CellCountMode.Endless, 4, 2, 4))
        assertEquals(16, engine.targetUpperBoundFor(CellCountMode.Endless, 8, 8, 40))

        assertEquals(2000L, engine.previewMillisFor(CellCountMode.Endless, 1))
        assertEquals(1850L, engine.previewMillisFor(CellCountMode.Endless, 2))
        assertEquals(800L, engine.previewMillisFor(CellCountMode.Endless, 9))
        assertEquals(800L, engine.previewMillisFor(CellCountMode.Endless, 40))
    }

    @Test
    fun maxTargets_capsAtQuarterOfBoard() {
        assertEquals(4, engine.maxTargetsFor(4))
        assertEquals(6, engine.maxTargetsFor(5))
        assertEquals(9, engine.maxTargetsFor(6))
        assertEquals(12, engine.maxTargetsFor(7))
        assertEquals(16, engine.maxTargetsFor(8))
    }

    @Test
    fun generateTargets_returnsExactCountInBounds() {
        for (side in 4..8) {
            val count = engine.maxTargetsFor(side)
            for (seed in 0 until 50) {
                val targets = engine.generateTargets(side, count, Random(seed))
                assertEquals(count, targets.size)
                assertTrue(targets.all { it.row in 0 until side && it.col in 0 until side })
            }
        }
    }

    @Test
    fun sampleTargetCount_staysInBandAndVaries() {
        for (upper in 1..16) {
            val lower = if (upper > 2) upper - 2 else 1
            val seen = mutableSetOf<Int>()
            for (seed in 0 until 100) {
                val count = engine.sampleTargetCount(upper, Random(seed))
                assertTrue("count $count outside $lower..$upper", count in lower..upper)
                seen.add(count)
            }
            if (upper >= 3) {
                assertTrue("count did not vary for upper=$upper", seen.size > 1)
            }
        }
        assertEquals(1, engine.sampleTargetCount(1, Random(1)))
    }

    @Test
    fun generateTargets_rejectsInvalidCount() {
        try {
            engine.generateTargets(4, 0, Random(1))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        try {
            engine.generateTargets(4, engine.maxTargetsFor(4) + 1, Random(1))
            fail("Expected IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun createBoard_encodesPreviewAndHiddenStates() {
        val targets = setOf(BoardCoordinate(0, 0), BoardCoordinate(1, 1))

        val preview = engine.createBoard(side = 4, targets = targets, revealed = true)
        assertEquals("●", preview.cellAt(0, 0).value)
        assertTrue(preview.cellAt(0, 0).isHighlighted)
        assertEquals("●", preview.cellAt(1, 1).value)
        assertTrue(preview.cellAt(1, 1).isHighlighted)
        assertEquals("", preview.cellAt(0, 1).value)
        assertFalse(preview.cellAt(0, 1).isHighlighted)
        assertEquals(4, preview.rows)
        assertEquals(4, preview.cols)

        val hidden = engine.createBoard(side = 4, targets = targets, revealed = false)
        assertTrue(hidden.cells.flatten().all { it.value == "" })
        assertTrue(hidden.cells.flatten().none { it.isHighlighted })
    }
}
