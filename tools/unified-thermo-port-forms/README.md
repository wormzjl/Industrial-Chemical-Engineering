# unified-thermo-port-forms

Purpose: the scratch tooling of the unified thermo port's design-review forms (head, A, A + D33, form 4), the gates'
rule-off proofs, the fixes committed after the form choice (D32, the typed holds, F4), and the follow-ups after the
report: F2 (the owner's fix A) and the D23-1 gate; M4c: E8 and D33's gap (item 1, the freezing-point rule, stopped at its
survey and was superseded by the range-extrapolation plan). Batch
`documentation/2026-09-24-coolprop-low-temperature/` (review `UNIFIED_THERMO_PORT_REVIEW.md`, report
`M4B_REVIEW_FORMS.md`), branch `claude/unified-thermo-port`, 2026-10-16. Nothing here was committed or detached from a
tracked path: every gate is a tracked test (`PrecipitatedSolidsTest`, `LoneBoundaryJoinTest`, `NetworkPhaseEngineTest`,
`WaterIntoCryogenicMethaneTest`, `SlurryTankPumpTest`, `LiquidCo2LetDownTest`). Commits: 58d9dac4 and 2ab43f23 (form 4),
15220a07 (D32), 81129851 (typed holds), 60b62694 (F4), ed2cdff4 (F2, fix A), c63e9a8b (the D23-1 gate), b46b4a81 (E8),
1b75ce08 (D33's gap); gates b6fb08f8.

| Path | What | How to run |
|---|---|---|
| `scripts/export.sh` | Exports a commit's sources with `git archive` to `/tmp/forms-<NAME>` (read only on the worktree), applies `PATCH=` patches, `PROBE=1` adds the probe | `NAME=x PATCH=/tmp/p.patch bash scripts/export.sh <commit>` |
| `scripts/index-compile.sh`, `index-run.sh`, `M3Run.java` | The javac lane outside Gradle (from M3's): compiles an export against `build/moddev`'s classpath with the cold harness and `EXTRA_TESTS`, runs JUnit selectors at `-Xmx6g` | `bash scripts/index-compile.sh x`, then `bash scripts/index-run.sh x pkg.Class#method` |
| `scripts/run-seed.sh` | One cold-fuzz seed (120 slices, counters) on the lane; waits while a dev client is live | `bash scripts/run-seed.sh x 48 label` (LOGS default `/tmp/forms-logs`) |
| `harness/HoldFuzzTest.java` | The cold hold-fuzz harness the lane compiles (M3's, with the counters) | through `index-compile.sh` |
| `hold-fuzz-cold/`, `hold-fuzz-bundled/` | The Gradle hold-fuzz harnesses of the quick checks (init script + `src/`) | `HARNESS=$PWD/hold-fuzz-cold DISTS=random EXTRA=-PholdFuzzCold=true OUT=build/forms-logs bash ../unified-thermo-port-m3/fuzz.sh <label>`; bundled: `HARNESS=$PWD/hold-fuzz-bundled` |
| `probe/FormsProbe.java`, `apply-probe.pl` | How a vessel's own split ends when its closure stops short (vapour share at start, last iterate and after the fold, residual, the closure's direction), printed at exit as `FPROBE` | `PROBE=1` in `export.sh` |
| `probe/apply-dump.pl` | Prints a stalled own split's point as Java literals (gate (a)'s and form 4 (ii)'s rigs were read from it) | `perl probe/apply-dump.pl /tmp/forms-x` |
| `probe/apply-trace.pl` | The untyped TP refusal (E9) by call path, phaseCheck's refused flashes, D33's dry-donor gas draws (seeds 55, 101) | `perl probe/apply-trace.pl /tmp/forms-x` |
| `probe/apply-e8.pl` | Form 4's E8 trace: the reconstruction's "does not meet full equation closure" by path, regime and residual (seed 48) | `perl probe/apply-e8.pl /tmp/forms-x` |
| `probe/E8ProbeTest.java` | M4c: seed 48's E8 tank stepped alone under a feed's rise and a step size; found the E8 gate's rig (100 Pa, 1e-6 s) | copy into an export's test tree, `EXTRA_TESTS`, run the class (header) |
| `probe/apply-ruleoff-criterion.pl` | The review's rule-off probe 3 with form 4 (ii)'s criterion evaluated on every stalled split | `perl probe/apply-ruleoff-criterion.pl /tmp/forms-x` |
| `rule-off/apply.pl` | Switches one rule off in an export for its gate's proof: d26, f4ii, f4i (also the D23-1 gate), d33g, d33r, e9, water, f4after, f4always, f2seed, f2inlet, e8, d33i (header lists the gate of each; d33r and f2inlet match b46b4a81, before D33's gap moved both readings to the interval start) | `perl rule-off/apply.pl /tmp/forms-x <rule>`, compile with the gate in `EXTRA_TESTS`, run the one gate |
| `scripts/test-moves.js`, `scripts/f2-affected-classes.txt` | F2's affected-class check: the 51 classes (pump, inlet, solids transport, mint, M3's) run in one lane JVM on the head and on F2, compared test by test | compile both exports with the classes in `EXTRA_TESTS`; `JAVA_OPTS=-Dcreatecheme.fluid.scheduler.verify=true bash scripts/index-run.sh <name> <classes...>` (the Gradle test task sets that property); `node scripts/test-moves.js <head log> <F2 log> [show]` |
| `scripts/m4c-affected.sh`, `scripts/m4c-affected-classes.txt` | M4c's affected classes: F2's 51 plus 18 closure, fold, rest and gate classes, on the head 1b15fd43 and the final 1b75ce08, one lane JVM each | `bash scripts/m4c-affected.sh` (logs to `/tmp/m4c-logs/m4c`), then `node scripts/test-moves.js` |
| `staging/0001-*.patch`, `0002-*.patch` | Form 4 (i) and (ii) as staged against c9e7c128 before the owner's go (committed as 58d9dac4, 2ab43f23) | `git apply` on an export of c9e7c128 |
| `patches/d32-wip.patch`, `typed-hold-wip.patch` | Work-in-progress diffs of D32 and the `VesselCrystals.frozen` hold before their commits | reference only |
| `logs/forms-logs.tar.gz` | `build-forms-logs/`, the worktree's build/forms-logs (04-07 quick checks of A and A + D33, 21-22 form 4, 31 the full `test` and its results, 32 printed lines against M4's 05, 41 the bundled quick check of F2 at c63e9a8b); `tmp-forms-logs/`, the lane's /tmp/forms-logs (01-03 seeds 48 and 183 under A, 08-09 traces of seeds 55 and 101, 10-11 dumps, 17 the rule-off criterion, 23-24 seeds 48 (E8) and 183 under form 4, `gates/12-33` every gate and rule-off run; `f2/` F2 and D23-1: 01-14 the gates on the final code and with f2seed, f2inlet and f4i off, 15-18 the affected classes on the head and on F2, 17-18 with the Gradle property); `cmp/` (below); `m4c/` (M4c: 00 the E8 probe on the head, 01-02 the E8 gate with e8 off and on, 03-04 gate (c) on D33's final and with d33i off, 06 and 10 the affected classes on the head and the final, 07 the final before two tests were restated, 08-09 the restatement's trials, 11 FluidCheckpointFormatTest with the Gradle property) | `tar --force-local -xzf logs/forms-logs.tar.gz` |

The full test's printed-line attribution (which commit moved which class) ran the moved classes on the lane at
60b62694, 2ab43f23, c9e7c128 and 40a44732 (`/tmp/forms-cmp/bisect.sh`, `cmp.js`, archived in the logs as `cmp/`).

## M4c (2026-10-16)

E8 (b46b4a81) and D33's gap (1b75ce08), each with its gate and rule-off proof (rules e8 and d33i, logs `m4c/01-04`); the
affected classes (`scripts/m4c-affected.sh`, logs `m4c/06`, `10`); the E8 probe (`probe/E8ProbeTest.java`). No quick check ran:
they run once after the range-extrapolation change. Report: `documentation/2026-09-24-coolprop-low-temperature/M4C_FREEZING_RULE_AND_FIXES.md`.

## Rename to IChemE (2026-10-21)

Batch `2026-10-21-rename-icheme`: the files this folder runs against the current tree use the package `com.wormzjl.icheme` and the namespace `icheme` (mod rename, `8033aed8`). Patches, diffs and probes tied to an older commit keep `createcheme`: they re-attach to that commit. The absolute folder path `D:/Minecraft/Modding/1.21/CreateChemE` is unchanged. A worktree copy of this folder (for example the lane worktree `coolprop-multiphase-thermo-37f6b0`) is refreshed from here before its next run.

`harness/HoldFuzzTest.java` (the M3 counters harness) does not compile against 0.10.x: its `Pump` and `Compressor` constructor calls predate the current records. The drift is older than the rename; `hold-fuzz-cold/` and `hold-fuzz-bundled/` compile on the d40 javac lane (main=0, test=0).

## Index record (moved from tools/INDEX.md on 2026-10-26)

Purpose: The design review's forms (head, A, A + D33, form 4) on the 200-seed cold and bundled quick checks, the gates' rule-off specs (`rule-off/apply.pl`, rules incl. `f2seed`/`f2inlet`), staged patches, the full test and bisect logs

Batch: 2026-09-24-coolprop-low-temperature

Status: Done 2026-10-16. Index: [../INDEX.md](../INDEX.md).

### Entry points

`README.md`; `rule-off/`

### History

- Done 2026-10-16 (form 4 chosen; `c63e9a8b` on `claude/unified-thermo-port`, merged 2026-10-19 in 0.9.0 (main `5b49f940`, not pushed); report `M4B_REVIEW_FORMS.md`)
- 2026-10-28 (batch 2026-10-27-heat-exchanger-design, merge lane): `hold-fuzz-cold` and `hold-fuzz-bundled` place a drawn pump or compressor in line on a straight pipe joined along its facing, and an upright one as that pipe without its mover. Since 0.16.2 the engine refuses portless movers, so the old harness had them refused and skipped. The draws are unchanged, so a seed keeps its layout; the new baseline is main 0.16.2 with this harness.
- 2026-11-05 (batch 2026-11-04-open-thermo-data, O3): Tia Juana Light left `src/main` for the test fixture `TiaJuanaTestCatalog`; both harnesses take their crude from it (`TiaJuanaTestCatalog.thermo(...)`), the same TJL20 feed as before, so a seed keeps its draws and its numbers.
- 2026-11-10 (batch 2026-11-10-custom-shader-system, owner): both harnesses stop a seed at its first hold. A held island was retried at every publication to the window's end (bundled seed 575: 119 wall deadlines, 400 s). A held seed's counters and holds count now end at its first hold, so a lane compared with an older baseline differs in those seeds' Newton counters; the clean count and the classes compare as before.
- 2026-11-11 (batch 2026-11-11-minecraft-time-delta, W2 `6a3642338`): both harnesses take `-PholdFuzzTimeScale` (`holdFuzz.timeScale`, default 1), the time factor of the model and the coordinator. At 1 a seed's draws and numbers are unchanged; `tools/minecraft-time-delta/factor.sh` runs them at another factor.
- 2026-11-11 (batch 2026-11-11-valve-followups, item 5): both harnesses default to the game's factor, `SimulationTime.DEFAULT_FACTOR` (4), the same constant as the `fluid.timeScale` setting's default; the init scripts forward `-PholdFuzzTimeScale` only when given. The SUMMARY line records `factor=`. A campaign without the property now runs at 4, so its baseline is a campaign at 4 (`tools/minecraft-time-delta/logs/time-scale-campaign4-logs-2026-11-11.tar.gz`: clean 991 / 990 / 1000), not a factor-1 lane; `-PholdFuzzTimeScale=1` gives the old draws and numbers.
- 2026-11-17 (batch 2026-11-16-solute-reaction-system, WPC-1): `hold-fuzz-bundled/` takes `-PholdFuzzHot=true` (`holdFuzz.hot`: a crude generator delivers the crude's 753 K, 1 atm equilibrium oil liquid at 753 K and the drawn pressure, at least 120 kPa) and `-PholdFuzzCoking=true` (`holdFuzz.coking`: the shafts, health, walls and reactions wired as `FluidWorldAuthority` wires them, crude generators stating the medium crude preset's contents, per seed an interval closure on the island's own model, `COKING_SEED` and `COKING_TANKS` lines and a `COKING` summary). With both off a seed's draws, world and run are as before. One-block tanks are no reaction sites (plan 7.2, `Integrity.constructed`), so no fuzz world cokes: `documentation/2026-11-16-solute-reaction-system/COKING_WORLD_REVIEW.md`.
- 2026-11-18 (batch 2026-11-16-solute-reaction-system, WPV-1): `-PholdFuzzHot=vapour` builds WPC-1's first draw again (a crude generator of the crude itself at 703 + u 50 K, the drawn pressure); `true` stays the 753 K liquid.
- 2026-11-18 (batch 2026-11-16-solute-reaction-system, WPC-2): under `-PholdFuzzHot=true` every drawn tank registers with nozzle ports toward its joining pipe neighbours (constructed equipment, so the reactions serve it), each join proved by `Device.joins` (`PORTS` lines); the per-tag closure leaves out reacting tags; `-PholdFuzzMaterialise=true` (default off) makes the coking measures read materialised islands; the counter list gains the tag, reaction and exchange counters.
- 2026-11-18 (batch 2026-11-16-solute-reaction-system, WPT-1): `hold-fuzz-bundled/`'s interval closure counts each pipe's filter cake (`filter().captured().massKg()`) at the start and the end in its stock sums; `worstMassAt` names the cakes as one of its parts. The engine books a capture from the stream to the cake with no boundary, so before this every gram a filter caught read as lost (`COKING_CLOSURE_REVIEW.md`, seed 15).
- 2026-11-24 (batch 2026-11-23-drum-island-hold, hold trace of bundled 707 and coking 15): both harnesses hold at the game's default budget, `IslandCoordinator.Settings.DEFAULT_HARD_BUDGET_NANOS` and `DEFAULT_SOFT_BUDGET_NANOS` (3 s and 2.25 s since `784a35a22`); `holdFuzz.wallNanos` and `holdFuzz.softNanos` stay as overrides. Campaigns before this ran at 2 s and 1.5 s, so class F counts before and after do not compare.
- 2026-12-08 (batch 2026-12-08-valve-law, steps 0 and 0d): `hold-fuzz-bundled/` takes `-PholdFuzzFlowValves=true` (`holdFuzz.flowValves`, default off). Since step 0d it fits one flow valve per seed on a pipe between two boundaries: of the plain pipes with exactly two joined neighbours on opposite faces, each side reaching a tank, generator or void (`Device.joins`), the one with the smallest hash of seed and position becomes a mass-flow control valve (0.02, 0.2, 2 or 20 kg/s, a fixed sensor). It faces away from the one side that reaches a generator, else toward the one side that reaches a void, else by hash (`facing=layout|hash`). Drawn valves keep their pressure control. The valve's target is edited at 3000, 6000 and 9000 ticks after the last placement (0 to 20 kg/s). Each solved interval adds to the valve's tally (`FVALVE` line: intervals, flowing above 1e-3 kg/s by end mode, closed, maxFlow). No random draw, so a seed's layout and order stay. `SEED` lines gain `fvalves=`, `flowing=` and `retargets=` before `islands=`; the `SUMMARY` line gains `flowValves=`, `flowing=`, `regulatingValves=`, `openValves=` and `retargets=` at its end; off, both lines are as before. The `COUNTERS` line gains `valveModeChanges`, `valveFailureOpenings`, `valveBalanceRestarts`, `flowValveSolves` and `flowValvePasses`.
