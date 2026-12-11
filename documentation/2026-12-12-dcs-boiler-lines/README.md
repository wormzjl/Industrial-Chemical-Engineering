# 2026-12-12 DCS boiler lines

The owner's report: "steam generator not showing on dcs correctly ... not connected". On the test world's DCS plant sheet the
two fuel-fired shell boilers stood alone, labelled "RESERVOIR #29" and "RESERVOIR #30", each with three unconnected port
squares, and the column's steam line did not reach them.

Status: merged into main as 0.43.3 on 2026-12-12 through `claude/boiler-finish` with `2026-12-12-boiler-finish` (final lane at `373423754`: tests 2305 passed, the campaign's holds as the 0.43.2 lane's, GameTests 191 of 192, the one failure a neighbour's dropped fitting in `RegistryFirstGameTests`' drop check, fixed at `8be822cf0` and its class's 12 GameTests passed), branch `claude/dcs-boiler-lines-644beb` from `main` at `95de8d5ef` (0.43.2).

## Expected behaviour and what the code did

- A shell boiler is a cut unit: its drum is no island node. Each valved nozzle ends its line at a port node of its own
  (`BoilerCut`, `UnitPorts`): the feedwater and fuel at voids, the steam and blowdown at generators at the drum set less
  0.2 bar. On the sheet the line should run from that node to the boiler tile's port for the nozzle: steam out at `steam`,
  blowdown out at `blowdown`, feedwater in at `feed`, fuel in at `fuel`. The test world's steam then runs from both boilers'
  `steam` ports through the header tee to the column's steam inlet.
- The boiler's mechanism below is read from the code; the tower's was measured (its GameTest failed before the fix).
  The boiler's GameTest was first run after the fix, and the rules forbid running it with the fix taken out.
- The tile was already right: a `shell_boiler` tile drawn LYING (the three squares are its model ports). The joins were not.
  `PlantSources.boilerNode` put every boiler port node on the tile at no port ("until the plant kind names the nozzles, a later
  package"). `PlantSheet.Builder.emit` ends a run open where it meets a tile at no port, so every boiler line ended open
  at the boiler: its feedwater, fuel and blowdown runs (open at both ends) were not drawn at all, and the steam header was
  drawn only from the column's side.
- The label was the fallback `kind().name() + " #" + id` (`ControlPublication.label`): a boiler's device is a RESERVOIR.
- The cooling tower had the same fault by another path (seen in the first GameTest run: tile "RESERVOIR #15", no streams).
  Its makeup and blowdown lines end at hidden registered devices, a void and a generator (`TowerUnit`), not at the basin.
  Those islands were never read for the sheet (`islandNodes` did not name them), and a hidden port reached `PlantSources.node`
  as a plain void or generator, an open end. Its makeup and blowdown were not drawn.
- The desalter was right: `desalterNode` named its ports by nozzle.

## The fix

- One rule for every cut unit's port node (`PlantSources.unitPort`, `unitNode`): the node's unit and the role of the shape
  nozzle it stands for; on the sheet, the unit's tile at the port that role names on that tile (`port(placed, unit, role, 1)`,
  the same lookup a structure's own nozzles use). A boiler's and a desalter's port nodes by their `Nozzle` (`PlantSources.role`),
  a fitted safety outlet's as RELIEF, a tower's makeup void as WATER and blowdown generator as BLOWDOWN (`towerRole`); a
  tower's two inner ports at no port, so their runs to the basin lie inside the tile. `boilerNode` and `desalterNode` are
  gone (the desalter's hard-coded port names came out of the same table, `PlantKinds.port("desalter", role)`).
- `islandNodes` adds a tower's makeup and blowdown islands, as it adds a boiler's and a desalter's; the sheet's key reads them
  too, so it rebuilds when those lines change.
- `PlantKinds`: a shell boiler names FUEL `fuel` (in) and RELIEF `relief` (out) as DCS-only ports (`auxiliaryPortDirection`,
  the fired heater's and the desalter's precedent). `ShellBoilerUnit`'s model keeps its three ports: on the calculator sheet
  the heat is the answer. `SheetLayout` places `fuel` low on the fired front head, below the feedwater, and `relief` on the
  crown.
- Labels (`ControlPublication.label`): a device says what it is. A shell boiler `B-0029`, a cooling tower's basin `CT-0015`,
  a desalter or any other vessel `V-0012`; a pump `P-` and a compressor `K-`, a structure's as well as an in-line one (a
  structure pump read "PUMP #n"); a steam turbine `ST-`, an ejector `EJ-`, a filter `F-`, a hand valve `HV-`. A creative
  source or sink and a pipe keep their kind and id. A player's structure name still replaces the label on the tile.
- `PortHover`: a tower's makeup and blowdown ports were both named "cold water outlet" on the plant sheet; they now take
  their own names (makeup water, blowdown).

## Design choices (mine, open to the owner's veto)

- D1. The prefix applies to every device kind that fell back, not only boilers: a plain drum read "RESERVOIR #n" and a
  structure pump "PUMP #n". `V-` (vessel) serves a drum, a tank and a desalter alike: the label reads only the registration,
  not the structure's kind (the calculator sheet tags them `D`, `TK` and `V`).
- D2. The boiler's fuel line meets a `fuel` port on the plant sheet only; the calculator's shell boiler keeps no fuel port.
- D3. Fuel low on the left head (3/4 of the height), where a shell boiler's burner fires into its furnace tube, and the
  feedwater a quarter down the same head (it stood at half), so their two pills clear each other (14 px apart, as the
  tower's); relief at three quarters of the crown (the drum's relief place). A first try under the bottom at a quarter of
  the width stood on the saddle and crossed the blowdown line (render).
- D4. The test world's station sheet (the owner, 2026-12-12: "they also need to be placed close to the column and not far
  away in the test world dcs"). The station's arrangement (`YardStation.arrangement`, the places a player would drag) put
  every unit it did not name at its world x and z, so the two boilers stood about 760 and 1010 design px right of the
  column and the tower's circulation pump among the charge heaters. It now names them, in design px with the column at
  (420, 14): the boilers staggered at (868, 392) and (700, 490), under the column's draws and right of its bottoms line,
  their feed, fuel and blowdown pills clear of it; their header runs under the column to its steam inlet on the lower left
  (the inlet faces left, so a short header from the right passes under the column, not across it; the left of the column
  holds the charge heaters). The cooling tower at (238, -14) and its circulation pump at (336, 0), on the row above the
  column's condenser, which the loop serves. Chosen on renders of the real station sheet (logged by the review test,
  drawn with `FlowsheetPageSheets -Dstation`). The header's mixer stands where the sheet puts it, at the mean x of its
  neighbours' places (column and boilers) and their median y: side by side, the boilers drew it under the second boiler's
  pills; staggered, it stands at (663, 392), in the clear left of the first boiler's pills. The review test bounds the
  distance from the column's place (Manhattan, design px): boilers within 850, tower and pump within 250. The old places
  fail it (boilers 1022 and 1274, tower 350, pump 350); the new pass (boilers 826 and 756, tower 210, pump 98). A
  tighter pair (side by side at 686 and 868) put the mixer under the pills, so the first boiler stays about 260 px past
  the column's right edge and the header is one of the sheet's longer lines.

## Verification

- GameTests (`PlantSheetGameTests`, batches `plant-sheet-boiler` and `plant-sheet-tower`):
  `aShellBoilersLinesMeetItsTilesPorts` (a fuel-fired boiler on a console's cable, its steam into a cabled drum's side
  nozzle, feedwater and fuel from generators, blowdown to a void) and `aCoolingTowersMakeupAndBlowdownMeetItsTilesPorts`.
  Before the fix the tower test failed with the tile "RESERVOIR #15" and no streams (the boiler test's first run stopped
  at its own build, a drum nozzle it named wrongly). With the fix both passed (`-PfluidGameTestBatches=plant-sheet-boiler,
  plant-sheet-tower`).
- Unit tests (`PlantSourcesTest`): `aShellBoilersCutLinesMeetTheirOwnPorts`, `aCoolingTowersHiddenPortsMeetItsTile`; the
  desalter tests read the new rule.
- Render: `FlowsheetPageSheets` case `utilities` (`tools/heat-gui-renders`), both themes at 944x524, 464x254 and 320x240:
  every port clear of the saddles and of the other lines.
- Review test (`./gradlew runReviewWorldServer -PreviewBatch=review-control-yard`), with the new sheet checks: all 15
  passed on the first layout, on the side-by-side boilers and on the staggered boilers (D4). The staggered run's logged
  sheet (`control_yard station_sheet`), drawn with `FlowsheetPageSheets -Dstation` and no place overrides: every boiler
  line meets a port, the header's mixer stands clear of the boilers' pills, and the header meets the column's steam
  inlet. The header crosses the column's bottoms line once, under the column.
- Selected tests after the layout (D4) and the feedwater spot: `select --since 26b0990dc`, 145 `test` classes, 972
  tests, all passed.
- Selected tests after the follow-up: `select --since 05dc715ec`, 198 `test` classes, 1300 tests, all passed.
- Selected tests: `affected.mjs select --since 95de8d5ef`, 210 `test` classes and 1 `equipmentGates` class, 1393 tests,
  all passed. Its STEP lines also name the GameTests (run above) and a campaign for `ControlPublication` (a label only:
  not run).
- Code guide: `wired-control-power.md` (the cut units' port nodes, the boiler tile's plant-sheet ports, the labels by
  kind; snapshot `ae04404f3`).
- Tutorial: no change (no step names a device's label or the station's places).

## Not checked

- No dev client. The review test `ControlYardGameTests` (batch `review-control-yard`) builds the test world and its
  station and now reads the station's sheet: each boiler a `B-` tile whose steam reaches a tile, the column's steam
  inlet fed by a boiler or the header's mixer, the tower a `CT-` tile, and the D4 distances. An in-game look at the
  console's Flowsheet page is still the owner's check of how it reads.
- The screenshot's "Feed" and "Steam" on the column's lower left are the column block's own inlet marks
  (`ColumnBlock`: `port.feed`, `mark.steam`), not pills; the render of the logged station sheet shows the header
  meeting the steam inlet there.
- The column's tile id reads "#9958" on the station sheet (its first device has no registration, so `label` gives
  "#id"); not changed here.
- An uncabled in-line valve on a boiler's feedwater, fuel or blowdown line (the test world's shutoffs) still ends that
  line open at the valve, by the sheet's rule; the line between the valve and the boiler is drawn.

## History

- 2026-12-12: cause found, fix, GameTests and unit tests (`05dc715ec`).
- 2026-12-12: review follow-up: labels for every fallen-back kind, the fuel port moved off the saddle after a render, the
  existing sheet GameTests (`plant-sheet`, `console-open`) run with the new ones: all four passed.
- 2026-12-12: the owner's layout request (D4): boilers, cooling tower and its pump placed beside the column in the
  test world's station; the review test reads the station's sheet; feedwater spot moved to a quarter of the head; the
  render tool draws a logged sheet (`station` case).
- 2026-12-12: merged into `claude/boiler-finish` (`9aa370f56`); final lane at `373423754`: tests 2305 passed, the campaign's holds as the 0.43.2 lane's, GameTests 191 of 192, the one failure a neighbour's dropped fitting in `RegistryFirstGameTests`' drop check, fixed at `8be822cf0` and its class's 12 GameTests passed; merged into main as 0.43.3.
