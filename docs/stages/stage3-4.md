# Stages 3–4 brief — two dice with collisions, then all die types

Read `AGENTS.md`, `docs/architecture.md`, and the existing code first (stages
1–2 are implemented and committed: `c67af17`, `db8642a`). Implement IN ORDER,
running the full build+lint+tests after each stage. Repo root is the current
directory's `superduper/` folder if you start one level above — `pwd`/`ls` first.

## Stage 3 — two dice with collisions

1. `physics/PhysicsEngine.kt`: extend to N dice (the engine should already
   hold a list or be refactored to one): equal-mass elastic die-vs-die
   collision (circle-circle, impulse along the center line + positional
   correction so dice never overlap), `Bounced` events for die-die impacts
   too. All new constants in `PhysicsConfig.kt` only.
2. `ui/DiceGameState.kt` + `DiceScreen.kt`: support 1 or 2 dice of the same
   type. Until the stage-5 menu exists, add a MINIMAL temporary control
   (e.g. a small "1×/2×" toggle button inside the round safe zone, clearly
   marked TEMPORARY) so two dice can be rolled; stage 5 replaces it.
   Both dice tumble/throw together on tap/shake; total = sum shown when both
   settle; each die settles showing its own value facing the viewer.
   Initial positions must not overlap.
3. Tests: two-dice physics — 10_000 random throws: dice never overlap beyond
   a small epsilon at any step, both stay inside the boundary circle, both
   always settle within bounded time, die-die bounce events fire; totals
   correct for count=2 (already partially covered — extend).

## Stage 4 — all other dice (D4, D8, D10, D12, D20, D100)

1. `geometry/Polyhedra.kt`: implement the remaining solids exactly per
   `docs/architecture.md` (vertex/normal tables, faces derived by max-dot,
   Newell shading normals, values 1..N with opposite faces summing to N+1
   where the solid has opposite pairs, `faceNormalForValue`). D4 tetrahedron,
   D8 octahedron, D10 pentagonal trapezohedron, D12 dodecahedron, D20
   icosahedron. Generalize the per-face text-baseline machinery from the D6
   so numbers render upright on every solid (compute from the face's
   projected tangent frame, not hardcoded per face).
2. D100: render TWO D10 meshes side by side (tens die labels 00,10,...,90;
   ones die 0..9) as ONE roll; `RollResult.values` = [tens, ones]; total per
   `DiceRoller` (00+0=100). Both meshes settle showing their labels.
3. `render/DiceRenderer.kt`: generalize to any Polyhedra solid + per-die
   label override (for D100 tens/ones labels). Bright solid color per die
   type (distinct hues), flat shading.
4. `ui/`: temporary die-type selection until stage 5 (e.g. a compact row of
   small type buttons D4 D6 D8 D10 D12 D20 D100 inside the safe zone, marked
   TEMPORARY). Keep 1×/2× toggle from stage 3. D100 ignores the count
   (always one roll = two D10 meshes).
5. Tests (all JVM, pure modules):
   - Per solid: face count == N; every face polygon has the right vertex
     count (3/4/5); all normals unit length; values 1..N each assigned
     exactly once; opposite-face sums N+1 where applicable; every
     `faceNormalForValue` distinct; polygons are planar-ish (Newell normal
     consistent with stored normal, dot > 0.9).
   - DiceRoller per type: 10_000 rolls all in range, every face reachable.
   - D100: 10_000 rolls — totals always 1..100, all 100 totals reachable,
     the 00+0=100 case occurs, tens always multiple of 10.
   - Physics with 2 dice of each type: containment + settling (reuse stage 3
     tests parameterized over types).

## Definition of done (both stages)

- `./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` all pass.
- Emulator: install, launch, screenshot EACH die type settled (tap to roll,
  wait, screenshot) — verify: correct 3D shape, numbers upright and rotating
  with faces, winning face toward viewer, nothing clipped by the round edge,
  D100 shows two D10s with sensible labels, 2-dice mode shows both dice and
  the correct total. Save screenshots under /tmp/shots/stage4_*.png.
- Commit stage 3 and stage 4 as separate commits with the AGENTS.md trailer.
  Do NOT push.
- Report: commands run + results, test counts, screenshot evidence, honest
  gaps (e.g. shake still not simulatable on emulator).
