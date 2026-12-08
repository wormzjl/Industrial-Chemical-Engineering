# Fix plan: a flow valve above a filling tank (2026-12-08)

**Outcome (2026-12-08):** the owner chose O4 and it is built; the test world is green (`O4_BUILD_REVIEW.md`). The
text below is the proposal as written before the build.

A proposal for the owner. Nothing is built. Labels: **measured** (a run or the trace), **read** (code), **toy** (the
pocket model of `../2026-12-08-valve-law/SEED156_HOLD_REVIEW.md`), **candidate** (not shown).

## 1. The defect

- **Expected.** A generator fills a tank through its liquid port at 0.52 kg/s. A flow valve on the line into that
  tank's vapour port points down, so it passes nothing upward. The tank's pressure rises from 1.04 bar to about 2.3 to
  2.4 bar and the fill stops. The valve stands closed against about 1.3 bar; the empty tank above stays empty.
- **The code** (measured): the island holds at tick 2,861, "Phase/device active-set cycle", once the tank passes about
  1.03 bar. The solver is `main`'s.
- **The proof before the fix** (measured): `FlowValveAboveFillingTankTest` builds the world block for block and fails
  with that hold, the same tick, island and reason counts. It is commit `3da5bfd7f` on branch
  `claude/valve-law-seed156-5d1cc1`, red, and not merged anywhere.

## 2. Two causes, both needed (measured and read)

1. **A fluid nothing delivered.** The junction above the valve holds 5.85 kg of the generator's crude. No flow ever
   reached it. `PassiveNetwork.mintJunctions` marks an undriven junction as a placeholder only when it was built on
   an empty vessel's ambient; one built on a fluid the island holds keeps that fluid as its guess. A guess is meant
   to wash out in 0.05 s of flow. In a dead end nothing washes it out.
2. **A column decided by roundoff.** The valve's line stands in the tank's vapour (22 Pa over 1 m) or in that crude
   (1,640 Pa). At rest the choice follows the sign of a drive that is zero, so it flips from pass to pass.

With both, the open valve at zero flow passes the tank's pressure up to the junction on one column and reads a
forward head on the other: the line above is reopened, the valve closes, reopens, and the pass key repeats.

## 3. What each change touches (measured, 199 flow-valve seeds, `REACH_COUNT_REVIEW.md`)

| Change | Count | Share |
|---|---|---|
| O4: undriven junctions that keep a guessed fluid | 265 junctions, 294 kg, in 138 island compiles | 13 % of the 2,085 junctions sized; 19 % of the 723 compiles |
| O3: column choices on one-way lines that are not the upstream end's, with more than 1 Pa between the two | 337 | 2.3 % of the 14,502 free choices |
| O1: solve starts where a flow valve's upstream side is sealed and the valve starts open or regulating | 523 | 4.4 % of the 11,875 flow-valve starts |
| Lines at rest whose column flipped beside a junction step above 100 Pa | 107 accepted solves | 0.55 % of 19,433 |

The counts are per compile and per pass, not per distinct junction or line: a junction compiled again counts again,
its mass too. The O4 counter takes every junction that is undriven at the compile and built on a fluid the island
holds. It does not split seed 156's kind (a dead end no flow reaches) from a junction at rest between ends that hold
fluid, where the kept fluid may be the right content.

## 4. The options

| | O4: the junction's content | O3: the column | O1: the start rule |
|---|---|---|---|
| The change | A junction the island's balance leaves undriven is a placeholder, whatever it was built on | A one-way device's line stands in its upstream end's column | A one-way flow valve starts closed when its upstream side is sealed (D58 extended) |
| What forces it | For seed 156's kind, physics: a placement puts nothing in a junction, and nothing washes a guess out of a dead end. For the other undriven junctions it is not shown. Two readings stand (below the table) | The mod's one-way rule: nothing enters such a line from downstream | Nothing forces it: it is a choice among consistent states |
| Structure | Removes a condition in `mintJunctions` (one rule for every undriven junction) | Adds a case to the column choice | Adds a case to a start rule |
| What it changes today | The sentence of D46 and D55 "one built on a fluid the island holds keeps that fluid as its guess" | Nothing an owner decision states | The scope of D58 |
| Toy | Solves every step; one reopen and a second solve on the way | Solves every step; one reopen on coarse steps | Solves every step; no reopen |
| What moves | 265 junctions per 199 seeds hold the ambient instead of 1.1 kg each; the first flow that reaches one is then a booked mint | 337 columns per 199 seeds | 523 solve starts per 199 seeds |
| Saved format | None (the placeholder flag is in the checkpoint already, read) | None | None |

Not options: the valve row with or without a one-way branch (toy: singular; `../2026-12-08-valve-law/VALVE_LAW_PLAN.md`
section 11); the review's O2 (it ignores the junction's content as a supply, which physics does not allow).

**The two readings of a fluid-built junction (O4 is the owner's ruling).**

- **Today's code, option (z4) of 2026-11-25** (`../2026-11-27-port-lines-and-desalter-unit/README.md`): a junction
  built on an empty vessel's ambient is a placeholder that takes what first reaches it. It answered "no nitrogen in
  the system": fittings built on nitrogen had sent it into the vessel. A junction built on a fluid the island holds
  "keeps that fluid as its guess, as before". The records of that batch show no weighing of the wider rule and no
  reason against it (read by a search of its documents, not in full).
- **`AGENTS.md`:** "A junction built on an empty line is filled when flow first reaches it. That fill is a mint."
  Seed 156's junction stood on an empty line and was filled at the compile, with no record.

A placeholder holds a pressure and no fluid, so O4 puts no nitrogen back into a line.

## 5. Recommendation

**O4 as the fix, built against the red test world.** For seed 156's kind it removes the cause that is wrong on its
own: a dead-end junction holding 5.85 kg that no flow delivered and no record books. It deletes a special case
instead of adding one. Whether it is right for every undriven junction is not shown; the build's first step is to
split the 265 by kind before anything changes. The ruling is the owner's.

- **Not shown:** that O4 alone turns the test world green. In the toy the step still passes through one reopened
  solve, and the real run failed in that kind of solve in ways the toy does not model (13 of 20 failures). If the
  test stays red with O4, the thread reports; it adds no second change on its own.
- **O3** then stands as the next candidate, alone or with O4. It also bears on the flicker of the last row of
  section 3, which O4 does not touch.
- **O1** is not recommended: it selects a state by rule where O4 and O3 remove a cause.

## 6. Build outline for O4 (one thread, Opus high; the brief is written after the owner's choice)

0. Before any change: split the 265 by kind with the probe of `3ee695412` extended (a dead end, or a junction
   between ends that hold fluid), on the same 199 seeds. If the second kind is common, report before building: the
   rule may need to be "undriven and no open line to a fluid" instead of "undriven".
1. `PassiveNetwork.mintJunctions` (lines 121 to 133): mark every unsized junction with `mint.placeholders()[i]`,
   dropping the test `built.inventory().placeholder()`. Restate its comment and the one at `PhysicalFluidTopology`
   843. Read first what else reads a junction's built guess (`sizeJunctionHoldups`, `StartSeeds.arrivingPhases`,
   `StartSeeds.minted`) so that a placeholder built on a fluid is taken and booked as one built on the ambient is.
2. Expected: the test world passes: no hold, no flow through the valve, the upper tank empty, and the junction above
   the valve a placeholder with no stock. The test ends at tick 3,400: past the reopen, before the end state near
   2.3 bar. Its flow and empty-tank assertions have never run, and the end state needs a later end tick in the fix
   run.
3. Conservation stays exact: the mass no longer placed at a sizing was never booked (D46); a later first arrival is
   one `MINT` record at the fitting.
4. Tests: the test world's class; then the classes `affected.mjs select --since <start>` picks. Every moved reference
   is listed with its old and new value. A `FULL` line is reported, not run.
5. One 200-seed quick check with flow valves on, without seed 156 (its proof is the test world): the clean count
   stays 199 and `refused=0`.
6. Documents: this folder, the code guide's fluid-step chapter, `CHANGELOG.md` at the merge.
7. Pitfalls: a junction undriven at the compile but reached later must start as the ambient placeholder does today
   (the 812 kg nitrogen case of D55 is the precedent); a replacement of one structure carries junction states
   (`withJunctionStates`) and must not turn a carried fluid into a placeholder; in the reopened solve the first
   pass still sends vapour up the open valve, now into a placeholder, so read where a placeholder's take is decided:
   a pass that is undone must book no `MINT`.

## 7. Open, not part of this fix

- The flicker: 107 accepted solves where a line at rest changed its column beside a junction step above 100 Pa.
- Whether a campaign of the lane turns the flow-valve option on. Without it only the test world guards this hold.
- The in-line option's holds (seeds 55 and 70, batch `2026-12-08-hold-fuzz-in-line`).
