package com.example.braingames.games.perilous_path

import com.example.braingames.core.BoardCoordinate
import com.example.braingames.core.BoardState
import com.example.braingames.core.CellState
import com.example.braingames.core.GameMeta
import com.example.braingames.core.GameRuleEngine
import com.example.braingames.core.GameType
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random

enum class PerilousPhase {
    Setup,
    Preview,
    Playing,
    Failed,
    LevelClear,
    GameOver,
    Solved
}

data class PerilousLevel(
    val side: Int,
    val bombs: Set<BoardCoordinate>,
    val start: BoardCoordinate,
    val end: BoardCoordinate
)

class PerilousPathEngine : GameRuleEngine {
    override val gameType: GameType = GameType.PerilousPath
    override val meta: GameMeta = GameMeta(title = "Perilous Path", boardRows = 5, boardCols = 5)

    val initialLives: Int = 3
    val maxRound: Int = 10
    val previewMillis: Long = 2_000L
    val levelClearMillis: Long = 1_000L
    val failureMillis: Long = 1_500L

    fun maxBombsFor(side: Int): Int = max(1, side * side / 4)

    fun generateLevel(
        side: Int,
        bombCount: Int,
        random: Random = Random.Default
    ): PerilousLevel {
        require(side >= 2) { "side must be >= 2" }
        require(bombCount in 1..maxBombsFor(side)) {
            "bombCount must be between 1 and ${maxBombsFor(side)}"
        }
        require(side * side - bombCount >= 2) { "not enough non-bomb cells" }

        val allCells = allCells(side)

        repeat(MAX_ATTEMPTS) {
            val start = allCells[random.nextInt(allCells.size)]
            val end = allCells[random.nextInt(allCells.size)]
            if (start == end) return@repeat
            if (manhattanDistance(start, end) < 2) return@repeat

            val bombs = allCells
                .filter { it != start && it != end }
                .shuffled(random)
                .take(bombCount)
                .toSet()

            if (hasPath(side, start, end, bombs)) {
                return PerilousLevel(side = side, bombs = bombs, start = start, end = end)
            }
        }

        return fallbackLevel(side, bombCount, allCells, random)
    }

    fun hasPath(
        side: Int,
        start: BoardCoordinate,
        end: BoardCoordinate,
        blocked: Set<BoardCoordinate>
    ): Boolean {
        if (start in blocked || end in blocked) return false

        val visited = mutableSetOf(start)
        val queue = ArrayDeque<BoardCoordinate>()
        queue.addLast(start)

        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            if (cell == end) return true
            for (neighbour in neighbours(cell, side)) {
                if (neighbour !in blocked && visited.add(neighbour)) {
                    queue.addLast(neighbour)
                }
            }
        }
        return false
    }

    fun createBoard(
        level: PerilousLevel,
        phase: PerilousPhase,
        path: List<BoardCoordinate>,
        revealBombs: Boolean
    ): BoardState {
        val pathCells = path.toSet()
        val showEndpoints = phase != PerilousPhase.Setup && phase != PerilousPhase.Preview

        val cells = List(level.side) { row ->
            List(level.side) { col ->
                val coord = BoardCoordinate(row, col)
                val value = when {
                    revealBombs && coord in level.bombs -> "X"
                    showEndpoints && coord == level.start -> "S"
                    showEndpoints && coord == level.end -> "E"
                    coord in pathCells -> "●"
                    else -> ""
                }
                CellState(
                    value = value,
                    isHighlighted = showEndpoints && (coord == level.start || coord == level.end)
                )
            }
        }
        return BoardState(rows = level.side, cols = level.side, cells = cells)
    }

    private fun fallbackLevel(
        side: Int,
        bombCount: Int,
        allCells: List<BoardCoordinate>,
        random: Random
    ): PerilousLevel {
        var start: BoardCoordinate
        var end: BoardCoordinate
        do {
            start = allCells[random.nextInt(allCells.size)]
            end = allCells[random.nextInt(allCells.size)]
        } while (start == end || manhattanDistance(start, end) < 2)

        // Lock an L-shaped Manhattan corridor so connectivity is guaranteed.
        val corridor = mutableSetOf<BoardCoordinate>()
        val rowStep = if (end.row >= start.row) 1 else -1
        var row = start.row
        while (row != end.row) {
            corridor.add(BoardCoordinate(row, start.col))
            row += rowStep
        }
        corridor.add(BoardCoordinate(end.row, start.col))

        val colStep = if (end.col >= start.col) 1 else -1
        var col = start.col
        while (col != end.col) {
            corridor.add(BoardCoordinate(end.row, col))
            col += colStep
        }
        corridor.add(end)

        val bombs = allCells
            .filter { it !in corridor }
            .shuffled(random)
            .take(bombCount)
            .toSet()

        return PerilousLevel(side = side, bombs = bombs, start = start, end = end)
    }

    private fun allCells(side: Int): List<BoardCoordinate> = buildList {
        repeat(side) { row ->
            repeat(side) { col ->
                add(BoardCoordinate(row, col))
            }
        }
    }

    private fun neighbours(cell: BoardCoordinate, side: Int): List<BoardCoordinate> {
        val result = mutableListOf<BoardCoordinate>()
        if (cell.row > 0) result.add(BoardCoordinate(cell.row - 1, cell.col))
        if (cell.row < side - 1) result.add(BoardCoordinate(cell.row + 1, cell.col))
        if (cell.col > 0) result.add(BoardCoordinate(cell.row, cell.col - 1))
        if (cell.col < side - 1) result.add(BoardCoordinate(cell.row, cell.col + 1))
        return result
    }

    fun manhattanDistance(a: BoardCoordinate, b: BoardCoordinate): Int =
        abs(a.row - b.row) + abs(a.col - b.col)

    private companion object {
        const val MAX_ATTEMPTS = 100
    }
}
