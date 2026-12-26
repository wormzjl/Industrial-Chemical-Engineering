# cracking-law

The thermal cracking law of batch `2026-11-16-solute-reaction-system` (`documentation/2026-11-16-solute-reaction-system/THERMAL_CRACKING_PLAN.md`, sections 5 and 6) run on the bundled medium crude's residue (`crude_pc10` to `crude_pc12`). Node only; no mod code.

## The source of the numbers

The records are the source. The script reads every constant from `src/main/resources/data/icheme/materials/reactions/`: `thermal_cracking.json` (the law: size rate, reference and activation, scale, gas share and gas compounds, size exponent, lightest liquid, heat per mole made) and `asphaltene_reaction.json`, `resin_reaction.json` and `core_coking.json` (Wiehe's coke path). It reads the cuts' formulas, molar masses and contents from `properties/` and the feed from `assays/medium_crude.json`. A change to a record changes the output; change the record, then run the script again. The atomic masses (12.011 and 1.008) are constants of the script and of `science/reaction/Cracking.java`: the catalog holds none.

## How to run

From the worktree root:

```bash
node tools/cracking-law/law.mjs src/main/resources/data/icheme/materials
```

prints the rates at 500 °C, the residue's mean rate at 400 °C (with the scale that would fit Wiehe's 0.013 per minute), the kept shares, the six cases of plan section 6 and four more, the half-lives at 480 °C and the hydrogen given in the coke drum and the visbreaker. An extra argument, a JSON list of `[gas_share, size_exponent]` pairs, runs the six cases for each pair instead of the record's (the fit of section 5.3).

The test fixture `src/test/resources/com/wormzjl/icheme/science/reaction/cracking-cases.json` is made by:

```bash
node tools/cracking-law/law.mjs src/main/resources/data/icheme/materials --json > src/test/resources/com/wormzjl/icheme/science/reaction/cracking-cases.json
```

It holds, at 15 digits: per cut its carbon number, `k_ref`, `kept`, heat per kg cracked and hydrogen given per kg cracked; the residue's mean rate at 400 °C; per case (the coke drum, the visbreaker coil, the soaker, the closed tank, the column bottom, hot storage) the yields by species and the coke in kg per kg of feed, the heat in J per kg of feed and the hydrogen given in kg per kg of feed. `CrackingTest` compares the Java table to it (1e-12) and its own integrator, the script's `run` in Java, to the cases (1e-9). Make it again after any change to the four records or to the cuts.

`plug.mjs` marches the same law along a coil as a plug (the maltene part only, the wall's heat even in time) and on the column bottom:

```bash
node tools/cracking-law/plug.mjs src/main/resources/data/icheme/materials
```

It prints the visbreaker, vacuum heater and crude heater coils (outlet temperature, reaction heat, maltenes cracked) and the bottom at 633.15 K for 300 s: 0.334 % of the bottoms cracked, 1.47 kJ/kg, the numbers `BottomSiteTest` holds (T3 stage 3; the full digits 0.334287 % and 1.471266 kJ/kg). Nothing is written.

## Entry points

- `kernel(n, self, gamma)`: one kg cracked of a cut, its products on the species and its kept share.
- `run({T, seconds, feed, phi, gamma, vapourBelow, dt})`: explicit steps of `dt` seconds; the oil cracks, Wiehe's path makes cores and coke, the hydrogen given moves with its cut; vapour below a species leaves after each step.
- `runEngine({T, seconds, feed, phi, gamma, dt, implicit, lag})`: the engine's form of the same path (T2): the tag pass's implicit factors `1/(1 + k dt)` where `implicit`, the cracked made in a step converted only at the next step's start where `lag` (the exchange), what the last step made left on its cut. The report prints the closed tank at 480 C in its four forms; the implicit, lagged one is `CrackingEngineTest`'s reference.
- `plug.mjs`: `plug(w, T0, tau, Q, cp)`, one coil as a plug of reacting mass shares `w`, inlet `T0`, `tau` seconds and wall heat `Q` J/kg; `hold(...)`, the wall heat that holds a set outlet; its `kernel` is `law.mjs`'s.

## History

- 2026-11-18: planning script `tmp/cracking-law/law.mjs` of the main thread (the kernel's two constants fitted to Gary and Handwerk's coker yields).
- 2026-11-18 (T1): moved here; every constant read from the records; `--json` writes the test fixture. The planning copy fitted the scale on the kept share of a gas share 0.1 and a size exponent 1 (its first trial kernel); with the records' own kernel the fit is 0.5026, and the record holds 0.503 (owner's main thread, 2026-11-18).
- 2026-11-18 (T2): `runEngine`, the engine's form of the closed tank. At 5 s it moves the residue from 34.05 to 36.15 wt%: 1.1 for the implicit step, 1.0 for the cracked that waits for the next start.
- 2026-11-22 (tooling cleanup of the batch): `plug.mjs` copied here from the main thread's planning folder `tmp/cracking-plug/` (T3, `7507bbd9b`, 2026-11-18: the brief's numbers of the hot coil and the column bottom), unchanged; run on the records at `e9dbf4444` it prints the bottom's 0.334 % and 1.47 kJ/kg again.
- 2026-12-25: `thermal_cracking` r2 (batch 2026-12-25-hydroprocessing-light-gas) also acts in the catalyst bed; its rate and shares are unchanged, so the fixture moved in its revision alone.
