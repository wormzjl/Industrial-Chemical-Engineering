# Main 0.36.0 merged into the solute and reaction batch

Package 1 of the 2026-11-22 brief: `main` 0.36.0 (`d1ac0da6c`) merged into `claude/solute-main-0360-4f163f`, from the batch at
`89f757e3b`. The merge base was `ec5e8cbb1`; main brought 325 commits. 42 files conflicted. Main's structure wins in the code it
rewrote, and the batch's features are rebuilt inside it.

## What main changed that the batch touches

- The equipment GUI revamp: every device's Overview (`DeviceColumn`, `DeviceMeters`, composition cards with `CompositionCard`,
  `CompositionTable`, `VesselComposition`), the boundary Overviews (generator, void, intake, outfall), the column Operation page
  reorganized into Basic info, Compositions, Hydraulics, Integrity and Solver (`OperationReadouts`, `OperationColumn`).
- Queued device edits (`DeviceEdit`, `FluidNetwork.prepareEdit`, `mergeEdits`): each field is a three-way merge of current,
  baseline and asked.
- Exchanger bypass stations and the fired heaters' fuel receivers, as facts schema 35 and 36 in the heat unit record.
- Catalog bays for air coolers (single design dimension), rebuilt gas turbines and combustion engines.
- `FluidView` gained `boundaryNozzles`; `OperationView` gained main's trays, compositions, air condenser and ejector.

## Formats

| Format | Main 0.36.0 | Batch before | After the merge |
|---|---|---|---|
| Fluid facts schema (`FluidFacts.SCHEMA`) | 36 | 34 (branch only) | **37** |
| Protocol (`NetworkProtocol`) | `icheme-26` | `icheme-10` (branch only) | **`icheme-27`** |
| State format | 53 | 54 | **54** (unchanged) |

- The batch's fields (desalter grid area, column feed tags, the still's and column's salt and coke sections) are written at 37;
  main's 35 and 36 fields are in the heat unit record, which the batch never touched, so no record holds both extensions in one
  field list. The reader takes absent trailing fields at their defaults as before; `readsSchema` still excludes 31.
- A world saved on the batch branch at its own schema 34 is not supported (the number means main's 34 now). FORMATS.md says so in
  the schema-37 row. The next batch takes facts 38 and `icheme-28`; neither is reserved on main.
- Corpus: `compat/fluid/schema-34/` is main's image; the batch's image is new as `schema-37/`, written by
  `FluidFactsCompatTest`. `compat/layouts/layouts.txt` is main's with the five desalter rows added (diffed: nothing else moved).

## Ports

| Batch feature | Where it is now |
|---|---|
| Desalter's Desalting group and status | `DeviceColumn.desalting()` between the Readings and the separation groups; `DeviceMeters.desalting()`; `FluidDeviceScreen` builds it with `.withDesalting(m.desalting())` |
| Desalter on the wire | `FluidView.Tank` gains `desalter` after main's `nozzles`; constructors for the old arities; `TankOutlets` passes both |
| Stream contents on the view | `FluidView` ends `boundaryNozzles, contents`; every `with*` carries both |
| Generator's contents of a preset | `FluidNetwork.prepareEdit` GENERATOR `.withContents(contentsOf(...))`, VOID `.withContents(spec.contents())`; `mergeEdits` merges `contentsOf` as its 20th field; the screen sends `.withContentsOf` |
| Column reaction readings | `OperationView` 19 fields (main's 17, then `sourPh`, `bottom`), `withReactions`; `AssemblyNetwork` writes and reads them after main's ejector, `bottom` bounded by `Wire.count` |
| Wall attack (mechanism, wet, pH) | `OperationColumn.corrosion()` row "Wall attack"; `cause(Wear, Texts)` kept |
| Sour pH, bottom residence, conversions | `OperationColumn.reactions()` as a Reactions table on the Integrity page (`OperationReadouts`), on a running column with reactions |
| Column wear with reaction rates | `ColumnOperation.wear(u, r)` with main's view; deposit share kept |
| Particles in paired passages | `PassiveStepSolver.pairedPassageShare` passes `particles(split)` to main's `PortStreams.spanned` and `HeatCurve.sample`; `ExchangerRelay.Partner` keeps `feedMassFlow`, `particles` |
| Reaction heat on shafts | `ShaftPlan`: the batch's reaction heat block before main's comment |
| Releases of contents | `Releases`: main's `b.kind()` and device keys, the batch's `source()` beside `burnerReceivers` |
| Desalter structure and shape | `StructureRegistration` (`engine ||` with `.withContents`), `ShapeRasterizer` (DESALTER beside the drums, terminals) |
| Engine schedule | `IslandCoordinator` main's `startTick` with the batch's tag plan and decokes; `FluidWorldAuthority` keeps `contentsAxis`, main dropped `APPLY_BATCH` |
| Simulator crude page, materials page, desalter door | `StreamDoors` and the pages are main's; the batch's crude, materials and desalter lines stand in them |
| Render rigs | `tools/heat-gui-renders/`: main's sheets plus `OperationPrototypes.wall()`, `wallRunning()`, `wallStopped()`, `reactions()` on the Integrity page; `DesalterPrototypes` on main's `DeviceColumn.Power` |
| Translations | `en_us.json` only: main's keys, then the batch's; two new keys `assembly.operation.shell.attack` and `.none`; the batch's `group.wall` removed (no user) |

Not rebuilt, as the brief says: the Contents tab and the Contents key. Their tests fail on main's layout until Package 2 removes
them (`DeviceColumnTest.theGlassKeysFitAndKeepTheirSlotsAtEveryWidth`, `CrudePagesTest.aStreamWithContentsHasAContentsKey`,
`CrudePagesTest.theGlassKeysWrapAndKeepTheirWidth`).

## Moved results

| Result | Main 0.36.0 | After the merge | Bound | Why |
|---|---|---|---|---|
| E-102 dirty need (`CrudeUnitSampleTest` `e102`, `theProbesBankIsShortOfSurfaceOnTheDirtyService`) | 1313.4 m² | 1353.7 m² | 1 m² | the batch's surface coking (WP4s) on main's catalog bays; the batch had 1353.7 too |
| E-101 residue loss (`theResiduesPathIsTheProbes`) | 0.058 bar | 0.014 bar | 0.01 | the same; the batch had 0.014 |
| The residue path's loss (same test) | 0.373 bar | 0.330 bar | 0.01 | E-101's 0.044 less |

The rest of these tests stay at main's numbers (bay sizes 3.5 × 7 m, 5 × 4 and 6 × 3 banks, 1706.4 m² of face).
The desalter design point holds: the sheet 45.7 → 4.5 PTB, 90.1 % (`DesalterDoorTest`); the engine 45.74 → 4.717 PTB
(`SaltEntryEngineTest`, P3B_DESIGN).

## Tests

Selected by hand from the ported classes (`affected.mjs select --since 89f757e3b` picks 1143 classes, which only the final lane
runs): 39 classes in `test`, `holdGates` and `equipmentGates`, then the three changed classes again
(`CrudeUnitSampleTest`, `FluidFactsCompatTest`, `EquipmentLayoutGoldenTest`).

- Pass: codecs (assembly, equipment, packet), edits, preset contents, checkpoints, column tags, `ColumnRunTest` (62, including
  `aColumnsOutletFeedsAnother`, which now passes), releases, outfalls, tank outlets, stock contents, separation and desalter
  draws, desalter field, reservoir and status, salt entry (engine and law), desalter unit and door, desalting, shaft plan,
  reaction heat, fuel, exchanger coupling and ports, viscosity, shapes, `OperationColumnTest`, `DeviceMetersTest`,
  `MaterialHazardTest`.
- Known, not this merge's: `SimulatorColumnsTest`'s two Chinese tests (the batch's keys have no translation yet).
- Main's own: `ProcessUnitTest.everyUnitsDecksAreWalkedAndLaddersClimbed` (a gas turbine of 7 m climbs 16.08 m) and
  `everyNozzleLeavesAFreeBlockForItsPipe` (a combustion engine's shell starts at x = 2). Read, not run on main: every source
  these shapes load (`PrimeMoverDesign`, `ShapeRasterizer`, `ProcessUnit`, the test) equals main's apart from desalter lines.
- Not run: `LanguageFilesTest`, `UnitTextTest` (until the translation commit); everything else is the final lane's.

## Left

- The final lane, the translation commit and the merge preparation.
- Main's two `ProcessUnitTest` failures go to main's owner.
