# Stages 1–2 brief — one D6: tap to roll, then shake + bounce

Read `AGENTS.md` and `docs/architecture.md` first. Implement IN ORDER, running
the full build+lint+tests after each stage. Work in the repo root (the git
repo is the current directory's `superduper/` folder if you start one level
above — `pwd` and `ls` first).

## Stage 1 — one D6, tap to roll

1. `dice/`: `DieType` enum with ALL types (D4,D6,D8,D10,D12,D20,D100 — data
   only: faceCount, label), `RollResult`, `DiceRoller(random)` with
   `roll(type, count)`. Full logic for every type now (it is pure and cheap);
   D100 = tens{0,10..90}+ones{0..9}, 00+0=100, counts as one roll.
2. `geometry/`: `Vec3`, `Quaternion` (fromAxisAngle, times, rotate, slerp,
   normalized), and `Polyhedra` with the D6 (cube) fully implemented:
   vertices, 6 face normals, face polygons derived by max-dot, values 1..6
   with opposite faces summing to 7, `faceNormalForValue(value)`.
   Structure the file so stages 3–4 can add the other solids.
3. `physics/`: `PhysicsConfig.kt` (all constants), `DieBody`, `PhysicsEngine`
   with in-place tumble + settle (no throwing yet): on roll, give the die a
   random angular velocity; damp it; when spin is low, slerp orientation to
   the target quaternion that brings the rolled face to +Z, then mark settled.
   `ShakeDetector` stub is NOT needed yet.
4. `render/DiceRenderer.kt`: Canvas drawing of the D6 per the architecture
   (perspective projection, painter's algorithm, flat shading, bright solid
   color, numbers on faces rotating with them, only front faces numbered).
5. `ui/`: `MainActivity` + `DiceScreen`: the die centered, tap anywhere rolls
   (picks the result FIRST via DiceRoller, then animates), a `withFrameNanos`
   loop that runs ONLY while the die is moving, total text shown once settled.
   Keep everything inside the round-screen safe zone.
6. Tests (`app/src/test/...`): DiceRoller D6 — 10_000 rolls all in 1..6, every
   face reachable; totals correct for count=2; Quaternion/Vec3 math sanity
   (rotation preserves length, slerp endpoints, faceNormalForValue maps each
   value to a distinct unit normal); PhysicsEngine — after a roll the die
   always settles within a bounded simulated time and the settled orientation
   brings the rolled value's face normal to +Z (dot > 0.99).

## Stage 2 — shake to throw + bounce off the round edge

1. `physics/PhysicsConfig.kt`: add throw/shake/bounce constants (impulse
   ranges, spin ranges, restitution, friction, shake threshold/window,
   boundary margin). ALL tuning stays in this one file.
2. `physics/ShakeDetector.kt` (pure): accelerometer samples in, ShakeEvent
   (strength 0..1, direction) out.
3. `physics/PhysicsEngine.kt`: add `throwDie(strength, direction)` — impulse +
   random spin scaled by strength; circular boundary bounce with restitution
   and `bounced(impactSpeed)` events; linear/angular damping; settle
   detection emitting `landed`.
4. `ui/`: register TYPE_ACCELEROMETER in `onResume`, unregister in `onPause`;
   feed samples to ShakeDetector; on shake → throw. Tap still throws with a
   medium fixed strength. Vibrator: light tick on `bounced`, stronger on
   `landed` (add `<uses-permission android:name="android.permission.VIBRATE"/>`).
5. Tests: ShakeDetector — no event for quiet samples, event for a synthetic
   shake, strength scales with amplitude; PhysicsEngine — thrown die stays
   inside the boundary circle for 10_000 random throws (sampled every step),
   always settles within bounded time, bounce events fire with positive
   strength, restitution never adds energy.

## Definition of done (both stages)

- `./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest` — all pass.
- Emulator: install, launch, screenshot before/after a tap roll (use
  `adb shell input tap x y` to simulate a tap; shake cannot be simulated —
  say so honestly). Verify the die is fully visible inside the round screen
  and the settled face shows the rolled value facing the viewer.
- Commit both stages (separate commits) with the trailer from AGENTS.md.
- Report: what you ran, test counts, anything you could not verify.
