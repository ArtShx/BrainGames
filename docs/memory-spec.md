# Memory — Game Specification

Status: Implemented (Fixed, Endless, and Infinite modes)
Branch: `3-perilous-path`
Package: `com.example.braingames.games.memory`

---

## 1. Objective

The player is shown a square grid in which a number of **target cells** are highlighted.
After a **preview**, the highlights disappear and the player must tap every cell that was
highlighted. Tapping a non-target is a **miss** and costs a heart (in modes that use hearts).
Completing all targets clears the round and starts the next one with a new layout.

There is no timer pressure: the elapsed clock is displayed but never enforced. The challenge is
purely recall.

### 1.1 Game modes

Three selectable modes share the same core loop (preview, tap targets, miss handling, rendering).
Only configuration, progression, and the fail condition differ.

| Mode | Selection | Difficulty | End condition |
|------|-----------|------------|---------------|
| `Fixed` (default) | Player picks grid size and target count once | Constant for all 10 rounds | Clears round 10 → `Solved`, or 0 hearts → `GameOver` |
| `Endless` | Player picks a **starting** grid size and target count | Escalates on every cleared round (see §4.2) | Only 0 hearts → `GameOver`; no round cap and no `Solved` |
| `Infinite` | Player picks a **starting** grid size and target count | Escalates on every cleared round and **drops one level on a miss** (see §4.2) | Never ends on its own; only the player's **End run** action ends it |

- `Fixed` preserves the original 10-round length and 3-heart resource, but now keeps the
  chosen grid size and target count constant for all 10 rounds instead of using the old
  internal 4→5→6 schedule.
- `Endless` is the "survive as long as you can" variant: 3 hearts, difficulty rises only when
  a round is cleared, and the score is the number of rounds cleared.
- `Infinite` has no hearts: a miss is never fatal, it lowers the difficulty by one level
  (floor: the starting configuration) and regenerates the round. The score is the number of
  rounds cleared, and the run is saved only when the player presses **End run**.

The `Difficulty` selected on the Home screen (`Easy`/`Medium`/`Hard`) remains **ignored** by
Memory; scoring uses its own mode-aware string (§10).

---

## 2. Requirement Interpretation and Assumptions

The request describes "highlights a couple of cells on a grid and the user needs to remember
which cells were highlighted."

**Interpretation used in this game:** the game picks a random set of target cells, reveals
them for a fixed window, then asks the player to reproduce that exact set by tapping. Order
does not matter; only the set of tapped cells is compared against the target set.

Assumptions (all reflected in the implementation):

| # | Assumption | Actual behavior |
|---|------------|-----------------|
| A1 | Grid is square | `side x side`, side 4..8 |
| A2 | Targets are chosen uniformly at random | All cells shuffled with an injectable `Random`, first `count` taken |
| A3 | Target order is irrelevant | Targets and taps are `Set<BoardCoordinate>` |
| A4 | The preview is shown for every round, including a replayed round | 2000 ms in `Fixed`; 2000 → 800 ms in `Endless`/`Infinite` |
| A5 | A miss in `Fixed`/`Endless` replays the **same** round and targets | Preview re-shown, no regeneration |
| A6 | A miss in `Infinite` regenerates the round one level lower | New targets at `max(1, round - 1)` |
| A7 | Hearts are shared across the whole run, not per round | 3 total, no healing (`Fixed`/`Endless`) |
| A8 | There is no undo | Tapped targets cannot be un-tapped |
| A9 | `Fixed` is 10 rounds long | `engine.maxRound = 10`; round 10 clear → `Solved` |
| A10 | `Endless` and `Infinite` are unbounded | No round cap and no `Solved` |
| A11 | Input is tap-only, no drag | One `onCellTap` per press |
| A12 | There is a Setup screen | `MemoryViewModel` starts in Setup; Start begins the run |
| A13 | Targets are capped at 25% of the board | `maxTargetsFor(side)` |
| A14 | The selected mode and starting configuration are retained by `reset()` | Shown as the Setup defaults after a run |

---

## 3. Game Flow / State Machine

`MemoryPhase` (in `MemoryEngine.kt`):

| Phase | Taps | Targets visible | Timer |
|-------|------|-----------------|-------|
| `Setup` | config only | — | stopped |
| `Preview` | ignored | yes (all highlighted) | running |
| `Playing` | enabled | no; already-tapped targets stay marked | running |
| `Failed` | ignored | yes (the correct targets are revealed) | running |
| `GameOver` | ignored | no; the board is **not** revealed | stopped |
| `Solved` | ignored | no; the tapped set equals all targets | stopped |
| `RunEnded` | ignored | no | stopped |

```
Setup ─Start─► Preview ─onPreviewFinished─► Playing
                                             │
   ┌─────────────────────────────────────────┤
   │                                         │
   │ tap a target, not all found ────────────┤ Playing
   │                                         │
   │ tap all, Fixed round < 10 ──► round+1 ──┴─► Preview (same config)
   │ tap all, Fixed round = 10 ──────────────► Solved ──► result screen
   │ tap all, Endless/Infinite ──► round+1 ──┴─► Preview (escalated config)
   │ miss, Fixed/Endless, hearts > 1 ──► hearts-1 ──► Failed ─(1.5s)─► Preview (SAME targets)
   │ miss, Fixed/Endless, hearts = 0 ──────────────► GameOver ──► result screen
   │ miss, Infinite ──► round = max(1, round-1) ───► Failed ─(1.5s)─► Preview (NEW targets)
   │
   └─ Infinite, End run (header) ──► RunEnded ──► result screen
```

Notes:

- `Preview` and `Playing` are the only interactive phases. Taps in any other phase return the
  snapshot with `earlyReturn = true` and change nothing. This also means taps after `Solved`
  can no longer replace the result.
- A cleared round goes straight to the next `Preview` (no level-clear pause).
- A miss enters `Failed` first: the correct targets are revealed for `engine.failureMillis`
  (1500 ms) and a failure sound plays. Only then does the replay/new preview begin, so the
  restart is never instant.
- A `Fixed`/`Endless` miss clears the partial tap set and re-shows the **same** targets, so the
  player gets another preview of the same layout.
- An `Infinite` miss lowers the round (floor 1); its new layout is generated after the failure
  pause.
- `reset()` and the result screen's `RESTART` both return to `Setup`; the stored mode/starting
  config is kept as the default selection. `MENU` returns to the Home screen.

Transitions are driven by explicit controller calls:

- `startGame(mode, side, targets)` → `Preview` of level 1
- `onPreviewFinished(current)` → `Playing`
- `onCellTap(current, row, col)` → mark, miss (`Failed`), advance, solve, or end the run
- `onFailureFinished(current)` → `Preview`: same targets in `Fixed`/`Endless`, a new layout at
  the lowered level in `Infinite`
- `reset()` → `Setup`

Timing phases are scheduled by the UI with a `LaunchedEffect` + `delay(...)`; the controller
stays coroutine-free and unit-testable.

---

## 4. Configuration (Setup)

Setup is shown inside `MemoryRoundBoard` when `phase == Setup`.

- **Mode** (`MemoryMode`): `Fixed`, `Endless`, or `Infinite` (default `Fixed`).
- **Grid size** (`side`): one of `4, 5, 6, 7, 8`. In `Endless`/`Infinite` this is the
  **starting** size; the game may grow it up to 8.
- **Target count**: `1 .. maxTargetsFor(side)`. In `Endless`/`Infinite` this is the
  **starting** count.
- Defaults: `Fixed`, `4`, `2` (the same opening as the legacy game).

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

- When `side` changes, the current target count is clamped to the new maximum.
- `startGame` requires `side in 4..8` and `targets in 1..maxTargetsFor(side)`.
- The selected mode and starting values are retained by `reset()` and shown as defaults the
  next time Setup is displayed.

### 4.2 Escalation schedule (`Endless` / `Infinite`)

Level `r` is 1-based and counts levels **started**. A miss in `Endless` does not advance it; a
miss in `Infinite` lowers it.

| Value | Formula | Role |
|-------|---------|------|
| `side(r)` | `min(startSide + (r - 1) / 3, 8)` | +1 grid step every 3 levels, capped at 8 |
| `targets(r)` | `min(maxTargetsFor(side(r)), startTargets + (r - 1))` | +1 target per level, clamped by the 25% cap |
| `previewMillis(r)` | `max(800, 2000 - 150 * (r - 1))` | shrinking memory window, floor 800 ms |

- All divisions are integer (floor) divisions; `r` is clamped to at least 1.
- Level 1 reproduces the Setup selection exactly.
- Every value is non-decreasing in `r`; only `Infinite` moves `r` backwards.
- `side` reaches 8 by level 13 (sooner when starting at 8); `targets` reaches the 25% cap at
  level 15 when starting from 4×4/2 (sooner for larger starting configurations); the preview
  reaches its 800 ms floor at level 9. After that the run
  plateaus at maximum difficulty until the player loses (`Endless`) or ends the run
  (`Infinite`). See §14.
- In `Infinite`, a miss sets `r = max(1, r - 1)` and generates a new layout at that lower
  level. The table's values follow from the lowered `r`.
- `Fixed` uses `side(r) = startSide`, `targets(r) = startTargets`, and
  `previewMillis = 2000` for all 10 rounds.

---

## 5. Round Generation

`MemoryEngine.generateTargets(side, targetCount, random): Set<BoardCoordinate>`

1. Validate `side >= 2` and `targetCount in 1..maxTargetsFor(side)`.
2. Build the full cell pool.
3. `pool.shuffled(random).take(targetCount).toSet()`.

Guarantees:

- `targets.size == targetCount` (a shuffled list of distinct cells, `take` before `toSet`).
- Every target is in bounds.
- Targets are a `Set`; order carries no meaning.

Notes:

- Randomness is injectable (`Random` parameter, default `Random.Default`), so tests can seed
  layouts with `Random(seed)`.
- Generation has no solvability or spacing constraint; there are no bombs or paths.
- Because `targetCount` is capped at `maxTargetsFor(side)`, a round is never all-cells.
- Consecutive rounds may generate the same set (not excluded).

---

## 6. Board Rendering Contract

`createRoundBoard(side, targets, revealed, tapped)` maps controller state onto the shared
`BoardState`/`CellState` contract. Only two display tokens are used: `"●"` and `""`.

| Cell role | `value` | `isHighlighted` |
|-----------|---------|-----------------|
| Empty | `""` | false |
| Preview target | `"●"` | true |
| Already-tapped target (playing) | `"●"` | false |
| Everything else | `""` | false |

Mapping order:

```kotlin
value = when {
    coord in tapped -> "●"
    revealed && isTarget -> "●"
    else -> ""
}
isHighlighted = revealed && isTarget
```

Phase-by-phase rendering:

| Phase | Targets | Tapped cells | Notes |
|-------|---------|--------------|-------|
| `Setup` | — | — | Setup UI is shown instead of a board |
| `Preview` | visible (`●`, highlighted) | none | The preview always starts with an empty tap set |
| `Playing` | hidden unless tapped | visible (`●`) | Tapped targets stay marked for the rest of the round |
| `Failed` | visible (`●`, highlighted) | none | The correct answer is revealed during the failure pause |
| `Solved` | hidden in principle | visible | The tapped set equals the full target set, so all targets show |
| `GameOver` | hidden | whatever was tapped before the fatal miss | The board is not revealed |

`MemoryRoundBoard` colors a cell as active when `cell.isHighlighted || cell.value == "●"`.
`MemoryBoardMapper` (legacy `●`/`○` mapper) is still used only by the generic fallback board,
not by Memory.

`MemoryEngine.meta` declares `boardRows = 4, boardCols = 4`; the actual dimensions come from
the active `side`.

---

## 7. Controller Rules

`MemoryGameController(engine: MemoryEngine, random: Random = Random.Default) : GameController`

### 7.1 State

```kotlin
private var phase: MemoryPhase = Setup
private var round: Int = 0            // 1-based during play; 0 in Setup
private var hearts: Int = 3
private var targets: Set<BoardCoordinate>
private val tapped: MutableSet<BoardCoordinate>
private var currentSide: Int = 4
private var clearedLevels: Int = 0
override var gameOver: Boolean = false
private var config: Config?           // retained after reset
private var statusText: String = ""
var startTime: Long

data class Config(val mode: MemoryMode = Fixed, val side: Int, val targets: Int)
```

The active round's `side`/target count are always derived from the current `round` through
`engine.sideFor` / `engine.targetsFor` (or read from the generated `targets`), never assumed
equal to `config`.

### 7.2 Public API

```kotlin
fun initialBoard(): BoardState                                  // empty 4x4 for Setup
override fun reset(): GameSnapshot                              // any -> Setup (keeps config)
fun startGame(mode, side, targets): GameSnapshot                // Setup -> Preview (level 1)
fun onPreviewFinished(current): GameSnapshot                    // Preview -> Playing
fun onFailureFinished(current): GameSnapshot                    // Failed -> Preview
override fun onCellTap(current, row, col): GameSnapshot

override fun getElapsedTime(): Long
override fun getHighScore(): HighScore

fun getPhase(): MemoryPhase
fun getRound(): Int
fun getHearts(): Int
fun getClearedLevels(): Int
fun isPreviewActive(): Boolean
fun getStatusText(): String
fun getConfig(): Config?
fun getMode(): MemoryMode
fun isEndless(): Boolean
fun isInfinite(): Boolean
fun getCurrentSide(): Int
fun getCurrentTargets(): Int
fun getTargets(): Set<BoardCoordinate>
fun getPreviewMillis(): Long            // current level's preview duration (§4.2)
fun getFailureMillis(): Long            // 1500 ms failure reveal (engine.failureMillis)
fun getMaxRound(): Int?                 // 10 in Fixed; null in Endless/Infinite
```

### 7.3 `onCellTap` order of checks

1. If `phase != Playing`: return `current.copy(earlyReturn = true)` (no penalty).
2. If `(row, col)` is outside the active board: return
   `InvalidMove("Invalid cell")` with `earlyReturn = true` (no penalty).
3. If the cell is **not** a target: a miss (see §7.4).
4. Otherwise, add the cell to `tapped` and increment `moveCount`:
   - If not all targets are tapped: return the updated board with `InProgress`.
   - If all targets are tapped:
     - `clearedLevels = max(clearedLevels, round)`.
     - `Fixed` and `round >= 10`: phase `Solved`, return
       `GameResult.Solved(moveCount, elapsedTimeMillis)` with the completed board visible.
     - Otherwise: `round += 1` and start the next `Preview` (same config in `Fixed`,
       escalated values in `Endless`/`Infinite`), carrying `moveCount` forward.
5. Re-tapping an already-tapped target is accepted, increments `moveCount`, and does not cost
   a heart or advance the round (unless it happens to complete the set).

### 7.4 Miss handling

Every miss first enters `Failed`. The correct targets are revealed and the board is frozen
for `engine.failureMillis` (1500 ms); the UI plays the failure sound and then calls
`onFailureFinished`.

`Fixed` / `Endless`:

- `hearts -= 1`.
- If `hearts <= 0`: `gameOver = true`, phase `GameOver`,
  `statusText = "Game over. You ran out of hearts."`; return
  `InvalidMove("Game over")` with `isMistake = true` and `moveCount + 1`. The board is not
  revealed and there is no failure pause (the run is over).
- Otherwise: `tapped.clear()`, phase `Failed`, `statusText = "Missed! Lives left: $hearts.
  Retrying level $round..."`, and reveal the **same** targets. `moveCount` is not incremented.
  After the pause, `onFailureFinished` returns to `Preview` with the **same** targets/round.

`Infinite`:

- `round = max(1, round - 1)`.
- `tapped.clear()`, phase `Failed`, `statusText = "Missed! Difficulty fell to level $round."`.
- The old targets are revealed during the pause. After the pause, `onFailureFinished`
  generates a **new** layout at the lowered level and enters `Preview`.
- No heart is lost, `gameOver` stays false, and `moveCount` is unchanged.

### 7.5 `onPreviewFinished`

- If `phase != Preview`, return `current` unchanged.
- Set `phase = Playing`.
- Return the board with `revealed = false`, keeping the current `tapped` set (empty at the
  start of a round), and `gameResult = InProgress`.

### 7.6 `onFailureFinished`

- If `phase != Failed`, return `current` unchanged.
- `Fixed` / `Endless`: clear taps, phase `Preview`, keep the same `currentSide` and `targets`,
  `statusText = "Memorize the cells..."`; return the revealed board with `isMistake = false`.
- `Infinite`: call `startPreview(level = round, moveCount = current.moveCount)`, which
  generates new targets at the lowered round.
- Hearts, round, and `moveCount` are otherwise unchanged.
- **Snapshot must change:** the returned `GameSnapshot` must differ from the `Failed` one.
  `MemoryViewModel` stores it in a `MutableStateFlow`, which drops structurally equal values;
  an identical snapshot would leave the UI stuck on the failed board. Clearing `isMistake`
  guarantees the emission in `Fixed`/`Endless` (the new targets do it in `Infinite`).

### 7.7 `startPreview(level, moveCount)`

- Compute `currentSide = engine.sideFor(mode, config.side, level)` and the target count with
  `engine.targetsFor(...)`.
- Generate a new target set with `engine.generateTargets(currentSide, count, random)`.
- Clear taps, set `phase = Preview`, `statusText = "Memorize the cells..."`.
- Return the revealed board with the supplied `moveCount`.

### 7.8 `reset`

- Phase `Setup`, `round = 0`, hearts restored to 3, targets/taps cleared, `clearedLevels = 0`,
  `gameOver = false`, timer restarted, `currentSide` restored from the retained config.
- The previous `Config` (mode, side, targets) is kept for Setup defaults.
- Does not start a run; the player must press Start.

---

## 8. Hearts, Rounds, Completion

- `engine.initialHearts = 3` for `Fixed` and `Endless`; no healing and no extra hearts.
- `Infinite` has no hearts. The internal heart counter is unused (the UI shows **End run**
  instead); a miss is never fatal.
- `engine.maxRound = 10` applies to `Fixed` only. `Endless` and `Infinite` have no cap.
- A heart is lost only for tapping a non-target during `Playing`.
- At 0 hearts → `GameOver` in `Fixed` and `Endless`; the board is not revealed.
- `Fixed`: clearing round 10 → `Solved`.
- `Endless`: the run ends only at 0 hearts; the score (rounds cleared) is unbounded.
- `Infinite`: the run never reaches `Solved` or `GameOver`; it ends only via **End run**.
- Round display: `Fixed` → `Round n/10`; `Endless` / `Infinite` → `Level n`.
- Lives display: `Lives k` in `Fixed` and `Endless`. `Infinite` shows an **End run** button in
  that slot instead.
- Status strings:
  - `"Memorize the cells..."` (preview)
  - `"Tap every cell that was highlighted."` (playing)
  - `"Missed! Lives left: $hearts. Retrying level $round..."` (Fixed/Endless Failed)
  - `"Missed! Difficulty fell to level $round."` (Infinite Failed)
  - `"Game over. You ran out of hearts."`
  - `"You solved all 10 rounds!"`

---

## 9. Timing

| Event | Duration | Owner |
|-------|----------|-------|
| Target preview | `engine.previewMillisFor(mode, round)`; `Fixed` = 2000 ms, `Endless`/`Infinite` = 2000 → 800 ms | UI `LaunchedEffect(phase, round)` |
| Inter-round pause | none | — |
| Failure reveal pause | `engine.failureMillis = 1500 ms` (targets revealed) | UI `LaunchedEffect(phase, round)` |
| Timer tick | 1 s | `BaseGameViewModel` |

Timer lifecycle:

- `startGame` → `resetTimer(); startTimer()`.
- `GameOver` / `Solved` → `pauseTimer()`.
- `End run` (`Infinite`) → `onGameFinished()` then `controller.endRun()` (score captured, run
  enters terminal `RunEnded`) then `pauseTimer()`.
- `reset` / `RESTART` → `resetTimer()` (no timer running in Setup).

The same effect drives both pauses: on `Preview` it delays `getPreviewMillis()` then calls
`onPreviewFinished()`; on `Failed` it plays the failure sound, delays `getFailureMillis()`,
then calls `onFailureFinished()`. A miss moves `Playing → Failed → Preview` (the round is
unchanged in `Fixed`/`Endless` and already lowered in `Infinite`), so the effect re-triggers
at each step.

---

## 10. Scoring

`getHighScore()` returns:

```kotlin
HighScore(
    score = clearedLevels,                          // rounds completed
    timestamp = System.currentTimeMillis(),
    gameReferenceId = GameType.Memory.toString(),   // "Memory"
    duration = getElapsedTime(),                    // wall clock ms since Start
    difficulty = config?.let {
        when (mode) {
            Fixed ->    "fixed ${side}x${side} targets=${targets}"
            Endless ->  "endless start ${side}x${side} targets=${targets}"
            Infinite -> "infinite start ${side}x${side} targets=${targets}"
        }
    } ?: "Default"
)
```

- `score` is the number of rounds cleared. It is monotonic even when an `Infinite` miss lowers
  the level, because the controller tracks `clearedLevels` separately from `round`.
- `duration` is wall-clock milliseconds since `startGame` (reset on every Start).
- The difficulty string records the **starting** configuration only; it does not encode how
  far the run got.
- Scores are inserted by `BaseGameViewModel.onGameFinished()`; `Infinite` calls it from
  `endInfiniteRun()` before entering `RunEnded`. `Fixed`/`Endless` use the generic
  game-over/solved flow.
- In `BrainGamesApp.GameScreen`, `onGameFinished()` is still called from the composition body
  whenever `isGameFinished()` is true, so a finished run can be inserted more than once. See
  §14.

---

## 11. UI / UX Specification

### 11.1 Setup

- Title: "Memory".
- Rules text: "Memorize the highlighted cells, then tap them all after the preview."
- **Mode row:** three buttons, `Fixed` (default), `Endless`, `Infinite`, with descriptions:
  - `Fixed`: "10 rounds at a fixed difficulty."
  - `Endless`: "Difficulty rises every round. Survive as long as you can."
  - `Infinite`: "No hearts. Clearing a round raises the difficulty; a miss lowers it by one."
- **Grid size row:** buttons `4`..`8`. Label "Grid size" (`Fixed`) or "Starting grid size"
  (`Endless` / `Infinite`).
- **Targets row:** `-` / value / `+` stepper in `1..maxTargetsFor(side)`. Label "Targets" or
  "Starting targets".
- **Start** button.
- Test tags: `mode_fixed`, `mode_endless`, `mode_infinite`, `grid_size_4`..`grid_size_8`,
  `target_count`, `start_button`.

### 11.2 Play screen

- Header row: `Round n/10` (`Fixed`) or `Level n` (`Endless` / `Infinite`) on the left; on the
  right, `Lives k` (`Fixed` / `Endless`) or an **End run** text button (`Infinite`).
- Below it, a dim `Elapsed time: <seconds>` line, then the phase label (`Preview...`,
  `Your turn`, `Missed!`, `Game over`, or `Solved!`), then the status text when non-blank.
- The board fills the available width. Rows and cells are equally weighted, cells are square
  (`aspectRatio(1f)`) with `6.dp` gaps, so 4×4 through 8×8 all fit without overflow.
- Cells are Material cards (`RoundedCornerShape(8.dp)`): active (preview target or already
  tapped) uses `colorScheme.primary`, inactive uses `colorScheme.surfaceVariant`. No glyphs
  are drawn; state is conveyed by color.
- Taps are dispatched only while `phase == Playing`. Preview, failed, game-over, and solved
  boards are not tappable.
- Cell test tags: `cell_${row}_${col}`.

### 11.3 Preview

- All targets are highlighted simultaneously.
- The label reads `Preview...`.
- After `controller.getPreviewMillis()`, the UI calls `onPreviewFinished` and hides the
  highlights.
- In `Fixed`/`Endless`, a miss re-shows the same highlighted set; in `Infinite`, the new
  (lower-level) layout is shown.

### 11.4 Failed / Solved / Game over / End run

- `Failed`: the correct targets are revealed, the label reads `Missed!`, taps are disabled,
  and the failure sound plays. After `getFailureMillis()` (1500 ms) the UI calls
  `onFailureFinished()`: `Fixed`/`Endless` re-preview the same targets; `Infinite` shows a
  new layout at the lowered level.
- `Solved` / `GameOver` / `RunEnded`: the board is replaced by the shared result screen
  (`ui/GameResultScreen.kt`, the same one used by Math), titled `Solved!`, `Game over`, or
  `Run ended` respectively. It shows the run's **Score** (rounds cleared) and **Time**
  (elapsed clock), followed by two actions:
  - `RESTART` (`restart_button`) → `onReset()` → Setup; the stored config is preselected.
  - `MENU` (`menu_button`) → return to the Home screen.
- Result test tags: `result_score`, `result_time`, `restart_button`, `menu_button`.
- `Infinite` **End run**: saves the score, enters `RunEnded` (the result screen), and stops the
  timer. Test tag `end_run_button`.
- The generic `Solved!` banner and `Play Again` button are suppressed for Memory; the shared
  `onGameFinished()` call still persists `GameOver`/`Solved` scores.

### 11.5 Sound and other UI

- Every cell tap during `Playing` plays a short built-in tone via `ToneGenerator` on the music
  stream: `TONE_PROP_BEEP` for 60 ms. No bundled asset is needed.
- Entering `Failed` (and `GameOver`) plays a distinct built-in tone: `TONE_PROP_NACK` for
  250 ms.
- `ToneGenerator` is used instead of `AudioManager.playSoundEffect(...)` because the system
  keypress effect is gated by the phone's Touch sounds setting and the system volume, which are
  commonly off on physical devices. The generator follows the media volume and still plays
  when touch sounds are disabled.
- If a device cannot create the generator, or `startTone` returns false (tone unsupported),
  the board falls back to the system keypress effects
  (`FX_KEYPRESS_STANDARD` / `FX_KEYPRESS_INVALID`).
- Setup, preview, and solved states do not play tap sounds. There is no level-clear cue.
- Cleared rounds advance immediately; only failures have a pause (the 1500 ms `Failed` phase).

---

## 12. Files and Integration

| File | Role |
|------|------|
| `games/memory/MemoryEngine.kt` | `MemoryMode`, `MemoryPhase`, caps, escalation helpers (`sideFor`, `targetsFor`, `previewMillisFor`), seeded target generation, board mapping. |
| `games/memory/MemoryGameController.kt` | Runtime state, Setup/Preview/Playing transitions, miss handling, mode progression, high score. |
| `games/memory/MemoryBoardMapper.kt` | Legacy `●`/`○` mapper used only by the generic fallback board. |
| `games/memory/MemoryRoundBoard.kt` | Setup UI, mode-aware header, preview effect, weighted card grid. |
| `ui/games/memory/MemoryViewModel.kt` | Wires the engine/controller, starts in Setup, exposes mode/phase/config getters, drives the timer, implements `endInfiniteRun()`. |
| `ui/BaseGameViewModel.kt` | Shared snapshot flow, timer, score insertion. |
| `ui/GameResultScreen.kt` | Shared end-of-run summary (score, time, `RESTART`/`MENU`). |
| `ui/BrainGamesApp.kt` | Creates `MemoryViewModel`; passes score/time/restart/menu to the board; suppresses the generic Play Again/Solved flow. |
| `games/factory/GameFactory.kt` | `GameType.Memory -> MemoryEngine()`. |
| `games/factory/ControllerFactory.kt` | `GameType.Memory -> MemoryGameController(...)`. |
| `app/src/test/.../games/MemoryEngineTest.kt` | Engine schedule, caps, generation, and rendering tests. |
| `app/src/test/.../games/memory/MemoryGameControllerTest.kt` | Fixed/Endless/Infinite controller behavior. |

---

## 13. Test Plan

### 13.1 Engine tests (`MemoryEngineTest`)

1. `Fixed` keeps the chosen side/targets and a 2000 ms preview at any level.
2. `Endless` escalation: side steps at levels 4/7/13, target count follows the 25% cap, and
   preview shrinks 2000 → 1850 → 800 ms.
3. `maxTargetsFor` boundaries: 4→4, 5→6, 6→9, 7→12, 8→16.
4. `generateTargets` returns exactly the requested number of distinct in-bounds cells for
   50 seeds per size.
5. `generateTargets` rejects a count of 0 and a count above the cap.
6. `createRoundBoard` encodes preview (`●` + highlighted), hidden targets, and tapped cells.
7. Board dimensions match `side`.

### 13.2 Controller tests (`MemoryGameControllerTest`)

1. Initial phase is `Setup`; `initialBoard()` is empty.
2. `startGame` → `Preview`, round 1, 3 hearts, the requested side and target count.
3. `onPreviewFinished` → `Playing` with no highlights.
4. Tapping all targets clears the round, advances, and increments `clearedLevels`/score.
5. A miss in `Fixed` loses a heart, enters `Failed` with `isMistake = true` and the targets
   revealed; `onFailureFinished` then replays the same round and targets.
6. The third miss → `GameOver`, 0 hearts, no failure pause, no further taps accepted.
7. Taps during `Preview` are ignored (`earlyReturn`).
8. Out-of-bounds taps are invalid and cost nothing.
9. Re-tapping a target is accepted and increments `moveCount`.
10. `Fixed` solves after 10 clears; taps after `Solved` do not replace the result.
11. `Fixed` keeps the chosen configuration across rounds and reports `getMaxRound() == 10`.
12. `Endless` clears keep escalating and never reach `Solved`; `getMaxRound() == null`.
13. `Endless` misses enter `Failed` without escalating and replay the same targets.
14. `Infinite` misses enter `Failed`, lower `round` (floor 1), keep `gameOver == false`,
    preserve the score, and `onFailureFinished` generates a new layout at the lowered level.
15. High-score fields: game id `"Memory"`, `score = clearedLevels`, and the three mode-aware
    difficulty strings.
16. `reset()` returns to `Setup` and keeps the mode/starting config.
17. `onFailureFinished` is a no-op outside `Failed`, and `getFailureMillis() == 1500`.

### 13.3 UI (optional instrumentation)

- Setup → choose mode/side/targets → Start → preview → tap all targets → next round.
- Endless: clear several rounds and confirm the board grows and the preview shrinks.
- Infinite: miss and confirm the failure pause reveals the targets, the level decreases, and
  the run continues; **End run** shows the result screen and stores the score.
- A miss plays the error sound and holds the `Missed!` state for ~1.5 s before the replay
  preview begins.

### 13.4 Running

```
export JAVA_HOME="<Android Studio JBR path>"   # required on this machine
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest --tests "com.example.braingames.games.MemoryEngineTest" \
  --tests "com.example.braingames.games.memory.MemoryGameControllerTest"
```

The pre-existing `SimonSaysGameControllerTest` still does not compile (its constructor calls
are stale) and blocks the whole unit-test source set. Run the Memory tests with a temporary
init-script exclusion rather than editing or moving that unrelated file.

---

## 14. Open Questions / Known Issues

1. **Duplicate high-score inserts.** `GameScreen` calls `onGameFinished()` from the composition
   body while a run is finished, so recomposition can insert the same result multiple times.
   It should be a one-shot effect or guarded by a flag.
2. **Difficulty selection is ignored.** The Home-screen `Difficulty` does not influence Memory
   or its high-score rows; all runs are differentiated by the mode-aware string instead.
3. **No reveal on game over.** The player never sees the missed targets. Should the final
   board reveal all targets (as Perilous Path reveals bombs on failure)?
4. **`moveCount` inconsistency.** Correct taps and the fatal miss increment it, but a
   non-fatal miss does not. Should every miss count as a move?
5. **Re-tap is accepted.** Tapping an already-found target increments moves; there is no
   "already tapped" guard.
6. **Plateau.** Once `side = 8`, targets hit the 25% cap, and the preview reaches 800 ms
   (around level 13–15), difficulty stops rising. Should an unbounded lever be added (shorter
   preview floor, larger boards, or targets beyond 25%)?
7. **Score comparability across modes.** Scores are rounds cleared in all modes, but `Fixed`
   is a bounded 10-round run while `Endless`/`Infinite` are unbounded. The difficulty string
   records the starting config, not the mode's length; consider splitting the leaderboard.
8. **Fixed is now constant-config.** The legacy game ramped size/targets internally; `Fixed`
   now keeps the Setup values for all 10 rounds. This is intentional for Perilous-Path parity
   but changes the old default experience (4×4 / 2 targets for all 10 rounds unless changed).
9. **Success and failure have distinct tones**, but there is still no level-clear cue. Taps use
   `TONE_PROP_BEEP`; entering `Failed` adds `TONE_PROP_NACK`. Should a completion sound be
   added?
10. **Visual style divergence.** Memory still uses Material cards rather than the shared
    gap-border navy board style; the weighted layout now scales to 8×8, but the palette
    remains Material.
11. **Endless/Infinite saturation and preview floor** are shared with Perilous Path and subject
    to the same balancing questions.

---

## 15. Definition of Done

- Setup allows choosing `Fixed`, `Endless`, or `Infinite`, plus a starting grid size 4..8 and
  target count within the 25% cap.
- `Fixed` runs 10 rounds at the chosen configuration and solves at round 10.
- `Endless` and `Infinite` escalate grid size, target count, and preview time on every
  **cleared** round per §4.2; a miss never escalates.
- `Endless` ends at 0 hearts; `Infinite` has no hearts, drops one level per miss (floor 1),
  never reaches `Solved`/`GameOver`, and ends only via **End run**, which stores the score.
- A miss enters `Failed`: the correct targets are revealed, an error sound plays, and the board
  is frozen for 1500 ms before the replay/new preview begins.
- A `Fixed`/`Endless` miss replays the same round/targets; an `Infinite` miss regenerates at
  the lowered level after the pause.
- The preview shows all targets for the configured duration, then hides them.
- Cell taps during `Playing` play a short built-in tone on the media stream; taps in
  preview/finished phases are silent and not dispatched.
- High score stores `gameReferenceId = "Memory"`, `score = clearedLevels`, duration, and a
  mode-aware difficulty string.
- Memory unit tests (25) pass with the stale Simon test excluded; `assembleDebug` succeeds.
