# A standing valve starts open on a line that is not shut: mechanism and plan

2026-12-01. Subject: the hold of `MOTOR_FEED_HOLD_REVIEW.md` (branch `claude/motor-feed-hold-ce8040`), island 1597, the line
from the desalter's crude outlet to the column's feed nozzle, on its first crude job. Proposal E of that review: the owner said
"Go ahead" and "yes this need fixing".

Labels: **measured** (a traced replay of the held save, this task), **read** (the code), **candidate** (not checked).
Evidence in `tmp/motor-hold/` (not tracked): the held save's `data/`, `trace-patch.mjs` and `trace-and-prototype.diff` (a
temporary trace of the pass loop and the one-line prototype, both reverted), `MotorHoldTraceScratchTest.java`, `trace-1.xml`
(the code as it is) and `trace-2.xml` (the prototype). One run each.

## Expected

- The line runs from a generator at 1421 kPa (the desalter's outlet port) to a void at 270.9 kPa and 638 K (the column's feed
  nozzle). Two flow valves in series carry one flow: the crude valve regulates the lower target (44.76 kg/s, the first
  credit) and the feed valve (318.8 kg/s) stands open ("Lower target wins").
- The line's 15 junctions hold nothing yet: placeholders at the pressure of their mint, 248.4 to 251.4 kPa (the column's
  250 kPa then, with the nitrogen head). A junction's pressure is algebraic: the hydraulics decide it in every step.
- So the first slice carries 44.76 kg/s to the column, the junctions take the crude and settle where the line passes that
  flow: 270.9 kPa at the feed valve, 330.5 kPa behind the crude valve, the crude two-phase at 390.4 K (vapour 0.585 of the
  volume at the last junction). The column sends nothing into the line: a void end.

## What the code did (measured, `trace-1.xml`)

1. Start modes: crude valve `CLOSED`, feed valve `CLOSED`. The feed valve is a standing valve accepted `CLOSED`; it is kept
   shut because `DeviceModes.drivenBackward` reads its second end (the void, 270.9 kPa) above its first end (junction 30,
   a placeholder at 250.0 kPa, both at z = -50) by 20.9 kPa. The column's pressure rose after the line was minted; the
   placeholder kept the pressure of its mint.
2. Pass 0 converges with no flow. Pass 1: the crude valve goes to `VALVE_REGULATING` at 44.76 kg/s into a line with no way
   out. A junction holds no mass, so that pass has no root: the iterate stands at 148 MPa behind the valve, residual 3.4e4,
   `Newton line search stalled`.
3. Pass 2: `Singular Newton Jacobian`. A dense difference Jacobian at that point has rank 368 of 369: the crude valve's
   regulation row (row 367) and the shut feed valve's control column (368) are left over.
4. Pass 3: `openFailedRegulators` opens the crude valve; the line converges at no flow at 1461 to 1326 kPa. Then the feed
   valve opens on a line at 1326 kPa against 270.9 kPa: law flows of 532 kg/s (7720 kg/s at 0.1 s) and failed passes; at
   0.1 s the passes then flash one junction a pass and end singular at pass 19.
5. Every step attempt starts from the same states, so every attempt takes the same road: 20 attempts (4.0 s down to
   7.6e-6 s), none accepted, 341 passes, 25 392 residual evaluations with the trace on. A shorter slice changes nothing:
   the hold ladder cannot pass it.
6. The same road is what batch `2026-11-27-port-lines-and-desalter-unit` measured before its WP3 ("a standing valve that is
   shut while its regulator has a target leaves the regulator a dead end"). WP3 opened the standing valve unless its line is
   shut or its start states drive it backward; the backward branch "did not arise" in its replays and has no gate case.
   `PortLineFirstOpeningTest` states the void and the last junction at the same 250 kPa.
7. Why some credits passed (18.97 kg/s on the held state, the creative-motor runs): the road through the failed passes
   sometimes ends on a converged point. Chance, not a property of the drive.

Not identified: why the column's void stood at 270.9 kPa at tick 5388 against 250 kPa at the mint (**candidate**: the
column's own pressure as it warms).

## Proposal

Remove the backward test. A standing valve accepted `CLOSED` starts open where its line is not shut.

- **Read.** A line is the flow valves that junction balances make one flow, so every standing valve has a junction on its
  regulator's side. `drivenBackward` therefore always compares a junction's start pressure, which nothing holds, with the
  other end. It cannot tell a line that is really driven backward (its held ends) from an empty line below its receiver.
- Where a line's held ends do drive it backward, the standing valve started shut still leaves the regulator a dead end
  (items 2 to 4). Started open, the regulated pass fails once, `openFailedRegulators` opens the regulator and the pass loop
  decides the open line, closing a forbidden boundary on a converged point. **Read, not measured**: no gate has that case.
- One rule fewer; no new constant, mode or state.

### The prototype (measured, `trace-2.xml`; the same job, the trace on)

| | attempts | accepted | refused | passes | residual evaluations | result |
|---|---|---|---|---|---|---|
| the code as it is | 20 | 0 | 20 | 341 | 25 392 | held |
| the backward test removed | 5 | 3 | 2 | 17 | 1 707 | committed, 6.4 s |

- Start modes `CLOSED`, `VALVE_OPEN`. Pass 0 converges with no flow and the last junction at 270.9 kPa. The attempts of
  4.0 s and 2.0 s are refused in the regulated pass; 1.0 s commits in 5 passes (the junctions two-phase from pass 3), then
  2.0 s and 3.4 s commit at once. End: 44.76 kg/s through both valves, 330.5 kPa behind the crude valve.
- The five credits of the review's item 6, on the real budget, slices of 6.4 s and 5.6 s: 11.19, 18.97, 26.86, 35.81 and
  44.76 kg/s all end `FULL` with the valve and the feed at the credit's rate, 2 or 3 accepted substeps, 0 to 2 refused.
  Before: only 18.97 kg/s passed.
- Left as it is: the two refused attempts. In the first regulated pass the layout of what arrives stops at the header
  where the run branches into the two heater passes (`StartSeeds.changedArrivals`' series run); the junctions behind it
  are still laid out as gas. The gate's own opening measures the same class (3 attempts, 1 refused). **Candidate** for a
  later package; it is not the hold.

## The build

1. `PassiveStepSolver.solvePasses`, the accepted-mode block: `kept` is `accepted==CLOSED` and not (`standing` and no held
   opening and the line not shut). Rewrite the comment above it: the rule, and why no start pressure is read.
2. `DeviceModes.drivenBackward`: delete (its only caller is step 1).
3. `documentation/reference/code-guide/fluid-step.md`, "Standing valves and their lines": the rule as it is now; drop
   `DeviceModes.drivenBackward` from the heading.
4. `PortLineFirstOpeningTest`: one new case, the world's start. Every placeholder at the mint's rest pressure (kPa, by node
   index 1 to 9 and 11 to 16: 251.4, 250.9, 248.4, 249.5, 248.4, 249.5, 250.0, 250.2, 251.1; 251.1, 250.6, 248.7, 251.1,
   248.7, 251.1), the void at 270.9 kPa. `closed()`, then one slice of 6.4 s at an offer of 44.76 kg/s and the class's
   demand. Assert as `opened` does: the slice commits whole, the crude valve regulates the offer, the feed valve stands
   open at it within 1 %, no junction is a placeholder, the last junction within 1 % of the void. Bound the attempts at
   twice the measured (5 expected, so 10). `island` and `Line.slice` take the pressures and the slice as arguments; the
   three existing cases keep their numbers.
5. `CrudeUnitPlant.review(SizedPlant)`: the `motors` flag true; its comment on the hold removed.
6. Batch README (history, the open item on motors) and `documentation/INDEX.md`.

## Runs

- Compile, then `node tools/merge-lane/affected.mjs select --since <the base>` and the tasks it names, each with its picks
  (`rules/measurement.md`). `fluidSolverRegression` where selected. Not `LanguageFilesTest`, `UnitTextTest`.
- The held save once: `tools/load-hold/MotorHoldScratchTest.java` (copied under `src/test`, never committed): the five
  credits end `FULL`.
- The review GameTest once, with motors: `./gradlew --offline --max-workers 4 runReviewWorldServer
  -PreviewBatch=review-column-test-world`, `run/review-world/world` set aside first. Expected: fill, warm, fed, done; no
  `HELD` line of the line's island; 7 required tests pass.
- A reference that moves is reported with its old and new value and its bound; no assertion is edited without that.

## Pitfalls and what is ruled out

- Never run the new case or the replay with the fix off: `trace-1.xml` is the proof of the hold.
- The wall budget is ruled out (the job fails with no clock); so are the retry ladder (item 5) and the motors (item 7).
- Not proposed: keeping a placeholder's pressure in step with its receiver (a second rule for a pressure nothing holds); a
  backward test over the line's held ends (a walk through parallel passes, no measured case, and a dead end either way).
- No dev client may run during a test run; at most two Gradle invocations on the machine.

## Done

The four gate cases pass, the selected tasks pass or their moved references are reported, the five credits end `FULL` on
the held save, and the column test world starts on motors in the review GameTest.

## Open to the owner's veto

- The backward test is deleted, not narrowed (my choice).
- The two refused attempts of the first opening stay.
