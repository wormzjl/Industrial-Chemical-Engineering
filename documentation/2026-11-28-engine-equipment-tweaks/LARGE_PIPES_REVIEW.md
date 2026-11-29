# Pipes from 0.8 to 0.95 m

The owner, 2026-11-28: "Add support for pipe 1m>D>0.8m. The flange & accessory can exceed 1 block size. Regular machine nozzle support max 0.8m unchanged."

Four choices were drawn on an option board (scratch, `tmp/large-pipes/`). The owner chose:

| Question | Choice |
|---|---|
| The flange of a pipe above 0.8 m | A: the table's size, 1.25 OD + 85 mm, uncut |
| The largest pipe | 0.95 m bore |
| A whole-line resize past a nozzle's largest | C: the pipe beside the nozzle takes the most that nozzle takes; the rest takes the size asked |
| The flowsheet sizer | F: up to the new largest where no nozzle limits a line |

## Expected

- Process lines reach 36" and 40" (0.91 and 1.02 m outside). Their walls are thin: a 36" standard pipe is 914 mm outside on a 895 mm bore.
- Their flanges are ASME B16.47 Series A, Class 150. The mod's law, 1.25 OD + 85 mm, fits that table within a few percent: 1.27 m for a 0.95 m line.
- A machine's nozzle is often smaller than its line. A concentric reducer at the nozzle steps the line down to it.

## What the code did

- One limit, `PipeSizes.MAX_BORE` = 0.8 m, served both a machine's nozzle and a line: the pipeline tool, the laying tool, the saved bore and the sizer.
- A flange was cut at one block (`PipeSizes.flange`): a 0.8 m pipe's flange is 1.0 m, not 1.085 m.
- A pipe's mesh was clipped to its own block.
- A whole-line resize was refused when any pipe on the line sat beside a nozzle that takes less than the size asked.

## The change

### Sizes (`PipeSizes`)

- `MAX_LINE_BORE` = `MAX_LINE_OUTSIDE` = 0.95 m: the largest line. `MAX_BORE` and `MAX_OUTSIDE` stay 0.8 m: a machine's nozzle.
- `outside(bore)`: unchanged up to 0.8 m. Above it the wall is drawn thin, as at 0.8 m: the outside is the bore, at most 0.95 m. The drawing code of a 0.95 m line is 61 of 64.
- `lineFlange(od)`: `flange(od)` up to 0.8 m; above it 1.25 OD + 85 mm, uncut. `flange()` itself is unchanged, because equipment designs pass it larger casing sizes (turbine casings, cyclone locks) and expect the cut.

### Drawing (`LineGeometry`, `ValveGeometry`, `OrificeGeometry`)

- `LineGeometry.beyond(key)`: the block draws a line above 0.8 m, its own or one met at a face. Such a block keeps its whole mesh, each piece in the cell it lies in (`overhanging`, as the Y-strainer and the pressure valve already do). Other blocks are clipped to their cell as before.
- The spool pair, the blind flange and the orifice plate's flanges use `lineFlange`.
- The pipe valve castings (check, shutoff and pressure valve) scale on with the line above 0.8 m instead of stopping at about 0.97 m across. On a 0.95 m line the check valve is 1.22 m across. Levers and positioners keep their sizes.
- Clipping is exact: a polygon on a cell boundary belongs to the one cell its centre nudges into (`Mesh.piece`), so nothing is drawn twice.
- An elbow on a line above 0.8 m turns in the ball, as a junction's corner does, with its reducers and flanges at full length (`LineGeometry.elbow`). A bend of 1.05 radii leaves its fittings a few millimetres of the block from 0.81 m, and none above 0.83 m: at 0.95 m with flanges the bend radius would be 0.44 m on a 0.475 m pipe radius, so the torus would turn through itself and show its inside. A real 36" short-radius elbow has a 0.91 m bend radius and does not fit one block either. This form is the agent's choice; the owner may want another.
- An in-line pump or compressor on a 0.95 m line keeps its body and foot above the block below; only the line's own flanges pass into it.
- The pressure valve's actuator stands on its larger casting: on a 0.95 m line its top is 1.77 m above the pipe axis, against 1.70 m at 0.8 m. Its casing grows from 0.90 to its cap of 0.96 m.

### Nozzles stay at 0.8 m

- A nozzle is drawn at the connected pipe's size, at most 0.8 m (`EquipmentStructure.refreshNozzles`). A larger pipe beside a nozzle meets it at that size and draws the reducer in its own block (`FluidDeviceBlockEntity`).
- `NozzleBore.largest` is unchanged: at most 0.8 m.
- Laying a pipe above a nozzle's largest straight onto the nozzle is still refused, as before. The player lays the pipe at the nozzle's size and resizes the line (C).

### Line limits

- The pipeline tool takes 0.001 to 0.95 m (`PipelineToolItem.Settings.MAX_DIAMETER`), and the laying tool's line settings take the same (`LineProfile.Settings`).
- A saved bore is read up to 0.95 m (`FluidDeviceBlockEntity`): the field's range widens, its meaning and unit stay.
- A pipe beside no nozzle, and a rack lane, take up to 0.95 m (`EquipmentShellBlockEntity.largestBore`, `largestBoreBeside`). A rack lane carries at most 0.734 m outside in any case (`RackGeometry`), so a larger line is refused on a rack as before.
- `en_us.json`: the bore hint and the invalid-entry text name 0.95 m.

### Step down at a nozzle (option C, `PhysicalRegistry.resizeLine`)

- Each pipe on the line takes the least of the size asked and what the world lets it take (`largest`: the nozzles beside it). One event, as before.
- The resize is no longer refused for a nozzle (`NOZZLE_TOO_SMALL` is removed). It is still refused for a rack lane that is too narrow and for a line over 4096 pipes.
- `PhysicalRegistry.Resized` reports how many pipes stepped down. The chat line then says so (`item.icheme.pipeline_tool.line_resized_stepped`).
- A single-pipe resize beside a nozzle is still refused when the nozzle takes less (`nozzle_too_small`).

### The sizer (option F)

- `Limit.LINE_BORE` is at most 0.95 m. `LineSizing`'s usual sizes gain 0.9 and 0.95 m.
- A line end with no unit takes the largest line (`SheetSizing.Sizing.nozzle(null)`).
- An end at a unit keeps a nozzle's largest: a column's or a boot drum's by its port, any other unit's 0.8 m. The `LINE_NOZZLE` limit (a Must) holds every line that ends at a machine to that.
- So F changes only lines with no unit at an end. The sized crude sample has none above 0.8 m: `CrudeUnitSampleTest$SizeAllSampleTest` passes unchanged (6 tests). A sizer that proposes a line above its nozzle, with a reducer at the nozzle, is a further choice for the owner.

## What did not move

- Every pipe up to 0.8 m keeps its drawn outside and its flange: `aLineAboveANozzlesLargestDrawsItsBoreAndAnUncutFlange` checks every bore from 1 to 800 mm against the old formula.
- Equipment: the equipment gates (35 classes, 348 tests) ran after the size and drawing change with no reference edited. The layout table, the reflection counts, the raster and the process unit tests pass, so no nozzle and no layout moved.

## Not covered

- Instruments on a pipe keep their own sizes.
- In-line pumps and compressors, tanks and other in-line devices on a large line keep their own sizes; only their flanged arms follow the line.
- The equipment drawing tool has no pipe scenes, so no render of a large line was made.
- Two large lines side by side, one block apart, draw flanges that pass into each other where both have one at the same face (1.27 m flanges on a 1 m pitch). Nothing refuses that layout.

## Tests

- `LineGeometryTest`:
  - `aLineAboveANozzlesLargestDrawsItsBoreAndAnUncutFlange`: sizes and flanges, old against new.
  - `aLargeLinesSpoolFlangeReachesPastItsBlockButNotAlongItsRun`: a 0.95 m spool pair reaches 0.64 m from the axis, and nothing passes the run's two faces. A 0.8 m spool stays in its block.
  - `aPipeValveOnALargeLinePassesItsBlock`: the three valve castings.
  - The shared size list gains 0.95 m, so every kind of line block is built at it: the envelope test allows 0.2 m more than each kind's allowance for such a block. `unconnectedEndsCloseInABlindFlange` checks `lineFlange`.
  - `aViewerOutsideTheBlockSeesOnlyOuterFaces` found the 0.95 m elbow's inside showing; the ball corner fixes it.
  - `aLargeElbowKeepsItsReducersWholeLength`: every size above 0.8 m: an arm stepping down to 0.8 m keeps its 0.3 m reducer welded, and 0.29 m from the block's centre flanged, where the reducer, flange and hub need 0.51 m (as on a straight run).
- `PipeLineResizeTest.aNozzleThatTakesASmallerPipeStepsItsPipeDown` replaces `aNozzleThatTakesASmallerPipeRefusesTheLine`.
- `LimitTest`: the line limit is 0.95 m.
- `LineSizingTest.aFixedLineRatesAnyBoreAndAnyCount`: a 1 m line with no unit at its ends fails the line limit; a 0.9 m line on a 0.8 m nozzle fails the nozzle limit.
- `PipelineFittingTest.eligibilityAndMeshesCoverBothAxesHeadingsAndDiameterExtremes`: the mover at 0.8 m and at the largest line; above 0.8 m only the line's flanges may pass the block below.
- `GaugeAccessoriesTest`: the pipeline tool refuses 0.9501 m.

## Not verified

- Not seen in game: the overhanging flanges and valves, and the reducer at a nozzle.
