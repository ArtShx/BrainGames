package com.example.braingames.games.cellcount

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class CellCountMode {
    Fixed,
    Endless,
    Infinite
}

enum class CellCountPhase {
    Setup,
    Preview,
    Answering,
    Failed,
    GameOver,
    Solved,
    RunEnded
}

class CellCountEngine : GameRuleEngine {
    override val gameType: GameType = GameType.CellCount
    override val meta: GameMeta = GameMeta(title = "Cell Count", boardRows = 4, boardCols = 4)

    val maxRound: Int = 10
    val initialHearts: Int = 3
    val previewMillis: Long = 2_000L
    val failureMillis: Long = 1_500L

    // The largest possible answer is maxTargetsFor(8) = 16, so two digits are enough.
    val maxInputDigits: Int = 2

    // Targets are capped at 25% of the board so every round stays fair.
    fun maxTargetsFor(side: Int): Int = max(1, (side * side))

    fun sideFor(mode: CellCountMode, startSide: Int, level: Int): Int {
        if (mode == CellCountMode.Fixed) return startSide
        val effectiveLevel = max(level, 1)
        return min(startSide + (effectiveLevel - 1) / 3, MAX_SIDE)
    }

    /**
     * Upper bound for the target count at [level]. The actual count is sampled per round with
     * [sampleTargetCount], so the answer cannot be read off the Setup selection or the level.
     */
    fun targetUpperBoundFor(
        mode: CellCountMode,
        startSide: Int,
        startMaxTargets: Int,
        level: Int
    ): Int {
        if (mode == CellCountMode.Fixed) return startMaxTargets
        val effectiveLevel = max(level, 1)
        val side = sideFor(mode, startSide, effectiveLevel)
        return min(maxTargetsFor(side), startMaxTargets + (effectiveLevel - 1))
    }

    /** Samples the actual round count from `[max(1, upper - 2), upper]`. */
    fun sampleTargetCount(upperBound: Int, random: Random = Random.Default): Int {
        require(upperBound >= 1) { "upperBound must be >= 1" }
        val lower = max(1, upperBound - COUNT_BAND)
        return random.nextInt(lower, upperBound + 1)
    }

    fun previewMillisFor(mode: CellCountMode, level: Int): Long {
        if (mode == CellCountMode.Fixed) return previewMillis
        val effectiveLevel = max(level, 1)
        return max(
            MIN_PREVIEW_MILLIS,
            previewMillis - PREVIEW_DECREASE_MILLIS * (effectiveLevel - 1)
        )
    }

    fun generateTargets(
        side: Int,
        targetCount: Int,
        random: Random = Random.Default
    ): Set<BoardCoordinate> {
        require(side >= 2) { "side must be >= 2" }
        require(targetCount in 1..maxTargetsFor(side)) {
            "targetCount must be between 1 and ${maxTargetsFor(side)}"
        }

        val pool = buildList {
            repeat(side) { row ->
                repeat(side) { col ->
                    add(BoardCoordinate(row, col))
                }
            }
        }
        return pool.shuffled(random).take(targetCount).toSet()
    }

    fun createBoard(
        side: Int,
        targets: Set<BoardCoordinate>,
        revealed: Boolean
    ): BoardState {
        val cells = List(side) { row ->
            List(side) { col ->
                val coord = BoardCoordinate(row, col)
                val isTarget = coord in targets
                CellState(
                    value = if (revealed && isTarget) "●" else "",
                    isHighlighted = revealed && isTarget
                )
            }
        }
        return BoardState(rows = side, cols = side, cells = cells)
    }

    private companion object {
        const val MAX_SIDE = 8
        const val MIN_PREVIEW_MILLIS = 800L
        const val PREVIEW_DECREASE_MILLIS = 150L
        const val COUNT_BAND = 2
    }
}
