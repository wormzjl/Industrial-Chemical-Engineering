# The hold classes after the full lane: review

Batch `2026-11-24-junction-trace-slope`. After the owner's full lane on `a8d8691b7`, 46 of 4,000 campaign seeds held. The owner approved tracing one seed per class (ten seeds) and then: "try fix more holds first". Traced by thread `hold-trace`: each seed alone on one thread, at most three runs a seed, 22 runs. Its report and logs: `.claude/worktrees/solute-t2-ab78eb/tmp/hold-classes/` (git-ignored). The mechanisms are measured unless marked; the main thread read the report against its logs' quoted lines.

## Mechanisms

| Seed (class, seeds) | Expected | What the code did | Fix form chosen |
|---|---|---|---|
| Coking 4 (E1, 22) | A rigid liquid-full tank of 890.5 kg at 753 K cracks 149 kg in one exchange; at its 1 m3 that is one dense phase at 739 K and 39.9 MPa | The exchange restates the tank as a flash at its old 753 K and 261 kPa: 19.2 m3. The refresh closes it to the wall in a liquid and gas layout, walks to 39 MPa where the two merge, and runs out of 30 iterations at 1.58e-3 | 1: an exchange states a rigid vessel at its wall volume and energy (`equilibriumAtVolume`), for the cracking and the speciation alike |
| Coking 274 (E9, 2 of 3) | A sealed tank of cracking crude at 727 K, 11.63 MPa (committed, built over three intervals): oil at about 800 kg/m3 under a gas at about 60 kg/m3 | The engine names two phases by molar volume. The gas has 5.17e-4 m3/mol, the oil 5.62e-4, so the gas is named the liquid and refused ("Liquid root absent"), outside any trial step | 2: two fluid phases are named by mass density |
| Coking 118 (E5, 2 of 3) | A tee whose other two lines are shut by the one-way rule is a dead end: no flow, at its neighbour's pressure | Its one line stands far above its velocity cap, where the transported flow has no slope in the law flow. Nothing fixes the tee's pressure (pivot 4.3e-13); every trial ends below 0 K, at every step size | 3: a junction with one open line states its continuity on that line's law flow (`y = 0`, the same equation where it has a slope) |
| Bundled 116, coking 116 (E7) | A set-flow pump whose suction line cannot feed it runs on its suction limit: 1.134 kg/s at the 10.2 kPa floor | The limit pass converges; the release test hands the pump back to its law, which pulls the suction to 1.3 Pa; the pass key repeats: a cycle, 20 times | 4: the suction limit is kept while the pump's law asks for more than the suction supplies |
| Bundled 941 (E8) | A pass-through tank holds a film of 2.84 g at 0.727 kg/s; a 20 s interval needs a handful of steps | The start reads the law flow (0.72809 kg/s), the converged test the transported flow (0.72442); the oil's capacity at 3.9 ms (0.72727) lies between: a cycle at every step of 3.9 ms or more; 1,024 attempts reach 3.8 s | 5: a port's segment is decided on one flow, with a band |
| Cold 629 (E5 at the tolerance; 101, 803 read) | A three-phase crystal tank at 148.7 K, well posed | The step converges at 1e-9. The closure then holds an ln f row to 1e-11, where the differenced slope has the wrong sign (the row's rounding is 6e-15); the step is refused and halved down to 1e-17 s | 6: the closure holds its conservation rows to 1e-11 and its equilibrium rows to the step's tolerance |
| Cold 65 (E5 far; 919 candidate) | A closed pocket of two junctions holding liquid above its boiling point: it boils to less or no liquid | Pass 0 fails on the equilibrium rows at 0.158; a failed pass proposes no other layout, so it fails at every size | not built: see below |
| Bundled 431 (E6) | A tank filling with bubble-point liquid stays liquid | The phase check proposes a vapour of 1e-7 mol, under the vanishing share; that pass fails and refutes nothing; the two layouts alternate | not built: see below |
| Bundled 47, coking 505 (F) | | Clean when run alone: the full lane's wall deadline was contention between eight seeds | none |

## Why these forms

- 1 and 2: a rigid vessel's state is fixed by its amounts, energy and wall volume; the liquid is the phase that is heavier by mass. Both are forced by the physics. The law of fix 1 was run on coking 4's tank: one dense liquid, energy and amounts exact. On 274 the same law converges and its answer is refused only for the naming, which fix 2 changes. A fold of two merged phases is not needed for either.
- 3: a junction's mass is fixed, so with one open line the transported flow is 0, and that holds only at a law flow of 0. Stating the row on the law flow adds no reduction, no restart and no floor on the cap's slope.
- 4 and 5: an active-set decision must read one quantity on entry and on release.
- 6: decision D36 needs the conservation rows at 1e-11; an equilibrium row at 1e-9 changes nothing that is read.
- Cold 65 and bundled 431 change the phase active set's rules (D38, D39, D40). A fold of a failed iterate has produced a wrong accepted layout before (the refutation record, an open item of `2026-11-23-drum-island-hold`). The thread reports numbers for them first: the closed pocket's flash at its retained pressure and held enthalpy, and the phase check's margin at 431's liquid point.

## For the owner, not part of the fixes

- Design pressure and temperature: sealed cracking tanks reach 11.6, 9.4 and 50 MPa with nothing to relieve or rupture them. The owner, 2026-11-24: another work package.
- The cracking rate: at 753 K the plan cracks coking 4's stock at 17.3 kg/s of 890.5 kg, 2 % a second; one exchange converts 17 % of the tank. Read from `CrackingPlan.rate`; whether the rate is as meant was not checked against the batch that set it.
- The campaign's classifier names coking E1 "interval-start rate pass does not converge"; it is the interval-start refresh closure.
