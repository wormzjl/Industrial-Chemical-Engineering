# Acid removal on the catalyst bed

Status: In progress since 2026-12-25, branch `claude/acid-removal` (from the readings branch, `71b185650`), not merged.

The owner: "Acid number didn't change after hydroprocessing?", "Add it but think well first", "The most important thing is how it should interact with the
catalyst system".

## With the catalyst

- The record `deoxygenation` (family `DEOXYGENATION`): RCOOH + 3 H2 -> RCH3 + 2 H2O, first order in a cut's acids, all on the pellet's **hydrogenation** function, on the
  same working sites as sulfur and nitrogen. So metals, promoter pair, loading, chelation, sulfiding, coke, metal deposits and sintering all count, with no rule of their own.
- A cool acid bed, 230 C, 20 bar, 1 volume an hour, a crude of acid number 2.6 (`AcidRemovalTest`; acid number left, new and with its coke at its level):

| Design | 230 C new | 230 C coked | 250 C new | 250 C coked |
|---|---|---|---|---|
| cobalt_molybdenum_1994 | 0.53 | 0.81 | 0.15 | 0.37 |
| nickel_molybdenum_1994 | 0.17 | 0.33 | 0.03 | 0.10 |
| nickel_molybdenum_residue | 0.25 | 0.45 | 0.04 | 0.14 |
| residue_desulfurisation | 0.15 | 0.31 | 0.02 | 0.08 |
| nickel_molybdenum_phosphorus_diesel | 0.23 | 0.43 | 0.03 | 0.13 |

- An oxide catalyst takes none until it is sulfided. Half sulfided, or cobalt for nickel: 0.52 of the extent.
- An ordinary hydrotreater (diesel, vacuum gas oil, residue) leaves no acid on any design.
- Back on the bed: hydrogen, heat and water. The Catalyst Shop's shares of sulfur and nitrogen fall by 0.0004 at the most, the rise of its beds grows by 0.4 K at the most (0.6 K in the first beds of U-400 and U-500), no plug hour moves.
- Left out: decarboxylation, the lift of hydrogen sulfide (1.3 to 1.9 times read), the acids' own cover of the sites, their water on the sulfide. Too fast under about 20 bar of hydrogen.

## The law

Calibration 5 of `tools/catalyst-law/law.mjs`: constant on US 6,063,266 (Table 2, 230 C, days 10 to 95), energy 67 kJ/mol on US 9,127,215, hydrogen order 0.2, heat 45 kJ per mole of hydrogen
(the acid's heat of formation is recalled, not read). Checks not fitted: cobalt 0.73 left against 0.5 measured; a low-metals catalyst at 0.31 of a high-metals one against 0.30 read. No other number of the fixture moved.

## Moved references

- `pore_life.json` recorded again: 0.22 % at the most, the same plug hour.
- U-300, U-400, U-500: the make-up hydrogen raised by what the acids take, so each purge stands where it did: 26.75 to 26.84 and 22.7 to 22.785 (coked), 317 to 317.5 and 289 to 289.55, 333 to 333.61
  and 281 to 281.56 mol/s (left at 281, the coked purge would be 2.46 % of the make-up, under the unit's 2.5 %). The three stored cases made again. U-400's fuel oil 276 to 264 ppm sulfur and its distillate 23.9 to 22.9 (its first bed 0.6 K hotter).
- `ReactorCutTest`: the gas is measured against what is fed, not against what the oil left of it. `ReactorBurnTest`, `TrickleBedUnitTest`: the water made counts two for each acid group.

## Tests

`select --since 71b185650`, every pick run once, then the units above: all pass but `LanguageFilesTest` and `SimulatorColumnsTest` (Chinese), which wait for the translation commit.

## Open

- U-500's coked make-up, 281.6, is an estimate: run the three left-out unit tests by name (`HydroDieselUnitTest.theUnitIsSizedAgainAndHoldsCokedCatalyst`, the residue unit's, `HydroCrackerUnitTest.theUnitHoldsCokedCatalystAndIsSizedAgain`, 16 s, 40 s, 6 min).
- `select --since` for the classes the make-up, the stored cases and the last test edits reach; GameTests of the three units; the campaign the select names.
- `ACID_REMOVAL_REVIEW.md` (sources with links), the code guide (`trickle-bed.md`, `catalyst.md`, `solutes-reactions.md`), `tools/catalyst-law/README.md`.
- Two texts: the Acid number's hint and the reactor's "serves" line could name acid removal.
