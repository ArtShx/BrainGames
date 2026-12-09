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

### 1.1 Game modes

The game offers three selectable modes. All other rules in this spec (preview, input,
end-check, reveal phases, rendering) are identical in all three.

| Mode | Selection | Difficulty | End condition |
|------|-----------|------------|---------------|
| `Fixed` (default) | Player picks `side` and `bombCount` once | Constant for all levels | Clears level 10 → `Solved`, or 0 lives → `GameOver` |
| `Endless` | Player picks a **starting** `side` and `bombCount` | Escalates on every cleared level (see §4.2) | Only 0 lives → `GameOver`; no level cap and no `Solved` |
| `Infinite` | Player picks a **starting** `side` and `bombCount` | Escalates on every cleared level and **drops one level when a bomb is crossed** (see §4.2) | Never ends on its own; only the player's **End run** action ends it |

`Endless` is the "survive as long as you can" variant: the run continues until the player loses
all hearts, and the score is the number of levels survived. A failed end-check regenerates the
current level at the **same** difficulty; escalation happens only when a level is cleared.

`Infinite` is the no-lives variant: bombs never end the run. A bomb crossing regenerates a fresh
level one difficulty level lower (floor: the starting configuration), so the player can keep
playing indefinitely. The score is still the number of levels cleared, and the run is saved only
when the player presses **End run**.

---

## 2. Requirement Interpretation and Assumptions

The request describes two things that could conflict:

- "retrace a specific path ... from memory"
- "pick 2 random non-bomb cells highlighted" and "retrace a path without passing through a bomb"

**Interpretation used in this spec:** the player is not reproducing a pre-drawn solution path.
The game generates two endpoint cells and a bomb layout, and the player draws *any* valid
orthogonal path between them that avoids all bombs, starting from either endpoint. "From memory"
refers to remembering bomb locations from the preview.

The next request added `Endless`: instead of a fixed 10-level run, difficulty rises every cleared
level until all lives are gone. A later request added `Infinite`: no lives, the run never ends on
its own, and crossing a bomb lowers the difficulty by one level. All three modes share the same
core game; only configuration and progression differ (§1.1, §4.2).

Assumptions (all easy to change):

| # | Assumption | Default |
|---|------------|---------|
| A1 | Movement is 4-directional (up/down/left/right), no diagonals | Required |
| A2 | The two endpoints are chosen randomly by the game from non-bomb cells, biased apart by a Mahalanobis separation target that scales with difficulty (§4.4) | Required |
| A3 | Endpoints are **hidden during preview** and revealed only when play begins | Hidden in preview |
| A4 | In `Fixed` mode the user selects grid size and bomb count once; the game then runs 10 levels with that configuration | 10 rounds |
| A5 | Bomb cells are only checked when the path connects the two endpoints. A crossing path costs a life and generates a **fresh** level (new bombs/endpoints); the old layout is never reused or re-previewed | End-check + regenerate |
| A6 | Lives are shared across the whole session | 3 lives |
| A7 | There is **no undo**. Tapping the endpoint the path started from clears the drawn path and lets the player redraw it; there is no life cost | Origin-tap reset |
| A8 | A path may not revisit a cell | No revisits |
| A9 | Bomb count is capped at 25% of the grid so layouts stay solvable and fair | `floor(side*side*0.25)` |
| A10 | The two endpoints may never be orthogonally adjacent; Manhattan distance must be >= 2 | Enforced |
| A11 | Every generated level is guaranteed solvable (a bomb-free path exists) | Enforced by BFS |
| A12 | The endpoints are interchangeable: the player may begin at either one and finish on the other | Either direction |
| A13 | Three selectable modes, `Fixed`, `Endless`, and `Infinite`; `Fixed` preserves the existing behavior | All implemented |
| A14 | In `Endless` and `Infinite` the Setup choice is only the **starting** configuration; side, bombs, required path length and preview time escalate per cleared level | Escalation on clear only |
| A15 | `Endless` and `Infinite` have no round cap and can never reach `Solved`; `Endless` ends at 0 lives, `Infinite` only via End run | Unlimited |
| A16 | Escalation levers, in order of use: bomb count (clamped by the 25% cap), grid side (max 8), required solution-path length (soft target), and preview time (floor 800 ms) | See §4.2 |
| A17 | Lives stay at 3 in `Endless`; no healing and no extra lives. `Infinite` has no lives at all | 3 shared / none |
| A18 | Endpoint placement prefers pairs whose **Mahalanobis distance** (relative to the uniform board-cell distribution) reaches a difficulty-scaled fraction of the board maximum (§4.4). If no pair can reach it, the farthest available pairs are used | Best-effort |

Open questions to confirm before/while implementing are listed in section 14.

---

## 3. Game Flow / State Machine

```
Setup (mode = Fixed | Endless | Infinite)
  └─ Start ─► Preview (bombs only; S/E hidden)
                 │ onPreviewFinished
                 ▼
              Playing ── tap origin endpoint ──► path cleared (stay Playing) ──┐
                 │                                                           │
                 ├─ connect endpoints, clean ─► LevelClear ─(1s)─┬─ Fixed, round < 10 ─► Preview (same config)
                 │                                               ├─ Fixed, round 10 ───► Solved
                 │                                               ├─ Endless ───────────► Preview (escalated level)
                 │                                               └─ Infinite ──────────► Preview (escalated level)
                 ├─ connect endpoints, crosses bomb, lives left ─► Failed ─(1.5s, bombs
                 │                                                    revealed)─► Preview (NEW level, same difficulty)
                 ├─ connect endpoints, crosses bomb, Infinite ───► Failed ─(1.5s, bombs
                 │                                                    revealed)─► Preview (NEW level, one difficulty lower)
                 └─ connect endpoints, crosses bomb, lives = 0 ──► GameOver ─► result screen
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
  endpoints) is then generated at the same difficulty and receives its normal first preview
  (duration per §4.2, so 2s in `Fixed` and always at least 800ms in `Endless`/`Infinite`). The
  old layout is never reused or re-previewed. In `Infinite`, the bomb also drops the difficulty
  level by one before the new preview.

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
| `RunEnded` | ignored | no | no | stopped |

Transitions are driven by explicit controller calls:

- `startGame(mode, side, bombs)` → `Preview`; `side`/`bombs` are the starting (and, for
  `Fixed`, the only) configuration
- `onPreviewFinished()` → `Playing`
- `onCellTap(r, c)` → starts the path on either endpoint, stays `Playing` while drawing
  (including over bomb cells), moves to `LevelClear` when a clean path connects the two
  endpoints (revealing the bombs for the clear state), moves to `Failed` when a completed path
  crosses a bomb and lives remain (bombs and the failed path revealed), or goes `GameOver` when
  it costs the last life
- `onFailureFinished()` → `Preview` of a **new** level at the **same** difficulty (no
  escalation, round unchanged)
- `onLevelClearFinished()` → in `Fixed`: `Preview` of the next level at the same config, or
  `Solved` after level 10. In `Endless` / `Infinite`: always `Preview` of the next, escalated
  level; never `Solved`. In `Infinite`, a bomb crossing first lowers `round` (see §7.5).

Preview duration is per level (§4.2): `engine.previewMillisFor(mode, level)` returns `2000L`
for every `Fixed` level and the escalating value for `Endless` / `Infinite`. The UI reads
`controller.getPreviewMillis()` for the current level immediately before scheduling.

Preview, Failed, and LevelClear durations are scheduled by the UI with a `LaunchedEffect` +
`delay(...)`, matching the existing Memory/Simon pattern. The controller stays coroutine-free
and unit-testable.

---

## 4. Configuration (Step 1)

Setup UI is shown inside `PerilousPathBoard` when `phase == Setup`.

- **Mode** (`PerilousMode`): `Fixed`, `Endless`, or `Infinite` (default `Fixed`).
- **Grid size** (`side`): one of `4, 5, 6, 7, 8` (square grid `side x side`). In `Endless` and
  `Infinite` this is the **starting** size; the game may grow it up to 8.
- **Bomb count**: `1 .. maxBombsFor(side)`. In `Endless` and `Infinite` this is the **starting**
  count.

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
- The selected mode is retained by `reset()` and shown as the default next time, like the
  grid/bomb selection.

### 4.2 Escalation schedule (`Endless` / `Infinite`)

Level `r` is 1-based and counts levels **started** (a failed check does not advance it). In an
`Endless` or `Infinite` run, level `r` uses:

| Value | Formula | Role |
|-------|---------|------|
| `side(r)` | `min(startSide + (r - 1) / 3, 8)` | +1 grid step every 3 levels, capped at 8 |
| `bombs(r)` | `min(maxBombsFor(side(r)), startBombs + (r - 1))` | +1 bomb per level, clamped by the 25% cap |
| `extra(r)` | `min((r - 1) / 2, 3)` | soft target: shortest solution must have at least `manhattan(start, end) + 1 + extra(r)` cells |
| `sep(r)` | `0.20 + 0.65 * (rating(r) - 1) / 99` | fraction of the maximum Mahalanobis endpoint distance (§4.4); rises with the run's rating |
| `previewMillis(r)` | `max(800, 2000 - 150 * (r - 1))` | shrinking memory window, floor 800 ms |

- All divisions in the table are integer (floor) divisions.
- Level 1 reproduces the Setup selection exactly: `side(1) = startSide`,
  `bombs(1) = startBombs`, `previewMillis(1) = 2000`.
- Every value is non-decreasing in `r`. Between levels, difficulty only goes down for the
  `Infinite` bomb rollback described below.
- `side(r)` reaches its cap of 8 by level 13 at the latest (immediately when starting at 8),
  and `bombs(r)` reaches `maxBombsFor(side(r))` by level 16 at the latest. The required detour
  saturates at level 7 and the preview at level 9. Once every lever saturates the run is at
  maximum difficulty and simply lasts until the player runs out of lives (see §14, open
  question 4).
- In `Infinite`, `r` can move **backwards**: a bomb crossing sets `r = max(1, r - 1)` before the
  next level is generated, so the next level is one step easier. `r` never goes below 1 (the
  starting configuration), and the table's values still follow from that lowered `r`.
- `extra(r)` is a **soft** target: it never overrides the hard invariants of §5.4. It is passed
  to the generator as `minDetour` (§5).
- `Fixed` uses `side(r) = startSide`, `bombs(r) = startBombs`, `minDetour = 0`, and
  `previewMillis = 2000` for all 10 levels.

### 4.3 Level difficulty rating

`PerilousPathEngine` exposes a single 1–100 difficulty rating for a level:

```kotlin
fun difficultyRating(
    mode: PerilousMode,
    startSide: Int,
    startBombs: Int,
    level: Int
): Int
```

It takes the run's Setup values plus the 1-based level number, so a rating can be computed for
any level without generating it. Level 1 is rated with the values the player selected; `level`
values below 1 are treated as 1.

Each lever from §4.2 becomes a factor in `[0, 1]`:

| Factor | Definition | Weight |
|--------|------------|--------|
| Board size | `(side(r) - 4) / (8 - 4)` | 20 |
| Bomb load | `bombs(r) / maxBombsFor(startSide)` | 40 |
| Required detour | `minDetour(r) / 3` | 25 |
| Memory pressure | `(2000 - previewMillis(r)) / (2000 - 800)` | 15 |

`rating(r) = round(20 * size + 40 * bombs + 25 * detour + 15 * memory)`, using integer
rounding with halves rounded up, then clamped to `1..100`. Each factor is clamped to `[0, 1]`
before weighting.

- The weights sum to 100, so a level with every lever saturated rates exactly 100.
- Bomb load is measured against the **starting** board's cap, not the current board's. Bombs
  accumulate every level while the grid only grows every three, so this keeps the rating
  non-decreasing in `r`; normalising by the current cap would make the rating dip on grid-size
  steps.
- In `Fixed` mode the detour and memory factors are always 0 and `side`/`bombs` are constant,
  so the rating is constant for all 10 levels.
- `Endless` and `Infinite` use the same schedule, so they rate the same at the same `r`. An
  `Infinite` bomb rollback lowers `r`, which lowers the rating of the next level.
- Worked examples:
  - `Fixed`, 4x4, 1 bomb → `10` (only the bomb-load term applies)
  - `Fixed`, 8x8, 16 bombs → `60` (board size + full bomb load)
  - `Endless`, start 4x4/1, level 16 → `100` (every lever saturated; `Infinite` identical)
- The rating is a difficulty descriptor for balancing and display. It is **not** the
  leaderboard score, which stays `clearedLevels` (§10).

### 4.4 Endpoint separation (Mahalanobis)

Endpoint placement treats the board's cells as a 2-D uniform distribution and measures how far
apart the two endpoints are in its standard deviations, so the same target means the same
relative separation on every grid size.

- Rows and columns are independent and uniform over `0..side-1`, with per-axis variance
  `σ² = (side² - 1) / 12`. The covariance is therefore `Σ = σ²·I`.
- `D_M(a, b) = sqrt((Δrow² + Δcol²) / σ²)` — Euclidean separation divided by `σ`. Because `Σ` is
  isotropic, this is the Mahalanobis distance of the pair under the board distribution.
- The maximum is the opposite-corner distance `D_Mmax = D_M((0,0),(side-1,side-1))`.
- The difficulty target is the normalized ratio `ρ = sep(r)` (§4.2) of `D_Mmax`. `Fixed` uses
  `rating(r)` constant across its 10 levels, so its target is constant per Setup.

The engine exposes:

```kotlin
fun mahalanobisDistance(side: Int, a: BoardCoordinate, b: BoardCoordinate): Double
fun maxMahalanobisDistance(side: Int): Double
fun minEndpointSeparationFor(
    mode: PerilousMode, startSide: Int, startBombs: Int, level: Int
): Double  // ρ target for that level
```

The target is a **generation preference**, not a hard invariant: it is always subject to the
`manhattanDistance >= 2` floor and the connectivity check (§5.2).

---

## 5. Level Generation

```kotlin
fun generateLevel(
    side: Int,
    bombCount: Int,
    minDetour: Int = 0,
    random: Random = Random.Default,
    minSeparationRatio: Double = 0.0
): PerilousLevel
```

`minDetour` is `0` in `Fixed` mode (any solvable path is acceptable) and `extra(r)` from §4.2 in
`Endless` / `Infinite` mode. It is expressed relative to the candidate's own endpoints, so it can be fixed
before `start`/`end` are chosen. `minSeparationRatio` is `sep(r)` from §4.2/§4.4; the controller
computes it with `minEndpointSeparationFor(...)`. The default `0.0` reproduces the pre-separation
behavior for direct engine use and tests.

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

### 5.2 Acceptance criteria

Hard criteria (mandatory in both modes):

1. **Connectivity:** BFS finds at least one path from `start` to `end` over non-bomb,
   orthogonally adjacent cells. → *There is always a valid solution.*
2. **Separation:** `manhattanDistance(start, end) >= 2`. → *The two endpoints are never adjacent
   (never "1 distance long").*

Soft criterion (only when `minDetour > 0`):

3. **Solution length:** the shortest 4-connected path between the endpoints over non-bomb cells
   contains at least `manhattanDistance(start, end) + 1 + minDetour` cells. → *Endless levels
   force longer detours, so the player must evade more bombs.*

Endpoint separation preference (always applied, §4.4):

4. **Endpoint spread:** `start`/`end` are sampled from pairs whose Mahalanobis distance reaches
   `sep(r) · D_Mmax`. → *Harder levels put S and E further apart, forcing longer, bomb-exposing
   routes.* This is a sampling preference rather than an accept/reject test: if no pair reaches
   the target for the current board, the generator samples from every Manhattan-valid pair, and
   when at least one pair reaches it every returned level uses such a pair.

A candidate failing a hard criterion is always discarded and regenerated. A candidate failing
the soft criterion is discarded while attempts remain; if no candidate satisfies it within the
attempt budget, the generator returns a level that satisfies every hard criterion and drops only
the length target. The length target never makes generation fail.

### 5.3 Algorithm (guarantees a solvable, non-trivial level)

1. Validate: `side >= 2`, `bombCount in 1..maxBombsFor(side)`, and enough non-bomb cells.
2. Build the endpoint pool once: all unordered cell pairs with `manhattanDistance >= 2` whose
   `D_M` reaches `minSeparationRatio · D_Mmax`. If the pool is empty (target too high for the
   board), use every Manhattan-valid pair instead.
3. Up to `MAX_ATTEMPTS = 100`:
   - Pick `(start, end)` uniformly from the endpoint pool.
   - Shuffle all cells except `start` and `end`, take `bombCount` as `bombs`.
   - Run BFS from `start` to `end` over non-bomb, orthogonally adjacent cells.
   - Reject if no path exists (connectivity check).
   - If `minDetour == 0`, accept.
   - If `minDetour > 0`, compute the shortest path length in cells; accept only when it is
     `>= manhattanDistance(start, end) + 1 + minDetour`. Otherwise remember the candidate with
     the longest shortest path seen so far and keep sampling.
4. Soft-target fallback: if the attempt budget is exhausted and at least one hard-valid
   candidate was seen, return the remembered longest-path candidate. This keeps every hard
   invariant and only relaxes the length target.
5. Hard fallback (always terminates, still exact bomb count; also used when step 3 never
   produced a hard-valid candidate):
   - Pick `(start, end)` uniformly from the endpoint pool.
   - Lock an L-shaped Manhattan corridor between them (`row` first, then `column`).
   - Place `bombCount` bombs on cells outside the corridor and outside endpoints.
   - Return; the corridor guarantees connectivity, and separation was enforced before locking.

BFS helper (private, deterministic):

```kotlin
// Number of cells on the shortest 4-connected path over non-blocked cells, or null if none.
fun shortestPathLength(side: Int, start: BoardCoordinate, end: BoardCoordinate,
                       blocked: Set<BoardCoordinate>): Int?

fun hasPath(side: Int, start: BoardCoordinate, end: BoardCoordinate,
            blocked: Set<BoardCoordinate>): Boolean =
    shortestPathLength(side, start, end, blocked) != null
```

Adversarial seeds must be deterministic: tests inject `Random(seed)`.

### 5.4 Bomb placement invariants

- `bombs.size == bombCount`
- `start !in bombs`
- `end !in bombs`
- `start != end`
- `manhattanDistance(start, end) >= 2`
- A bomb-free path always exists (`hasPath(...) == true`)
- The length target is best-effort, not an invariant: a returned level may have a shortest path
  shorter than `manhattan + 1 + minDetour`, but it must still be solvable. This keeps `Endless`
  generation terminating and fair at any level.
- The Mahalanobis separation target is likewise best-effort: whenever at least one endpoint pair
  reaches it, the returned level uses such a pair; otherwise it uses the Manhattan-valid pair
  pool. It never overrides a hard invariant and never makes generation fail.

---

## 6. Board Rendering Contract

The existing shared `CellState.value: String?` is used as the display token. This avoids
changing the shared `CellState`/`BoardState` contract used by every game.

| Cell role | `value` | Notes |
|-----------|---------|-------|
| Empty / hidden bomb | `""` | Hidden bomb is visually identical to empty |
| Visible bomb | `"X"` | Preview, Failed, LevelClear, GameOver, Solved |
| Start | `"S"` | Playing, Failed, LevelClear, GameOver, Solved |
| End | `"E"` | Playing, Failed, LevelClear, GameOver, Solved |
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

`revealBombs = phase == Preview || phase == Failed || phase == LevelClear ||
phase == GameOver || phase == Solved` (every phase except `Setup` and `Playing`).

`CellState.isSelected` is set on `path.first()` (the origin the user tapped) while a path
exists, and is false otherwise. `PerilousPathBoard` renders the selected orb from this field.
Besides being semantically correct, this makes the `BoardState` differ when a path starts or
clears even though the origin's display token stays `S`/`E`. Without it, `MutableStateFlow`
would drop the structurally equal `GameSnapshot` and the UI would not repaint the selection
(the tapped endpoint would look unselected until the next board change).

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
round: Int = 0            // 1-based during play; 0 in Setup; unbounded in Endless/Infinite
clearedLevels: Int = 0
gameOver: Boolean         // true only on out-of-lives
config: Config?           // starting (mode, side, bombs); retained after a game ends
statusText: String
startTime: Long
```

```kotlin
data class Config(val mode: PerilousMode, val side: Int, val bombs: Int)
// side/bombs are the STARTING values; level r of Endless/Infinite derives the active values via §4.2.
```

The active level's own `side`/`bombCount` are always read from `level` (or from
`engine.sideFor`/`engine.bombsFor` before generation), never assumed equal to `config`.

### 7.2 Public API

```kotlin
fun initialBoard(): BoardState                                  // empty board for Setup
fun startGame(mode: PerilousMode, side: Int, bombs: Int): GameSnapshot // Setup -> Preview
fun onPreviewFinished(current): GameSnapshot                    // Preview -> Playing
fun onCellTap(current, row, col): GameSnapshot
fun onFailureFinished(current): GameSnapshot                    // Failed -> new Preview (same difficulty)
fun onLevelClearFinished(current): GameSnapshot                 // next Preview, or Solved (Fixed only)
override fun reset(): GameSnapshot                              // any -> Setup (keeps config as defaults)
override fun getElapsedTime(): Long
override fun getHighScore(): HighScore
fun getLives/getRound/getPhase/getStatusText/...
fun getMode(): PerilousMode
fun getConfig(): Config?                 // starting config, retained after reset
fun getCurrentSide(): Int                // active level side (falls back to config/default)
fun getCurrentBombs(): Int               // active level bomb count
fun getMaxRound(): Int?                  // 10 in Fixed; null in Endless/Infinite
fun isEndless(): Boolean
fun isInfinite(): Boolean
fun getPreviewMillis(): Long             // current level's preview duration (§4.2)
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
     - `Infinite`: `round = max(1, round - 1)`; keep the path and the current level; set
       `phase = Failed`, `statusText = "Path crossed a bomb! Difficulty fell to level $round."`;
       no life is lost and `gameOver` stays false. Return the snapshot with `isMistake = true`,
       board rebuilt with `revealBombs = true`.
     - Otherwise (`Fixed`/`Endless`):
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

When a completed endpoint-to-endpoint path crosses a bomb and lives remain (or the mode is
`Infinite`), the controller enters `Failed` and **keeps the old level and the completed path**.
The board is rebuilt with
`revealBombs = true`, so every bomb is rendered as `X` (including the crossed one) while the
rest of the drawn path stays visible. This reveal lasts `engine.failureMillis` (1.5s) and is
scheduled by the UI; taps are ignored during `Failed`.

`onFailureFinished()` then discards the old level, clears the path, and generates a **new**
level at the **same difficulty** — the current level's `side`/`bombCount`/length target, which
in `Endless` are the values for the current `round`, not the next escalated values — but with
different bombs and endpoints. In `Infinite`, the bomb crossing first lowers `round` by one
(floor 1), so the new level is generated one difficulty step easier. The player never retries
the same layout. Because the new layout has never been seen, it receives the normal first
`Preview` for the current level (duration from §4.2) — not a re-preview of the old one. In
`Endless`, the round number does not advance on a failed check; in `Infinite` it can go down.

If the bomb costs the last life (`Fixed`/`Endless` only), the player goes straight to `GameOver`
(which already reveals bombs); no `Failed` delay is used. `Infinite` never reaches 0 lives.

### 7.6 `onFailureFinished`

- Valid only in `Failed`; otherwise return the snapshot unchanged.
- Generate a new level with the **current** difficulty values (same `side`, `bombs`, and
  `minDetour` as the failed level; no escalation). In `Infinite` the controller already lowered
  `round` when the bomb was crossed, so these are the values for the lowered level.
- `path = empty`; `phase = Preview`; `statusText = "Memorize the bombs..."`.
- Round (already adjusted in `Infinite`), lives, and `moveCount` are unchanged.

### 7.7 `onLevelClearFinished`

- `Fixed`, `round >= engine.maxRound` (10): `phase = Solved`; return
  `GameResult.Solved(moveCount = totalMoves, elapsedTimeMillis = getElapsedTime())`.
- `Fixed`, `round < 10`: `round += 1`; generate a new level with the same config; `path = empty`;
  `phase = Preview`.
- `Endless` / `Infinite`: always `round += 1`; compute the next level's active values with §4.2
  (`side(r)`, `bombs(r)`, `extra(r)` as `minDetour`) and generate with them; `path = empty`;
  `phase = Preview`. Never returns `Solved`. In `Infinite`, a rollback from a bomb is undone by
  this increment, so clearing a level restores the previous difficulty step.
- No healing: lives carry over between levels.

### 7.8 `reset`

- Dispose of the current level, path, and lives.
- Return to `Setup` with the previous mode and starting config retained as the default
  selection (if any).
- Does **not** start a level; the player must press Start again.
- Timer is stopped by the ViewModel.

---

## 8. Lives, Rounds, Completion

- `engine.initialLives = 3` (`Fixed` and `Endless`; no healing and no extra lives). `Infinite`
  has no lives.
- `engine.maxRound = 10` applies to `Fixed` only. `Endless` and `Infinite` have no round cap.
- A life is lost only when a completed endpoint-to-endpoint path passes through at least one
  bomb. Invalid or non-adjacent taps are free, and drawing over a bomb mid-path costs nothing.
- At 0 lives → `GameOver` in `Fixed` and `Endless`; the board reveals bombs and the two endpoints
  (the crossing path is discarded).
- `Fixed`: clearing level 10 → `Solved`.
- `Endless`: the run never reaches `Solved`; it ends only at 0 lives. The score is the number of
  levels cleared, which is unbounded.
- `Infinite`: no lives; the run never reaches `Solved` or `GameOver`. A bomb crossing lowers
  `round` by one (floor 1) and regenerates the level at that lower difficulty. The score is the
  number of levels cleared, and the run ends only when the player presses **End run**.
- Round display: `Fixed` → `Round $round/10`; `Endless` / `Infinite` → `Level $round`
  (`Infinite` can go down after a bomb).
- Lives display: `Lives: $lives` (hearts) in `Fixed` and `Endless`. `Infinite` shows an
  **End run** button in that slot instead.
- On a failed check, the level is regenerated (new bombs/endpoints) with the same difficulty
  (current `side`/`bombs`/length target; no escalation). The old layout is never reused or
  re-previewed; the new layout gets its normal first preview. In `Endless` the round number does
  not advance; in `Infinite` it has already dropped by one.

---

## 9. Timing

| Event | Duration | Owner |
|-------|----------|-------|
| Bomb preview | `engine.previewMillisFor(mode, round)`; `Fixed` = `2000L`, `Endless` / `Infinite` = §4.2 (`2000L` down to `800L`) | UI `LaunchedEffect` |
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
    score = clearedLevels,                              // 0..10 (Fixed), unbounded (Endless/Infinite)
    timestamp = System.currentTimeMillis(),
    gameReferenceId = GameType.PerilousPath.toString(), // "PerilousPath"
    duration = getElapsedTime(),
    // Fixed:    "fixed 6x6 bombs=9"
    // Endless:  "endless start 5x5 bombs=3"  (Setup values, not the level reached)
    // Infinite: "infinite start 5x5 bombs=3" (Setup values, not the level reached)
    difficulty = config?.let { ... } ?: "Default"
)
```

- `Endless` and `Infinite` scores are directly comparable across runs: more cleared levels wins.
  The difficulty string records the starting configuration only, so a run that started easier is
  visible even if it lasted longer.
- Inserted by `BaseGameViewModel.onGameFinished()` when the game ends (Solved or GameOver), and
  by the `Infinite` **End run** action (`PerilousPathViewModel.endInfiniteRun()`), which captures
  the score, enters `RunEnded`, and stops the timer.
- `GameMetadata` rows are seeded for every `GameType` on database creation, so the foreign key
  is satisfied.
- Score is number of levels cleared, not bomb count or board size.

---

## 11. UI / UX Specification

### 11.1 Setup

- Title: "Perilous Path".
- Short rules text: "Memorize the bombs, then draw a path between the highlighted cells without touching one."
- **Mode row:** three segmented buttons, `Fixed`, `Endless`, and `Infinite`; `Fixed` is selected
  by default.
  - `Fixed`: "10 levels at a fixed difficulty."
  - `Endless`: "Difficulty rises every level. Survive as long as you can."
  - `Infinite`: "No lives. Clearing a level raises the difficulty; a bomb lowers it by one."
- Grid-size row: selectable chips/segmented buttons `4`, `5`, `6`, `7`, `8`. Label reads
  "Grid size" (`Fixed`) or "Starting grid size" (`Endless` / `Infinite`).
- Bomb row: stepper or slider showing `bombs` and `1..maxBombsFor(side)`. Label reads "Bombs"
  (`Fixed`) or "Starting bombs" (`Endless` / `Infinite`).
- `Start` button.
- Test tags: `mode_fixed`, `mode_endless`, `mode_infinite` (lowercased `mode_<enum>`),
  `grid_size_4`..`grid_size_8`, `bomb_count`, `start_button`.

### 11.2 Preview

- Board shown with bombs as red cells carrying a white close icon.
- Banner: "Memorize the bombs..." (optionally a countdown).
- All cells disabled: neither taps nor drags are routed to the controller.
- Duration is `controller.getPreviewMillis()`: 2000 ms in `Fixed`, per §4.2 in `Endless` /
  `Infinite`, then `onPreviewFinished()`.

### 11.3 Playing

- Both endpoints render as white orbs by default (unselected, dimmed). Tapping either endpoint
  selects it as the path origin and brightens only that orb with a soft glow; the other stays
  dim because the user did not select it. Clearing the path resets both to dim. Path cells are
  steel blue with a white dot. Either endpoint can be the path origin.
- Taps **and drags** enabled. A press-and-drag traces the path cell by cell without releasing:
  each newly entered cell dispatches `onCellTap` immediately, so the path grows under the
  finger. Skipped cells from a fast drag are interpolated orthogonally. Releasing the pointer
  does nothing by itself.
- Minimal header: `Round n/10` (Fixed) or `Level n` (Endless / Infinite) on the left. On the
  right, `Lives k` (Fixed / Endless) or an **End run** text button (Infinite), in dim secondary
  text. Elapsed time, bomb count, and grid size are not shown during play; the escalating board
  itself communicates the difficulty.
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
  disabled, auto-advance after 1000 ms. `Fixed` continues at the same difficulty; `Endless` and
  `Infinite` continue at the next, escalated level.
- Failed in `Infinite`: same reveal, but the status is "Path crossed a bomb! Difficulty fell to
  level n." and the next preview renders the lowered level.
- GameOver / Solved / RunEnded: the board is replaced by the shared result screen
  (`ui/GameResultScreen.kt`, also used by Math), titled `Game over`, `Solved!`, or `Run ended`.
  It shows the run's **Score** (levels cleared) and **Time** (elapsed clock), followed by:
  - `RESTART` (`restart_button`) → `onReset()` → Setup; the stored config is preselected.
  - `MENU` (`menu_button`) → return to the Home screen.
  Result test tags: `result_score`, `result_time`, `restart_button`, `menu_button`.
  GameOver is the only ending in `Endless`; `Infinite` has none.
- The generic `Solved!` banner and `Play Again` button are suppressed for Perilous Path; the
  shared `onGameFinished()` call still persists Solved/GameOver scores.
- `Infinite` player-initiated end: the header **End run** button (test tag `end_run_button`)
  saves the score, enters the terminal `RunEnded` phase (result screen), and stops the timer.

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

Cell input uses a short built-in tone from `ToneGenerator` on the music stream
(`ToneGenerator.TONE_PROP_BEEP`, 60 ms). No bundled asset is needed. `ToneGenerator` is used
instead of `AudioManager.playSoundEffect(...)` because the system keypress effect is gated by
the phone's Touch sounds setting and the system volume, which are commonly off on physical
devices; the generator follows the media volume and still plays when touch sounds are
disabled. If the generator cannot be created or `startTone` returns false, the board falls
back to `AudioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)`.

A `SoundPool` with `USAGE_ASSISTANCE_SONIFICATION` is created in `PerilousPathBoard` and
released in `DisposableEffect` (along with the `ToneGenerator`) for the level-clear cue:

| Event | Sound |
|-------|-------|
| Press / tap on a cell | `ToneGenerator` `TONE_PROP_BEEP` (60 ms) |
| Each newly entered cell during a drag (including interpolated cells) | `ToneGenerator` `TONE_PROP_BEEP` (60 ms) |
| Entering `LevelClear` (round finished) | `R.raw.up` via `SoundPool` |

Sounds play only while the board is interactive (`Playing`); preview, failed, and game-over
phases are silent.

---

## 12. Files and Integration

| File | Change |
|------|--------|
| `games/perilous_path/PerilousPathEngine.kt` | Replace the Simon copy. Add `PerilousLevel`, `PerilousPhase`, `PerilousMode`, level generation with optional `minDetour` and Mahalanobis endpoint separation, shortest-path BFS, Manhattan separation check, escalation helpers (`sideFor`, `bombsFor`, `minDetourFor`, `minEndpointSeparationFor`, `previewMillisFor`), `mahalanobisDistance`/`maxMahalanobisDistance`, `difficultyRating`, `createBoard`, timings, caps. |
| `games/perilous_path/PerilousPathController.kt` | Implement the state machine and `GameController`, including `Fixed` / `Endless` / `Infinite` progression and the mode/config getters. |
| `ui/games/perilous_path/PerilousPathViewModel.kt` | Use `PerilousPathEngine`/`PerilousPathController` (currently wrongly wired to Memory); start in Setup; expose `startGame(mode, side, bombs)`, `onPreviewFinished`, `onLevelClearFinished`, `getPreviewMillis`, phase/config getters; drive the timer. |
| `games/perilous_path/PerilousPathBoard.kt` | Add Setup UI with the mode selector, preview/play rendering, per-level preview `LaunchedEffect`, mode-aware header, colors, tags. |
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
9. `shortestPathLength` returns `manhattan + 1` on an empty obstacle-free grid, `null` when the
   target is enclosed, and the exact BFS length on a hand-built 3x3/4x4 fixture.
10. `generateLevel` with a reachable `minDetour` returns a level whose independently computed
    shortest path is `>= manhattan + 1 + minDetour` for every seed that can satisfy it.
11. `generateLevel` with an unsatisfiable `minDetour` (larger than any simple path on the board)
    still returns a level satisfying every hard invariant, and terminates.
12. Escalation helpers: for each `startSide`/`startBombs`, `side(1)`/`bombs(1)` equal the start
    values, `previewMillis(1) == 2000`, all four sequences are non-decreasing across levels
    1..40, `side` never exceeds 8, `bombs` never exceeds `maxBombsFor(side)`, and
    `previewMillis` never drops below 800.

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
19. `startGame(Fixed, side, bombs)` → `getMaxRound() == 10`, `isEndless() == false`; level 1
    uses the chosen `side`/`bombs`.
20. `startGame(Endless, side, bombs)` → `getMaxRound() == null`, `isEndless() == true`;
    level 1 uses the chosen `side`/`bombs` and `getPreviewMillis() == 2000`.
21. `Endless`: clearing 10+ levels never returns `Solved`; `onLevelClearFinished` keeps
    producing `Preview` with escalating `side`/`bombs` per §4.2.
22. `Endless`: a failed end-check regenerates at the current difficulty (round and
    `side`/`bombs` unchanged), then `onLevelClearFinished` escalates from that round.
23. `Endless`: `clearedLevels`/`getHighScore().score` is the number of levels cleared and is not
    capped at 10 (drive a small config with a scripted path for 12+ levels).
24. `getHighScore().difficulty` formats `"fixed SxS bombs=N"`, `"endless start SxS bombs=N"`,
    and `"infinite start SxS bombs=N"`; `duration` and `score` are populated in every mode.
25. `reset()` keeps the selected mode and starting config, and returns to `Setup`.
26. `Infinite`: clearing a level escalates exactly like `Endless`; `getMaxRound() == null`,
    `isInfinite() == true`, and no level cap or `Solved` is ever reached.
27. `Infinite`: crossing a bomb decrements `round` by 1 (never below 1), loses no life, leaves
    `gameOver == false`, and `onFailureFinished` regenerates at the lowered `side`/`bombs`.
28. `Infinite`: `clearedLevels`/`getHighScore().score` stays monotonic across rollbacks
    (`max(clearedLevels, round)`).
29. `Infinite`: **End run** saves the score, stops the timer, and shows the result screen
    (ViewModel-level flow; covered by the UI checks below rather than a controller unit test).
30. `mahalanobisDistance` matches `sqrt((Δrow² + Δcol²) / ((side² - 1) / 12))`, and
    `maxMahalanobisDistance` equals the opposite-corner distance.
31. `minEndpointSeparationFor` is non-decreasing in level and stays within `[0.20, 0.85]`.
32. `generateLevel(minSeparationRatio = 0.85)` (sides 4..8, many seeds) always returns a pair with
    `D_M >= 0.85 · D_Mmax` and still honours every hard invariant; the default ratio `0.0`
    preserves the existing generation tests.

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
validated only when it connects the two endpoints; progression is selectable — `Fixed` (10
constant levels), `Endless` (escalating difficulty until 0 lives), or `Infinite` (no lives,
one difficulty step lost per bomb, saved only via End run).

Still to confirm:

1. **Path semantics:** Is "retrace a specific path" meant as *any* bomb-free route between two
   cells (this spec), or must the player reproduce a solution path that was briefly shown?
2. **Defaults:** Are 10 `Fixed` levels and 3 lives per run the desired defaults, or should they
   be configurable at Setup?
3. **Endless starting limits:** Should `Endless` allow starting at any `side` 4..8 (including
   8x8), or clamp the starting side so the ramp is always felt (e.g. 4..6)?
4. **Endless saturation:** Once `side = 8`, bombs are at the 25% cap, the detour target is 3
   extra cells, and the preview is 800 ms (around level 13), this spec lets difficulty plateau
   and the run continue until the player loses. Is a plateau acceptable, or should an unbounded
   lever be added (shorter preview floor, wall-based generation to force ever-longer solutions,
   or periodic extra bombs beyond the 25% cap)?
5. **Preview shrink:** Is shrinking the Endless preview window (2000 ms → 800 ms) acceptable as
   a memory lever, or should preview stay at 2000 ms and difficulty come only from side, bombs,
   and required path length?
6. **Scoring:** `HighScore` has no mode column, so `Fixed`, `Endless`, and `Infinite` runs share
   a list and the difficulty string is the only discriminator. Should the leaderboard be split
   by mode, or is the current single list acceptable? `Infinite` scores are saved only via
   **End run**.

---

## 15. Definition of Done

- Setup allows choosing `Fixed`, `Endless`, or `Infinite`, plus the starting side and bomb count
  within the documented caps.
- Every generated level is solvable (BFS-verified) and the two endpoints are never adjacent
  (Manhattan distance >= 2). Endpoints are preferentially placed as far apart as the difficulty's
  Mahalanobis target allows (§4.4). The escalating separation and length targets are applied when
  possible and never break these hard invariants.
- `Fixed` keeps its configuration for 10 levels; `Endless` and `Infinite` escalate side, bombs,
  required path length, and preview time on each **cleared** level per §4.2, and never escalate
  on a failed check. `Infinite` additionally drops `round` by one on a bomb, floored at 1.
- Bombs display for the configured preview duration, then hide.
- Taps and press-and-drag gestures both draw an orthogonal, non-repeating path from either
  endpoint to the other; drags extend the path without waiting for release.
- A path is checked only when it connects the two endpoints. A crossing path costs a life
  (`Fixed`/`Endless`) or one difficulty step (`Infinite`) and generates a fresh level (new
  bombs/endpoints); a clean path clears the level and, in `Endless`/`Infinite`, escalates the
  next one. Tapping the origin endpoint clears the drawn path for a redraw.
- Zero lives ends the game in `Fixed` and `Endless`. In `Fixed`, ten cleared levels solves it. In
  `Endless` and `Infinite`, there is no level cap and `Solved` never occurs; `Infinite` also has
  no lives and ends only via **End run**, which persists the score.
- High score is stored with the correct game id, score, duration, and mode-aware config string.
- Unit tests in section 13 pass; `assembleDebug` succeeds.
