# Spent rule: review

Branch `claude/catalyst-spent-rule`, from the batch head `763313825`, 2026-12-22. A study of the shop's open item 1: the residue's pore-mouth fill levels off at 0.946, so `Regeneration.spent` never fired. It is followed by the main thread's decision and the build.

## What the numbers show

The probe reran the shop's residue test: `nickel_molybdenum_1994`, macropore share 0, fresh mesopore 7.62 nm, 380 °C, 500 h steps. It printed the zone's state before each step.

| Hours | Mouth pore, nm | Fill | De/De0, free 1.5 nm | De/De0, asphaltene 5 nm | Removed: free V, free Ni, asphaltene | Sulfur removed |
|---|---|---|---|---|---|---|
| 2000 | 5.44 | 0.224 | 0.70 | 6e-3 | 1.00, 0.68, 0.06 | 94.3 % |
| 8000 | 3.47 | 0.684 | 0.30 | 0 | 1.00, 0.50, 0 | 83.3 % |
| 12 000 | 1.434 | 0.946 | 0 | 0 | 0, 0, 0 | 24.1 % |
| 20 000 | 1.435 | 0.946 | 0 | 0 | 0, 0, 0 | 24.1 % |

**Mechanism (measured).**
- `Wear.pass` takes each class's effective diffusivity through the mouth pore. The hindrance is (1 − λ)^3.5 (Chantong and Massoth), which is zero from λ = 1.
- So the deposit stops when the mouth meets the free carriers' 1.5 nm. The fill's ceiling is 1 − (1.5 nm / core)²: 0.941 at the coked core of 6.19 nm. The 500 h step overshoots slightly, to 1.435 nm and 0.946.
- The ceiling is geometric, not thermal: the fill reaches 1 only as 1.5 nm / core goes to 0.
- The law check's standing run levels off the same way: pellet B, 400 °C, 20 h steps, replayed on `FixedPlug.life`, ends with a mouth of 1.5002 nm and a fill of 0.9934 at 8000 h.
- The fill of 1.0 seen in the first, adiabatic shop run (518 °C) was step overshoot, not a closure.
- The asphaltene carriers stop at 4000 h, the free carriers at 11 000 h.

## Options

Each entry gives the hour at which the catalyst counts as spent, then the sulfur removed at that hour. Pilot steps are 500 h; standing-run steps are 20 h.

| Rule | Shop residue, 380 °C | Law check's standing run, 400 °C |
|---|---|---|
| A, mouth ≤ 1.5 nm / 0.7 (2.14 nm), hindrance 0.0148 | 10 500 h, 53.6 % | 2740 h, 0 % (metals 15.1 %) |
| A, ≤ 1.5 / 0.8 (1.875 nm), 0.0036 | 10 500 h, 53.6 % | 2760 h, 0 % (metals 6.2 %) |
| A, ≤ 1.5 / 0.9 (1.667 nm), 3.2e-4 | 11 000 h, 22.4 % | 2780 h, 0 % (metals 2.1 %) |
| B, fill ≥ 1 − 1e-9 (the old rule) | never | never |
| C, A at 0.9 in service; the shop tests the state its burn leaves | in service 11 000 h; the burn reopens the mouth to 4.66 nm, so the shop regenerates | in service 2780 h; the burn reopens the mouth to 12.1 nm |

- Neither the diesel nor the vacuum gas oil carries metals, so no rule fires on them. Coke alone leaves their mouths at 6.38 and 6.52 nm at 20 000 h.
- In the standing run, sulfur removal is already 0 at 2700 h. See "Sulfur in the residue" below.

## Decision (the main thread, 2026-12-22; open to the owner's veto)

1. `Regeneration.plugged(pellet, state, freeCarrier)` is true when the coked mouth pore is ≤ `freeCarrier / PLUG_RATIO`, or when no pore volume is open (to 1e-12 of it). It reads the state only: no hours, no temperature.
2. `Regeneration.spent(pellet, state, freeCarrier)` = `plugged(pellet, burn(pellet, state, SHOP_KELVIN, SHOP_HOURS).state(), freeCarrier)`: a mouth the shop's burn cannot open. The shop's Regenerate handler checks `spent` before its burn, and its refusal text, "a burn cannot open them", now holds.
3. `CLOSED` (1 − 1e-9) and the fill clause are removed.
4. `PLUG_RATIO` = 0.9, λ*: unsourced, the main thread's choice. It leaves the free carriers 3.2e-4 of their diffusivity.
   - `freeCarrier` is read by `Regeneration.freeCarrier(reactions)` from the `demetallation` records' fixed size, the records `BedSolve` hands to `Wear`: 1.5 nm (K1.8). There is no second literal.
   - `PelletGlass.freeMetal()` reads the same source.
   - No record changed, so no revision moves.
5. There is no refusal on a metals load. A burnt residue catalyst at 35 wt% Ni+V regenerates with its narrower pore.
6. The Test page's row reads the in-service state: "Pore mouths: Plug after N h" or "No plug in 20000 h". The keys `result.spent`, `result.spent_at` and `result.not_spent` are now `result.plugged`, `result.plugged_at` and `result.not_plugged`.
7. Not done on this branch: `BedLife.zoneSpent` (open volume ≤ 0) stays in `science/reactor`. It moves to `Regeneration.plugged`, with the alarm, in W3.

## Results that moved

**Test page, reference catalyst.**
- Diesel and vacuum gas oil: "Not in 20000 h" becomes "No plug in 20000 h"; no number moved.
- Atmospheric residue: "Not in 20000 h" becomes "Plug after 11000 h", and the life ends there.
- Every other number on the page is unchanged. Sulfur, nitrogen, metals and effectiveness come from the fresh bed, and the sulfur removed after 2000 h is read before the plug: 95.5, 91.8 and 98.2 % of the sulfur removed; 94.3 % for the residue after 2000 h.

**Shop refusals.**
- The old rule refused a catalyst whose mouth fill reached 1 − 1e-9 or whose open pore volume reached 0. The new rule refuses only what a burn cannot open.
- A coke-filled pellet is no longer refused, since the burn takes the coke.
- A deposit that fills the open pore volume, with no coke, is refused under both rules (`WearTest`).
- The shop's residue catalyst is refused at no hour under either rule.

## Sulfur in the residue (read, not run)

- **Java bed.** A cut's sulfur splits three ways (`BedCycle.java` lines 350 to 373):
  - its hindered and refractory parts, which react at the cut's own molecule (`BedKinetics.java` line 78);
  - the remaining free sulfur, bound up to 0.2 kg per kg of resins plus asphaltenes, which reacts at 2.62 nm (`desulfurisation_bound`);
  - the rest of the free sulfur, the easy class, at the cut's own molecule.
- The catalog's heavy cuts `crude_pc10` to `crude_pc12` (the cuts above 550 °C) put 0.380 of their sulfur in the hindered part and 0.220 in the refractory part. So at most 0.40 of their sulfur reaches the 2.62 nm class.
- **Law check.** The standing run's feed is a vacuum residue with no part tags (`catalyst-law.json`, `standingRun.feed`). Its whole sulfur, 3.7 to 5.5 % of cuts 10 to 12, is under the bound capacity, 0.2 × (resins + asphaltenes), so all of it reacts at `D_RESID_S` 2.6 nm (`law.mjs` line 238).
- **Answer.** This is a difference between the two runs' feeds, not a defect in the Java classes: the class set is the same, and the feeds' part tags differ. With part tags, sulfur still passes a 1.4 nm mouth; without them, sulfur stops at 2.6 nm.

## Probe and runs

- The probe is not in `src`. It is kept as `tmp/spent-rule/SpentRuleProbeTest.java.txt`, with its logs `probe.log`, `probe2.log`, `stand.log` and `stand2.log`. It replays `CatalystTrial`'s life and the law check's standing run on `FixedPlug.life`.
- Tests:
  - `WearTest` gains the plug rule's case: the carrier read, 1 % on either side of the limit, a coked mouth that is plugged but not spent, and a deposit-only mouth that is spent.
  - `CatalystComponentCodecTest` compares both rules across the codec.
  - `CatalystTrialTest` asserts the residue plugs inside the span, and no diesel plugs.
- `select --since 763313825` gave 625 lines: 561 `test`, 24 `holdGates` and 40 `equipmentGates`. `en_us.json` changed; `LanguageFilesTest` and `UnitTextTest` were left out. No `FULL` line. Result: 488 classes, 3138 tests, all pass.
