package com.example.braingames.games.memory

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class MemoryMode {
    Fixed,
    Endless,
    Infinite
}

enum class MemoryPhase {
    Setup,
    Preview,
    Playing,
    Failed,
    GameOver,
    Solved,
    RunEnded
}

class MemoryEngine : GameRuleEngine {
    override val gameType: GameType = GameType.Memory
    override val meta: GameMeta = GameMeta(title = "Memory", boardRows = 4, boardCols = 4)

    val maxRound: Int = 10
    val initialHearts: Int = 3
    val previewMillis: Long = 2_000L
    val failureMillis: Long = 1_500L

    // Targets are capped at 25% of the board so every round stays fair.
    fun maxTargetsFor(side: Int): Int = max(1, side * side / 4)

    fun sideFor(mode: MemoryMode, startSide: Int, level: Int): Int {
        if (mode == MemoryMode.Fixed) return startSide
        val effectiveLevel = max(level, 1)
        return min(startSide + (effectiveLevel - 1) / 3, MAX_SIDE)
    }

    fun targetsFor(
        mode: MemoryMode,
        startSide: Int,
        startTargets: Int,
        level: Int
    ): Int {
        if (mode == MemoryMode.Fixed) return startTargets
        val effectiveLevel = max(level, 1)
        val side = sideFor(mode, startSide, effectiveLevel)
        return min(maxTargetsFor(side), startTargets + (effectiveLevel - 1))
    }

    fun previewMillisFor(mode: MemoryMode, level: Int): Long {
        if (mode == MemoryMode.Fixed) return previewMillis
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

    fun createRoundBoard(
        side: Int,
        targets: Set<BoardCoordinate>,
        revealed: Boolean,
        tapped: Set<BoardCoordinate> = emptySet()
    ): BoardState {
        val cells = List(side) { row ->
            List(side) { col ->
                val coord = BoardCoordinate(row, col)
                val isTarget = coord in targets
                CellState(
                    value = when {
                        coord in tapped -> "●"
                        revealed && isTarget -> "●"
                        else -> ""
                    },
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
    }
}
