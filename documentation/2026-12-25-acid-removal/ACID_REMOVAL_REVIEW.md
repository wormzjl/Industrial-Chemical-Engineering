# Acid removal on the catalyst bed: review

Owner, 2026-12-25: "Acid number didn't change after hydroprocessing?", "Add it but think well first", "The most important thing is how it should interact with the
catalyst system". Lane: catalyst and trickle bed. Class: new physics; results move (section 5).

## 1. The defect

The oil's acids are a tag (`acid`, mg KOH per g) on each cut. No reaction took it, so a diesel left a hydrotreater at 340 °C and 60 bar with the acid number it came
with. In a real hydrotreater acids are among the first things to go: the first bed takes them whole.

## 2. With the catalyst

One reaction, RCOOH + 3 H2 -> RCH3 + 2 H2O, as sulfur and nitrogen are taken: a rate a kg of catalyst, times the pellet's sites, times how far the molecule gets in.

| What the catalyst has | What it does to acid removal | Basis |
|---|---|---|
| Hydrogenation function | the whole rate. Cobalt 0.5 of nickel-molybdenum, nickel-tungsten 2, chelated and phosphorus as for nitrogen | the acid's first step hydrogenates its carbonyl; the functions are the catalyst's own (catalyst.md) |
| Metals, surface | sites. A low-metals wide-pore catalyst does 0.31 of a high-metals one; 0.30 read | not fitted |
| Sulfiding | an oxide takes none; half sulfided gives 0.52 of the extent. A bed under 230 °C does not sulfide itself | the bed's own state |
| Coke | 0.73 of the sites at 230 °C and 20 bar once lined out: 0.17 left becomes 0.33 | the bed's own coke law; the constant is fitted with it |
| Metal deposits, sintering | through the same `Activity.sites()` | no own rule |
| Pore | the acid is its cut's own molecule, 1 nm or so: free in the pore until the mouth closes | as free nitrogen |

What the reaction does to the catalyst bed: it takes 3 hydrogens a group, gives 45 kJ per mole of hydrogen, and dilutes the gas with 0.04 to 0.11 % of water. The other
reactions share that hydrogen: the shop's share of sulfur removed falls by 0.0002 and of nitrogen by 0.0004 at the most.

So design matters where the bed is cool, which is a real service (acid removal from a crude at 230 to 250 °C and 20 bar, with nine tenths of the sulfur left in), and does not in an
ordinary hydrotreater. The table of five designs is in the batch's [README](README.md).

## 3. The law

`k = K (C_H2 / C_ref)^0.2 exp(-E/R (1/T - 1/633.15))`, first order in a cut's acids. K 5.810e-2 cm³/(g s) on the reference sites at 360 °C, E 67 kJ/mol.

| Number | Basis | Mark |
|---|---|---|
| K | [US 6,063,266](https://patents.google.com/patent/US6063266), Table 2: 0.2 left of 2.6 from day 10 to day 95 at 230 °C, 20 bar, 1 volume an hour, nickel-molybdenum | read, fitted with coke at its level |
| E | [US 9,127,215](https://patents.google.com/patent/US9127215), Table 2: 14, 48, 81 % gone at 250, 300, 350 °C; error a factor 1.08 | read, fitted |
| Order 0.2 in dissolved hydrogen | no effect from 20 to 50 bar (US 6,063,266) nor 40 to 70 bar ([Chalmers thesis 503400](https://research.chalmers.se/publication/503400/file/503400_Fulltext.pdf), stearic acid); 0.2 and 0.6 at 5 to 12 bar (US 9,127,215) | chosen between them |
| Hydrogenation alone | "nickel about twice cobalt on decanoic acid" | a search result's words, the paper not read |
| 45 kJ/mol H2 | acetic acid to ethane and two waters, gases at 25 °C | ethane and water from `tools/thermo-glenn`, the acid recalled |

Checks, nothing fitted on them:

- Day 1 of the same run: 0.16 modelled, 0.1 measured.
- 20 bar, 230, 250, 300, 350 °C: 0.20, 0.04, 0, 0 modelled; 0.15, 0.07, 0.06, 0.15 measured.
- Cobalt-molybdenum, 2.19 in, 250 °C, 40 bar, 3 volumes an hour: 0.73 modelled, 0.5 measured (Appl. Catal. A 606 (2020) 117835, through a search result). The law is a factor 1.4 slow there.
- Low against high metals, [US 5,910,242](https://patents.google.com/patent/US5910242): 0.31 modelled, 0.30 read.
- At 5 bar with little hydrogen: 83 to 100 % modelled, 14 to 81 % measured. Far too fast there; no such bed runs in the game's units.

The engine's own bed on the patent's run (`AcidRemovalTest`): 0.15 new, 0.30 from day 60 to day 95.

## 4. Left out

- Decarboxylation to carbon dioxide or monoxide: its share falls with pressure (thesis: 38 to 23 % from 40 to 70 bar).
- Hydrogen sulfide's lift, 1.3 to 1.9 times at 4 % of it (US 5,910,242). The law is on the slow side.
- The floor of 0.06 that the measured acid number never passes, and its rise again at 350 °C.
- The acids' own cover of the sites, and what they and their water take from the sulfur's rate.

## 5. Structure and moved references

- `Reaction.Catalytic.Family.DEOXYGENATION(2)`: a family now states how many molecules a unit leaves as. `freesCompound()` replaces the tests that named sulfur and nitrogen, so the three run one
  path in `BedSolve` and `BedCycle`. No special case for acids anywhere.
- `BedTable.COMPOUNDS` holds water, so a bed's model always knows it. No saved format changes: a table is not saved.

| Reference | Before | After | Why |
|---|---|---|---|
| Diesel's rise, hydrogen (shop's bed, nickel-molybdenum) | 38.20 K, 39.70 Nm³/m³ | 38.39 K, 39.99 | the acids' hydrogen |
| Vacuum gas oil's | 98.18 K, 111.90 | 98.44 K, 112.39 | the same |
| `pore_life.json` | | 0.22 % at the most, the same plug hour | the same |
| U-300 make-up, fresh and coked, mol/s | 26.75, 22.7 | 26.84, 22.785 | the acids' hydrogen, so the purge stands where it did |
| U-400 | 317, 289 | 317.5, 289.55 | the same |
| U-500 | 333, 281 | 333.61, 281.56 | the same |
| U-400 fuel oil and distillate, ppm sulfur | 276, 23.9 | 264, 22.9 | its first bed 0.6 K hotter |
| The stored cases of the three units | | made again | the same |

The law check's fixture: every number it held is bit-equal; four entries are new.

## 6. Tests

- Every class `affected.mjs select --since 71b185650` picks has passed on the final code (test, hold gates, column gates, equipment gates), but two that wait for the translation commit: `LanguageFilesTest`,
  `SimulatorColumnsTest` (its Chinese case).
- The three left-out unit tests, by name: Size all on fresh and on 1,000 h old catalyst gives U-300's, U-400's and U-500's sizes again, and each unit holds its specification on the old catalyst.
- In the game (12 GameTests, batches `hydro-reactor`, `-residue`, `-treater`, `-cracker`, `hydro-purifier`, `reactor`, `catalyst`): R-301, R-401, R-501 and R-502 at full rate read what their sheets read.
- New: `AcidRemovalTest`, `FixedPlugTest.theAcidPlugIsTheLawChecks` (1e-9 against the law check), the acids' books in `BedCycleConservationTest`.
- Changed bounds: `ReactorCutTest` measures the gas against what is fed (1.1 times it; it was 1.3 times what the oil left of it). `BedCycleConservationTest`'s hydrogen book adds 1e-14 of the hydrogen the
  stream holds, for the rounding of a hundred takes. `ReactorBurnTest` holds the water to 1e-6, for the trace of acids the coke keeps.
- Not run: the other GameTests and the campaign's watch seeds, which the select names as due. They are the final lane's.

## 7. For the owner

- The paper that would fix the pair's ratio: Brillouet and others 2014, Applied Catalysis B 148-149, page 201 (decanoic acid on sulfided cobalt- and nickel-molybdenum).
- The Catalyst Shop's Test page shows no acid row: at its three feeds every design removes all of it. A cool acid feed would show the difference.
