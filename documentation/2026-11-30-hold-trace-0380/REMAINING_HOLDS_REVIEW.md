# The remaining holds after 0.38.1: where each fails (trace only)

Brief: the parent's HOLDS-LOCATE (owner 2026-11-30: "review the remaining holds, are they all comes from junctions?", then "Run the trace"). Code: `main` at `014f97ad3` (0.38.1), in a scratch worktree with `tools/drum-hold-replay/trace/hold-trace-0381-probe.diff`. Each of the 11 equation-class seeds was run once, alone, on one thread. The probe was armed on the held island from its committed tick. Outputs are in the worktree's `tmp/holds-locate/` (not tracked). Labels: measured (M), read (R), candidate. No fix was built.

## Summary

**No, the remaining holds do not all come from junctions (M).** The largest failing row at the held interval is in:
- a junction for 5 seeds: cold 473; coking 279, 431, 441, 621;
- a vessel for 4: cold 226, 514; bundled 241; coking 678;
- a pipe for 2: cold 101, 803;
- shared between kinds for none.

In 6 seeds the largest row stays on one node through the attempts: cold 101 (after its second settle), 226, 514, 803; bundled 241; coking 441. In the other 5 it moves between junctions and pipes of the same line.

**The runs against the lane (M):**
- 9 of 11 held as in the third lane: the same tick, island and message.
- Coking 431 and 678 held on the wall deadline instead (the probe's prints slow them). Their attempts up to that point were read, and neither seed was run again.

**Junction settles:** only cold 101 and 803 settled.
- **Cold 101:** junction id 8 settled twice, at two start times (2.1 g, then 2.4 g of crystals, about −0.07 K each). The second exhaustion came at the same start time, so the seed holds there.
- **Cold 803:** junctions ids 15, 19 and 24 settled once (61, 66 and 76 g; 131.74 to 131.15 K). Then the second exhaustion came at the same start time.
- **Where both fail:** in each, every attempt after the settle fails on a pipe law, not in a settled junction.

**Families:**

| Family | Seeds | What the trace shows |
|---|---|---|
| A pipe at near-zero flow whose law Jacobian is not the law's slope | cold 101, 803 | M |
| A row that jumps along the Newton step (a discontinuity) | cold 226 (an empty vessel's first fill), cold 473 (a junction holding methane vapour at 45 K, 101 kPa); coking 431 (a junction's equilibrium row) and 678 (a pipe law), both partial | M for the jump; cause not traced |
| A junction line whose pressure falls to vacuum | coking 279 (2.0 Pa at 753 K), 621 (16.8 Pa at 795 K) | M |
| A trace component below the amount floor | bundled 241: vessel component 20 at 6.6e-15 mol, floor 1e-10 | M |
| A rounding negative in the reconstruction | coking 441: junction id 3, a component it does not hold, solved as −3.5e-150 | M |
| A rigid vessel's closure with a vanishing liquid | cold 514 | M |

**Mechanism shown plainly** (in the order of `rules/physics.md`):
- **Cold 101 and 803 (pipe law at near-zero flow):**
  - **Expected:** a pipe law near zero flow converges in a few Newton iterations.
  - **What the code did:** the law row's Jacobian along the Newton step is not its slope.
    - 101 (pipe0, 100 mm, flow −5.8e-7 kg/s): Jd is 0.58 of the central difference. Newton converges linearly at 0.72 per iteration and stops at the 30-iteration limit at 3.06e-8 for every step size.
    - 803 (pipe1, tank to junction id 15, flow −7.6e-8 kg/s): the law is flat along d (central 1.4e-10) where J gives 0.183, from a flow entry of −6.7e7. So the line search stalls: at 1.53e-9 before the settle, at 0.183 after it.
  - **Proposal:** find which column of the law is wrong near zero flow, with the solver's Jacobian table (`JACOBIAN` in `run-seed.sh`), on one more run of each seed. That run needs the owner's word.
- **Coking 441:**
  - **Expected:** a component a junction does not hold, with no flow through it (±9.6e-21 kg/s), stays at a fraction of 0.
  - **What the code did:** the transport reconstruction solved it as −3.5e-150 (old stock 0, right-hand side 0). `ConservativeTransport`'s `w<0` test refused all 20 attempts, at every step size from 4 s to 7.6e-6 s.
  - **Proposal:** the test reads a fraction within rounding of zero as zero, with the bound for the owner to choose.
- **The others:** located, mechanism not traced.

## Table (M; values at the first and last failed attempt of the held interval)

| Seed | Island | Exit | Node (kind, id) | Row | First (step) | Last (step) | Step-dependent | Node state at the last failure | Family |
|---|---|---|---|---|---|---|---|---|---|
| cold 101 | 28 | iteration limit | pipe0 (0→2, 100 mm) | law | 1.40e-8 (1.7e-3 s), after the second settle | 3.06e-8 (3.3e-9 s) | no (a floor) | flow −5.8e-7 kg/s; ends tank id 1 3.22 MPa, 190 K and tank id 16 333 kPa, 170 K (the first failure's dump) | pipe at near-zero flow, J ≠ slope |
| cold 226 | 41 | iteration limit | node7 (vessel) | energy | 0.264 (6.25e-3 s) | 0.264 (3.8e-7 s) | no | committed empty (moles 0, R digest); the iterate has 1.8 mmol of gas at 48.5 K, 101.3 kPa | first fill of an empty vessel; the row jumps by about 7.95 along d |
| cold 473 | 33 | line search | node3 (junction) | enthalpy | 0.634 (0.025 s) | 0.709 (9.5e-8 s) | no | 45.5 K, 101.2 kPa, 61.5 mol of vapour (59.1 methane), no liquid | junction gas below methane's triple point (90.7 K); the row jumps along d |
| cold 514 | 35 | interval substep limit | node3 (rigid vessel, 1 m³) | its step rows equilibrium#k (38), its closure's equilibrium#3 (62) | 0.998 (0.8 s) | 1.0e-9 (closure) | no | closure start 137.9 K, 152.2 kPa, liquid 2.5e-6 m³ (0.058 mol), 1.41 kg of solids; only pipe3 from the gas generator open | closure with a vanishing liquid |
| cold 803 | 40 | line search | pipe1 (tank 1 → junction id 15) | law | 1.22e-8 (2.2e-8 s), before the settle | 0.183 (1.1e-14 s), after it | no | flow −7.6e-8 kg/s; junction id 15 settled at 131.15 K, 394 kPa, 61 g of crystals | pipe at near-zero flow, J ≠ slope; the settle raised the residual |
| bundled 241 | 26 | iteration limit | node2 (vessel) | balance[c20] | 1.4e-2 (8 s) | 2.26e-4 (1.5e-5 s) | erratic, 2.9e-5 to 2.9e-2 | 304.5 K, 294.5 kPa, all liquid; component 20 at 6.6e-15 mol, below the floor 1e-10 (projected) | trace below its floor; Jd/central 0.785 |
| coking 279 | 42 | line search | node1 (junction) | netFlow / retained pressure | 9.3e-3 (2 s, node6) | 24.0 (7.6e-6 s) | grows, then 24.0 at every step below 2e-3 s | 753 K, 2.0 Pa, liquid traces | junction pressure to vacuum |
| coking 431 (trace: wall deadline) | 40 | (lane: line search 155.6) | node13, then node5 (junctions) | netFlow, equilibrium#14 | 2.45 (4 s) | 0.649 (0.25 s) | partial run | node5: 743 K, 212 kPa | junction equilibrium row jumps along d |
| coking 441 | 31 | negative transport reconstruction | junction id 3 (node0) | reconstruction, component 20 | w = −3.5e-150 (4 s) | −6.0e-172 (7.6e-6 s) | no | 1.83 kg; through-flow ±9.6e-21 kg/s; component 20 stock 0 | rounding negative |
| coking 621 | 29 | line search | node0 (junction) | netFlow / retained pressure | 204 (4 s, node3) | 83.8 (7.6e-6 s) | no below 1.6e-2 s | 795 K, 16.8 Pa, liquid | junction pressure to vacuum |
| coking 678 (trace: wall deadline) | 40 | (lane: line search 1.70e-9) | node5 (vessel) | energy | 0.139 (7.3 s) | 7.6e-7 (7.7e-7 s) | yes | 456.8 K, 331.6 kPa, 86.3 mol of vapour | pipe5's law jumps by 1.7e-3 along d; partial run |

## Per seed (M unless marked)

**Cold 101.**
- The first exhaustion came at slice 1,265 to 1,281 (start 1.421 s, line search at 1.60e-9; not armed). Junction id 8 settled there: 1.0 kg, 0 to 2.1 g of crystals.
- The held interval (slice 1,281 to 1,292): 62 attempts, 11 accepted. The first 5 rejections (2.2 to 0.14 s) fail on node2's balance and energy rows and on pipe0 and pipe1; 4 transition rejections follow.
- The first exhaustion at start 0.231 s settled junction id 8 again: 0.152 kg, 155.23 to 155.16 K, 2.4 g of crystals.
- After it, all 20 attempts (1.7e-3 to 3.3e-9 s) fail on pipe0.law, rising to 3.06e-8. That is the second exhaustion at the same start, and the hold.
- At the last failure:
  - |Jd+f| is 5e-29.
  - The law row's Jd is −3.06e-8 against a central difference of −5.25e-8 (the same at four sizes).
  - The iteration history falls by 0.72 per iteration over 30 iterations, fresh Jacobians included.
  - pipe0.flow carries the row's entry, −4.78e5. Which entry is short (the flow's, or a column not declared) is not traced.
- The lane's digest marks pipe0 `blk=3` at the commit (R).

**Cold 803.**
- Before the settle, 59 rejections end on pipe1.law, which falls to a floor of 1.5298e-9 as the step falls to 1.1e-14 s.
- At ATT 83, Jd is −1.53e-9 against a central difference of about 1e-22. So the law is flat along d, while J has −6.8e7 on pipe1.flow.
- The exhaustion at start 0.611 s settled junctions ids 15, 19 and 24 (P 394 kPa).
- The next 20 attempts (5.6e-9 to 1.1e-14 s) all fail on pipe1.law at 0.18292, every step size alike. pipe1 runs from tank 1 into junction id 15, a settled one.
- At the last failure, Jd is 0.183 against a central difference of 1.4e-10, and |Jd+f| is 5.6e-17.

**Cold 226.**
- 20 attempts, all on node7: energy in 17, wall in 2, equilibrium in 1.
- From 6.25e-3 s down, energy holds at 0.26381.
- Along d the residual jumps: 0.2638 at a ≤ 1e-5, then −7.689 at a ≥ 3.2e-4. The central differences scale as 1/a (−398 at 1e-2, −39,763 at 1e-4).
- At the first failure, node7 held 371 mol at 224 K and 794 kPa (dt 0.2 s). At the last, 1.8 mmol at 48.5 K.
- The domain errors in the history are "Invalid prepared temperature" and a PR reduction.
- Feeds: pipe0 from the LNG generator (129 K, 673 kPa) and pipe7 from junction 6 (5.2 MPa, 311 K) (R, digest).

**Cold 473.**
- 23 rejections, 19 with a failed Newton. Junction 3's enthalpy is the largest row in 12 of those, pipe1.law in 5, junctions 0 and 1 in one each.
- Junction 3 holds methane vapour at 45 to 56 K and 101 to 158 kPa. Methane boils at 111.7 K at 101 kPa, and its triple point is 90.7 K.
- Along d the enthalpy row jumps (central differences scale as 1/a: 66 at 1e-2, 6,492 at 1e-4). Trial states fall to 6.6 K, outside the box.

**Cold 514.**
- In the held interval (slice 2,416 to 2,420), pipes 0 to 2 are closed in 398 of 400 passes. Only pipe3, from the gas generator (3.8 MPa, 311 K), is open.
- Accepted steps run from 5.6e-18 s to 0.05 s: 914 accepted, 110 rejected (105 Newton, 5 state-change).
- Of the 100 rejections with a failed Newton, 38 have their largest row in node3's step equilibrium rows. 62 have it in an `InventoryEquilibrium.close` solve inside the reconstruction (equilibrium#3 about 1e-8, line search stalled at 1.0e-10).
- The 72 CLOSE_FAILED lines all start from one state (137.93 K, 152.17 kPa, V 1 m³, liquid 2.5e-6 m³, solids 1.41 kg). That this closure is node3's is read from its mass and solids (R), not printed.

**Bundled 241.**
- 20 of 20 on node2.balance[c20].
- The value moves between 2.9e-5 and 2.9e-2 with no trend in the step. The iteration history oscillates between 1.8e-5 and 2.6e-4.
- Component 20 sits at 6.6e-15 mol in node2, under the floor of 1e-10 and projected. It is also below the floor in junctions 1 and 4.
- The entry on n[c20] is 1.5e14. Jd is −2.26e-4 against a central difference of −2.87e-4.

**Coking 279.**
- 20 rejections. Junction 1's netFlow row is the largest in 12; junctions 5 and 6, pipes 3 and 4, and vessel node0 in the rest.
- Below 2e-3 s the residual stays at 24.0.
- Junction 1 is at 753 K and 2.0 Pa. Every trial along d leaves the domain at P = 0.018 Pa or less.

**Coking 621.**
- Junction rows are the largest in 18 of 20 (junction 0 in 11).
- Below 1.6e-2 s the residual stays at 83.8.
- Junction 0 is at 795 K and 16.8 Pa. Trials leave the domain (pressure 1.4e28 Pa, not finite). Junctions 1 and 3 have their solids projected at the floor.

**Coking 441.**
- 20 of 20 attempts end on "Negative transport reconstruction" at junction id 3 (node0), component 20.
- w falls from −3.5e-150 at 4 s to −6.0e-172 at 7.6e-6 s. Old stock 0, right-hand side 0; incoming = outgoing = 9.6e-21 kg/s. Pipes: pipe0 to node8 at 0 kg/s; pipes 1 and 2 at ±9.6e-21 kg/s.
- Attempt 0 also had a failed pass at junction 7 (58.7 MPa, 747 K), which a later pass solved.

**Coking 431 and 678 (wall deadline in the traced runs).**
- 431: 5 attempts before the deadline, all junction rows but one vessel balance. At the last, junction 5's equilibrium#14 jumps along d.
- 678: 34 rejections. Node5's energy is the largest in 12, pipe5.law in 3. The rest are rejections without a failed Newton.
  - At the last failure, a step of a ≥ 3.2e-7 along d makes pipe5.law jump to 1.7e-3. Node5's energy row agrees with its central difference.
  - The lane's own hold (line search at 1.70e-9) was not reached.

## Probe and runs

- The probe is `hold-trace-0380-b4-probe.diff`, which applied to `014f97ad3` with offsets only. In the bundled harness, the hook takes the cold harness's B4 failure prints and keeps its restate hook.
- Three print hooks were added; no computation changed:
  - `JunctionCrystals.PROBE_SETTLE`;
  - the exhaustion exit's line;
  - `ConservativeTransport.PROBE_NEGATIVE`.
- The probe is `tools/drum-hold-replay/trace/hold-trace-0381-probe.diff`.
- Command: `FAILED=200 OUT=<worktree>/tmp/holds-locate tools/drum-hold-replay/trace/run-seed.sh <name> <line> <seed> <island> <committed tick>`, once per seed, in sequence.
- The scratch worktree is removed.
