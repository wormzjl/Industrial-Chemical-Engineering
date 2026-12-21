# Catalyst and trickle-bed batch: handoff

Written by the main thread on 2026-12-12 at the owner's word ("wrap and handoff when this round of work is done, and state the remaining tasks clearly"). It says where the batch stands, what is left, in order, and what a new main thread must know before it acts. The plans stay the source for every detail: [CATALYST_WORK_PLAN.md](CATALYST_WORK_PLAN.md) (packages, files, numbers), [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) (rows T1 to T17), [README.md](README.md) (the owner's words, the history).

## 1. Where the batch stands

STATE-PLACEHOLDER

## 2. Rules of this batch (the owner's, 2026-12-11 and 2026-12-12)

- Nothing of the batch merges into `main` before the whole batch is done; the packages meet on the batch branch `claude/happy-cori-ebbcfb`; one merge to `main` at the end, on the owner's word. No push, no version bump without it.
- A thread's finished branch merges into the batch branch without asking and with no test run on the merge. Format numbers are taken on the batch branch (work plan 1.4).
- A reactor only simulates what the player set up: no solving against a target, no auto sizing, no built-in temperature mode. The main thread's own additions are listed to the owner.
- Catalyst loaded in a reactor is a bulk solid with one state per zone, not items; it unloads as items of one mixed kind; a zone takes whole 100 kg items and the rest of its height is inert. Inert layers are no zone, not in the model, not an item.
- A bed section is one bulk in the simulation: one catalyst state per zone, no slices.
- A reactor holds little memory (plan T17): designed for about 1,000 loaded reactors.
- Before a new thread starts, an idle linked thread that fits takes the task.
- The rule against a test suite beside a dev client is removed (on this branch's `AGENTS.md`; `main` still states it until the batch merges).
- Choices made: reactor designer B, catalyst shop A, Overview B; the pilot look is the steel frame, approved on its renders ("Yes, record it").

## 3. Remaining tasks, in order

REMAINING-PLACEHOLDER

## 4. Questions open to the owner (none blocks a task above unless it says so)

1. Rename `BedSolve`? The owner asked "it's a kinetics simulator, why needs solving?"; it is one forward march with no target. Offered: "bed run" or "bed march". No answer yet.
2. A burnt chelated catalyst stays standard: rejuvenation has no law (C1.5).
3. Pressure drop does not grow over a run: deposits between pellets and the crust are not modelled (the bed's void is the pellet's).
4. The silica-alumina cracking kernel against Mohanty's plant yields (diesel 64.5 against 50.5, naphtha 4.8 against 15.8): a named difference, pinned as a reference, not a band.
5. Metals covering the acid support are not modelled (Kobayashi 0.80 and 0.59 against dilution 0.96 and 0.79).
6. The test heap thread's two findings, not built: the geometry caches' bounds ignore the heap (up to about 530 MB); `NetworkPhaseEngine` keeps a flash workspace per instance in a thread-local (98 on one thread, 6.1 MB stale).
7. The reactor's outlet stream is 17 kB dense; a carrier set per tag would make it about 8 kB, exact, but touches the cycle and the network's stream conversion: left for W2.
8. The pilot look's eight departures from its specification (work plan, section 6) and the one least-support rule: mine, open to veto.
9. Earlier lists still open: K2's ten unsourced values; K3's own values (its review, "Values taken here"); the boiler valve top 101 against 111.1 bar; the corpus gate's six boiler images; gamma alumina's 400 m²/g limit; vapour-phase hydrotreating has no law; P0b's capture rewrite; the recalled values of work plan section 11.

## 5. What a new main thread must know

- Work only in the batch worktree `.claude/worktrees/clever-ishizaka-51f66a`; the main checkout stays on `main`, untouched. Scratch is in its `tmp/` (`tmp/INDEX.md`).
- Two Gradle lanes on the machine. Read the process list before saying "a lane is free" (`java.exe` with `gradle-wrapper` in its command line; the worktree is in the path). The owner's own dev client is not one of the two.
- A thread's tests: `testClasses`, then `node tools/merge-lane/affected.mjs select --since <its last pass>`, the PICK lines only; FULL is reported, not run. `LanguageFilesTest` and `UnitTextTest` wait for the translation commit.
- A sub-thread cannot be started on a turn the owner did not begin; reuse the linked threads (ids in section 1). After a compaction the session tools are deferred: load them with a tool search before calling.
- Working copies are CRLF: edit with the Edit tool or a node script that keeps the line ending (examples in `tmp/catalyst-research/*.mjs`); never `sed -i`.
- The law check: `tools/catalyst-law/law.mjs` (one state per bed is its default); the fixture is written only by `--fixture`; `records.mjs --check` verifies the records against it.
- A model's look is the main thread's work, from references, never delegated on a short brief. A preview without Gradle is possible when both lanes are taken: `tmp/pilot-look/` holds the `javac` class path, the sheet driver and the montage script used for the pilot renders.
- The merge into `main` (work plan, section 10): `merge-prep` skill, the translation commit, the final lane once, C1's and W2's GameTest batches by name, an in-game check offered to the owner, sourcing of the unsourced values before it.
