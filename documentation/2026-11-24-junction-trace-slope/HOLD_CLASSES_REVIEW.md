# The hold classes after the full lane: review

Batch `2026-11-24-junction-trace-slope`. After the owner's full lane on `a8d8691b7`, 46 of 4,000 campaign seeds held. The owner approved tracing one seed per class (ten seeds) and then: "try fix more holds first". Traced by thread `hold-trace`: each seed alone on one thread, at most three runs a seed, 22 runs. Its report and logs: `.claude/worktrees/solute-t2-ab78eb/tmp/hold-classes/` (git-ignored). The mechanisms are measured unless marked; the main thread read the report against its logs' quoted lines.

## Mechanisms

| Seed (class, seeds) | Expected | What the code did | Fix form chosen |
|---|---|---|---|
| Coking 4 (E1, 22) | A rigid liquid-full tank of 890.5 kg at 753 K cracks 149 kg in one exchange; at its 1 m3 that is one dense phase at 739 K and 39.9 MPa | The exchange restates the tank as a flash at its old 753 K and 261 kPa: 19.2 m3. The refresh closes it to the wall in a liquid and gas layout, walks to 39 MPa where the two merge, and runs out of 30 iterations at 1.58e-3 | 1: an exchange states a rigid vessel at its wall volume and energy (`equilibriumAtVolume`), for the cracking and the speciation alike |
| Coking 274 (E9, 2 of 3) | A sealed tank of cracking crude at 727 K, 11.63 MPa (committed, built over three intervals): oil at about 800 kg/m3 under a gas at about 60 kg/m3 | The engine names two phases by molar volume. The gas has 5.17e-4 m3/mol, the oil 5.62e-4, so the gas is named the liquid and refused ("Liquid root absent"), outside any trial step | 2: two fluid phases are named by mass density |
| Coking 118 (E5, 2 of 3) | A tee whose other two lines are shut by the one-way rule is a dead end: no flow, at its neighbour's pressure | Its one line stands far above its velocity cap, where the transported flow has no slope in the law flow. Nothing fixes the tee's pressure (pivot 4.3e-13); every trial ends below 0 K, at every step size | 3: a junction with one open line states its continuity on that line's law flow (`y = 0`, the same equation where it has a slope) |
| Bundled 116, coking 116 (E7) | A set-flow pump whose suction line cannot feed it runs on its suction limit: 1.134 kg/s at the 10.2 kPa floor | The law pass fails from a start of 7.817 kg/s (the line carries 0.979); the limit pass converges at a head of 7.33 bar, over the 4.99 bar rise limit, so its release is right; the law pass's key repeats and is declared a cycle without being solved, 20 times | 4: a repeated pass key is a cycle only where its earlier pass converged or it would start from the same point |
| Bundled 941 (E8) | A pass-through tank holds a film of 2.84 g at 0.727 kg/s; a 20 s interval needs a handful of steps | The start reads the law flow (0.72809 kg/s), the converged test the transported flow (0.72442); the oil's capacity at 3.9 ms (0.72727) lies between: a cycle at every step of 3.9 ms or more; 1,024 attempts reach 3.8 s | 5: a port's segment is decided within the cap's saturation gap about the standing one |
| Cold 629 (E5 at the tolerance; 101, 803 read) | A three-phase crystal tank at 148.7 K, well posed | The step converges at 1e-9. The closure then holds an ln f row to 1e-11, where the differenced slope has the wrong sign (the row's rounding is 6e-15); the step is refused and halved down to 1e-17 s | 6: the closure holds its conservation rows to 1e-11 and its equilibrium rows to the step's tolerance |
| Cold 65 (E5 far; 919 candidate) | A closed pocket of two junctions holding liquid above its boiling point: it boils to less or no liquid | Pass 0 fails on the equilibrium rows at 0.158; a failed pass proposes no other layout, so it fails at every size | not built: see below |
| Bundled 431 (E6) | A tank filling with bubble-point liquid stays liquid | The phase check proposes a vapour of 1e-7 mol, under the vanishing share; that pass fails and refutes nothing; the two layouts alternate | not built: see below |
| Bundled 47, coking 505 (F) | | Clean when run alone: the full lane's wall deadline was contention between eight seeds | none |

## Why these forms

- 1 and 2: a rigid vessel's state is fixed by its amounts, energy and wall volume; the liquid is the phase that is heavier by mass. Both are forced by the physics. The law of fix 1 was run on coking 4's tank: one dense liquid, energy and amounts exact. On 274 the same law converges and its answer is refused only for the naming, which fix 2 changes. A fold of two merged phases is not needed for either.
- 3: a junction's mass is fixed, so with one open line the transported flow is 0, and that holds only at a law flow of 0. Stating the row on the law flow adds no reduction, no restart and no floor on the cap's slope.
- 4: the main thread's first reading (the release test "the wrong way round") was refuted by the thread's check: the test releases where the law asks for less than the point carries, and it is right at 116's limit point. A failed pass gives no verdict on its active set, so its key may be solved once more from a new start; the rule also covers the special case of `462742e0e`, which is removed.
- 5: the two segments' flows at a capacity differ by what the cap takes, `g = 1 - q/y` (0.504 % at 941), so a decision inside `c (1 +/- g)` has no consistent answer and the standing segment is kept. A band taken from the mode tests (1e-8) could not span 941's 0.11 % and -0.39 %.
- 6: decision D36 needs the conservation rows at 1e-11; an equilibrium row at 1e-9 changes nothing that is read.
- Cold 65 and bundled 431 change the phase active set's rules (D38, D39, D40). A fold of a failed iterate has produced a wrong accepted layout before (the refutation record, an open item of `2026-11-23-drum-island-hold`). The thread reports numbers for them first: the closed pocket's flash at its retained pressure and held enthalpy, and the phase check's margin at 431's liquid point.

## The fixes built (2026-11-24, `claude/hold-trace-c236d8`)

Built by thread `hold-trace`, one commit and one test class a fix; its report is `.claude/worktrees/solute-t2-ab78eb/tmp/hold-fixes/REPORT.md` (git-ignored). The main thread read every production diff and counted the stored results. No seed was replayed: none of the fixes is verified on its seed before the next final lane.

| Fix | Commit | Where | Test (measured by the thread) |
|---|---|---|---|
| 1, coking 4 | `7edf25cab` | `SoluteExchange.stated`: the cracking, the speciation, the solid and the salt parts state a rigid vessel by `equilibriumAtVolume` at its wall, its energy and its amounts; a bag or an open vessel keeps its TP state | `ExchangeAtWallVolumeTest` (2): coking 4's stock after the crack is one phase at 739.11 K and 39.89 MPa, the volume on the wall to 1e-9, energy to 1e-12, amounts to 1e-14, the refresh's closure at 0 iterations; with a gas space two phases stay (738.53 K, 2.789 MPa) |
| 2, coking 274 | `87669b815` | `CubicPhaseEvaluator.liquidOfTwo`, used by `DryCore.twoPhaseResult` and `CarriedCrystals.carriedSplit`; two liquids keep their molar-volume order | `PhaseNamingTest` (3): the oil (791.66 kg/m3) is the liquid beside the gas (81.52 kg/m3) by TP and by UV; a low-pressure pair is named as before; `EngineDigestTest` bit for bit |
| 3, coking 118 | `34787127b` | `StepEquations.soleConnection`, read in `nodeAccumulate`: the junction's net mass is its one open line's law flow | `JunctionSoleConnectionTest` (2): a tee with two lines blocked, started at 20 times the cap, ends at flow 0 and 93,000.000000 Pa in 17 iterations; with two lines in = out |
| 4, bundled 116 | `d9eb5e4f0` | `PassiveStepSolver.solvePasses`: `PassRecord` and `PassOrigin` in place of the set of seen keys; `seen.remove` of `462742e0e` removed | `StarvedPumpPassTest` (2): from the failed start the pump ends on its law at 0.979467 kg/s, head 4.943 bar, suction 89.66 kPa, in 3 passes; the rule's three cases. `PortRestartTest` unchanged |
| 5, bundled 941 | `268cfe45b` | `PhaseDraw.Segment.beyond`, `StepEquations.segmentBand`, `PassiveStepSolver.saturationGap`; `startSegments` and `segmentsMoved` decide through it | `SegmentBandTest` (3): 941's numbers inside the band; an uncapped port decides bit for bit as before; a pass-through tank at 3.9 ms steps converges every step for 1 s, ledger exact |
| 6, cold 629 | `025a970d0` | `InventoryEquilibrium.closureNorm`, `PhaseLayout.conservationRows` and a `wallClosure` overload | `ClosureRowKindTest` (2): equilibrium rows at 3e-10 with conservation at 0 are accepted as they stand; an energy row at 2e-11 is iterated to 1.8e-16 |

Read by the main thread:

- Fix 3 states the same root: the junction's continuity row is its net mass flow alone (`PhaseLayout.junctionRows`), and with one open line that is zero only at a law flow of zero, with or without a filter.
- Fix 5 keeps mass exact inside the band: a pinned phase asked for less than its capacity supplies the outflow, not its capacity (`PhaseDraw.Segment.rates`).
- Fix 4 solves a key at most twice in one solve, so the pass sequence stays finite.
- Fix 6 keeps decision D36: the component, energy, wall and solid rows stay at 1e-11.

The selection run (measured, once, at `c74064529`, `lane.sh head test`; the main thread counted the 671 result files): `test` 574 classes and 3,602 tests, `holdGates` 97, `columnGates` 439; 4,138 tests, 0 failures, 0 skipped. No pinned reference moved and no bound was changed. The chain-100 regression, the GameTests and the campaign are the next final lane's.

Printed results that moved against the full lane on `a8d8691b7` (every test passes; the causes are candidates, none split by a run):

| Where | Old | New |
|---|---|---|
| `BlanketDrainWorldTest`, tick 400 | share 0.004638, 104,725.5 Pa | 0.006328, 103,913.8 Pa (the same to 1e-11 up to tick 340) |
| `CrackingEngineTest`, T2 heater | 1.4040e8 J | 1.4035e8 J (-0.036 %; candidate: fix 1) |
| `PhysicalFluidTopologyTest`, upper tank's liquid | 1.01060e-5 kg | 1.00992e-5 kg |
| `GasBlanketTest`, lowest pressure | 117,667.034 Pa | 117,667.168 Pa |
| `LevelHeadTest` replay | 61 Newton solves, 38 Jacobian builds | 37 and 14 |
| `ExchangerCouplingTest`, FB 1 manual | 180 iterations | 171; temperatures, flows, shares and ledgers the same |

The rest moves at the Newton tolerance (3e-9 or less) or at rounding.

### What the fixes do not close

- Bundled 941 is expected to hold on (measured on fix 5's rig): the band ends the cycle, but a 20 s interval reaches 4.62 s in 1,024 attempts (366 line-search stalls, 125 state changes, 7 iteration limits). A liquid's capacity at a port is its start holdup over the step and counts no liquid arriving within the step: the tank drains 2.84 g per step at every step size, and at 0.1 s the capacity is 0.028 kg/s against 0.727 kg/s fed (0.729 kg/s of oil arrives, 25.7 times the capacity), so the oil is pinned and the bottom port is asked for gas. No pass returns the port to "oil marginal" while the flow is over the capacity. Counting the arrivals, as `decideSegments` does for a displaced gas, changes the segment model: its own item, not built.
- Fix 6 is not shown on a crystal tank: its test vessel holds no crystals.
- Fix 1, read by the thread: on the test's crack the inventory's energy changes by -5.083e7 J where the reaction heat is 6.305e7 J; the difference is H(after) - H(before) at the vessel's T and P, 1.222e7 J. Candidate, not checked by the main thread: that is the plan's heat taken at the vessel's temperature on enthalpies without formation energy.
- Cold 65 (measured on a scratch test): the closed pocket's own equilibrium at its held enthalpy and retained pressure is the committed state (114.928 K, liquid 6.57 % of the moles); the failed pass's last iterate stands at 111.6 K with 5.2 %, which is no equilibrium of what the pocket holds. The liquid is not vanishing.
- Bundled 431 (read from the trace): the proposed gas is over the vanishing share by volume (5.6e-6 to 6.2e-6 against 1e-6) and under it by moles (6e-8); a vessel that is neither open nor rigid needs both under the bound to drop it, so neither the check nor the failed pass folds it.
- The pump's start of 7.817 kg/s (read): `PassiveStepSolver.lawFlow` gives a mover the smaller of its set flow and its line's velocity cap, beside a series line carrying 0.979 kg/s.

## The one-valve exchanger bypass (work item 7, `c74064529`)

The owner, 2026-11-24. Removed: `ExchangerRelay.PhysicalBypass`'s two short constructors and `paired()` (the feed tap is required, the product tap with a controller, the passage valve above 0 and not the bypass valve); in `PassiveStepSolver.couple` the `paired` flag and the one-valve target; the absent-tap tests of `mixing`, `ExchangerCoupling.streamWithFeed` and `HeatPresentation`. `ExchangerCouplingTest`: the helper `physicalTrim` and its two tests go; their assertions are held by `pairedValvesSplitRealFlowAndHoldTheMixedOutletOnBothCircuits` and `pairedTrimHandlesReverseFlowSignalLossAndExactShutoff`, and the loss of the actuator is kept on a pair as `aPairedStationThatLosesItsActuatorKeepsItsPassageAndLedger`. The two rig copies in `tools/drum-hold-replay/rigs` lose the same methods. No pinned number of a paired test moved; one printed counter did (the table above), in a run that fixes 4 to 6 share. Left: the product tap stays nullable for a station that is not ready; the client's `paired` flags (`ExchangerFigure`, `ExchangerOverview`, `HeatControlColumn`) and the code guide's sentence.

## For the owner, not part of the fixes

- Design pressure and temperature: sealed cracking tanks reach 11.6, 9.4 and 50 MPa with nothing to relieve or rupture them. The owner, 2026-11-24: another work package.
- The cracking rate: at 753 K the plan cracks coking 4's stock at 17.3 kg/s of 890.5 kg, 2 % a second; one exchange converts 17 % of the tank. Read from `CrackingPlan.rate`; whether the rate is as meant was not checked against the batch that set it.
- The campaign's classifier names coking E1 "interval-start rate pass does not converge"; it is the interval-start refresh closure.
