# A deposit step keeps its line: plan (proposal A)

2026-12-01. Owner: "Go with A, and add the missing test". Review: [FOULING_STEP_COLD_RESTART_REVIEW.md](FOULING_STEP_COLD_RESTART_REVIEW.md).
Branch `claude/test-world-column-startup-53c7e0`. Read in the code at `e0f7742ac`; nothing here was run.

## 1. What a deposit step changes in the compiled line (read)

`PhysicalFluidTopology.compile` (968 to 971), for a heat side at level n (`rf = n × FoulingLaw.STEP`, 5e-5 m²K/W a step):

| Part of the pipe | Clean | At level n |
|---|---|---|
| `sections` | `device.geometry` | `geometry.narrowed(FoulingLaw.thickness(rf))`: the bore less 2 × 5e-5 m a step (0.1 mm) |
| Exchanger, kettle tubes, still water (`HeatSide`) | `Films.DEFAULT` | `Films.DEFAULT.fouled(rf)` (in `HeatSide.shape()`) |
| Air cooler (`AirCooled`) | `AIR` | `AIR.fouled(rf)` (in its shape) |
| Convection coil | `CONVECTION_U × area` | `area / (1/CONVECTION_U + rf)` (its shape's `conductance`) |
| Radiant coil, exhaust coil | the law | the same law; the passage alone narrows |

So proposal A as first worded ("`Identity.line()` leaves the films' deposit out") is not enough: the bore moves at every
step of every law, and a fired coil's law does not hold its deposit at all. A pipe does not know its clean bore, and
adding it (or a level) to `Pipe` or to a law is a saved state field. **Ruled out:** any new saved field; a looser
`sameLine` for every pipe (it would also excuse a re-bored pipe and a heater's new set point, which the owner has not
decided); a tolerance on the bore.

## 2. The rule

A heat side whose registration is queued again unchanged (a restate) is the same line in the replacement, whatever its
bore's diameter and its heat law's coefficients; the replacement then carries its junction states and its committed
interval, restated on the new pipes. Only those pipes are excused, and only for those two things. Everything after the
replacement sees one set of pipes, so no reader of `sameLines` changes (`PassiveIntervalSolver.replayStart`,
`PassiveStepSolver` 282, 422, 1762, `OneWayClosures` 209).

Physics: the wall takes 5e-5 m²K/W more and the bore 0.1 mm less. On a 50 mm passage at a fixed pressure difference the
turbulent flow falls by (49.9/50)^2.5, 0.5 %. The committed point is the next job's start, as it is across a valve's
new target. A heat law holds no state between slices (its wall, firing and reads are slice inputs, `HeatLaw`), so
nothing of the old law needs carrying. Nothing is booked: junction contents are kept where today they are dropped.

## 3. Changes

1. `science/fluid/network/PassiveNetwork.java`
   - `Pipe.Identity.sameFitting(Identity other)` (package-private): true when the two are equal in `id`, `first`,
     `second`, `control`, `blockedDirections`, `filter`, `firstPort`, `secondPort`, `forbiddenDirections` and
     `actuatorArea`; `sections` have the same count and each pair is equal in `length`, `roughness`, `minorLoss` and
     `channels` (the diameter free); `heat` is null on both or of the same class on both.
   - `static boolean sameLines(PassiveNetwork a,PassiveNetwork b,Set<Long> restated)`: node ids equal in order (as
     `PassiveStepSolver.sameLines`), the same pipe count, and for each index `sameLine`, or `restated` holds the pipe's
     id and `sameFitting`. With an empty set it is `sameLines(a,b)`.
   - `static PassiveNetwork onPipes(PassiveNetwork graph,PassiveNetwork from,Set<Long> ids)`: `graph` with each pipe
     whose id is in `ids` replaced by `from`'s pipe at the same index (ids equal, else `IllegalArgumentException`);
     reservoirs and scheduled transfers kept; `graph` itself when `ids` is empty.
2. `science/fluid/network/PassiveIntervalSolver.java`: `Result.onPipes(PassiveNetwork from,Set<Long> ids)`: the same
   result with `graph` → `PassiveNetwork.onPipes(graph,from,ids)`, every other component as it is (the canonical
   constructor, as `IslandSets.result` builds one).
3. `runtime/fluid/IslandCoordinator.java`: `Replacement` gains `Set<Long> restated` (pipe ids; `Set.copyOf`, never
   null); the three shorter constructors and a four-argument one pass `Set.of()`. Not saved, not on the wire.
4. `runtime/fluid/PhysicalRegistry.java`, in the batch apply (after `changed` is complete, about 547 to 596; the
   replacement is built at 659): collect `restated`: for each `changed` entry with a present registration `after` and an
   active `before`, where `after.device().equals(before.device())`, `after.spec().equals(before.spec())` and
   `Integrity.kind(after)==Integrity.Kind.HEAT_SIDE`, add `PhysicalFluidTopology.sideIdentity(id)`. Give each
   replacement the ids of that set whose pipe its graph holds.
5. `runtime/fluid/TopologyChange.java`, 110 to 113: the filter reads
   `PassiveNetwork.sameLines(old.graph,replacement.graph(),replacement.restated())`. For the one original found:
   `var from=PassiveNetwork.onPipes(IslandSets.graph(old.graph,old.model,own),replacement.graph(),replacement.restated());`
   `graph=PassiveNetwork.withJunctionStates(replacement.graph(),from,own);`
   `carried=old.lastResult.map(r->IslandSets.result(r,old.model,own).onPipes(replacement.graph(),replacement.restated()));`
   Extend the comment above it: a restated heat side's deposit step is the same line (this batch).

No change to `Identity.sameLine`, `line()`, `identity()`, the codec, any format, any `en_us` key.

## 4. Pitfalls

- A pipe's id is not its device's: a side's pipe is `PhysicalFluidTopology.sideIdentity(device)`.
- `withJunctionStates` throws unless its two graphs are the same lines: swap the restated pipes into the old graph first.
- Swap only the restated pipes. The other pipes of the committed result keep their dispatched controls (a planned valve
  target, a drive's speed), which later readers of the result read.
- `flowKey` (`PassiveIntervalSolver` 618) is by pipe id and blocked directions: unchanged by the swap.
- The registry's `changed` also holds port grows and moves, placements and removals: they are not restates of a heat
  side and must not enter the set. A flowmeter's restate is of its host pipe (not a `HEAT_SIDE`): not in the set.
- A batch may hold a restate and another edit of the same island: the other pipes still need `sameLine`, so a real
  structure change still starts cold.
- A certified island is materialised before the replacement (`aligned`); it has a last result and carries the same way.
- `Replacement` is built in tests by its short constructors: keep them.

## 5. Tests

New class `src/test/java/com/wormzjl/icheme/runtime/fluid/FoulingStepCarryTest.java`, on `EventPathWorld` (placement by
`registry.submit`, as `EventPathWorld.place`; a side device as `ExchangerCouplingTest.side`; the walls' facts by
`ledger.integrity(Map.of(side,new WorldTopologyLedger.IntegrityFacts(0,rf,false)))`, as `HeatSideTopologyTest` 193; a
restate as `FluidWorldAuthority.restate` does it: the side's registration again at revision + 1 through
`registry.submit`).

1. `aDepositStepKeepsTheLinesContentsAndItsCommittedInterval`: a hot water generator (358.15 K), a pipe, an air cooler's
   process side (`HeatUnit(AIR_COOLER, PROCESS, area, 0)`, fans off), a pipe, a void; run until the island has committed
   at least 10 intervals with flow. Record the island's id, its side's flow and each junction's temperature and water
   share. Set the facts to 5e-5 (level 1), submit the restate, tick until the event has applied. Assert on the island
   that now holds the side: another id; `lastResult` present; the side's pipe bore 1e-4 m less and its law's films
   fouled; each junction's temperature within 1e-9 K of the recorded one and its composition's shares equal (no
   nitrogen placeholder at 298.15 K); then run 200 ticks: `w.held` empty, the island committed to within one cadence of
   the online tick, the side's flow within 1 % of the recorded one and below it.
2. `aFiredHeatersCoilsKeepTheirLineThroughADepositStep`: the same through a radiant coil and its convection coil
   (`HeatSideTopologyTest.coil`, partners of each other), the facts set on both: both carry (the radiant coil's law is
   unchanged and its bore narrows; the convection coil's conductance falls to `area/(1/CONVECTION_U+5e-5)`).
3. `aHeatSidesNewControlStillStartsItsLineAgain`: the same line; an edit that changes the side's control (not a
   restate). Assert the replacement has no last result (today's rule, kept: the scope is the deposit).
4. `PassiveNetwork` level, in the same class or `PassiveNetworkTest` if one exists: `sameLines(a,b,Set.of())` equals
   `sameLines(a,b)`; a narrowed, fouled pipe is the same line only with its id in the set; a pipe with another length
   or another law class is not, with its id in the set.

Do not run test 1 or 2 without the fix (AGENTS.md: no run with a fix off). That they fail without it is the review's
item 3: no last result and nitrogen at 298.15 K, measured in the owner's save.

Runs, in this order, each alone, never while a dev client runs (check for the `fml.modFolders` java process first):

- `./gradlew --offline --max-workers 4 testClasses` (compiles).
- `node tools/merge-lane/affected.mjs select` and run exactly the classes it names, by task
  (`test`, `holdGates`, `equipmentGates`, `columnGates`), each `--tests` filter after its own task name, with
  `--offline --max-workers 4`. `LanguageFilesTest` and `UnitTextTest` are not run.
- `fluidSolverRegression` if the selection marks it due (`PassiveNetwork` changed): chain-100 must be exact.

No GameTest, no campaign, no lane: the final lane's.

Expected to move: nothing printed and no reference (the new path runs only at a restate). A moved reference is
reported with its old and new value, not accepted.

## 6. Documents (same commit as the code)

- `documentation/reference/code-guide/integrity.md`, step 5 of the main flow and the row of `Integrity.flushAndRestate`:
  the island carries through a level step.
- `documentation/reference/code-guide/runtime-engine.md` or the chapter that holds `TopologyChange` (find it by the
  class map): the carry's rule with the restated set.
- This batch's `README.md`: a history line (commit, tests run, counts).

## 7. Done

- The four tests pass; the selection passes; chain-100 exact where due.
- `git diff` holds only the files of sections 3, 5 and 6.
- One commit on the branch, not pushed. No merge, no version, no changelog (the merge's).
- Reported back: the commit, each run's command and counts, anything that moved, anything left open.

## 8. Left open (not in this package)

- A heat side's new control, a re-bored pipe and any other edit that keeps the fittings still empty the line. Whether
  those carry too is an owner decision.
- The first rebuild's trigger in the owner's world (tick 15 637), the cold job against the wall budget, the coke jump
  after a restart, the brine nozzle's `OVERDRAWN`.
