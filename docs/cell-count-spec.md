# Cell Count — Game Specification

Status: Implemented (Fixed, Endless, and Infinite modes)
Branch: `5-cell-count`
Package: `com.example.braingames.games.cellcount`

---

## 1. Objective

The player is shown a square grid in which a number of **target cells** are highlighted. After a
**preview**, the highlights disappear and the player must **type how many cells were highlighted**.
There are no cells to tap during the answer phase; the only input is a numeric keypad.

A correct count clears the round and starts the next one with a new layout. A wrong count is a
**miss**: the correct count and the highlighted cells are revealed, and the player either loses a
heart (`Fixed` / `Endless`) or drops one difficulty level (`Infinite`). The retry uses a **fresh
layout** at the same level, so the revealed answer never gives the next round away.

There is no timer pressure: the elapsed clock is displayed but never enforced. The challenge is
counting under a shrinking preview window.

The Setup **target value is a maximum**, not the exact answer: each round samples its own count
from a narrow band below that maximum (§4.2). Without this, `Fixed` would be trivial because the
player selected the answer.

### 1.1 Game modes

Three selectable modes share the same core loop (preview, type a count, miss handling, rendering).
Only configuration, progression, and the fail condition differ.

| Mode | Selection | Difficulty | End condition |
|------|-----------|------------|---------------|
| `Fixed` (default) | Player picks grid size and **max targets** once | Constant for all 10 rounds; each round samples its own count up to the maximum | Clears round 10 → `Solved`, or 0 hearts → `GameOver` |
| `Endless` | Player picks a **starting** grid size and max targets | The upper bound escalates on every cleared round (see §4.2); counts are sampled | Only 0 hearts → `GameOver`; no round cap and no `Solved` |
| `Infinite` | Player picks a **starting** grid size and max targets | Escalates on every cleared round; a miss **drops one level** (see §4.2) | Never ends on its own; only the player's **End run** action ends it |

- `Fixed` keeps the chosen grid size and max targets constant for all 10 rounds and uses a fixed
  2000 ms preview.
- `Endless` is the "survive as long as you can" variant: 3 hearts, difficulty rises only when a
  round is cleared, and the score is the number of rounds cleared.
- `Infinite` has no hearts: a miss is never fatal, it lowers the difficulty by one level (floor:
  level 1) and regenerates the round. The score is the number of rounds cleared, and the run is
  saved only when the player presses **End run**.

The `Difficulty` selected on the Home screen (`Easy`/`Medium`/`Hard`) remains **ignored** by Cell
Count; scoring uses its own mode-aware string (§10).

---

## 2. Requirement Interpretation and Assumptions

The request describes "a grid is displayed and a number of cells are highlighted, after a few
seconds the highlights disappear and the user types how many cells were selected."

**Interpretation used in this game:** the game picks a random set of target cells, reveals them for
a fixed window, then asks for their **cardinality only**. Positions are never queried and the grid is
not interactive.

Assumptions (all reflected in the implementation):

| # | Assumption | Actual behavior |
|---|------------|-----------------|
| A1 | Grid is square | `side x side`, side 4..8 |
| A2 | Targets are chosen uniformly at random | All cells shuffled with an injectable `Random`, first `count` taken |
| A3 | Only the count matters, not positions | The submitted integer is compared against `targets.size` |
| A4 | The answer must not be readable from Setup or the level | Setup sets an upper bound; every round samples its count from `[max(1, upper - 2), upper]` |
| A5 | The preview is shown for every round, including a retry | 2000 ms in `Fixed`; 2000 → 800 ms in `Endless`/`Infinite` |
| A6 | A miss always generates a **fresh** layout after the reveal | Same level in `Fixed`/`Endless`; one level lower in `Infinite` |
| A7 | Hearts are shared across the whole run, not per round | 3 total, no healing (`Fixed`/`Endless`) |
| A8 | There is no undo and no auto-submit | Digits are edited with `⌫`; `OK` submits |
| A9 | `Fixed` is 10 rounds long | `engine.maxRound = 10`; round 10 clear → `Solved` |
| A10 | `Endless` and `Infinite` are unbounded | No round cap and no `Solved` |
| A11 | Input is a numeric keypad, not the system keyboard | 4×3 on-screen keypad; no IME is opened |
| A12 | There is a Setup screen | `CellCountViewModel` starts in `Setup`; Start begins the run |
| A13 | Targets are capped at 25% of the board | `maxTargetsFor(side)` |
| A14 | Answers are at most two digits | `maxInputDigits = 2`; the largest possible count is 16 |
| A15 | The selected mode and starting configuration are retained by `reset()` | Shown as the Setup defaults after a run |
| A16 | Grid cells are never tappable | `onCellTap` returns `earlyReturn = true` in every phase |
| A17 | A revealed miss must not allow a free retry | The next preview is a new target set and may have a different count |
| A18 | Every accepted submission counts as one move | Correct and wrong submissions increment `moveCount`; keypad edits do not |

---

## 3. Game Flow / State Machine

`CellCountPhase` (in `CellCountEngine.kt`):

| Phase | Keypad | Targets visible | Timer |
|-------|--------|-----------------|-------|
| `Setup` | — | — | stopped |
| `Preview` | ignored | yes (all highlighted) | running |
| `Answering` | enabled | no | running |
| `Failed` | ignored | yes (the correct targets are revealed; the correct count is shown in the answer display) | running |
| `GameOver` | ignored | no; the board is replaced by the result screen | stopped |
| `Solved` | ignored | no; the board is replaced by the result screen | stopped |
| `RunEnded` | ignored | no; the result screen is shown | stopped |

```
Setup ─Start─► Preview ─onPreviewFinished─► Answering
                                             │
   ┌─────────────────────────────────────────┤
   │                                         │
   │ OK with the correct count, Fixed < 10 ─► round+1 ─► Preview (same config, new layout)
   │ OK with the correct count, Fixed = 10 ─► Solved ─► result screen
   │ OK with the correct count, Endless/Infinite ─► round+1 ─► Preview (escalated, new layout)
   │ OK with a wrong count, Fixed/Endless, hearts > 1 ─► Failed ─(1.5s)─► Preview (NEW layout, same level)
   │ OK with a wrong count, Fixed/Endless, hearts = 0 ─► GameOver ─► result screen
   │ OK with a wrong count, Infinite ─► round = max(1, round-1) ─► Failed ─(1.5s)─► Preview (NEW layout at the lowered level)
   │
   └─ Infinite, End run (header) ─► RunEnded ─► result screen
```

Notes:

- `Preview` and `Answering` are the only interactive phases. Keypad presses in any other phase
  return the snapshot unchanged.
- A cleared round goes straight to the next `Preview` (no level-clear pause).
- A miss enters `Failed` first: the correct count appears in the answer display, the correct
  targets are re-highlighted, a failure tone plays, and the board is frozen for
  `engine.failureMillis` (1500 ms). Only then does the next preview begin, so the restart is never
  instant.
- After the pause, **every miss** generates a new target set and a freshly sampled count: the same
  level in `Fixed`/`Endless`, the lowered level in `Infinite`. Replaying the revealed layout would
  make the retry automatic.
- The fatal miss (0 hearts) goes directly to `GameOver` without a failure pause. The result screen
  replaces the board; the correct count is not shown there (see §14).
- `reset()` and the result screen's `RESTART` both return to `Setup`; the stored mode/starting
  config is kept as the default selection. `MENU` returns to the Home screen.

Transitions are driven by explicit controller calls:

- `startGame(mode, side, maxTargets)` → `Preview` of level 1
- `onPreviewFinished(current)` → `Answering`
- `onDigit(current, digit)` / `onBackspace(current)` → edit the input buffer only
- `onSubmit(current)` → clear, miss (`Failed`), solve, or end the run
- `onFailureFinished(current)` → `Preview` with a new layout at the current level
- `endRun(current)` → `RunEnded`
- `reset()` → `Setup`

Timing phases are scheduled by the UI with a `LaunchedEffect` + `delay(...)`; the controller stays
coroutine-free and unit-testable.

---

## 4. Configuration (Setup)

Setup is shown inside `CellCountBoard` when `phase == Setup`.

- **Mode** (`CellCountMode`): `Fixed`, `Endless`, or `Infinite` (default `Fixed`).
- **Grid size** (`side`): one of `4, 5, 6, 7, 8`. In `Endless`/`Infinite` this is the **starting**
  size; the game may grow it up to 8.
- **Max targets**: `1 .. maxTargetsFor(side)`. In `Endless`/`Infinite` this is the **starting**
  maximum. The actual count for each round is sampled below it (§4.2).
- Defaults: `Fixed`, `4`, `2`.

```
maxTargetsFor(side) = max(1, floor(side * side * 0.25))
```

| side | max targets |
|------|-------------|
| 4 | 4 |
| 5 | 6 |
| 6 | 9 |
| 7 | 12 |
| 8 | 16 |

Rules:

- When `side` changes, the current max-target value is clamped to the new maximum.
- `startGame` requires `side in 4..8` and `maxTargets in 1..maxTargetsFor(side)`.
- The selected mode and starting values are retained by `reset()` and shown as defaults the next
  time Setup is displayed.

### 4.2 Escalation schedule (`Endless` / `Infinite`) and per-round count

Level `r` is 1-based and counts levels **started**. A miss in `Endless` does not advance it; a miss
in `Infinite` lowers it.

| Value | Formula | Role |
|-------|---------|------|
| `side(r)` | `min(startSide + (r - 1) / 3, 8)` | +1 grid step every 3 levels, capped at 8 |
| `upper(r)` | `min(maxTargetsFor(side(r)), startMaxTargets + (r - 1))` | maximum count for the level |
| `count(r)` | `random.nextInt(max(1, upper(r) - 2), upper(r) + 1)` | actual count for the round |
| `previewMillis(r)` | `max(800, 2000 - 150 * (r - 1))` | shrinking memory window, floor 800 ms |

- All divisions are integer (floor) divisions; `r` is clamped to at least 1.
- `count(r)` is in `[max(1, upper - 2), upper]` and never exceeds `maxTargetsFor(side(r))`.
- Level 1 uses the Setup maximum as its upper bound; the actual count may be lower.
- When `upper <= 2`, the band collapses to `1..upper`.
- Every value is non-decreasing in `r`; only `Infinite` moves `r` backwards.
- `Fixed` uses `side(r) = startSide`, `upper = startMaxTargets`, `previewMillis = 2000`; only the
  sampled count varies per round.
- In `Infinite`, a miss sets `r = max(1, r - 1)` and generates a new layout and count at that lower
  level.
- With a 4×4 / max-2 start: `side` reaches 8 at level 13, `upper` reaches 14 at level 13 (capped at
  16 later), and the preview reaches its 800 ms floor at level 9. After that the run plateaus at
  maximum difficulty until the player loses (`Endless`) or ends the run (`Infinite`). See §14.

Worked example — start 4×4, max targets 2:

| r | side | upper | count band | preview (ms) |
|---|---|---|---|---|
| 1 | 4 | 2 | 1..2 | 2000 |
| 2 | 4 | 3 | 1..3 | 1850 |
| 3 | 4 | 4 | 2..4 | 1700 |
| 4 | 5 | 5 | 3..5 | 1550 |
| 5 | 5 | 6 | 4..6 | 1400 |
| 6 | 5 | 6 | 4..6 | 1250 |
| 7 | 6 | 7 | 5..7 | 1100 |
| 8 | 6 | 8 | 6..8 | 950 |
| 9 | 6 | 9 | 7..9 | 800 |
| 10 | 7 | 11 | 9..11 | 800 |
| 13 | 8 | 14 | 12..14 | 800 |

Start 8×8, max targets 16: `side` stays 8, `upper` stays 16, the count band is 14..16, and the
preview shrinks from 2000 to 800 ms by level 9. This is the plateau case in §14.

---

## 5. Round Generation

The controller computes the round's upper bound with `targetUpperBoundFor(...)`, samples the actual
count with `sampleTargetCount(upper, random)`, then calls:

`CellCountEngine.generateTargets(side, targetCount, random): Set<BoardCoordinate>`

1. Validate `side >= 2` and `targetCount in 1..maxTargetsFor(side)`.
2. Build the full cell pool.
3. `pool.shuffled(random).take(targetCount).toSet()`.

Guarantees:

- `targets.size == targetCount`.
- Every target is in bounds and distinct.
- The count is in the sampled band and capped at 25% of the board, so a round is never all-cells.
- The answer is `targets.size`; positions are never checked.
- Randomness is injectable (`Random` parameter, default `Random.Default`), so tests can seed
  layouts and counts with `Random(seed)`.
- Generation has no solvability or spacing constraint; there are no bombs or paths.
- On a retry, a **new** layout is generated (same level in `Fixed`/`Endless`, lowered level in
  `Infinite`). The controller's `layoutSequence` increments on every new preview so tests can
  assert regeneration.

---

## 6. Board Rendering Contract

`createBoard(side, targets, revealed)` maps controller state onto the shared
`BoardState`/`CellState` contract. Only two display tokens are used: `"●"` and `""`.

| Cell role | `value` | `isHighlighted` |
|-----------|---------|-----------------|
| Empty / hidden target | `""` | false |
| Revealed target (`Preview` / `Failed`) | `"●"` | true |

```kotlin
value = if (revealed && isTarget) "●" else ""
isHighlighted = revealed && isTarget
```

Phase-by-phase rendering:

| Phase | Targets | Notes |
|-------|---------|-------|
| `Setup` | — | Setup UI is shown instead of a board |
| `Preview` | visible (`●`, highlighted) | The preview always starts with an empty input buffer |
| `Answering` | hidden | All cells empty; the grid is not interactive |
| `Failed` | visible (`●`, highlighted) | The correct count is also shown in the answer display |
| `GameOver` | hidden | Replaced by the shared result screen |
| `Solved` | hidden | Replaced by the shared result screen |
| `RunEnded` | hidden | Replaced by the shared result screen |

`CellCountBoard` colors a cell as active when `cell.isHighlighted || cell.value == "●"`, using the
same steel-blue palette as Memory (`CellSteelBlue = 0xFF3A5A74`, `CellTargetBlue = 0xFF4F7A98`,
board `0xFF122039`). The keypad and answer display are **not** part of `BoardState`; they are
separate Compose UI because the grid and keypad are visible at the same time.

`CellCountEngine.meta` declares `boardRows = 4, boardCols = 4`; the actual dimensions come from the
active `side`.

---

## 7. Controller Rules

`CellCountController(engine: CellCountEngine, random: Random = Random.Default) : GameController`

### 7.1 State

```kotlin
private var phase: CellCountPhase = Setup
private var round: Int = 0            // 1-based during play; 0 in Setup
private var hearts: Int = 3
private var targets: Set<BoardCoordinate>
private var currentSide: Int = 4
private var clearedLevels: Int = 0
private var correctSubmissions: Int = 0   // drives the correct-answer tone
private var revealedCount: Int = 0        // correct count shown during Failed
private var layoutSequence: Int = 0       // increments on every new preview
override var gameOver: Boolean = false
private var config: Config?               // retained after reset
private var statusText: String = ""
private var typedInput: String = ""       // the current answer buffer
var startTime: Long

data class Config(val mode: CellCountMode = Fixed, val side: Int, val maxTargets: Int)
```

The active round's `side` and upper bound are derived from `round` through
`engine.sideFor`/`engine.targetUpperBoundFor`, never assumed equal to `config`. The actual count is
always `targets.size`.

`GameSnapshot` has no text field, so the input buffer is not part of the snapshot. The view model
mirrors `controller.getInput()` in its own `StateFlow<String>` after every input call (§12).

### 7.2 Public API

```kotlin
fun initialBoard(): BoardState                                  // empty 4x4 for Setup
override fun reset(): GameSnapshot                              // any -> Setup (keeps config)
fun startGame(mode, side, maxTargets): GameSnapshot             // Setup -> Preview (level 1)
fun onPreviewFinished(current): GameSnapshot                    // Preview -> Answering
fun onDigit(current, digit: Int): GameSnapshot                  // edit input while Answering
fun onBackspace(current): GameSnapshot                          // edit input while Answering
fun onSubmit(current): GameSnapshot                             // Answering -> next Preview/Solved/Failed
fun onFailureFinished(current): GameSnapshot                    // Failed -> Preview (new layout)
fun endRun(current): GameSnapshot                               // live phase -> RunEnded

override fun onCellTap(current, row, col): GameSnapshot         // always ignored
override fun getElapsedTime(): Long
override fun getHighScore(): HighScore

fun getPhase(): CellCountPhase
fun getRound(): Int
fun getHearts(): Int
fun getClearedLevels(): Int
fun getInput(): String
fun getRevealedCount(): Int
fun getCorrectSubmissions(): Int
fun getLayoutSequence(): Int
fun isPreviewActive(): Boolean
fun getStatusText(): String
fun getConfig(): Config?
fun getMode(): CellCountMode
fun isEndless(): Boolean
fun isInfinite(): Boolean
fun getCurrentSide(): Int
fun getCurrentTargets(): Int
fun getTargets(): Set<BoardCoordinate>
fun getPreviewMillis(): Long
fun getFailureMillis(): Long
fun getMaxRound(): Int?                 // 10 in Fixed; null in Endless/Infinite
```

### 7.3 Input buffer (`onDigit` / `onBackspace`)

Order of checks for `onDigit(current, digit)`:

1. If `phase != Answering` or `digit !in 0..9`: return `current` unchanged.
2. If the buffer is empty and `digit == 0`: return `current` (no leading zero).
3. If `typedInput.length >= engine.maxInputDigits`: return `current`.
4. Append the digit to `typedInput` and return `current`.

`onBackspace` drops the last character while `Answering`; it is a no-op when the buffer is empty or
the phase is different. Both methods return the snapshot unchanged (the grid does not change); the
view model exposes the buffer through `input`.

The buffer is cleared by `startPreview`, `onPreviewFinished`, `onSubmit` (both paths),
`endRun`, and `reset`.

### 7.4 `onSubmit` order of checks

1. If `phase != Answering`: return `current` unchanged.
2. Parse `typedInput.toIntOrNull()`; if the buffer is empty the result is `null` and the call is a
   no-op.
3. Every submission that reaches this point increments `moveCount` by one, whether it is correct or
   wrong.
4. If the answer equals `targets.size`:
   - `clearedLevels = max(clearedLevels, round)`.
   - `correctSubmissions += 1` (the UI plays the correct tone).
   - `Fixed` and `round >= 10`: phase `Solved`, return
     `GameResult.Solved(moveCount, elapsedTime)`.
   - Otherwise: `round += 1` and start the next `Preview` (same config in `Fixed`, escalated in
     `Endless`/`Infinite`), carrying `moveCount` forward. The next round has a freshly sampled
     count and layout.
5. Otherwise: a miss (see §7.5).

### 7.5 Miss handling

Every miss first enters `Failed` (except the fatal miss, which goes straight to `GameOver`). The
controller captures `revealedCount = targets.size` before clearing the input, so the UI can show the
correct answer prominently.

`Fixed` / `Endless`:

- `hearts -= 1`.
- If `hearts <= 0`: `gameOver = true`, phase `GameOver`,
  `statusText = "Game over. There were N."`; return `InvalidMove("Game over")` with
  `isMistake = true` and the incremented `moveCount`. The board is not revealed and there is no
  failure pause because the result screen replaces it.
- Otherwise: phase `Failed`, `statusText = "Wrong! There were N. Lives left: K. Next layout..."`,
  reveal the **current** targets and clear the input.

`Infinite`:

- `round = max(1, round - 1)`.
- phase `Failed`, `statusText = "Wrong! There were N. Difficulty fell to level R."`.
- The old targets are revealed during the pause.
- No heart is lost and `gameOver` stays false.

After the pause, `onFailureFinished` generates a **new** layout at the current `round` in every
mode:

- `Fixed` / `Endless`: same level and upper bound; new cells and a new sampled count.
- `Infinite`: the already-lowered level.

### 7.6 `onPreviewFinished`

- If `phase != Preview`, return `current` unchanged.
- Set `phase = Answering`, clear the input.
- `statusText = "How many cells were highlighted?"`.
- Return the board with `revealed = false` and `gameResult = InProgress`.

### 7.7 `onFailureFinished`

- If `phase != Failed`, return `current` unchanged.
- Call `startPreview(level = round, moveCount = current.moveCount)`.
- Hearts, round, and `moveCount` are otherwise unchanged.
- **Snapshot must change:** the returned `GameSnapshot` must differ from the `Failed` one.
  `CellCountViewModel` stores it in a `MutableStateFlow`, which drops structurally equal values.
  The new target set (and `isMistake` returning to `null`) guarantees the emission.

### 7.8 `startPreview(level, moveCount)`

- Compute `currentSide = engine.sideFor(mode, config.side, level)`.
- Compute `upperBound = engine.targetUpperBoundFor(mode, config.side, config.maxTargets, level)`.
- Sample `targetCount = engine.sampleTargetCount(upperBound, random)`.
- Generate a new target set with `engine.generateTargets(currentSide, targetCount, random)`.
- Increment `layoutSequence`, clear the input and `revealedCount`, set `phase = Preview`,
  `statusText = "Memorize how many cells are highlighted..."`.
- Return the revealed board with the supplied `moveCount`.

### 7.9 `endRun`

- Available in every live phase (`Preview`, `Answering`, `Failed`); ignored in `Setup` and in the
  terminal phases (`GameOver`, `Solved`, `RunEnded`).
- Set `phase = RunEnded`, clear the input, and return a snapshot with
  `gameResult = InvalidMove("Run ended")` so the `StateFlow` emits and the result screen appears.

### 7.10 `reset`

- Phase `Setup`, `round = 0`, hearts restored to 3, targets cleared, input cleared,
  `clearedLevels = 0`, `correctSubmissions = 0`, `revealedCount = 0`, `layoutSequence = 0`,
  `gameOver = false`, timer restarted, `currentSide` restored from the retained config.
- The previous `Config` (mode, side, max targets) is kept for Setup defaults.
- Does not start a run; the player must press Start.

### 7.11 `onCellTap`

The grid is never interactive. `onCellTap` always returns `current.copy(earlyReturn = true)` and
changes no state.

---

## 8. Hearts, Rounds, Completion

- `engine.initialHearts = 3` for `Fixed` and `Endless`; no healing and no extra hearts.
- `Infinite` has no hearts. The internal heart counter is unused (the UI shows **End run** instead);
  a miss is never fatal.
- `engine.maxRound = 10` applies to `Fixed` only. `Endless` and `Infinite` have no cap.
- A heart is lost only for submitting a wrong count during `Answering`.
- At 0 hearts → `GameOver` in `Fixed` and `Endless`; the result screen replaces the board.
- `Fixed`: clearing round 10 → `Solved`.
- `Endless`: the run ends only at 0 hearts; the score (rounds cleared) is unbounded.
- `Infinite`: the run never reaches `Solved` or `GameOver`; it ends only via **End run**.
- Round display: `Fixed` → `Round n/10`; `Endless` / `Infinite` → `Level n`.
- Lives display: `Lives k` in `Fixed` and `Endless`. `Infinite` shows an **End run** button in
  that slot instead.
- Status strings:
  - `"Memorize how many cells are highlighted..."` (preview)
  - `"How many cells were highlighted?"` (answering)
  - `"Wrong! There were N. Lives left: K. Next layout..."` (Fixed/Endless Failed)
  - `"Wrong! There were N. Difficulty fell to level R."` (Infinite Failed)
  - `"Game over. There were N."`
  - `"You solved all 10 rounds!"`
  - `"Run ended."`

---

## 9. Timing

| Event | Duration | Owner |
|-------|----------|-------|
| Target preview | `engine.previewMillisFor(mode, round)`; `Fixed` = 2000 ms, `Endless`/`Infinite` = 2000 → 800 ms | UI `LaunchedEffect(phase, round)` |
| Inter-round pause | none | — |
| Failure reveal pause | `engine.failureMillis = 1500 ms` (targets revealed, correct count shown) | UI `LaunchedEffect(phase, round)` |
| Answer phase | unlimited | — |
| Timer tick | 1 s | `BaseGameViewModel` |

Timer lifecycle:

- `startGame` → `resetTimer(); startTimer()`.
- `GameOver` / `Solved` → `pauseTimer()` when `onSubmit` lands in a terminal phase.
- `End run` (`Infinite`) → `onGameFinished()` then `controller.endRun()` (score captured, run enters
  terminal `RunEnded`) then `pauseTimer()`.
- `reset` / `RESTART` → `resetTimer()` (no timer running in Setup).

The same effect drives both pauses: on `Preview` it delays `getPreviewMillis()` then calls
`onPreviewFinished()`; on `Failed` it plays the failure sound, delays `getFailureMillis()`, then
calls `onFailureFinished()`. A miss moves `Answering → Failed → Preview`, so the effect re-triggers
at each step.

---

## 10. Scoring

`getHighScore()` returns:

```kotlin
HighScore(
    score = clearedLevels,                          // rounds completed
    timestamp = System.currentTimeMillis(),
    gameReferenceId = GameType.CellCount.toString(), // "CellCount"
    duration = getElapsedTime(),                    // wall clock ms since Start
    difficulty = config?.let {
        when (mode) {
            Fixed ->    "fixed ${side}x${side} maxTargets=${maxTargets}"
            Endless ->  "endless start ${side}x${side} maxTargets=${maxTargets}"
            Infinite -> "infinite start ${side}x${side} maxTargets=${maxTargets}"
        }
    } ?: "Default"
)
```

- `score` is the number of rounds cleared. It is monotonic even when an `Infinite` miss lowers the
  level, because the controller tracks `clearedLevels` separately from `round`.
- `duration` is wall-clock milliseconds since `startGame` (reset on every Start).
- The difficulty string records the **starting** configuration only; it does not encode how far the
  run got.
- Scores are inserted by `BaseGameViewModel.onGameFinished()`; `Infinite` calls it from
  `endInfiniteRun()` before entering `RunEnded`. `Fixed`/`Endless` use the generic game-over/solved
  flow, which calls `onGameFinished()` from the composition body (see §14).

---

## 11. UI / UX Specification

All screens use the Memory/Perilous Path chrome: vertical gradient `#1B2A48 → #2C4067`, navy board
`#122039`, steel-blue cells, dim text `#B7C7E0`.

### 11.1 Setup

- Title: "Cell Count".
- Rules text: "Count the highlighted cells during the preview, then type how many there were."
- **Mode row:** three buttons, `Fixed` (default), `Endless`, `Infinite`, with descriptions:
  - `Fixed`: "10 rounds at a fixed difficulty."
  - `Endless`: "Difficulty rises every round. Survive as long as you can."
  - `Infinite`: "No hearts. Clearing a round raises the difficulty; a miss lowers it by one."
- **Grid size row:** buttons `4`..`8`. Label "Grid size" (`Fixed`) or "Starting grid size"
  (`Endless` / `Infinite`).
- **Max targets row:** `-` / value / `+` stepper in `1..maxTargetsFor(side)`. Label "Max targets" or
  "Starting max targets", with the helper "The exact count varies each round, up to this maximum."
- **Start** button.
- Test tags: `mode_fixed`, `mode_endless`, `mode_infinite`, `grid_size_4`..`grid_size_8`,
  `target_count`, `start_button`.

### 11.2 Play screen

- Header row: `Round n/10` (`Fixed`) or `Level n` (`Endless` / `Infinite`) on the left; on the
  right, `Lives k` (`Fixed` / `Endless`) or an **End run** text button (`Infinite`).
- Below it, a dim `Time <HH:MM:SS>` line, then the square grid.
- The grid fills the remaining vertical space. A `BoxWithConstraints` picks
  `min(maxWidth, maxHeight)` for the board side, so 4×4 through 8×8 all fit without overflow.
  Rows and cells are equally weighted, cells are square with `4.dp` gaps,
  `RoundedCornerShape(3.dp)`.
- Grid cells are **not clickable**; active cells use `CellTargetBlue`, inactive `CellSteelBlue`.
- Cell test tags: `cell_${row}_${col}` (state inspection only; taps are ignored).

### 11.3 Answer area and keypad

- Below the grid, a centered answer display (`answer_display`, `headlineLarge`, `SemiBold`,
  `#E6EEFB`):
  - In `Answering`: the typed digits, or `—` when empty.
  - In `Failed`: the **correct count**, so the reveal is unmistakable even though the input buffer
    was cleared.
- Below the display, a 4×3 keypad:

  | | | |
  |---|---|---|
  | 1 | 2 | 3 |
  | 4 | 5 | 6 |
  | 7 | 8 | 9 |
  | ⌫ | 0 | OK |

- Each key is a 48 dp steel-blue button, `RoundedCornerShape(6.dp)`, `headlineSmall` label.
- Tags: `keypad_1`..`keypad_9`, `keypad_0`, `keypad_backspace`, `keypad_ok`.
- The keypad is enabled only in `Answering`. `OK` is additionally disabled while the input is empty.
- A tap on an enabled key plays the key tone and either appends the digit, deletes the last digit
  (`⌫`), or submits (`OK`).
- The status line sits below the keypad and shows `statusText`, falling back to a phase label.

### 11.4 Preview

- All targets are highlighted simultaneously.
- The status reads `"Memorize how many cells are highlighted..."`.
- After `controller.getPreviewMillis()`, the UI calls `onPreviewFinished` and hides the highlights.
- Every preview — first attempt or retry — shows a fresh target set at the current level.

### 11.5 Failed / Solved / Game over / End run

- `Failed`: the correct targets are revealed, the answer display shows the correct count, the
  status reads `"Wrong! There were N. ..."`, the keypad is disabled, and the failure tone plays.
  After `getFailureMillis()` (1500 ms) the UI calls `onFailureFinished()` and a new layout appears
  at the same level (`Fixed`/`Endless`) or the lowered level (`Infinite`).
- `Solved` / `GameOver` / `RunEnded`: the board is replaced by the shared result screen
  (`ui/GameResultScreen.kt`), titled `Solved!`, `Game over`, or `Run ended`. It shows the run's
  **Score** (rounds cleared) and **Time** (elapsed clock), followed by:
  - `RESTART` (`restart_button`) → `onReset()` → Setup; the stored config is preselected.
  - `MENU` (`menu_button`) → return to the Home screen.
- Result test tags: `result_score`, `result_time`, `restart_button`, `menu_button`.
- `Infinite` **End run** (`end_run_button`): saves the score, enters `RunEnded` (the result screen),
  and stops the timer.
- The generic `Solved!` banner and `Play Again` button are suppressed for Cell Count; the shared
  `onGameFinished()` call still persists `GameOver`/`Solved` scores.

### 11.6 Sound and other UI

- Every enabled keypad press during `Answering` plays a short built-in tone via `ToneGenerator` on
  the music stream: `TONE_PROP_BEEP` for 60 ms. No bundled asset is needed.
- A correct submission plays `TONE_PROP_ACK` for 150 ms, keyed on the controller's
  `correctSubmissions` counter (so an `Infinite` re-clear still acknowledges even if `clearedLevels`
  does not change).
- Entering `Failed` (and `GameOver`) plays a distinct built-in tone: `TONE_PROP_NACK` for 250 ms.
- `ToneGenerator` is used instead of `AudioManager.playSoundEffect(...)` because the system
  keypress effect is gated by the phone's Touch sounds setting and the system volume, which are
  commonly off on physical devices. The generator follows the media volume and still plays when
  touch sounds are disabled.
- If a device cannot create the generator, or `startTone` returns false (tone unsupported), the
  board falls back to the system keypress effects
  (`FX_KEYPRESS_STANDARD` / `FX_KEYPRESS_INVALID`).
- Setup, preview, and solved states do not play key tones.
- Cleared rounds advance immediately; only failures have a pause (the 1500 ms `Failed` phase).

---

## 12. Files and Integration

| File | Role |
|------|------|
| `games/cellcount/CellCountEngine.kt` | `CellCountMode`, `CellCountPhase`, caps, escalation helpers (`sideFor`, `targetUpperBoundFor`, `previewMillisFor`), count sampling, seeded target generation, board mapping. |
| `games/cellcount/CellCountController.kt` | Runtime state, Setup/Preview/Answering transitions, answer buffer, miss handling, per-round count/layout sampling, mode progression, high score. |
| `games/cellcount/CellCountBoard.kt` | Setup UI, mode-aware header, preview/failure effects, weighted grid, answer display (including the revealed count), 4×3 keypad, audio, result screen. |
| `ui/games/cellcount/CellCountViewModel.kt` | Wires the engine/controller, starts in Setup, exposes `input: StateFlow<String>`, mode/phase/config getters, drives the timer, implements `endInfiniteRun()`. |
| `ui/BaseGameViewModel.kt` | Shared snapshot flow, timer, score insertion (unchanged). |
| `ui/GameResultScreen.kt` | Shared end-of-run summary (unchanged). |
| `core/GameType.kt` | `CellCount` enum entry; `isImplemented()` → true. |
| `games/factory/GameFactory.kt` | `GameType.CellCount -> CellCountEngine()`. |
| `games/factory/ControllerFactory.kt` | `GameType.CellCount -> CellCountController(...)` (consistency; unused at runtime). |
| `core/DefaultPuzzleGenerator.kt` | Exhaustive `when` branch returning a 4×4 empty board. |
| `ui/BrainGamesApp.kt` | Creates `CellCountViewModel`; board render branch; `hasBuiltInResultScreen`; `BoardGrid` mapper branch; `rawThumbnailRes()` returns `null` (name fallback). |
| `app/src/test/.../games/CellCountEngineTest.kt` | Engine schedule, cap, count-band, generation, and rendering tests. |
| `app/src/test/.../games/cellcount/CellCountControllerTest.kt` | Fixed/Endless/Infinite controller behavior. |

Auto/unchanged:

- The Room `game_metadata` row is seeded from `GameType.entries`, so no DB change is needed.
- There is no `res/raw` thumbnail for Cell Count; `rawThumbnailRes()` returns `null` and the Home
  card falls back to the game name.
- No `strings.xml` entries: UI strings are hardcoded, matching the other games.

---

## 13. Test Plan

### 13.1 Engine tests (`CellCountEngineTest`)

1. `Fixed` keeps the chosen side/max targets and a 2000 ms preview at any level.
2. `Endless` escalation: side steps at levels 4/7/13, the upper bound follows the 25% cap, and
   preview shrinks 2000 → 1850 → 800 ms.
3. `maxTargetsFor` boundaries: 4→4, 5→6, 6→9, 7→12, 8→16.
4. `sampleTargetCount` stays inside `[max(1, upper - 2), upper]`, varies for `upper >= 3`, and
   returns 1 for `upper = 1`.
5. `generateTargets` returns exactly the requested number of distinct in-bounds cells for 50 seeds
   per size.
6. `generateTargets` rejects a count of 0 and a count above the cap.
7. `createBoard` encodes the preview (`●` + highlighted) and the hidden answer phase.
8. Board dimensions match `side`.

### 13.2 Controller tests (`CellCountControllerTest`)

1. Initial phase is `Setup`; `initialBoard()` is empty; input is empty.
2. `startGame` → `Preview`, round 1, 3 hearts, the requested side, and a count in the level-1 band.
3. `onPreviewFinished` → `Answering` with no highlights.
4. Keypad editing appends digits, caps at two digits, and backspaces; a leading `0` is ignored.
5. A correct `onSubmit` clears the round, advances, increments `clearedLevels`/score/move count, and
   increments `correctSubmissions`.
6. A wrong count loses a heart, enters `Failed` with `isMistake = true`, reveals the targets, and
   records `revealedCount`; `onFailureFinished` generates a **new layout** at the same level
   (`layoutSequence` increments), with a differing snapshot.
7. The third wrong count → `GameOver`, 0 hearts, no further input accepted.
8. Digits and submits during `Preview` are ignored; an empty submit is ignored.
9. `Fixed` solves after 10 clears; submits after `Solved` do not replace the result.
10. `Fixed` keeps the chosen configuration across rounds and reports `getMaxRound() == 10`.
11. `Endless` clears keep escalating and never reach `Solved`; `getMaxRound() == null`.
12. `Endless` misses enter `Failed` without escalating and generate a new layout at the same level.
13. `Infinite` misses enter `Failed`, lower `round` (floor 1), keep `gameOver == false`, preserve
    the score, and `onFailureFinished` generates a new layout at the lowered level.
14. High-score fields: game id `"CellCount"`, `score = clearedLevels`, and the three mode-aware
    `maxTargets=` difficulty strings.
15. `reset()` returns to `Setup`, clears the input, and keeps the mode/starting config.
16. `onFailureFinished` is a no-op outside `Failed`; `getFailureMillis() == 1500`.
17. `endRun` enters `RunEnded`, forces a snapshot change, and is ignored in `Setup`.
18. `onCellTap` is always ignored; every submission counts as a move.

### 13.3 UI (optional instrumentation)

- Setup → choose mode/side/max targets → Start → preview → keypad → correct answer → next round.
- A wrong answer shows the correct count in the answer display and re-highlights the targets, holds
  `Missed!` for ~1.5 s, then shows a new layout.
- Endless: clear several rounds and confirm the board grows and the preview shrinks.
- Infinite: miss and confirm the level decreases and the run continues; **End run** shows the result
  screen and stores the score.

### 13.4 Running

```
export JAVA_HOME="<Android Studio JBR path>"   # required on this machine
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest \
  --tests "com.example.braingames.games.CellCountEngineTest" \
  --tests "com.example.braingames.games.cellcount.CellCountControllerTest"
```

The pre-existing `SimonSaysGameControllerTest` still does not compile and blocks the whole
unit-test source set. Run the Cell Count tests with a temporary init-script exclusion rather than
editing or moving that unrelated file.

---

## 14. Open Questions / Known Issues

1. **High-level guessability.** Once the count band narrows to three values (for example 14..16 at
   `upper = 16`), a player can guess repeatedly. Infinite has no answer time limit, so a patient
   player can brute-force the count. Consider an answer timer or one submission per round.
2. **Difficulty plateau.** Difficulty rises only through count, grid size, and preview time. Once
   the upper bound hits the 25% cap and the preview hits 800 ms, difficulty stops rising. Should
   the preview floor shrink further, allow a larger board, or raise the cap?
3. **Count magnitude vs. preview time.** Counting 16 cells in 800 ms is a different skill from
   counting 3 cells in 2000 ms. The schedule scales both uniformly; a count-aware preview time may
   be more appropriate.
4. **No reveal on game over.** The fatal miss skips the pause and the shared result screen does not
   show the count, so the final answer is never revealed. Option: add an optional detail line to
   `GameResultScreen`.
5. **Duplicate high-score inserts.** `GameScreen` calls `onGameFinished()` from the composition
   body while a run is finished, so recomposition can insert the same result multiple times. It
   should be a one-shot effect or guarded by a flag. Shared with Memory and Math.
6. **Input buffer is not part of `GameSnapshot`.** `CellCountViewModel` mirrors
   `controller.getInput()` in a separate `StateFlow<String>`. This avoids changing the shared
   snapshot contract, but digit/backspace calls intentionally return an unchanged snapshot.
7. **Score comparability across modes.** Scores are rounds cleared in all modes, but `Fixed` is a
   bounded 10-round run while `Endless`/`Infinite` are unbounded. The difficulty string records the
   starting config, not the mode's length; consider splitting the leaderboard.
8. **Home naming and order.** `GameType.name` renders "CellCount" on the Home card and top bar,
   while Setup and `GameMeta.title` say "Cell Count". The enum entry is placed before `Queens`, so
   the Home grid lists the implemented games first; move it to the end if the previous order must
   be preserved.
9. **Home difficulty selection is ignored.** As with the other implemented games.
10. **Home thumbnail is missing.** The Home card falls back to the game name. Add
    `res/raw/cell_count.png` if artwork is produced.
11. **Small-screen layout.** An 8×8 grid plus the display and keypad can shrink the grid to roughly
    150 dp on a small phone. The grid is non-interactive, so this is acceptable, but a compact
    keypad variant may be needed on very short screens.
12. **Endlessness saturation** is shared with Memory and Perilous Path and subject to the same
    balancing questions.

---

## 15. Definition of Done

- Setup allows choosing `Fixed`, `Endless`, or `Infinite`, plus a starting grid size 4..8 and a max
  target count within the 25% cap.
- Every round samples its own count from `[max(1, upper - 2), upper]`, so the answer cannot be read
  off the Setup selection or the level.
- `Fixed` runs 10 rounds at the chosen configuration and solves at round 10.
- `Endless` and `Infinite` escalate grid size, upper count, and preview time on every **cleared**
  round per §4.2; a miss never escalates.
- `Endless` ends at 0 hearts; `Infinite` has no hearts, drops one level per miss (floor 1), never
  reaches `Solved`/`GameOver`, and ends only via **End run**, which stores the score.
- A wrong count enters `Failed`: the correct count appears in the answer display, the correct
  targets are revealed, an error tone plays, and the board is frozen for 1500 ms before a **new**
  layout is shown. A replayed revealed layout is never used.
- A `Fixed`/`Endless` miss retries the same level; an `Infinite` miss retries the lowered level.
  Both use a new target set and count.
- The preview shows all targets for the configured duration, then hides them; the grid is never
  tappable.
- The 4×3 keypad edits a two-digit answer, `⌫` deletes, and `OK` submits; the keypad is enabled only
  during `Answering` and `OK` is disabled while the input is empty.
- Key presses play a short built-in tone on the media stream, correct answers play the acknowledgement
  tone, and failures play the error tone; input during preview/finished phases is silent and not
  dispatched.
- High score stores `gameReferenceId = "CellCount"`, `score = clearedLevels`, duration, and a
  mode-aware `maxTargets=` difficulty string.
- Cell Count unit tests pass with the stale Simon test excluded; `assembleDebug` succeeds.
