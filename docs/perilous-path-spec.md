# Perilous Path — Game Specification

Status: Draft for implementation
Branch: `3-perilous-path`
Package: `com.example.braingames.games.perilous_path`

---

## 1. Objective

The player must draw a route across a square grid between two highlighted **endpoint** cells,
using only orthogonal moves, without stepping on **bombs** that were shown briefly and then
hidden. Either endpoint may be used as the starting point; the route is complete when it
reaches the other endpoint.

The challenge is memory: bomb positions are visible for ~2 seconds, then hidden for the rest of
the level. The path is validated **only when it connects the two endpoints**. If the completed
path crosses a bomb, the player loses one life and receives a newly generated level (new bombs
and endpoints); tapping a bomb while still drawing has no immediate consequence.

---

## 2. Requirement Interpretation and Assumptions

The request describes two things that could conflict:

- "retrace a specific path ... from memory"
- "pick 2 random non-bomb cells highlighted" and "retrace a path without passing through a bomb"

**Interpretation used in this spec:** the player is not reproducing a pre-drawn solution path.
The game generates two endpoint cells and a bomb layout, and the player draws *any* valid
orthogonal path between them that avoids all bombs, starting from either endpoint. "From memory"
refers to remembering bomb locations from the preview.

Assumptions (all easy to change):

| # | Assumption | Default |
|---|------------|---------|
| A1 | Movement is 4-directional (up/down/left/right), no diagonals | Required |
| A2 | The two endpoints are chosen randomly by the game from non-bomb cells | Required |
| A3 | Endpoints are **hidden during preview** and revealed only when play begins | Hidden in preview |
| A4 | The user selects grid size and bomb count once; the game then runs 10 levels with that configuration | 10 rounds |
| A5 | Bomb cells are only checked when the path connects the two endpoints. A crossing path costs a life and generates a **fresh** level (new bombs/endpoints); the old layout is never reused or re-previewed | End-check + regenerate |
| A6 | Lives are shared across the whole session | 3 lives |
| A7 | There is **no undo**. Tapping the endpoint the path started from clears the drawn path and lets the player redraw it; there is no life cost | Origin-tap reset |
| A8 | A path may not revisit a cell | No revisits |
| A9 | Bomb count is capped at 25% of the grid so layouts stay solvable and fair | `floor(side*side*0.25)` |
| A10 | The two endpoints may never be orthogonally adjacent; Manhattan distance must be >= 2 | Enforced |
| A11 | Every generated level is guaranteed solvable (a bomb-free path exists) | Enforced by BFS |
| A12 | The endpoints are interchangeable: the player may begin at either one and finish on the other | Either direction |

Open questions to confirm before/while implementing are listed in section 14.

---

## 3. Game Flow / State Machine

```
Setup
  └─ Start ─► Preview (2s, bombs only; S/E hidden)
                 │ onPreviewFinished
                 ▼
              Playing ── tap origin endpoint ──► path cleared (stay Playing) ──┐
                 │                                                           │
                 ├─ connect endpoints, clean, rounds left ─► LevelClear ─(1s)─► Preview (next)
                 ├─ connect endpoints, clean, round 10 ────► Solved
                 ├─ connect endpoints, crosses bomb, lives left ─► Failed ─(1.5s, bombs
                 │                                                    revealed)─► Preview (NEW level)
                 └─ connect endpoints, crosses bomb, lives = 0 ──► GameOver ─► Play Again ─► Setup
```

Notes:
- The path starts empty. The player begins by tapping (or pressing and dragging onto) either
  endpoint; the other becomes the target.
- The UI dispatches `onCellTap` for every cell the pointer enters **while the finger is still
  down**. A drag therefore draws the path in real time; releasing the finger has no special
  meaning. A plain tap is simply a drag that never left its starting cell.
- Tapping a bomb cell while drawing simply extends the (hidden) path. Nothing happens until the
  two endpoints are connected.
- A failed end-check freezes the board in `Failed` for 1.5s with bombs (and the drawn path)
  revealed, so the player can see which bomb was crossed. A **new** level (new bombs and
  endpoints) is then generated with the same side/bomb count and receives its normal first 2s
  preview. The old layout is never reused or re-previewed.

Phases (`enum class PerilousPhase`):

| Phase | Taps | Bombs visible | Endpoints visible | Timer |
|-------|------|---------------|-------------------|-------|
| `Setup` | config only | — | — | stopped |
| `Preview` | ignored | yes | no | running |
| `Playing` | enabled | no | yes | running |
| `Failed` | ignored | yes (reveal) | yes (full path) | running |
| `LevelClear` | ignored | yes (reveal) | yes (full path) | running |
| `GameOver` | ignored | yes (reveal) | yes | stopped |
| `Solved` | ignored | yes (reveal) | yes | stopped |

Transitions are driven by explicit controller calls:

- `startGame(side, bombs)` → `Preview`
- `onPreviewFinished()` → `Playing`
- `onCellTap(r, c)` → starts the path on either endpoint, stays `Playing` while drawing
  (including over bomb cells), moves to `LevelClear` when a clean path connects the two
  endpoints (revealing the bombs for the clear state), moves to `Failed` when a completed path
  crosses a bomb and lives remain (bombs and the failed path revealed), or goes `GameOver` when
  it costs the last life
- `onFailureFinished()` → `Preview` of a **new** level with the same configuration
- `onLevelClearFinished()` → `Preview` of next level, or `Solved` after the final level

Preview, Failed, and LevelClear durations are scheduled by the UI with a `LaunchedEffect` +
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

`start` and `end` are simply the two endpoints. They are interchangeable during play; the names
only identify the two cells for generation and rendering. At runtime the path's first cell is
the chosen origin and the other endpoint is the target.

### 5.2 Acceptance criteria (both are mandatory)

A candidate `(start, end, bombs)` is accepted only if:

1. **Connectivity:** BFS finds at least one path from `start` to `end` over non-bomb,
   orthogonally adjacent cells. → *There is always a valid solution.*
2. **Separation:** `manhattanDistance(start, end) >= 2`. → *The two endpoints are never adjacent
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

`S` and `E` are marker glyphs only; neither implies a fixed direction. The player may begin at
either endpoint. `isHighlighted` is set on both endpoints for accessibility/semantics; colors
are driven by `value` in `PerilousPathBoard`:

| Role | Color | Indicator |
|------|-------|-----------|
| Scene background | vertical gradient `0xFF1B2A48` → `0xFF2C4067` | — |
| Board background (grid lines) | `0xFF122039` (dark navy) | — |
| Bomb | `0xFF9E2437` (deep red) | white close (X) |
| Endpoint (unselected) | cell color | dim white orb (`55%` alpha) with faint halo |
| Endpoint (selected as path origin) | cell color | solid white orb with soft glow |
| Path | `0xFF4F7A98` (steel blue) | white dot |
| Default | `0xFF3A5A74` (muted steel blue) | — |
| Secondary text | `0xFFB7C7E0` | — |

The board uses the gap-border style: the dark container is the grid background and cells are
separated by uniform `4.dp` gaps, so no per-cell strokes are drawn. Cell corners are `2.dp`
rounded and the outer container is `6.dp` rounded. Cells scale to fill the available width
(the board is always square), so there are no fixed cell sizes.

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
fun onFailureFinished(current): GameSnapshot       // Failed -> new Preview (same config)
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
3. If the cell is one of the two endpoints:
   - If `path` is empty, begin the path at that endpoint:
     `path = mutableListOf(cell)`, `statusText = "Connect this cell to the other endpoint."`,
     and return `InProgress` (`moveCount` unchanged, no life lost).
   - If `path` is not empty and the cell is `path.first()` (the origin), **clear the path**
     (`path = empty`), `statusText = "Path cleared. Tap either endpoint to start again."`, and
     return `InProgress` (`moveCount` unchanged, no life lost). This is the only correction
     mechanism.
   - Otherwise the tapped endpoint is the target; continue with the steps below.
4. If `path` is empty, ignore the tap (`earlyReturn = true`, no penalty): a path must begin on
   an endpoint.
5. If the cell is already in `path`, ignore (`earlyReturn = true`, no penalty).
6. If the cell is not orthogonally adjacent to `path.last()`, return
   `InvalidMove("Cells must be adjacent")` with `earlyReturn = true` (no life lost).
7. Append the cell to `path`. Bomb cells are allowed here: the path is drawn blindly and the
   cell is still rendered as a normal path cell. No life is lost at this point.
8. Let `target` be the endpoint that is **not** `path.first()`. If the new tail is not
   `target`, return `InProgress`.
9. If the new tail is `target`, the path is complete — validate it against the bombs:
   - If `path.any { it in level.bombs }`:
     - `lives -= 1`
     - if `lives <= 0`: `gameOver = true`, `phase = GameOver`,
       `statusText = "Game over. You ran out of lives."`,
       return `InvalidMove("Game over")` with `isMistake = true`, board rebuilt with
       `revealBombs = true` (see §7.5)
     - else: keep the path and the current level; set `phase = Failed`,
       `statusText = "Path crossed a bomb! Lives left: $lives."`
     - return snapshot with `isMistake = true`, `phase = Failed`, board rebuilt with
       `revealBombs = true` (bombs and the failed path visible)
   - Else (clean path):
     - `clearedLevels = max(clearedLevels, round)`
     - `phase = LevelClear`
     - return `InProgress` (completion is reported after the LevelClear delay by
       `onLevelClearFinished`, not here)
10. `moveCount` increments on every accepted path step (including steps over bombs), mirroring
    the other games. Starting or clearing the path does not increment `moveCount`.

The target endpoint is never a bomb (generation invariant), so the endpoint itself always adds
no bomb to the path; the check is for intermediate cells.

**Tap vs drag:** the controller API is unchanged. The UI calls `onCellTap` once for the cell
under the initial press and then for every newly entered cell while the pointer is down, so a
drag produces the same sequence of calls as a series of taps. The UI must not call
`onCellTap` again for the cell already sent (avoids duplicate `moveCount`-less no-ops), and it
must interpolate orthogonally over any cells skipped by a fast drag so the sequence stays
adjacent. If the phase stops being `Playing` (level clear, game over), the rest of the gesture
is ignored.

**First tap:** `onPreviewFinished` leaves `path` empty. The player's first tap must be on
either endpoint; that endpoint becomes `path.first()` and the other becomes the target. This is
what makes the two endpoints interchangeable.

### 7.4 Correcting a path

There is no undo action. Tapping the endpoint the current path started from at any time during
`Playing` clears the drawn path, letting the player redraw from scratch. The next tap may be on
either endpoint, so the player can switch direction. This costs no life and does not count as a
move. All other visited cells are ignored when tapped, and the target endpoint is only valid as
the final adjacent step.

### 7.5 Failed check behavior (reveal, regenerate, never reuse)

When a completed endpoint-to-endpoint path crosses a bomb and lives remain, the controller
enters `Failed` and **keeps the old level and the completed path**. The board is rebuilt with
`revealBombs = true`, so every bomb is rendered as `X` (including the crossed one) while the
rest of the drawn path stays visible. This reveal lasts `engine.failureMillis` (1.5s) and is
scheduled by the UI; taps are ignored during `Failed`.

`onFailureFinished()` then discards the old level, clears the path, and generates a **new**
level with the same configuration (`side`, `bombCount`) but different bombs and endpoints. The
player never retries the same layout. Because the new layout has never been seen, it receives
the normal 2s `Preview` — this is the first preview of that layout, not a re-preview of the old
one. The round number does not advance on a failed check.

If the bomb costs the last life, the player goes straight to `GameOver` (which already reveals
bombs); no `Failed` delay is used.

### 7.6 `onFailureFinished`

- Valid only in `Failed`; otherwise return the snapshot unchanged.
- Generate a new level with the same config; `path = empty`; `phase = Preview`.
- `statusText = "Memorize the bombs..."`.
- Round, lives, and `moveCount` are unchanged.

### 7.7 `onLevelClearFinished`

- If `round >= engine.maxRound` (10): `phase = Solved`; return
  `GameResult.Solved(moveCount = totalMoves, elapsedTimeMillis = getElapsedTime())`.
- Else: `round += 1`; generate a new level with the same config; `path = empty`;
  `phase = Preview`.
- No healing: lives carry over between levels.

### 7.8 `reset`

- Dispose of the current level, path, and lives.
- Return to `Setup` with the previous config retained as the default selection (if any).
- Does **not** start a level; the player must press Start again.
- Timer is stopped by the ViewModel.

---

## 8. Lives, Rounds, Completion

- `engine.initialLives = 3`
- `engine.maxRound = 10`
- A life is lost only when a completed endpoint-to-endpoint path passes through at least one
  bomb. Invalid or non-adjacent taps are free, and drawing over a bomb mid-path costs nothing.
- At 0 lives → `GameOver`; the board reveals bombs and the two endpoints (the crossing path is
  discarded).
- Clearing level 10 → `Solved`.
- Round display: `Round $round/10`.
- Lives display: `Lives: $lives` (hearts).
- On a failed check, the level is regenerated (new bombs/endpoints) with the same
  configuration. The old layout is never reused or re-previewed; the new layout gets its normal
  first preview. The round number does not advance.

---

## 9. Timing

| Event | Duration | Owner |
|-------|----------|-------|
| Bomb preview | `engine.previewMillis = 2000L` | UI `LaunchedEffect` |
| Failed-bomb reveal | `engine.failureMillis = 1500L` | UI `LaunchedEffect` |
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
- Short rules text: "Memorize the bombs, then draw a path between the highlighted cells without touching one."
- Grid-size row: selectable chips/segmented buttons `4`, `5`, `6`, `7`, `8`.
- Bomb row: stepper or slider showing `bombs` and `1..maxBombsFor(side)`.
- `Start` button.
- Test tags: `grid_size_4`..`grid_size_8`, `bomb_count`, `start_button`.

### 11.2 Preview

- Board shown with bombs as red cells carrying a white close icon.
- Banner: "Memorize the bombs..." (optionally a countdown).
- All cells disabled: neither taps nor drags are routed to the controller.
- 2000 ms, then `onPreviewFinished()`.

### 11.3 Playing

- Both endpoints render as white orbs by default (unselected, dimmed). Tapping either endpoint
  selects it as the path origin and brightens only that orb with a soft glow; the other stays
  dim. Clearing the path resets both to dim. Path cells are steel blue with a white dot.
  Either endpoint can be the path origin.
- Taps **and drags** enabled. A press-and-drag traces the path cell by cell without releasing:
  each newly entered cell dispatches `onCellTap` immediately, so the path grows under the
  finger. Skipped cells from a fast drag are interpolated orthogonally. Releasing the pointer
  does nothing by itself.
- Minimal header: `Round n/10` on the left and `Lives k` on the right, in dim secondary text.
  Elapsed time and bomb count are not shown during play.
- A single dim status line sits below the board: "Memorize the bombs...", "Level cleared!",
  "Path crossed a bomb! ...", etc.
- No hint paragraph. The board itself is the focus, vertically centered between the header and
  the status line, filling the available width.
- Tapping a bomb-looking cell is impossible during play because bombs are hidden; a path cell
  that happens to contain a bomb renders identically to any other path cell.
- No undo button.
- Test tags: `cell_${row}_${col}`.

### 11.4 Level clear / game over / solved

- Failed: failed path visible, all bombs revealed (`X`, including the crossed bomb), status
  "Bomb hit!", taps disabled, auto-advance after 1500 ms via `onFailureFinished`.
- LevelClear: full path visible, all bombs revealed (`X`), status "Level cleared!", taps
  disabled, auto-advance after 1000 ms.
- GameOver: all bombs revealed, status "Game over", `Play Again` button (existing
  `viewModel.isGameFinished()` flow).
- Solved: existing "Solved!" banner and `Play Again` button.

### 11.5 Board layout

- The board is a square (`aspectRatio(1f)`) that fills the available width.
- Cells share the square equally: each row gets `weight(1f)`, each cell in the row gets
  `weight(1f)`, with `4.dp` gaps between rows and columns.
- The grid is wrapped in a `RoundedCornerShape(6.dp)` dark container whose background shows
  through the gaps as grid lines, padded by the same `4.dp`. Cells are `2.dp` rounded.
- The whole play screen uses the vertical navy gradient with `8.dp` horizontal and `16.dp`
  vertical padding; the header sits at the top, the board is vertically centered using
  weighted spacers, and the status line sits above the bottom edge.

### 11.6 Sound effects

A `SoundPool` with `USAGE_ASSISTANCE_SONIFICATION` is created in `PerilousPathBoard` and
released in `DisposableEffect`:

| Event | Sound |
|-------|-------|
| Press / tap on a cell | `R.raw.simon1` |
| Each newly entered cell during a drag (including interpolated cells) | `R.raw.simon2` |
| Entering `LevelClear` (round finished) | `R.raw.up` |

Sounds play only while the board is interactive (`Playing`); preview, failed, and game-over
phases are silent.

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
2. Both endpoints are in-bounds, distinct, and not bombs (100 seeds per config).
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
3. `onPreviewFinished` → `Playing`, path empty.
4. Tapping either endpoint begins the path at that endpoint without changing `moveCount`.
5. A path begun at either endpoint can be completed at the other.
6. Adjacent move extends the path and increments `moveCount`.
7. Non-adjacent move → `InvalidMove`, `earlyReturn = true`, lives unchanged.
8. Out-of-bounds move → `InvalidMove`, lives unchanged.
9. Non-endpoint tap while the path is empty → ignored.
10. Revisiting a cell → ignored, lives unchanged.
11. Drawing over a bomb cell mid-path → no life lost, level not ended, bomb remains hidden.
12. Connecting the two endpoints with a clean path → phase `LevelClear`.
13. Connecting the two endpoints with a bomb on the path and lives remaining → lives-1, phase
    `Failed`, the old level retained, the failed path retained, and every bomb (including the
    crossed one) rendered as `X`. `onFailureFinished` then enters `Preview` with a new level
    whose bombs/endpoints differ (inject a seeded `Random` or a level factory to assert the old
    layout is not reused).
14. Failed check at 0 lives → `gameOver = true`, phase `GameOver`, no further taps accepted.
15. `onLevelClearFinished` increments round and returns to `Preview` with a new level of the
    same config.
16. Clearing round 10 → `Solved` with `clearedLevels == 10`.
17. Tapping the origin endpoint after drawing a path clears it (path empty), costs no life, and
    does not change `moveCount`; the next tap may start from either endpoint.
18. `getHighScore` fields: game id, difficulty string, score, duration.

### UI (optional instrumentation)

- Setup → Start → preview → play on a fixed seed.
- Connecting the endpoints through a remembered bomb loses a life and previews a newly
  generated level.
- Starting from either endpoint works identically.

Run:

```
./gradlew test
./gradlew assembleDebug
```

---

## 14. Open Questions

Resolved by the latest requirements: endpoints are hidden during preview; a failed check
regenerates a fresh level and never re-previews the old layout; there is no undo (tapping the
origin endpoint clears the path); the path may start from either endpoint; the path is
validated only when it connects the two endpoints.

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
- Every generated level is solvable (BFS-verified) and the two endpoints are never adjacent
  (Manhattan distance >= 2).
- Bombs display for the configured preview duration, then hide.
- Taps and press-and-drag gestures both draw an orthogonal, non-repeating path from either
  endpoint to the other; drags extend the path without waiting for release.
- A path is checked only when it connects the two endpoints. A crossing path costs a life and
  generates a fresh level (new bombs/endpoints) with the same configuration; a clean path
  clears the level. Tapping the origin endpoint clears the drawn path for a redraw.
- Zero lives ends the game; ten cleared levels solves it.
- High score is stored with the correct game id, score, duration, and config string.
- Unit tests in section 13 pass; `assembleDebug` succeeds.
