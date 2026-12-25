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
- The final lane: see the README's last history line.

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
