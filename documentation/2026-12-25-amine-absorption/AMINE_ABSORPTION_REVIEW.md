# Amine absorption: review of the first merge

Batch `2026-12-25-amine-absorption`, branch `claude/gallant-bhaskara-bd89db`. The owner's word (2026-12-25): the batch as
it stands goes into `main`; the player's side of the column waits, because the batch's format numbers are not reserved.
The plan is `AMINE_ABSORPTION_PLAN.md`; the history is in `README.md`.

## 1. What merges

| Part | What it is | Reached in a game |
|---|---|---|
| K1 | Monoethanolamine, diethanolamine, methyldiethanolamine and six bound compounds (an amine holding CO2 or H2S) in the material package | Yes: the fluid pickers |
| J1, J2, J3 | `AmineLaw` (Deshmukh-Mather, Weiland 1993), `SourWaterLaw` (Edwards 1978), `TrayRateLaw` (tray efficiencies of H2S and CO2) | Through their callers |
| H1 | Three-slot flash: a reseed that gains no phase starts once more by descent on Gibbs energy | Yes: every network flash at the dry end |
| N1 | A vessel's amine takes up acid gas and gives it back (`SoluteExchange.boundGas`, `BoundGas`) | Yes |
| C1 to C5, A1, C2b | The column model on an amine or a sour water chemistry: regenerator, absorber (no condenser, no reboiler, tray efficiencies), sour water stripper, several feeds, live steam, total reflux | No: test scope |
| C6a | The plant's amine service: a regenerator as a running column, which comes up from cold by itself | No: nothing saves a column's service yet |
| L1 | Amine lost to heat in a column's bottom (`degraded_amine`), and loaded amine as a corrosion mechanism of carbon steel | The corrosion: yes. The loss: no |
| F1a | Foaming in the column model: derated trays, oil that condenses on trays, solvent carried over | No: test scope |

Waiting for the format numbers (state format, wire, shape fields): the column state's saved step (C6a step a4), the
player's side of the column (C6b), foaming on the plant side (F1b), the absorber and the stripper as equipment (A2), the
test world (T1, also after the acid-removal batch), the pages and the unit's guide chapter (G1). W1 (hydrogen sulfide
ionisation in sour water) stays on `claude/amine-kernel-probe-5b4aa4`: it moves the hydrocracking unit and belongs to T1.

## 2. Reviews

Four code reviews by reading, each filed here with a State column; every finding is fixed or closed with its reason.

| Review | Findings | The defects |
|---|---|---|
| `AMINE_COLUMN_MODEL_REVIEW.md` (C2, C4) | 16 | fixed in the column thread's second pass |
| `ABSORBER_COLUMN_REVIEW.md` (C5, A1, `BoundGas`) | 2 defects, 7 risks, 8 cleanups | a tray below efficiency 1 could lose a gas the row passes on (3 of 72 lean absorbers read no CO2 in the treated gas when stepped down from equilibrium trays) |
| `VESSEL_EXCHANGE_REVIEW.md` (N1) | 2 defects, 8 risks, 2 cleanups | one gas displacing the other could make amine; the exchange stopped outside the law's range |
| `COLUMN_PLANT_REVIEW.md` (C6a, L1) | 3 defects, 7 risks, 5 cleanups | a saved amine table reloaded as a hydrocarbon one; a refusal cleared each cycle; a failed set point solve asked without end |
| `FOAMING_COLUMN_REVIEW.md` (F1a) | 2 defects, 5 risks, 5 cleanups | a later notice erased the foaming notice; condensing oil read at the authored pressures |

## 3. What moves against `main`

- Stored fixtures: `test_world/u300.case`, `u400.case`, `u500.case` and `src/test/resources/thermo/engine-digest.txt`
  (K1's package, with the amines and the bound compounds). No saved or wire format changed; `FORMATS.md` is untouched.
- H1: steam and boiling grids at the dry end that had no answer now have one (steam 240, 85 and 76 unanswered states
  to 0; boiling 762 and 36 to 0); 7,392 older states are the same to the bit.
- Crude and ethanol columns: the probe columns are the same to the bit after every column package.
- Corrosion: water without amine is unchanged (carbon steel at 60 °C under 1 bar of CO2, 1.39 mm/y). Water with amine
  is new: 0.20 mm/y at 0.5 wt% of MEA, 0.035 at 1 wt%.
- A moved text, no number: a column's audit keeps 16 lines, and the world's package fills 15. A warning now takes the
  place of the last plain line on every column, so a flooded crude column with a pumparound says in its audit that it
  floods (the medium crude in a 5 m column, line 16: "smallest cooled-tray vapor leaving/entering ratio: tray 17 at
  0.8587" becomes "Warning: tray pressure drop is too high: tray 34 is at 163% of flood ..."). No stored file holds
  such a line; the solved state is the same to the bit.
- A moved bound: a loaded four-zone reactor keeps 34,920 bytes with this batch's nine compounds, against 33,120 on main
  (72 bytes in each of 25 arrays); `ReactorMemoryTest`'s bound goes from 34 to 35 kB. Open to the owner's veto.
- After the merge of 0.44.14 the three test world cases are main's, recorded again on the package's 62 compounds
  (`u300.case` 22,260 to 22,333 bytes, `u400.case` 22,022 to 22,325, `u500.case` 47,622 to 48,091): every mass flow and
  temperature equals main's to the bit. `engine-digest.txt` is as this batch recorded it; the package stays
  `refinery-tier1-r7`.
- Left out of the lane, run by name: four cold-start sweeps (216 regenerators, 1,296 absorbers, 1,458 sour water
  strippers, 648 foaming absorbers).

## 4. Merge checklist

- Code guide: the chapters of the changed code and their snapshot lines (`amine-law` for the general ones, each thread
  for its own).
- Tutorial: one read step (`hydrotreating/amine`) and two terms ("amine", "loaded amine"). The treating unit's chapter
  comes with the player's side.
- Translations: the translation commit follows the last English line.
- Tools: `tools/amine-absorption/` stays (the batch goes on); no folder became single-use.
- Code only tests reach (`main-reach.pl`): `V3AbsorberEfficiencies`, `V3FoamingProfile`, `TrayRateLaw`. They are
  product code whose caller is the absorber as equipment (A2); they stay in `src/main`. For the owner to confirm.
- Seen in the code guide's check, not changed: the sizing has no check of its own against total reflux; it relies on
  the column door always writing a reflux ratio.
- Probes and rigs in `src/main`: none.
- Version: 0.45.0, the owner's choice on 2026-12-26 (a model batch with new content; the other choice was 0.44.15).
- The final lane, once, on `024b84476` (the batch with main at 0.44.13; `bash tools/merge-lane/lane.sh head`, output in
  the law thread's `tmp/merge-lane/head/`):

  | Step | Result |
  |---|---|
  | Selection | `test` 703 of 916 classes, `holdGates` 18 of 18, `columnGates` 93 of 99, `equipmentGates` 44 of 50; no `FULL` line |
  | Tests | 5,805 tests, 0 failures, 0 errors, 0 skipped, the language tests among them |
  | Regression | chain-100 exact; 33 of 33 junction lines identical |
  | Game tests | 203 of 204 pass. Red: `PipeLayingGameTests.aColumnNozzleTakesNoLargerPipeThanItsPlaceClears` ("The 0.5 m column's reflux takes 0.0909 m, not 0.25 m") |
  | Campaign | 68 watch seeds, 5 held, 0 refused; against the stored lane `50b4246e0` no new hold (cold 514; coking 6, 279, 621, 678, as before), every seed's result line identical |

  The red game test is not this batch's: main's 0.44.13 model fixes (`b425dd3be`) made thin necks collide at 0.088 m, and
  the fix (`2e8b4e4bc`) is on main since 0.44.14. The other batch's lane failed on the same test with the same message.
- Main moved to 0.44.14 (`a5f2579e9`) during the lane. The lane does not cover the join: that is covered by the tests
  `select --since 024b84476` picks on the merged tree and by the red game test's batch run by name there (the README's
  last history lines). No second lane ran.
- The join with 0.44.14 (`fd737df26`, `f15a0c01e`; 14 conflicts, both sides kept): the picks of `select --since 024b84476`
  pass, 5,555 tests (`test` 4,437, `holdGates` 148, `columnGates` 567, `equipmentGates` 403), no `FULL` line; 13 of 13
  game tests pass in a fresh world (batches `pipe-laying`, `reactor`, the four `hydro-reactor` ones, `hydro-purifier`),
  the lane's red one among them. Not run on the merged tree: the exact regression, the campaign and the full game test
  step, which `select` marks due.

## 5. Not verified

- Nothing of this batch was seen in a client: the pickers' new names, the vessel's notices, the guide step.
- Each thread tested its own changes; the merged tree as a whole is tested by the final lane only.
- No column in a game runs in amine service, so the plant's amine service, the loss and foaming are proven by tests alone.

## 6. Open to the owner's veto

The plan's section 6 lists S1 to S30. From this merge: S15 (light paraffins foam a fifth as much, the owner's), S22
(a passing column in amine service heats what passes), S23 (the trip measured against the reboiler's duty in amine
service), S25 (only the amine's loss counts the kettles' pools), S26 (in a vessel one amine exchanges), S27 (a wall's
rate weighted by what the amine can hold), S28 (the sulfide film blended over a band). The vessel's three notices show
at the detailed information level only, like every data-range notice.

## 7. Open items

The plan's section 7. New from the last packages: rich solvent that filled a gas port in a test plant hardly drained (39.0 of 40.3 mol
still there after 2,100 ticks, while 217 of 2,874 mol of gas got through; cause not looked for); 13 of 1,458 sour water strippers fail in
two edge groups; 1 of 220 random regenerators fails a condenser check at 1.2e-8 against 1e-8.
