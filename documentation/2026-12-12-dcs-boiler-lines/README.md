# 2026-12-12 DCS boiler lines

The owner's report: "steam generator not showing on dcs correctly ... not connected". On the test world's DCS plant sheet the
two fuel-fired shell boilers stood alone, labelled "RESERVOIR #29" and "RESERVOIR #30", each with three unconnected port
squares, and the column's steam line did not reach them.

Status: in progress since 2026-12-12, branch `claude/dcs-boiler-lines-644beb` from `main` at `95de8d5ef` (0.43.2). Not merged.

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
- D3. Fuel low on the left head (3/4 of the height, the desalter's wash place), where a shell boiler's burner fires into
  its furnace tube; relief at three quarters of the crown (the drum's relief place). A first try under the bottom at a
  quarter of the width stood on the saddle and crossed the blowdown line (render).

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
- Selected tests after the follow-up: `select --since 05dc715ec`, 198 `test` classes, 1300 tests, all passed.
- Selected tests: `affected.mjs select --since 95de8d5ef`, 210 `test` classes and 1 `equipmentGates` class, 1393 tests,
  all passed. Its STEP lines also name the GameTests (run above) and a campaign for `ControlPublication` (a label only:
  not run).

## Not checked

- No dev client. No test builds the test world's station sheet: its two boilers on one header into the column's steam
  inlet, and the tower loop, are seen only in game. This needs an in-game look at the console's Flowsheet page.
- The screenshot's "Steam" label on the column's lower left (beside "Feed") is not explained by this fix. It may be the
  column block's own port label; the in-game look should say whether the header now meets it.
- An uncabled in-line valve on a boiler's feedwater, fuel or blowdown line (the test world's shutoffs) still ends that
  line open at the valve, by the sheet's rule; the line between the valve and the boiler is drawn.

## History

- 2026-12-12: cause found, fix, GameTests and unit tests (`05dc715ec`).
- 2026-12-12: review follow-up: labels for every fallen-back kind, the fuel port moved off the saddle after a render, the
  existing sheet GameTests (`plant-sheet`, `console-open`) run with the new ones: all four passed.
