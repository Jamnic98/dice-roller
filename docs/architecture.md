# Architecture — Dice Roller

Package `com.jamnic.diceroller`. Feature stages are specified in `docs/stages/`.

## Module layout (logic / physics / drawing stay separate)

```
app/src/main/java/com/jamnic/diceroller/
  dice/       PURE Kotlin — game logic
    DieType.kt      enum D4, D6, D8, D10, D12, D20, D100 (faces, label)
    DiceRoller.kt   class DiceRoller(private val random: kotlin.random.Random)
                    fun roll(type: DieType, count: Int): RollResult
                    D100 = one roll of TWO D10s: tens die {00,10,...,90} +
                    ones die {0..9}; total = tens+ones, 00+0 counts as 100.
                    count is 1 or 2 (D100 always counts as one roll).
    RollResult.kt   values: List<Int>, total: Int
  geometry/   PURE Kotlin — 3D math and polyhedra
    Vec3.kt         x,y,z floats: + - * dot cross normalized length
    Quaternion.kt   w,x,y,z: fromAxisAngle, operator times, rotate(Vec3),
                    slerp, normalized, identity
    Polyhedra.kt    object per die type: vertices + face normals + value
                    assignment; face polygons derived in code (see below);
                    fun faceNormalForValue(value: Int): Vec3
                    D100 reuses the D10 mesh twice (tens + ones labels)
  physics/    PURE Kotlin — motion, all tuning in ONE file
    PhysicsConfig.kt  ALL constants: friction, restitution, thresholds,
                    shake sensitivity, impulse/spin ranges, die radius
                    fraction, screen margin, settle timings
    DieBody.kt      position/velocity (2D screen plane, dp, origin = center),
                    radius, orientation: Quaternion, angularVelocity: Vec3,
                    settled flag, targetValue
    PhysicsEngine.kt fun step(dtSeconds): events (bounced(strength), landed)
                    - integrate position + orientation
                    - circular boundary bounce (round screen)
                    - die-vs-die elastic collision (stage 3+)
                    - damping; sleep when below thresholds
                    - when settling: slerp orientation so the rolled value's
                      face normal points at +Z (toward viewer)
    ShakeDetector.kt PURE logic: feed accelerometer samples (x,y,z in m/s^2,
                    timestamp); returns ShakeEvent(strength 0..1, direction
                    Vec3) when a shake is detected. No Android imports.
  render/     Android Canvas drawing (verified on emulator, not unit tested)
    DiceRenderer.kt DrawScope extensions: perspective projection 3D->2D,
                    painter's algorithm, flat shading, face numbers that
                    rotate with their face
  ui/
    MainActivity.kt   sensor register/unregister in onResume/onPause,
                      vibrator on bounce/land events, tile deep-link extras
    DiceScreen.kt     Canvas + tap-to-roll + swipe-up menu + total text;
                      withFrameNanos loop ONLY while any die is moving
    MenuSheet.kt      swipe-up scrollable die-type/count menu (stage 5)
    SettingsStore.kt  SharedPreferences last selection (stage 5)
  tile/       DiceTileService (stage 6)
app/src/test/java/com/jamnic/diceroller/  JVM unit tests mirroring packages
```

## Key algorithms

- **Polyhedra from tables, no model files.** For each die type store vertices
  and one normal per face; derive each face polygon as the *k* vertices with
  the highest `dot(vertex, normal)` (k = 3 for D4/D8/D20, 4 for D6/D10,
  5 for D12). Face normal for shading = Newell's method over the polygon.
  - D6: vertices (±1,±1,±1); normals ±X, ±Y, ±Z.
  - D4: tetrahedron vertices (1,1,1),(1,-1,-1),(-1,1,-1),(-1,-1,1); face
    normals = negated opposite vertex.
  - D8: octahedron vertices (±1,0,0),(0,±1,0),(0,0,±1); normals
    (±1,±1,±1)/√3.
  - D10: pentagonal trapezohedron — apexes (0,0,±a); upper ring 5 vertices at
    z=+b, angles 72k°; lower ring 5 at z=-b, angles 72k°+36°; kite faces
    [topApex, upper_k, lower_k, upper_{k+1}] and the mirrored bottom kites.
  - D12: dodecahedron vertices (±1,±1,±1), (0,±1/φ,±φ), (±1/φ,±φ,0),
    (±φ,0,±1/φ); face normals = icosahedron vertices (0,±1,±φ), (±1,±φ,0),
    (±φ,0,±1).
  - D20: icosahedron vertices (0,±1,±φ), (±1,±φ,0), (±φ,0,±1); face normals =
    dodecahedron vertices (±1,±1,±1), (0,±1/φ,±φ), (±1/φ,±φ,0), (±φ,0,±1/φ).
  - Value assignment: number faces 1..N; where the solid has opposite face
    pairs (D6/D8/D10/D12/D20), opposite faces sum to N+1.
- **Result faces the viewer.** Viewer looks along -Z from +Z. After the roll
  value is chosen, compute q_target rotating faceNormalForValue(value) onto
  (0,0,1) (axis = cross(n, zAxis), angle = acos(dot(n, zAxis))), optionally
  post-multiplied by a random spin about Z. Slerp to it while settling.
- **Rendering.** Simple perspective: project (x,y,z) with camera at +Z
  distance d: scale = f / (d - z). Painter's algorithm over faces sorted by
  mean depth; flat shading brightness = ambient + diffuse*max(0, n·l) with a
  fixed light direction; bright solid base color per die type. Numbers drawn
  at the projected face centroid, rotated to the face's projected tangent
  frame, only on front-facing faces (rotated normal z > 0), sized by apparent
  face size. Winning face ends facing the viewer, large and clear; the total
  is also shown as text.
- **Physics (2D screen plane + 3D orientation).** Position/velocity in dp with
  origin at screen center; dice are circles of radius r for collision.
  Boundary: circle of radius R = min(width,height)/2 - margin; on violation
  reflect velocity about the radial normal, apply restitution, emit
  bounced(impactSpeed). Die-die: equal-mass elastic impulse + positional
  correction. Linear + angular damping; when speed and spin stay below
  thresholds for settleDuration, slerp orientation to q_target over
  settleTime, then mark settled and emit landed. Tests must prove dice never
  leave the circle and always settle within a bounded time.
- **Shake.** ShakeDetector (pure) watches acceleration magnitude; a shake
  fires when the magnitude swing exceeds PhysicsConfig thresholds inside a
  time window; strength scales with peak swing, direction from the dominant
  acceleration axis. Throw impulse and spin scale with strength. Android
  sensor wiring (SensorManager, TYPE_ACCELEROMETER) lives in ui/ and is
  registered only between onResume/onPause.
- **D100.** Two D10 meshes side by side; tens die face labels 00,10,...,90,
  ones die 0..9; total = tens+ones with 00+0 = 100. Counts as ONE roll even
  when "2 dice" is selected (or: D100 selection ignores the count).

## UI/UX contract

- Tap anywhere rolls. Shake throws (stage 2+). Swipe up opens the menu
  (stage 5+). Total shown when all dice settle.
- Light vibration on bounces, stronger on landing (VIBRATE permission is a
  normal permission — declare it, no runtime prompt).
- Bright solid colors with flat shading; one distinct color per die type.
- Nothing clipped on the round screen: dice containment radius and UI margins
  account for the circular edge; total text placed inside the safe zone.
