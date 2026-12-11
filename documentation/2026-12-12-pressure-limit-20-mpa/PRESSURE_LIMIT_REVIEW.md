# The pressure limit to 20 MPa: review

Package P0 of the catalyst work plan ([CATALYST_WORK_PLAN.md](../2026-12-11-catalyst-trickle-bed/CATALYST_WORK_PLAN.md), section 5). The owner's decision O1 of 2026-12-11, "Yes, 20 MPa": a hydrocracking reactor runs at 15 to 19 MPa, so the largest operating pressure must reach that.

## Expected behaviour

- A desalter's operating pressure (and, later, any equipment that reads the shared limit) may be set from ambient + 10 kPa to ambient + 20 MPa. A pressure safety valve may be set over the same range.
- A boiler keeps its own top drum set, ambient + 10 MPa (101 bar). Its steam tables (`BoilerTable.TOP_PRESSURE`, 133 bar) are sized on that top and do not change.
- The crude cuts' property records end at 2 MPa. Above it the cuts extrapolate on PR78, with no hold (rules/physics.md, thermo validity). The flash must therefore stay solvable and smooth up to 20 MPa with hydrogen.

## The limits

| Constant | Old | New | Readers |
|---|---|---|---|
| `EquipmentShape.MAX_OPERATING_PRESSURE` | ambient + 1e7 Pa (10.101 MPa) | ambient + 2e7 Pa (20.101 MPa) | the shape's check and its read (`EquipmentShellBlockEntity`), `DesalterSizing.built`, the constructor screen's clamp, `EquipmentConstructorBlockEntity`, the spec's `operatingPressure` check |
| `FluidDeviceSpec.MAX_RELIEF` | ambient + 1e7 Pa | ambient + 2e7 Pa | `reliefTakes` (and through it `Placement`, the `FluidNetwork` relief edits and the spec's relief check), the spec's `desalterPressure` check, the `FluidNetwork` desalter set edit, `DesalterCut.plannedPressure` |
| `BoilerLaws.MAX_SET` (new) | — | ambient + 1e7 Pa (the value both limits had) | the `Boiler` record's check, `FluidNetwork.boilerSets` (its message still ends "and 101 bar"), `SteamDrum.set`, `ColumnDoor.steamPressure`; `BoilerCut.drumSet` stays bounded by the stored set |

`MIN_OPERATING_PRESSURE` and `MIN_RELIEF` do not move. Nothing saved changes meaning: a value inside the old range reads as before; a value from 10 to 20 MPa that the old build dropped as a repair now reads. No format number moves.

A boiler's safety valve may now be set above 101 bar, over its drum's top set. The old shared limit did not allow it. The drum itself still stops at 101 bar.

## The readers (P0.0)

Every reader of `MAX_OPERATING_PRESSURE`, `MIN_OPERATING_PRESSURE`, `MAX_RELIEF` and `MIN_RELIEF` in `src/main` and `src/test` is in the plan's table. No test pinned 1e7, `1.0101325E7`, "101 bar" or "100 bar" with these limits except `BoilerSetsTest.theServerChecksEachRange` (102 bar refused), which stays true. No `en_us.json` message carries the limit's number.

A limit that is not one of these constants:

- The fluid package's input envelope (`FluidDomain.requireInputPressure` and `requireInput`, read by a pressure-control valve's set in `FluidNetwork`, a generator's or void's spec in `FluidDeviceSpec`, and the `FluidFacts` clamp). It is the hull of the member data ranges. For `icheme:refinery` it is 100 Pa to 30 MPa (the qualification test prints it), above the new 20.101 MPa limit, so it refuses nothing new. Not changed.
- `BoilerTable`'s comment still names `EquipmentShape.MAX_OPERATING_PRESSURE` for the 101 bar its `TOP_PRESSURE` is sized on. Its value is right. The file is outside this package's four boiler reads, so the comment is left for the boiler batches.

## The qualification (P0.1)

`G3F12HydroprocessingRegionTest` (family G3 F12): the medium and the heavy crude's diesel (`crude_pc05` to `07`), vacuum gas oil (`08` to `10`) and residue (`10` to `12`), each with hydrogen at 300, 800 and 1500 Nm³ per m³ of oil and 1 mol% hydrogen sulfide in the gas. TP at 573.15, 623.15, 673.15 and 703.15 K and 2, 5, 10, 15 and 20 MPa, a PH flash back at each state's enthalpy, and TP at 1.8 to 2.2 MPa in steps of 0.1 MPa: 1080 requests.

| Summary | Worst | Declared | Where |
|---|---|---|---|
| PH flash back, mK | 0.0 | 1 | every state; the brief's limit 10 mK is asserted |
| Phase share step at the edge, hundredths of a percentage point | 64.4 | 65 | medium crude diesel, 300 Nm³/m³, 623 K, 1.8 to 1.9 MPa |
| Oil density step at the edge, hundredths of a percent | 20.7 | 21 | medium crude VGO, 1500 Nm³/m³, 703 K, 1.8 to 1.9 MPa |
| Oil enthalpy step at the edge, hundredths of a percent | 87.9 | 88 | the same |

- Every flash converged. No `INTERNAL`, no failure.
- Each worst step lies at 1.8 to 1.9 MPa and shrinks as the pressure rises, so the change is smooth. None of the steps is at the 2 MPa edge.
- The brief's 1 % step limit holds as an assertion; the declared bounds are tighter.
- A feed all vaporised (diesel at 623 K and over with much hydrogen) is a single gas phase. Its density rises with its pressure, 1/19 at the step from 1.9 to 2.0 MPa. For it the test judges density over pressure, its compressibility (the change of measure is described below).
- Coverage, measured: every state is graded `ESTIMATED_DECLARED_ERROR`, at 2 MPa as at 20 MPa.
- Read in the code: the package envelope reaches 30 MPa. The island's notices (`FluidThermodynamics.dataRanges`) check a component's temperature, not its pressure, so nothing names the cuts' 2 MPa end (see the README's open items).

Hydrogen in the oil phase, Nl per kg of oil per MPa of hydrogen partial pressure. The engine is set beside Korsten and Hoffmann (1996), over the 314 two-phase states. It is printed, not asserted:

| Cut | Engine / Korsten-Hoffmann | Trend |
|---|---|---|
| Diesel | 1.19 to 2.66 | rises with the temperature and the pressure (1.24 at 573 K and 2 MPa, 2.64 at 703 K and 20 MPa) |
| Vacuum gas oil | 0.60 to 0.86 | near flat; 0.66 to 0.82 by mean |
| Residue | 0.27 to 0.40 | flat, about 0.33 |

The engine's every hydrogen pair is zero (the owner's rule). It dissolves too much hydrogen in the light cut and too little in the heavy. No rate law reads this value. The catalyst plan's kinetics take Korsten and Hoffmann's own solubility (`CATALYST_REACTOR_PLAN.md`, T5), which is why the comparison is not an assertion.

The continuity measure changed once. The first run judged a feed vaporised to a single gas phase on its plain density. It listed 64 steps of 4.7 to 5.7 % as failures, all diesel at 623 K and over, all one phase with no phase change. That is the rise of a gas's density with its pressure, 0.1/1.9 MPa = 5.3 %. Since then the test judges such a phase on its density over its pressure. Its worst step is then about 0.1 %. A liquid is still judged on its density.

## No reference moved

- P0.3 and P0.4 give the four drum readers the same value under a new name.
- P0.5 widens two accepted ranges. No state, no solve and no printed reference reads the limit's value inside the old range.
- The picked classes pass with no reference re-recorded (see the README's history for the run).
