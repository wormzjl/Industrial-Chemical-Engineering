# BOOKED-TAKE: the take is a mint, booked (Route B), in three steps with two checks before any code is stripped

Owner, 2026-11-29 22:56: **"Yes, it is a mint"**: a take is a mint like a compile's. What the owner was told: the take
stays as built and no vessel is ever debited; where the line's source is a generator or a port the source pays by one
boundary record; where it is a vessel the fill is a declared record at the fitting, not paid for. A yes starts, in this
order, before any code is stripped: the ring's baseline, the port record against V-101's account, then the build.

You are the same thread (Opus high). Rules as `DONOR_PAYS_PLAN.md`: one Gradle run at a time, `--tests` by class or
method, `--max-workers 4`, no `--rerun-tasks`, no gate or bound change outside this batch's own new gates, no push, no dev
client, expectations written before each run, a commit at every stop. Commit this brief as
`documentation/2026-11-27-port-lines-and-desalter-unit/BOOKED_TAKE_PLAN.md`; report in `BOOKED_TAKE_REVIEW.md` there.

## Step 1: the ring on the take as built, full buffers (one run; a new rig's baseline)

- The scratch pattern of G4's baseline: a branch `claude/booked-take-ring-baseline-scratch` from the batch head, the four
  production files as at `498fc3963`, a probe method on G3's rig that asserts nothing about a bill or closure, committed
  there; one run of that method; back to the batch branch.
- Prints per slice: seconds advanced, accepted and refused substeps with reasons, the tank's mass, the pump's mode and
  flow, each fitting's mark, mass and state.
- Expectations first. The parent's: at the pump's start (slice 10) the three fittings take 39.15 kg of water each, 117.5 kg
  in all, with nothing booked; the tank keeps its 10 kg (plus the slice's 1 kg); the pump primes and the ring runs near
  the 49.4 kg/s G3 measured on 1.667 kg buffers.
- **Verdict:** passes = every slice commits whole, the pump primes and the ring flows above 1 kg/s to the end.
- **If it holds or does not prime: stop and report.** Route B then fails K3 on the take's own hydraulics. No fix.

## Step 2: a port root's record against its account (reading; a run only if named below)

Read by the parent (`DesalterCut.java` at the batch head): `booked` (402-428) sums every EXCHANGE record at a port node;
`credit` (432-454) takes a generator port's from the account by `PortAccounts.take`: each component clamped at zero, an
overdraw counted and logged (`desalter status=OVERDRAWN`), `energy -= joule` in full, tags only where the result carries
tag boundaries; `give` (327-343) bounds the plan's flow by the account over the slice times `TAKE_MARGIN`, not a record.
Answer, R or C:
1. On the port line (island 1587's line; `PortLineFirstOpeningTest`; the desalter tests whose port islands hold
   placeholders, `DesalterOperationTest:85-99` and the field world test): what does the outlet's account hold at the first
   opening, and what would the take's record be there (the fittings rooted at that port, by the rule)? A ratio per case.
2. If the record exceeds the account: what `take` clamps, what the island then holds unpaid, which test asserts
   `overdrawn == 0`.
3. Energy and tags: the account is debited the record's energy in full even where moles are clamped; a taken buffer
   carries no tags (your step 0), so the account keeps the salt of what left. In numbers on the port line: how wrong
   does that leave the account's temperature and its salt per kg?
4. Is a port node's EXCHANGE from a take distinguishable from its plan's flow by any reader (the outlet law's credit log,
   `rate`, `room`)? A take's record would enter the log as a gift of that slice.

**Then stop and send the parent the answers (a decision required: at most 25 lines).** The parent chooses between: a port
pays as a generator does; a port pays up to its account and the rest is declared at the fitting; a port never pays (a
port-rooted take is declared at the fitting, the account untouched). Do not start step 3 before the answer.

## Step 3: the build (after the parent's answer on ports)

**The rule.** A take is a mint (owner, 2026-11-29). The take's arithmetic and the buffer it writes are exactly the take as
built at `498fc3963`: the restated junction from `sizeJunctionHoldups`, untouched. No vessel is restated. So no state of
any node differs from the take as built, and **every printed reference of every existing test must be unmoved to the
last digit**; a moved digit is a defect of the build, to be found, not explained.

**The records** (into the island positive):
- per fixed root that pays (a generator; a port as the parent answers): one EXCHANGE at the root of its share of each
  buffer's moles and energy (share by `rootsOf` / `walk`, times the buffer's own inventory, so the records sum to the
  buffers exactly);
- per taken fitting: **one** record at the fitting of what no root paid, less what the placeholder held (its ambient):
  moles and energy, net. No separate FLUSH: a mint replaces the content, as a compile's does, and `Releases` then sees no
  gas release at a fitting. Its kind: read every use of `BoundaryTransfer.Kind` first (switches, codecs, saved or sent
  forms). If an appended kind `MINT` costs no format row and about ten lines outside the term, add it; else EXCHANGE.
  Say which and why. Two readers decide it, read them first:
  - **The two gates that failed must count the record with no gate change:** the GameTest's `Ledger`
    (`DenseFluidGameTests.java:125-158`, sums every boundary's moles and energy) and the campaign's closure (`HoldFuzzTest`
    440-471 in the lane's copy: which kinds and which nodes does it sum?). A kind or a junction-node record that either one
    filters out leaves that gate red: then the record takes the form they do count.
  - **The certificate:** does `IslandCertificate:133` key on the kind FLUSH or on any material record at a node that is not
    fixed? Under the chosen kind the take's interval must still get no certificate.

**What leaves** (against the batch head): in `StartSeeds.bill` the payers, `TAKE_SHARE`, `TAKE_FLOOR`, the cap, the
halving loop, the give-back paths (`untaken`, the "every take given back" branch), `owned`, the buffer re-minted from the
roots' streams, the payer seed line of `82b5392d0`; in `PassiveStepSolver` `Seeded.payers` and `adopt`'s payer loop;
`ConservativeTransport` goes back to its text at `498fc3963` (`closeVessel` has one caller again: no helper).
**What stays:** `Arrival`, `rootsOf`, `walk` (to find fixed roots and shares), the records, `TakeLedger` and the check
from the pre-take graph, the `Result`'s merged records.
**Javadocs:** `taken`, `bill`, `adopt`, the mint's (PN:94-101, 113) say that a take is a mint, booked by its records, with
the owner's ruling and its date; "the roots pay" stays only where a fixed root does.

**Gates** (`PlaceholderTakeClosureTest`, restated; each asserts placeholders at the mint, a take inside a checked
interval, the records summing to the junctions' change exactly, **no vessel's inventory changed by the take**, closure of
every interval from its dispatched graph at 1e-12 / 1e-10):
- G1 the line and G2 the high-point line at both pumps: the generator pays the buffers; the fitting's record is the
  ambient's, negative.
- G3 the ring: 3 x 39.15 kg declared at the fittings, the tank untouched, the pump primes (step 1's digits).
- G4 the CO2 rig, 120 slices: the baseline's hydraulics (80.1 kg declared, 27.7 kg/s), at least three transits, no hold.
  The baseline covers 80 slices (the tank at 9.85 MPa and rising at slice 79): write the pressure you expect at slice 120
  before the run. A hold or a miss after slice 80 is the rig's, not the build's: report it, fix nothing, and it does not
  count under "one fix, then stop".
Then, by name, in one run on the committed tree with no prints: `PlaceholderJunctionTest`, `LiquidHighPointTest`,
`PortLineFirstOpeningTest`, `JunctionWaterTraceTest`, `PassiveStepSolverTest`, and the desalter test classes of step 2.
A test that asserted the unbooked take is restated and named.

**What "unmoved" is measured against.** Stored outputs exist only for tonight's runs: `LiquidHighPointTest` (step 2 of the
G4 check), G1 to G3 on `82b5392d0` for the fixed-root cases, G4's baseline and step 1's ring. For every other class
"unmoved" means its own pinned assertions pass. Say that limit in the report; do not run the base to get references.

**Stop rules.** A gate that holds or does not close: one fix of a plain defect in the new code, then stop. A reference
that moves: stop. No new rule to pass a gate.

## Report (`BOOKED_TAKE_REVIEW.md`, committed; the same text as your final message, at most 50 lines, tables after)

Step 1's verdict and numbers; step 2's answers and the parent's choice; step 3: expectations beside measured per gate,
that no reference moved (or which, with old, new and bound), the record's kind and why, the diff by file against
`498fc3963` and against the batch head. State plainly what is not certified: the CO2 loop GameTest, coking seed 431, the
port line in a world, any lane. Then the gaps. Then stop. No progress messages; a decision required comes at once.

## Step 4: TAKE-KIND (the parent's brief, 2026-11-29)

# TAKE-KIND: the take's record is its own kind, MINT; the tag pass books it as any boundary's addition (reads, one change, three runs)

Your stop at `081f1f813` is the ground: `TagTransport.java:426` refuses a material EXCHANGE at a junction. The parent's
choice (standing mandate; recorded for the owner's veto): **option 3, an appended kind `MINT`**, and the minted buffer
carries the **model's default contents**, through the pass's existing `added` path. Not a skip, not another existing kind.

Rules as before: read `rules/saves.md` and `rules/physics.md` first; one Gradle run at a time, `--tests`,
`--max-workers 4`, no `--rerun-tasks`, no lane, no gate or bound change outside this batch's own gates, no push,
expectations written before each run, a commit at every stop. Commit this brief as "Step 4" of `BOOKED_TAKE_PLAN.md`.

## Why (read by the parent, R)

- `TagTransport.java:360`: `start[i] = (first.tags() != null ? first.tags() : model.defaults(first.moles())).kg()`. A node
  with no stored tags starts at the default contents. `mintedJunction` (PN:80) writes no tags, so **a compile's mint
  carries the default contents**, not none ("carries none" in your step 0 was `tags == null`, which the pass reads as
  defaults). The owner's ruling (a take is a mint like a compile's) therefore gives a taken buffer the default contents.
  That is what the pass already does with any boundary's positive amounts: `:438` into `added[kind]`, `rhs` `:620-625`
  ("what a boundary added at the default contents"), booked as a tag boundary of that kind at the node.
- Option 2 is out: `Releases.source` is true for FLUSH (`Releases.java:309`), so a take would be released as gas at the fitting.
- Option 1 (a clause in the EXCHANGE branch) is out: it would leave the buffer with only the tags that arrived (diluted),
  unlike a compile's mint, and it keys the take by elimination.
- `IslandCertificate:133`: any material record at a node that is not fixed and whose kind is not in `rate` is a flush, so
  no certificate. A new kind needs no line there. Confirm.
- Codec: kinds by ordinal (`FluidCheckpointCodec` 396/408 write, 756/770 read, `BOUNDARY_KINDS`). Appended last, every
  existing ordinal stands. `main` is now `abf489f7b` (0.37.3); its FORMATS state row says 54, so 55 and 56 are still this
  batch's alone. No merge of `main` now.

## Reads before code (answers in the report, R with file:line)

Line 426 is only the first tagged-only reader reached; no test has carried a junction's record through the others.
1. Every reader of a boundary's kind or of a tag boundary's kind that a record at a junction id reaches on a tagged
   island: `SoluteExchange` (all uses, `cracks` above all), `Integrity` 340 / 398 / 583, `IslandCertificate`'s `cracks`
   call and its span difference, `ConservativeTransport`'s own checks, `IslandSets` 166 / 323 (does a junction id map?),
   `Releases`' tag loop, the `defaults = tagBoundaries().isEmpty()` readers (`DesalterCut:424`, `ColumnOperation:1876`:
   a MINT tag boundary makes that false; what follows?), any display or packet that lists kinds.
2. Whether `PassiveIntervalSolver`'s aggregation and `TakeLedger.merged` keep a record's kind (merged by node and kind?).
3. Every `switch` on `BoundaryTransfer.Kind` (this enum only; other `Kind` enums are noise). One with no `default` is a
   compile error: decide each and say so. Add no `default` to silence one.
4. `TagTransport` with the record on the `added` path at a junction: the junction rule ("a junction whose scope holds and
   moved nothing passes it with its total flow"), any check of carrier balance in the pass, what the placeholder's tags
   are before the take (null?) and what the rebuilt node stores after.
5. The two failed gates' ledgers again: do they sum a kind they do not name?

## The change (one commit; FORMATS row in the same commit)

1. `ConservativeTransport.BoundaryTransfer.Kind`: `MINT` appended last. Javadoc: a take's record (owner, 2026-11-29): what
   a placeholder junction's buffer holds at its take less the ambient it held, booked at the fitting; no node pays.
2. `StartSeeds.minted`: the records are of kind MINT. Javadocs that say EXCHANGE for the take (`StartSeeds`,
   `PassiveStepSolver`'s `TakeLedger` and `adopt`, PN's mint) restated. The gates assert the kind.
3. `TagTransport`: `REMOVALS` gets MINT appended last; in the removal switch `case FLUSH, MINT ->` (the ambient leaves
   whole, in every scope). Positive amounts take the `added` path untouched. The EXCHANGE branch and its throw are
   untouched. One clause in the law's javadoc.
4. What reads 1 and 3 force, each stated. Nothing else.
5. `documentation/reference/FORMATS.md`, state format 56's row: a result's boundary kinds gain MINT (ordinal 10).

**Results that move:** none expected on an island with no take (a zero term appended to `REMOVALS` adds 0.0 to each sum).
If a pinned digit of an island without a take moves, stop.

## Expectations first (in the review, before any run)

- Seed 431: which fittings are taken when (your earlier read with the empty-source guard), the kg minted, the tags minted
  (default content x minted kg, per tag, booked as MINT tag boundaries), the tag ledger exact, every interval closing by
  the campaign's own bound, the end (tick 2,110, no hold) or why it now differs.
- The tag effect for the owner's record, in numbers, for three options: **none** (the buffer holds only what arrived:
  under-states), **the default** (taken: equal to the source where the source is a generator at default contents;
  over-states salt on a line after a desalter by minted kg x (default - actual)), **the source's own** (the physics; not
  built). Give kg of salt per fitting on seed 431's line and on the port line (candidates are fine, labelled).

## Runs (each once, in this order; a failure stops)

1. `PlaceholderTakeClosureTest` and the classes `affected.mjs select` names for `StartSeeds.java` and `TagTransport.java`
   alone. `ConservativeTransport`'s change is one appended constant; its other loaders wait for the lane. Say that limit.
2. Coking seed 431 alone (the lane's coking line, `-PholdFuzzSeeds=431`).
3. The dense GameTest namespace (the record's kind changed, so the pass on `081f1f813` no longer stands).

**Stop rules.** A failure: report the mechanism in numbers (expected; what the code did; where). One fix of a plain defect
in the new code, then stop. A reader in reads 1 to 4 that makes the default contents wrong or unbookable: stop before code
and send the parent the finding with options.

## Report

Appended to `BOOKED_TAKE_REVIEW.md` (at most 40 lines, the same text as your final message), committed: the reads'
answers, the diff by file, expectations beside measured for the three runs, what stays open. No progress messages; a
decision required comes at once. Commits end with `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
