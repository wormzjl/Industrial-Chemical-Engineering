# The reading of stage A3: its ten findings cured

2026-12-28, `claude/determined-bhabha-7db0eb`, one commit after A4. The findings and rulings are `UNIFIED_AQUEOUS_A3_FINDINGS_REVIEW.md` on the batch
branch. Direct calls only. [M] measured, [R] reasoned. Mass, elements and energy close in every run; oil columns give the same bits.

## In short
- All ten are cured. 1, 2 and 4 rest on one floor: an amine solvent has over 0.1 % of its moles as amine (`FoamingLaw.SOLVENT`, S50's).
- The strong ions have one measure in place of a switch. Salted regenerators move by at most 1 % of their lean sulfide.
- Of the reader's six doubts one is a real step (rated trays from a trace of amine), one was cured on the way, four are no fault.
- `AssemblyGameTests` did not compile since A3 step 3 (the game tests were in no direct build). It does now.

## The one floor
| Reader | Under it | Over it | At it |
|---|---|---|---|
| Foaming (S50) | ramp from a sour water's 0.60 | an amine's 0.95 | no step |
| Strong ions | mostly the water's | mostly the amine's | equal weight: a mole of amine counts as 18 kg of water. No step |
| Absorber | takes its share of the gas it meets, as an oil | takes acid gas up to the amine's limit | solved column the same (1.4423 and 1.4421 mol/s of H2S left [M]); at 5 % less solvent than solved, 1.4423 and 1.4464 |
| Loading on a page | none | shown | – |

Why 0.1 %: it is the point where S50 already calls a stripper an amine's, 0.055 mol/kg. The 1e-6 of the column's list says what a solve can see, not what is a solvent.
**One exception:** the booking of bound compounds asks for any amine in what the step took. A floor there would leave the books open by what lies under it.

Why the switch went: with it, the floor would have been a step. A sour water with 0.1 mol/kg of caustic at 0.1 % of MDEA holds 0.963 mol/s of sulfide in its bottoms counted per water and 0.879 per amine [M].

## Findings
| # | Cure | Proof |
|---|---|---|
| 1 | No limit unless the solvent is an amine solvent; the limit's least value is per mole of the solvent's own amine | A wash of a gas with 1e-5 and 1e-4 of amine: all its gas in contact, 1.5 and 1.9 % of the H2S and all of the amine taken |
| 2 | One measure for the strong ions | Caustic 0.05 mol/kg with amine from 1e-7 to 1e-5: 1582 to 1584 mg/kg of sulfide in the bottoms; 1518 on both sides of 0.1 % |
| 3 | `SplitTable.motive`: on water trays the ejector's steam, and what it carries, leaves with the distillate. Priced as water, for the distillate's own price was 6 % short (46.1 for 49.2 kJ/mol). The sheet had it at the water outlet, which a running water column does not feed; it is in the distillate there too | A running column at 0.5 bar: the sump gets the feed's water alone; books to 5e-15 |
| 4 | Booked by the amine of all that the step took | With 1; the running rigs' books |
| 5 | The sheet passes clean water to the bottoms with a warning; the condenser takes what goes round in the steam | 10 kg/s at 3 MW: out at 114.5 °C, condenser 2.18 MW, balance closed |
| 6 | `drift` is 1 where the solved water held no gas and this one does | `WaterTraysTest` |
| 7 | A start stands on neither liquid (`Job.water` null) and takes the heavier | Water of 0.7 and 1.3 times the oil's weight, on a design of oil and of water: the same answer |
| 8 | An absorber's gas that salts asks for more or warmer solvent, on the sheet by its own line (`column.salt_treated`) | Read |
| 9 | Comments reworded; one test renamed | – |
| 10 | `ColumnTurningFeedRunTest`: an oil column whose feed turns to sour water and back, on its own solves | Books of every compound to 2e-14, energy to 9e-15 |

In 10 the column passes its feed for three minutes of play while oil and water come mixed: six solves of the light oil with much water in it are refused. It comes out by itself. Not cured.

## Asked of the author
**Why `ammoniaLeavesWithTheGas` turned for monoethanolamine.** The old bound was wrong. Before A3 the cubic alone read ammonia in an amine: it had no ammonium, so all of it counted as volatile. [M], the test's column (16 trays, 0.05 mol of vapour per mol of liquid under the feed):

| | Tray 3 | Tray 9 | Tray 16 |
|---|---|---|---|
| Molecular share of the ammonia (the rest is ammonium), pH | 0.40, 7.69 | 0.67, 7.95 | 0.81, 8.11 |
| Stripping factor VK/L, the law | 0.19 | 0.72 | 1.10 |
| The same, the cubic | 0.57 | 1.29 | 1.64 |

Under 1 a tray sends ammonia down. Under the law that is so down to tray 15, so 16 % leaves with the gas and 84 % with the lean solvent. Methyldiethanolamine has twice the vapour there (0.10 to 0.13) and passes 1 at tray 5: 99 % to the gas.

**The six doubts.**
1. *Rated trays from a trace of amine.* True. Water against a gas with 5 % each of CO2 and H2S, ten trays [M]: at 5 bar the H2S that slips goes from 4.008 to 4.084 of 5 mol/s when 2e-6 of amine comes, CO2 from 4.688 to 4.770; at 50 bar H2S from 0.0034 to 0.021. The rated trays are the better answer (efficiencies 0.11 and 0.29 at 5 bar), so the cure is rated trays for any water, not a floor. Not built: it moves every water wash. **Built since**, [RATED_TRAYS_REVIEW.md](RATED_TRAYS_REVIEW.md).
2. *`Run.ions`.* 62 numbers, 0.5 kB a column, null unless ions came with the last cycle on oil trays. Left.
3. *A reopened sheet.* True where the water weighs one to two times the oil. Cured: a sheet's first pass takes the heavier liquid, so its answer does not hang on the runs before it; the choice holds within one run.
4. *A gas feed on the sheet.* No difference: `WaterTrays.hold` asks at the condenser's temperature as a start does.
5. *A strong acid as a molecule.* It solves: 0.1 mol/kg of hydrogen chloride leaves whole at the bottoms and holds 1.03 mol/s of ammonia, 1.11 as an ion. The molecule falls from the feed tray, the ion is counted above it too.
6. *The old `service` key.* Read as parted, with no word. No sheet in the repository holds it. An alias would be against the rule on versions before the release. Left.

## What moved
- Salted regenerators, 0.02 and 0.05 mol of anion per mol of amine [M]: lean sulfide by -0.2 to -1.0 %, lean CO2 by under 0.1 %, ammonia by +0.1 to +0.2 %, the sump by nothing at 1 mK. No other test's number moved.
- No format number moves and no byte's place. The flag for "per amine" is written 0; a saved table that has it set is dropped and solved again.
- `V3Chemistry`'s revision is r3, so the pinned digest of one test is new; its profile is the same to the bit.

## The old laws' cases
`AqueousLawTest` has them again: every species at three states against the script (1e-8), 0 and 150 °C crossed without a step and with the notice, an anion and a cation alone.

## Tests by direct call
56 classes on the final code. What fails is known and older: `TreatingUnitTest` 3 and `SourWaterUnitTest` 4 (stored numbers, package T), `SimulatorColumnsTest` 1 (the Chinese texts), `FluidCheckpointFormatTest` 1 (it needs a flag that Gradle sets).

## Waits for Gradle
The picks of A2, A3, A4 and this commit together, and the game tests `AssemblyGameTests` and `IntegrityGameTests`.
