# Tutorial recordings

Batch `2026-11-12-tutorial-system` (P2a, P2b, P4b). Offline tools that record, from the mod's own data, what a tutorial
card or film draws, so it reads one small asset once and computes nothing while it draws.

Entry points: `record.init.gradle` adds the source set `tutorialRecordingTools` (this folder, against the main and test
outputs) and the tasks `recordCrudeBarrel` (`CrudeBarrel.java`), `recordStillRun` (`StillRun.java`), `recordStillTrays`
(`StillTrays.java`) and `recordSmallUnit` (`SmallUnit.java`). The recorders the gates rerun stay in the test sources:
`science/tutorial/StillRunRecorder`, `StillTraysRecorder`, `client/gui/flowsheet/SmallUnitRecorder`. The readers are in
`src/main`: `science/tutorial/cards/BarrelData`, `StillTraysData`, `SmallUnitData`, `science/tutorial/films/StillRunData`.
Each run is one Gradle invocation: check the machine's lane count first.

## CrudeBarrel

Writes `src/main/resources/assets/icheme/tutorial/recordings/crude_barrel.json` for the cards `barrel` and `products`:
per grade (medium, light, heavy, oil sand), the components in boiling order (mass share, colour from the component
record's `appearance.color`, the range it boils over), the six bands' shares (gas below 20 °C, naphtha 20 to 180,
kerosene 180 to 240, diesel 240 to 360, gas oil 360 to 565, residue above), the share boiled off below every 5 K from
250 K to 900 K, and the sulfur (`provenance.specification.sulfur_mass_percent`). The computation is
`BarrelData.compute` in `science/tutorial/cards/`; `CrudeBarrelTest` recomputes it and holds the asset equal.

Rules: amounts by mass; a pure compound boils at its normal boiling point (its property record); a petroleum fraction
boils evenly between `cut.lower_kelvin` and `cut.upper_kelvin`, and one with no upper bound boils above its lower one.

Run after a change to an assay, a component's cut or colour, or a light end's boiling point:

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordCrudeBarrel
```

It prints the band shares and writes the asset; commit the asset.

## StillRun (P2b)

Writes `src/main/resources/assets/icheme/tutorial/recordings/still_run.json` for the film `still_run` and the card
`pot_temperature`. It runs the still law (`StillRunRecorder`, test source) on 500 L of medium crude, 60 % full and
flashed at 25 °C, with a solid fire at full firing and design cooling water at 25 °C. The run goes until the law
stops it: boiled dry, overheated with no heat, or refused. The file holds at most 240 points: time, pot and head K,
level, distilled and vented shares, the rate to the spout, the part coming over and the status. It also holds the lines
first drop, end of naphtha, end of kerosene (when reached) and end, each with process s, pot K and minutes of play at
the time factor 4, and the charge's part shares. `StillRunRecordingTest` reruns the law and holds the file equal
within 1e-9.

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordStillRun
```

## StillTrays (P4b)

Measures and records chapter 3's still with a column: `still_trays.json` for the cards `reflux` and `compare`. The same
still as StillRun (`StillRunRecorder.run(stages, reflux)`, test source) as a pot still and with a column of
`StillTraysRecorder.STAGES` (4) trays at reflux ratios 1 and 2. For each form it prints how the column answered on its
boiling steps (solved itself, dry: the law's single stage, fallback: the solve refused) with their pot temperature
ranges, and the two cuts: the first to the charge's gas and naphtha taken overhead (18 %), the second on to its
kerosene (29 %), each with its liquid's six parts, pot temperature and minutes of play. `StillTraysRecordingTest` reruns
the law and holds the file equal within 1e-9.

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordStillTrays           # print only
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordStillTrays -Pwrite   # and write
```

## SmallUnit (P4b)

Records chapter 4's small crude unit: `small_unit.json` for the card `balance` and the steps `balance` and `heat`. It
runs the bundled example "Small crude unit" (`SmallUnitRecorder`, test source) as bundled (H-101's outlet 390 °C) and
with the outlet at `-Psecond=K` (default 643.15, 370 °C), and writes each run's status, crude in, the top (off-gas and
naphtha), side and bottom products by mass without water, their shares and the heaters' duties. `-Ptries=` prints other
outlets only. `SmallUnitRecordingTest` (holdGates) reruns both and holds the file equal within 1e-9.

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordSmallUnit           # print only
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordSmallUnit -Pwrite   # and write
```

## CrudeContents (batch 2026-11-16-solute-reaction-system, WP9 P6)

Records the card `contents`: `crude_contents.json`. `CrudeContentsRecorder` (test source) reads the medium crude's
Contents as a generator of its preset shows them (`runtime.fluid.PresetContents`), runs the sample crude unit with that
crude's contents (`CrudeContentsRecorder.sample`, also `SampleMaterialsTest`'s sample) and rates it
(`SheetMetallurgy.rate`): T-101's top pH and carbon steel rate from the column's rating (the governing spot, the top with
the crude) and its bottom's carbon steel rate from the bottom spot's digest (`SheetMetallurgy.spots`, `ColumnParts`),
in `CrudeContentsRecorder.column(Row, spots)`, the one place the recording reads the column; the
`thermal_cracking` record's lower temperature; the sulfur tag's `burns_to` as kg of sulfur dioxide per kg.
`SampleMaterialsTest.theTutorialRecordingIsTheSample` (`test`) reruns it on that test's own sample run and holds the
file equal within 1e-9.

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordCrudeContents           # print only
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordCrudeContents -Pwrite   # and write
```

## PoreLife (batch 2026-12-11-catalyst-trickle-bed)

Records the card `pore`: `pore_life.json`. `PoreLifeRecorder` (test source, `science/reactor`) runs the shipped NiMo design
(`nickel_molybdenum_1994`) on the Catalyst Shop's residue test, its bed and conditions, past the plug to 14 000 h, and writes
every 500 h the core's and the mouth's pore and the mouth after the shop's burn. `PoreLifeRecordingTest` reruns it (1e-9).

```
./gradlew --offline --init-script tools/tutorial-recordings/record.init.gradle recordPoreLife [-Pwrite]
```

## History

- 2026-11-12, P2a: CrudeBarrel and `crude_barrel.json` (3450240c6).
- 2026-11-12, P2b: StillRun and `still_run.json` (5e5d3e25a); recorded again on the still law per mole of distillate
  (97e1a949f) and on the merged base with the partial condenser (c074b11a9): OVERHEAT at 350 °C, 145 steps.
- 2026-11-12, P4b: StillTrays and `still_trays.json` (66ed0baa4), SmallUnit and `small_unit.json` (7cbd240e0).
- 2026-11-13, P5 stage B: `small_unit.json` with the steam heater H-102 (e5b1c6ac9); main 0.29.0 merged in, no
  recording moved (1cfca0ab0).
- 2026-11-13, merge preparation: entry points and this history.
- 2026-11-18, batch 2026-11-16-solute-reaction-system (WP9 P6): CrudeContents and `crude_contents.json`.
- 2026-12-22, batch 2026-12-11-catalyst-trickle-bed: PoreLife and `pore_life.json`.
- 2026-12-29, batch 2026-12-25-amine-absorption: `pore_life.json` recorded again on saturation's revision 2.
