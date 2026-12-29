# Water chemistry: independent review

Reviewed at `358435983` against `main`, 2026-12-29. No code changed, no Gradle, no build.

- **Read in full**: `science/aqueous/*`, the 64 aqueous records and their tags, `AqueousExchange`, `SoluteExchange`, `WaterReadings`, `TopSplit`,
  `WaterTrays`, `V3Chemistry`, `V3AqueousProperties`, `V3AbsorberEfficiencies`, `Speciation`, `StockContents`, `SoilWater`. **In part**: the other users
  (their batch diff), the tests, the code guide, `FORMATS.md`.
- **Measured**: jshell probes on classes already compiled in the worktree `determined-bhabha-7db0eb` (`c816bbc07`: same `src/main`, same records).
  About 21,000 random vessels through `SoluteExchange.exchange`, 140,000 random waters through `AqueousLaw.solve`. The probes are not kept.
- **Marks**: *read* = the code says so; *measured* = seen in a probe; *candidate* = not proved.

| Area | Verdict |
|---|---|
| 1 Conservation | No finding. 2,000 vessels of up to nine acids and bases with caustic, 4,161 exchanges: elements within 5e-16, booked energy equal to the vessel's change. Save and load: read only |
| 2 The law | Equations, units, homes and limits are right. No unsolved water of 120,000 from 0 to 367 °C, up to 30 mol/kg; 190 of 20,000 below 0 °C. One simplification not stated (C3) |
| 3 Generality | One list of compounds in code (B3) |
| 4 Records | No wrong constant found. 8 groups have no paper here (last section) |
| 5 Project rules | A law solve on the server thread (B4); one revision not bumped (C2). Saved numbers agree with `FORMATS.md` where checked |
| 6 Robustness | A1, A2. No shared state, no unordered iteration, every loop bounded |
| 7 The open fault | Mechanism found (B1); a bounded backtrack closed all five amine cases tried |
| 8 Tests | Five gaps (C9 to C13) |
| 9 Documents | Four wrong statements (C14) |

**A findings**
- **A1** *measured*: a vessel can hold one liquid twice, in two equal slots. The chemistry then uses the water of one slot, and which one changes with
  roundoff: the vessel swings by 10 K and 0.7 bar between intervals and had not settled after 120.
- **A2** *read, the failing state is a candidate*: in a water without an amine, a failed flash or closure holds the island. None of about 9,000 such
  vessels did it. `main` had the same rule.

**The open fault (B1).** `pending` asks the law only. The closure asks the law and then needs flashes and a vessel closure, and these can fail after the
law has answered. The vessel then keeps its old split, nothing records the failure, and `pending` answers "due" again for ever.
- 6 of 3,597 stocks of the test's own generator stay due: 3 fail in the vessel closure of the moved stock (two "liquid root absent", one Newton
  limit), 2 in a flash of `bind`'s heat estimate (a third phase), 1 because the answer boils the last water off at constant pressure.
- It is not the amine's fault alone: that last one holds no amine, and 2 of 3,600 stocks of sulfur dioxide without an amine do the same.
- Ordinary solutions do not do it: 0 of 7,500 (10 to 50 wt% MDEA, 10 to 35 wt% MEA, sour water, MDEA with sulfur dioxide); 1 of 1,000 at 60 to 95 wt% MDEA.
- **Fix**: move a part of the way where the whole does not close, and let the closure's own outcome decide `pending`. The five cases with an amine close at
  shares of 1, 0.5, 0.5, 0.5 and 0.0625 of the move. The three that dry out were not tried.
- The island stays awake only where it also holds tags and a tag reaction plan (`IslandCertificate.java:417`). Elsewhere it rests on an unbalanced vessel.

## Findings

Paths are under `src/main/java/com/wormzjl/icheme/` unless they start otherwise.

| Id | Sev. | Mark | Place | Defect | Failure scenario | Proposed fix |
|---|---|---|---|---|---|---|
| A1 | A | measured; why the flash gives it: candidate | `science/fluid/network/InventoryEquilibrium.java:126`; `science/thermo/phase/ThreeSlotFlash.java:449` (`dropDuplicates`); `science/fluid/thermo/FluidThermodynamics.java:1586`; `science/fluid/network/SoluteExchange.java:237` | Two liquid slots of equal composition (largest mole fraction difference 1e-13 to 1e-16) stay two phases. The vessel closure keeps the phase set of its last state and has no test for equal liquids. `slot(AQUEOUS)` takes the one with more water, a tie that roundoff decides, and `freeWater` reads that slot alone; amine in the other counts as outside the water | 100 kg of water with 2,653 mol MDEA (76 wt%), 519 H2S, 367 CO2, 383 N2 at 304 K, 2.75 bar. From the third start one liquid stands as 855 and 7,350 mol; the free water reads 10.4 or 89.1 kg of 100. Bound gas goes 608, 248, 598 mol, temperature 321, 310, 320 K, pressure 1.7, 2.4, 1.7 bar. A fresh flash of the same contents gives one liquid. Seen in 5 of 1,000 vessels at 60 to 95 wt% MDEA, none of 7,500 ordinary ones, and in two concentrated stocks of the test's generator | Make "two present slots that coincide are one" hold wherever a phase set is accepted: run the test of `dropDuplicates` on the flash's final products, and in the closure's phase-set pass beside the folding of trace phases, joining the two slots. No change in the chemistry |
| A2 | A | rule: read; failing state: candidate | `science/fluid/network/AqueousExchange.java:530-536`; `SoluteExchange.java:73-74` | `if (!WORK.get().binding) throw unanswered;`: with an amine a failed flash or closure keeps the split, without one it is thrown on and becomes a hold. The class comment (28-30) and the A2 review say a water is never held. A numerical guard may not hold (AGENTS.md) | A sour water drum, a caustic wash or an SO2 water whose split state meets a third phase in `flashTP`: the island holds, though its old split is valid | One rule for every water: drop the condition, keep the split, count the skip. With B1's backtrack the case also moves part of the way |
| B1 | B | read and measured | `AqueousExchange.java:332-343, 368-388, 407, 417, 525, 530-535, 550-555` | The open fault, above. The comment at 544-549 ("after a closure that books nothing nothing is pending, whatever kept it") is false | A vessel at 376 K and 1.07 bar with 2.7 kg of water, 115 mol CO2, 50 mol N2 and a trace of MDEA is asked at every interval and never moves; its gas stands unbalanced | In the closure's stage: (1) where a flash or closure of the whole move fails, take half of it (`stock + share (found - stock)` keeps every total and no home below 0) and close again, at most 6 halvings; a failed estimate flash in `bind` drops the temperature correction, not the answer. (2) The interval records "asked, no answer" per vessel, as it records the pH, and `exchangeDue` leaves those out as it does `speciationExchanged()`. This also removes B4's solve |
| B2 | B | read | `FluidThermodynamics.java:418, 431-453` | A vessel's range notice exists for amines only. The law's own flag `AqueousState.outsideRange` is read by the column alone (`V3AqueousProperties.java:217`). AGENTS.md asks for a notice; S39 promises one for chloride above 3 mol/kg | Sulfur dioxide water at 90 °C (its set ends at 50 °C), sour water over 150 °C, 6 mol/kg hydrochloric acid (pressure 30 % low): no word to the player | One notice from the law's flag, stored with the pH reading where the water is solved; it replaces the amine check, and "too little water" stays |
| B3 | B | read | `science/masstransfer/TrayRateLaw.java:30-32, 41-47`; `science/column/v3/V3AbsorberEfficiencies.java:41, 238, 261-269, 321`; `science/plant/column/WaterTrays.java:383` | `GASES = List.of("CarbonDioxide", "HydrogenSulfide")` decides which gases have a liquid film; molar masses, diffusion volumes and H2S's Henry constant are typed in beside it. `LayeringTest:268` does not scan `science/masstransfer` | A new acid gas gets the gas film alone, whatever its solubility. A revised `hydrogen_sulfide_henry` moves the trays' balance and not their efficiency | The master record states its role in the rate law (reacts at a rate, at once, or gas film); the law loops over the masters and takes Henry constant and mass from the plan. Add the folder to `LayeringTest` |
| B4 | B | solve: read; thread: from its javadoc | `runtime/fluid/IslandCertificate.java:412-424, 433`; `AqueousExchange.java:550` | `due` runs on the server thread and calls `exchangeDue` up to 2 log2(n) + 3 times; each solves the law for every vessel that `shows`. AGENTS.md: no process state on the tick loop | An island with B1's vessels solves each of them several times at every certificate attempt. The cost is small (at most about 180 charge balances a solve in the probes) | B1's step 2: read the interval's outcome, solve nothing |
| C1 | C | read; size: candidate | `V3AbsorberEfficiencies.java:266-267, 321-322` | S51's "gas film alone" was justified for ammonia and strong acids. Package W's sulfur dioxide and mercaptans now fall under it, though a mercaptan's liquid film counts | An absorber takes up mercaptans too well | With B3: the role comes from the record |
| C2 | C | read | `src/main/resources/data/icheme/materials/properties/chemsep_ammonia.json:5` | `henry_in_water` was added and the record's revision stayed r1; SO2 and the mercaptans went to r2 for the same change | None in a save: the sub-record's own revision enters the model's thermodynamic revision, so saved contents restate. The record breaks the rule only | Bump it with the next change of the file, or state in `rules/saves.md` that a sub-record with its own revision is the holder |
| C3 | C | read, measured | `science/aqueous/AqueousLaw.java:411-429` | A strong ion counts in the ionic strength and not in water's activity; the same chloride as a master counts in both | 2 mol/kg of caustic: water's activity 0.965, by its own rule 0.933 (3.5 %). The batch's documents do not state it | Add the strong ions to `solutes`; the references of caustic and chloride waters move and are restated |
| C4 | C | read | the records; no species of S²⁻ | Weiland prints the second constant of H2S (pK about 13.4). Now that caustic takes up mercaptans, a caustic wash takes one hydroxide per H2S, not two | Strong caustic holds up to twice the H2S per mole. Under pH 10 no effect | A species record, no code; or state it in the plan |
| C5 | C | read | `science/aqueous/AqueousPlan.java:26, 212` | A 17th master throws in the plan's constructor, not at the records' check (10 today) | A data pack with 17 masters fails at the first model, without a file name | Check the count in `AqueousRecords.check` |
| C6 | C | read | `AqueousPlan.java:177-189` | `revision()` leaves out the master that is counted as a strong ion because its compound is not listed | A revised chloride record leaves such an island's certificate valid | Add those masters' revisions |
| C7 | C | read | `science/pollution/SoilWater.java:58-67` | The soil does not know bicarbonate, bisulfide, bisulfite and the mercaptides | Spilled caustic that has taken up CO2 or H2S reads as free caustic; SO2 water's acid reads as nothing | Read each ion tag's charge and strength from the records; keep the closed form |
| C8 | C | read | `AqueousExchange.java:564`; `science/plant/column/WaterTrays.java:446`; `science/aqueous/WaterReader.java:251-261` | Three small ones. `shows` skips a strong acid that is all molecule, against its comment. `charges` counts every strong master as an anion (no strong base today). A concentrated acid read as diluted mixes two water masses in its capacities and totals | Hydrogen chloride whole over free water is not pending; the next exchange still takes it up | `shows`: drop `plan.strong(m)`. `charges`: use `plan.base(m)`. `WaterReader`: one mass |
| C9 | C | read, measured | `src/test/java/com/wormzjl/icheme/science/fluid/network/AqueousExchangeTest.java:353-396` | The random test of package W has no amine, and the one with an amine has no SO2. Unguarded in a vessel: SO2 taking the amine's proton, the gas this frees, its heat, and the order of the two transfers. Both pass by their seed: each of six other seeds with an amine leaves 1 of 600 due, and two of six with SO2 do | A change of the closure breaks SO2 in an amine drum and no test fails. A probe of 1,000 such vessels found no fault today | One generator with every master; after B1 assert that no vessel is due, for any seed |
| C10 | C | read | same, 380-391 | It leaves the loop at `UnsupportedPhases` from the exchange, and does not count a stock that still moves after 40 starts | A2's hold and A1's swing pass unseen (6 of 3,597 stocks still moved after 40 starts; four stopped after 100 to 1,299) | Assert no throw, and count the unsettled |
| C11 | C | read | `BoundGasExchangeTest.java:284` | It asserts a failed exchange is skipped and counted, not what `pending` says then | B1 | Assert `pending` is none afterwards |
| C12 | C | read | `LayeringTest.java:268` | Does not scan `science/masstransfer` | B3 | Add it |
| C13 | C | read | no test | Nothing checks elements, charge and energy over a random mixture of all masters through repeated exchanges; each test checks its own case | A mix with two amines, SO2, mercaptans and caustic is unguarded. The probe found it exact | Keep the probe's check as one test, 200 vessels |
| C14 | C | read | `documentation/reference/code-guide/solutes-reactions.md:215-218, 245`; `SoluteExchange.java:105`; `SoilWater.java:35`; the sources of `hydrochloric_acid_pair.json` and `hydrogen_chloride_acid.json` | (a) "No answer: the vessel keeps its split" is untrue without an amine (A2). (b) "nothing is due after a closure that books nothing" is untrue (B1). (c) "No class names a compound" is untrue (B3). (d) `pending`'s javadoc says "no solve". Two removed records are still named: `water_ionisation`, `hydrogen_chloride_ionisation` | A reader trusts them | Correct (a) to (d) with the fixes; name the present records |
| C15 | C | read | `monoethanolamine.json`, `rate` | Versteeg advises his equation 33 only up to 313 K; the record does not say so, and a regenerator uses it near 390 K, as DEA's borrowed factor does | An efficiency of CO2 in a hot stripper rests on an extrapolation nobody sees | State the range in the record's source |

Slow repeats, no finding: 2 of 3,597 stocks repeat a move of 1e-5 of a home without end, just above the 1e-6 floor. The interval books such a move, so it does not make the vessel due.

## Constants

**Checked against the paper here, and equal** (text extraction and hand arithmetic at 298.15 K)

- Weiland 1993, Table I: acid constants of MEA, DEA, MDEA; carbamates of MEA and DEA; carbonic acid, bicarbonate, hydrogen sulfide; Henry constants of
  CO2 and H2S; printed ranges. The scan loses two minus signs and shifts one column; the values used give pK 6.35, 10.3 and 7.0.
- Weiland 1993, Table II: ion sizes. Tables IV, VII, XIII: all 24 pair terms. Their unit is not printed beside them; kg/kmol follows from the paper's molality in kmol/kg.
- Edwards 1978: Table 1, ammonia, water, SO2 (first constant with the sign corrected: 0.0131 mol/kg); equation 20, ammonia's carbamate; Table 3, Henry constants of ammonia and SO2; ranges.
- Tsonopoulos 1976, Table II: both mercaptans' acid constants (the methyl one's coefficient is the paper's own estimate).
- Versteeg 1996: MEA's rate (eq. 33), DEA's zwitterion set (Table VIII), MDEA's rate (Table XIII, Tomcej and Otto; the paper's eq. 42 is 2.3 times it),
  CO2's Henry constant (eq. 19) and diffusivity (eq. 22), the viscosity exponent 0.8 (eq. 24).
- Weiland 1998: equation 5 and Table 7, viscosity of the three amines.

**Not checked: no paper here**

- Hydrogen chloride's constant and slope (Sander), and the chloride pair term set from it.
- Both mercaptans' Henry constants (Sander).
- Ammonia's rate (Pinsent 1956 through Valenti 2018) and its diffusivity (Frank 1996).
- The three amines' diffusivities (Snijder 1993).
- The solid ammonium bisulfide's constant (Lewis 1969).
- Ion sizes taken from Kielland 1937.
- Bisulfite's second constant where it is given to Maahs.
- The attack records (`LOSS_CORROSION_SOURCES.md` was not followed to its sources).

**Not checked: not found in the text**

- The caps' basis, "the data end at 35, 40 and 50 wt%" (MEA, DEA, MDEA): the extracted text of Weiland 1993 does not state it.
