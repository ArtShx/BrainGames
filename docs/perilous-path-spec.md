# Perilous Path — Game Specification

Status: Draft for implementation
Branch: `3-perilous-path`
Package: `com.example.braingames.games.perilous_path`

---

## 1. Objective

The player must draw a route across a square grid from a highlighted **start** cell to a
highlighted **end** cell, using only orthogonal moves, without stepping on **bombs** that were
shown briefly and then hidden.

The challenge is memory: bomb positions are visible for ~2 seconds, then hidden for the rest of
the level. The path is validated **only when it connects start to end**. If the completed path
crosses a bomb, the player loses one life and receives a newly generated level (new bombs,
start, and end); tapping a bomb while still drawing has no immediate consequence.

---

## 2. Requirement Interpretation and Assumptions

The request describes two things that could conflict:

- "retrace a specific path ... from memory"
- "pick 2 random non-bomb cells highlighted" and "retrace a path without passing through a bomb"

**Interpretation used in this spec:** the player is not reproducing a pre-drawn solution path.
The game generates start/end cells and a bomb layout, and the player draws *any* valid
orthogonal path from start to end that avoids all bombs. "From memory" refers to remembering
bomb locations from the preview.

Assumptions (all easy to change):

| # | Assumption | Default |
|---|------------|---------|
| A1 | Movement is 4-directional (up/down/left/right), no diagonals | Required |
| A2 | Start/end are chosen randomly by the game from non-bomb cells | Required |
| A3 | Start/end are **hidden during preview** and revealed only when play begins | Hidden in preview |
| A4 | The user selects grid size and bomb count once; the game then runs 10 levels with that configuration | 10 rounds |
| A5 | Bomb cells are only checked when the path connects start to end. A crossing path costs a life and generates a **fresh** level (new bombs/start/end); the old layout is never reused or re-previewed | End-check + regenerate |
| A6 | Lives are shared across the whole session | 3 lives |
| A7 | There is **no undo**. Tapping the start cell clears the drawn path and lets the player redraw it; there is no life cost | Start-tap reset |
| A8 | A path may not revisit a cell | No revisits |
| A9 | Bomb count is capped at 25% of the grid so layouts stay solvable and fair | `floor(side*side*0.25)` |
| A10 | Start and end may never be orthogonally adjacent; Manhattan distance must be >= 2 | Enforced |
| A11 | Every generated level is guaranteed solvable (a bomb-free path exists) | Enforced by BFS |

Open questions to confirm before/while implementing are listed in section 14.

---

## 3. Game Flow / State Machine

```
Setup
  └─ Start ─► Preview (2s, bombs only; S/E hidden)
                 │ onPreviewFinished
                 ▼
              Playing ── tap S ──► path cleared (stay Playing) ──┐
                 │                                              │
                 ├─ connect S→E, clean, rounds left ─► LevelClear ─(1s)─► Preview (next round)
                 ├─ connect S→E, clean, round 10 ────► Solved
                 ├─ connect S→E, crosses bomb, lives left ─► Preview (NEW level, same config)
                 └─ connect S→E, crosses bomb, lives = 0 ──► GameOver ─► Play Again ─► Setup
```

Notes:
- Tapping a bomb cell while drawing simply extends the (hidden) path. Nothing happens until
  start and end are connected.
- A failed end-check discards the level. A **new** level (new bombs, start, end) is generated
  with the same side/bomb count and receives its normal first 2s preview. The old layout is
  never reused or re-previewed.

Phases (`enum class PerilousPhase`):

| Phase | Taps | Bombs visible | Start/end visible | Timer |
|-------|------|---------------|-------------------|-------|
| `Setup` | config only | — | — | stopped |
| `Preview` | ignored | yes | no | running |
| `Playing` | enabled | no | yes | running |
| `LevelClear` | ignored | no | yes (full path) | running |
| `GameOver` | ignored | yes (reveal) | yes | stopped |
| `Solved` | ignored | yes (reveal) | yes | stopped |

Transitions are driven by explicit controller calls:

- `startGame(side, bombs)` → `Preview`
- `onPreviewFinished()` → `Playing`
- `onCellTap(r, c)` → stays `Playing` while drawing (including over bomb cells), moves to
  `LevelClear` when a clean path connects S→E, or stays `Playing`/goes `GameOver` when a
  completed path crosses a bomb and costs the last life
- `onLevelClearFinished()` → `Preview` of next level, or `Solved` after the final level

Preview and LevelClear durations are scheduled by the UI with a `LaunchedEffect` +
`delay(...)`, matching the existing Memory/Simon pattern. The controller stays coroutine-free
and unit-testable.

---

## 4. Configuration (Step 1)

Setup UI is shown inside `PerilousPathBoard` when `phase == Setup`.

- **Grid size** (`side`): one of `4, 5, 6, 7, 8` (square grid `side x side`).
- **Bomb count**: `1 .. maxBombsFor(side)`.

```
maxBombsFor(side) = max(1, floor(side * side * 0.25))
```

| side | max bombs |
|------|-----------|
| 4 | 4 |
| 5 | 6 |
| 6 | 9 |
| 7 | 12 |
| 8 | 16 |

Rules:
- Grid size is also constrained so that at least 2 cells remain non-bomb:
  `side*side - bombs >= 2` (always true under the 25% cap).
- When `side` changes, clamp the current bomb count to the new maximum and update the slider.
- Start is disabled while no valid configuration exists (not reachable in practice).
- The session `difficulty` parameter from `GameScreen` is ignored; `PerilousPath` manages its
  own configuration. `HighScore.difficulty` is derived from the chosen config.

---

## 5. Level Generation

`PerilousPathEngine.generateLevel(side, bombCount, random): PerilousLevel`

### 5.1 Data

```kotlin
data class PerilousLevel(
    val side: Int,
    val bombs: Set<BoardCoordinate>,
    val start: BoardCoordinate,
    val end: BoardCoordinate
)
```

### 5.2 Acceptance criteria (both are mandatory)

A candidate `(start, end, bombs)` is accepted only if:

1. **Connectivity:** BFS finds at least one path from `start` to `end` over non-bomb,
   orthogonally adjacent cells. → *There is always a valid solution.*
2. **Separation:** `manhattanDistance(start, end) >= 2`. → *Start and end are never adjacent
   (never "1 distance long").*

Any candidate failing either check is discarded and regenerated.

### 5.3 Algorithm (guarantees a solvable, non-trivial level)

1. Validate: `side >= 2`, `bombCount in 1..maxBombsFor(side)`, and enough non-bomb cells.
2. Up to `MAX_ATTEMPTS = 100`:
   - Pick `start` uniformly from all cells.
   - Pick `end` uniformly from all cells except `start`.
   - If `manhattanDistance(start, end) < 2`, discard and retry.
   - Shuffle all cells except `start` and `end`, take `bombCount` as `bombs`.
   - Run BFS from `start` to `end` over non-bomb, orthogonally adjacent cells.
   - Accept only if a path exists (connectivity check).
3. Fallback (always terminates, still exact bomb count):
   - Pick random distinct `start`/`end` with `manhattanDistance >= 2` (retry until satisfied;
     guaranteed to exist for `side >= 2`).
   - Lock an L-shaped Manhattan corridor between them (`row` first, then `column`).
   - Place `bombCount` bombs on cells outside the corridor and outside endpoints.
   - Return; the corridor guarantees connectivity, and separation was enforced before locking.

BFS helper (private, deterministic):

```kotlin
fun hasPath(side: Int, start: BoardCoordinate, end: BoardCoordinate,
            blocked: Set<BoardCoordinate>): Boolean
```

Adversarial seeds must be deterministic: tests inject `Random(seed)`.

### 5.4 Bomb placement invariants

- `bombs.size == bombCount`
- `start !in bombs`
- `end !in bombs`
- `start != end`
- `manhattanDistance(start, end) >= 2`
- A bomb-free path always exists (`hasPath(...) == true`)

---

## 6. Board Rendering Contract

The existing shared `CellState.value: String?` is used as the display token. This avoids
changing the shared `CellState`/`BoardState` contract used by every game.

| Cell role | `value` | Notes |
|-----------|---------|-------|
| Empty / hidden bomb | `""` | Hidden bomb is visually identical to empty |
| Visible bomb | `"X"` | Preview and GameOver/Solved reveal |
| Start | `"S"` | Shown only in Playing/LevelClear/GameOver/Solved |
| End | `"E"` | Shown only in Playing/LevelClear/GameOver/Solved |
| Path cell (not endpoints) | `"●"` | Existing glyph convention |

`isHighlighted` is set on start/end for accessibility/semantics; colors are driven by `value`
in `PerilousPathBoard`:

| Role | Container color |
|------|-----------------|
| Bomb | `errorContainer` |
| Start | `tertiaryContainer` |
| End | `secondaryContainer` |
| Path | `primaryContainer` |
| Default | `surfaceVariant` |

Engine signature:

```kotlin
fun createBoard(
    level: PerilousLevel,
    phase: PerilousPhase,
    path: List<BoardCoordinate>,
    revealBombs: Boolean
): BoardState
```

`revealBombs = phase == Preview || phase == GameOver || phase == Solved`.

The controller owns typed state (`Set<BoardCoordinate>` bombs, `List<BoardCoordinate>` path);
the engine only maps it to `BoardState` for the UI.

---

## 7. Controller Rules

`PerilousPathController(engine, random = Random.Default) : GameController`

### 7.1 State

```kotlin
phase: PerilousPhase = Setup
level: PerilousLevel? = null
path: MutableList<BoardCoordinate>
lives: Int = engine.initialLives
round: Int = 0            // 1-based during play; 0 in Setup
clearedLevels: Int = 0
gameOver: Boolean         // true only on out-of-lives
config: Config?           // (side, bombs) retained after a game ends
statusText: String
startTime: Long
```

### 7.2 Public API

```kotlin
fun initialBoard(): BoardState                     // empty board for Setup
fun startGame(side: Int, bombs: Int): GameSnapshot // Setup -> Preview
fun onPreviewFinished(current): GameSnapshot       // Preview -> Playing
fun onCellTap(current, row, col): GameSnapshot
fun onLevelClearFinished(current): GameSnapshot    // LevelClear -> next Preview / Solved
override fun reset(): GameSnapshot                 // any -> Setup (keeps config as defaults)
override fun getElapsedTime(): Long
override fun getHighScore(): HighScore
fun getLives/getRound/getPhase/getStatusText/...
```

### 7.3 `onCellTap` rules

Order of checks:

1. If `phase != Playing`, return `current.copy(earlyReturn = true)`.
2. If `(row, col)` is outside the board, return `InvalidMove("Invalid cell")` with
   `earlyReturn = true` (no life lost).
3. If `(row, col) == level.start`: **reset the path** to `mutableListOf(level.start)`,
   `statusText = "Path cleared. Redraw from S."`, and return `InProgress` (`moveCount`
   unchanged, no life lost). This is the only correction mechanism; it must be checked before
   adjacency/revisit checks because start is already in `path`.
4. If the cell is already in `path` (other than start), ignore (`earlyReturn = true`, no
   penalty).
5. If the cell is not orthogonally adjacent to `path.last()`, return
   `InvalidMove("Cells must be adjacent")` with `earlyReturn = true` (no life lost).
6. Append the cell to `path`. Bomb cells are allowed here: the path is drawn blindly and the
   cell is still rendered as a normal path cell. No life is lost at this point.
7. If the new tail is **not** `level.end`, return `InProgress`.
8. If the new tail **is** `level.end`, the path is complete — validate it against the bombs:
   - If `path.any { it in level.bombs }`:
     - `lives -= 1`
     - `path = empty`
     - if `lives <= 0`: `gameOver = true`, `phase = GameOver`,
       `statusText = "Game over. You ran out of lives."`,
       return `InvalidMove("Game over")` with `isMistake = true`
     - else: **generate a fresh level** with the same `side` and `bombCount`
       (new bombs, new start, new end); do **not** reuse the old `level`
     - `phase = Preview` (normal 2s preview of the new layout)
     - `statusText = "Path crossed a bomb! Lives left: $lives. New level."`
     - return snapshot with `isMistake = true`, `phase = Preview`
   - Else (clean path):
     - `clearedLevels = max(clearedLevels, round)`
     - `phase = LevelClear`
     - return `InProgress` (completion is reported after the LevelClear delay by
       `onLevelClearFinished`, not here)
9. `moveCount` increments on every accepted path step (including steps over bombs), mirroring
   the other games.

`level.end` is never a bomb (generation invariant), so the end cell itself always adds no
bomb to the path; the check is for intermediate cells.

**Start seeding:** on `onPreviewFinished`, `path = mutableListOf(level.start)`. The player's
first move must be adjacent to start. Start is never a bomb, so the seeded path is always safe.

### 7.4 Correcting a path

There is no undo action. Tapping the start cell (`S`) at any time during `Playing` clears the
drawn path back to just the start cell, letting the player redraw from scratch. This costs no
life and does not count as a move. All other visited cells are ignored when tapped.

### 7.5 Failed check behavior (regenerate, never reuse)

When a completed S→E path crosses a bomb and lives remain, the old level is discarded and a
**new** level is generated with the same configuration (`side`, `bombCount`) but different
bombs, start, and end. The player never retries the same layout.

Because the new layout has never been seen, it receives the normal 2s `Preview` — this is the
first preview of that layout, not a re-preview of the old one. The round number does not
advance on a failed check.

### 7.6 `onLevelClearFinished`

- If `round >= engine.maxRound` (10): `phase = Solved`; return
  `GameResult.Solved(moveCount = totalMoves, elapsedTimeMillis = getElapsedTime())`.
- Else: `round += 1`; generate a new level with the same config; `path = empty`;
  `phase = Preview`.
- No healing: lives carry over between levels.

### 7.7 `reset`

- Dispose of the current level, path, and lives.
- Return to `Setup` with the previous config retained as the default selection (if any).
- Does **not** start a level; the player must press Start again.
- Timer is stopped by the ViewModel.

---

## 8. Lives, Rounds, Completion

- `engine.initialLives = 3`
- `engine.maxRound = 10`
- A life is lost only when a completed S→E path passes through at least one bomb. Invalid or
  non-adjacent taps are free, and drawing over a bomb mid-path costs nothing.
- At 0 lives → `GameOver`; the board reveals bombs and the final path state.
- Clearing level 10 → `Solved`.
- Round display: `Round $round/10`.
- Lives display: `Lives: $lives` (hearts).
- On a failed check, the level is regenerated (new bombs/start/end) with the same
  configuration. The old layout is never reused or re-previewed; the new layout gets its normal
  first preview. The round number does not advance.

---

## 9. Timing

| Event | Duration | Owner |
|-------|----------|-------|
| Bomb preview | `engine.previewMillis = 2000L` | UI `LaunchedEffect` |
| Level-clear pause | `engine.levelClearMillis = 1000L` | UI `LaunchedEffect` |
| Timer tick | 1 s | existing `BaseGameViewModel` |

Timer lifecycle:

- `startGame` → `resetTimer(); startTimer()`.
- `GameOver` / `Solved` → `pauseTimer()`.
- `reset` → `resetTimer()`.
- `elapsedTime` is the value shown in the UI and stored in `HighScore.duration`.

---

## 10. Scoring

`getHighScore()` returns:

```kotlin
HighScore(
    score = clearedLevels,                              // 0..10
    timestamp = System.currentTimeMillis(),
    gameReferenceId = GameType.PerilousPath.toString(), // "PerilousPath"
    duration = getElapsedTime(),
    difficulty = "${side}x${side} bombs=$bombs"         // e.g. "6x6 bombs=9"
)
```

- Inserted by `BaseGameViewModel.onGameFinished()` when the game ends (Solved or GameOver),
  preserving the existing behavior.
- `GameMetadata` rows are seeded for every `GameType` on database creation, so the foreign key
  is satisfied.
- Score is number of levels cleared, not bomb count or board size.

---

## 11. UI / UX Specification

### 11.1 Setup

- Title: "Perilous Path".
- Short rules text: "Memorize the bombs, then draw a path from S to E without touching one."
- Grid-size row: selectable chips/segmented buttons `4`, `5`, `6`, `7`, `8`.
- Bomb row: stepper or slider showing `bombs` and `1..maxBombsFor(side)`.
- `Start` button.
- Test tags: `grid_size_4`..`grid_size_8`, `bomb_count`, `start_button`.

### 11.2 Preview

- Board shown with bombs as `X` in `errorContainer`.
- Banner: "Memorize the bombs..." (optionally a countdown).
- All cells disabled.
- 2000 ms, then `onPreviewFinished()`.

### 11.3 Playing

- Start `S` and end `E` highlighted; path cells `●`.
- Taps enabled.
- Header: `Round n/10`, `Lives: k`, elapsed time, bombs count.
- Status text: "Your turn", "Cells must be adjacent", "Path crossed a bomb! ...", etc.
- Hint text: "Connect S to E. Tap S to clear your path and redraw."
- Tapping a bomb-looking cell is impossible during play because bombs are hidden; a path cell
  that happens to contain a bomb renders identically to any other path cell.
- No undo button.
- Test tags: `cell_${row}_${col}`.

### 11.4 Level clear / game over / solved

- LevelClear: full path visible, status "Level cleared!", taps disabled, auto-advance after
  1000 ms.
- GameOver: all bombs revealed, status "Game over", `Play Again` button (existing
  `viewModel.isGameFinished()` flow).
- Solved: existing "Solved!" banner and `Play Again` button.

### 11.5 Cell sizing

- `side <= 6` → `48.dp` cells.
- `side >= 7` → `40.dp` cells.
- Rows use `Arrangement.SpaceEvenly`, consistent with `MemoryRoundBoard`.

---

## 12. Files and Integration

| File | Change |
|------|--------|
| `games/perilous_path/PerilousPathEngine.kt` | Replace the Simon copy. Add `PerilousLevel`, `PerilousPhase`, level generation, BFS, separation check, `createBoard`, timings, caps. |
| `games/perilous_path/PerilousPathController.kt` | Implement the state machine and `GameController`. |
| `ui/games/perilous_path/PerilousPathViewModel.kt` | Use `PerilousPathEngine`/`PerilousPathController` (currently wrongly wired to Memory); start in Setup; expose `startGame`, `onPreviewFinished`, `onLevelClearFinished`, phase/config getters; drive the timer. |
| `games/perilous_path/PerilousPathBoard.kt` | Add Setup UI, preview/play rendering, phase `LaunchedEffect`s, colors, tags. |
| `ui/BrainGamesApp.kt` | Add `GameType.PerilousPath -> PerilousPathViewModel(context)` to the VM `when` and a `PerilousPathBoard` branch in `GameScreen`. |
| `games/factory/ControllerFactory.kt` | Add the `PerilousPath` case (consistency; not strictly used by the VM). |
| `app/src/test/.../games/perilous_path/` | New unit tests (section 13). |

`GameType.PerilousPath.isImplemented()` is already `true`, so no change is needed there.

Existing code note: `PerilousPathEngine.kt` is currently a copy of Simon's sequence engine and
`PerilousPathViewModel.kt` constructs `MemoryEngine`/`MemoryGameController`. Both are replaced,
not extended.

---

## 13. Test Plan

JVM unit tests (`app/src/test`), deterministic via injected `Random(seed)`:

### Engine

1. `generateLevel` returns exactly `bombCount` bombs for sizes 4..8 at min and max counts.
2. Start and end are in-bounds, distinct, and not bombs (100 seeds per config).
3. `manhattanDistance(start, end) >= 2` for every generated level (100 seeds per config).
4. A 4-connected path from start to end exists for every generated level (100 seeds per
   config), verified with an independent BFS in the test.
5. `maxBombsFor` boundaries: 4→4, 5→6, 6→9, 7→12, 8→16.
6. Invalid configs throw: `side < 2`, `bombs == 0`, `bombs > maxBombsFor(side)`.
7. `createBoard` encoding:
   - Preview: bombs `X`, no `S`/`E`.
   - Playing: bombs hidden, `S`, `E`, path `●`.
   - GameOver/Solved: bombs revealed.
8. Board dimensions match `side`.

### Controller

1. Initial phase is `Setup`; `initialBoard()` is empty.
2. `startGame` → `Preview`, round 1, lives 3.
3. `onPreviewFinished` → `Playing`, path pre-seeded with start.
4. Adjacent move extends the path and increments `moveCount`.
5. Non-adjacent move → `InvalidMove`, `earlyReturn = true`, lives unchanged.
6. Out-of-bounds move → `InvalidMove`, lives unchanged.
7. Revisiting a cell → ignored, lives unchanged.
8. Drawing over a bomb cell mid-path → no life lost, level not ended, bomb remains hidden.
9. Connecting S→E with a clean path → phase `LevelClear`.
10. Connecting S→E with a bomb on the path and lives remaining → lives-1, phase `Preview`,
    and the new level has different bombs/start/end (inject a seeded `Random` or a level
    factory to assert the old layout is not reused).
11. Failed check at 0 lives → `gameOver = true`, phase `GameOver`, no further taps accepted.
12. `onLevelClearFinished` increments round and returns to `Preview` with a new level of the
    same config.
13. Clearing round 10 → `Solved` with `clearedLevels == 10`.
14. Tapping start after drawing a path resets it to `[start]`, costs no life, and does not
    change `moveCount`.
15. `getHighScore` fields: game id, difficulty string, score, duration.

### UI (optional instrumentation)

- Setup → Start → preview → play on a fixed seed.
- Connecting S→E through a remembered bomb loses a life and previews a newly generated level.

Run:

```
./gradlew test
./gradlew assembleDebug
```

---

## 14. Open Questions

Resolved by the latest requirements: start/end are hidden during preview; a failed check
regenerates a fresh level and never re-previews the old layout; there is no undo (tapping S
resets the path); the path is validated only when it connects S to E.

Still to confirm:

1. **Path semantics:** Is "retrace a specific path" meant as *any* bomb-free route between two
   cells (this spec), or must the player reproduce a solution path that was briefly shown?
2. **Progression:** Should the chosen grid size/bombs stay fixed for 10 rounds (this spec), or
   should each round add bombs / grow the grid?
3. **Lives:** 3 lives for the whole session (this spec) vs. per level?
4. **Bomb cap:** Is a 25% bomb cap acceptable, or should the user be allowed any count the
   generator can solve?

---

## 15. Definition of Done

- Setup allows choosing side and bomb count within the documented caps.
- Every generated level is solvable (BFS-verified) and start/end are never adjacent
  (Manhattan distance >= 2).
- Bombs display for the configured preview duration, then hide.
- Taps draw an orthogonal, non-repeating path from start to end.
- A path is checked only when it connects S to E. A crossing path costs a life and generates a
  fresh level (new bombs/start/end) with the same configuration; a clean path clears the level.
  Tapping S clears the drawn path for a redraw.
- Zero lives ends the game; ten cleared levels solves it.
- High score is stored with the correct game id, score, duration, and config string.
- Unit tests in section 13 pass; `assembleDebug` succeeds.
