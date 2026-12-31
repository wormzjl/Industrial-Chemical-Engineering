# Review: the refinery stations' Flowsheet pages

## What a page should show

A unit's process flow diagram: the make-up gas along the top, the recycle gas under it, the feed, the heaters and the reactors on one line, the separators under them, the columns at the right with their products beside them. Lines run across and down, apart from each other, and round the equipment.

## What was wrong

| Seen | Cause |
|---|---|
| Valves far from their lines | The test world placed the equipment by cells of its simulator's sheet, and nothing else. The valves and the tees stood where their blocks stand in the world, on another scale. |
| Large triangles between the equipment | A tee of the pipes was drawn as the simulator's mixer or splitter. |
| "Not drawn" for the reactors and the hydrogen purifier | `PlantKinds` had no kind for them, and a purifier's lines were not read. |
| Blank boxes at the ends of lines | A boundary between two units had no name. |
| Lines through equipment and on each other | Each line was laid by itself, round one box at a time. |
| Dashed lines all over the sheet | A program's signal lines, to everything it reads and moves, showed at all times. |
| Instruments far from what they measure | A bubble took the first free place of a fixed list. |

## What changed

- **Pages.** `UnitPages` holds one arrangement a unit, for the station alone: equipment, valves, tees and the lines' open ends, by name. A rig gives each piece's name with the key its place is saved under (`HydroUnitRig.pageKeys`). The simulator's sheet keeps its cells (`UnitSheet`).
- **Lines (every DCS sheet).** `DcsPipeRoute` lays all automatic lines together, on a grid, by cost: length, bends, crossings, running beside another line, lying on a label. A line a player drew stays as drawn.
- **Tees (every DCS sheet).** A dot where its lines meet.
- **Valves (every DCS sheet).** A valve, a filter or a cooler faces the way its line runs. One the player has not placed, on a sheet they arranged, stands in its line between the equipment at its ends.
- **Instruments (every DCS sheet).** Each takes the cheapest place: near, off the equipment and the names, off the lines. A loop's signal line goes round the equipment. A program's lines show only while the program or its reading is picked.
- **Reactors and purifiers (every DCS sheet).** Drawn with their own symbols and nozzles.
- **The trickle bed's symbol.** 48 by 250, a column's height: two inlet nozzles, the inlet basket, a distributor tray over each of two beds, the quench ring and mixer between them, the outlet collector. Drawn after figure 1 of patent US 10214699 B2. Used by the DCS, the process simulator's sheets and the library, whose tile stays small as a column's does.
- **No skirts.** The trickle bed, the standing drum, the gas purifier and the ebullated bed are drawn without their skirts (owner, for the reactor and the drum).
- **Names.** A name that misses its box by less than a tenth is drawn that much smaller. Before, the box stayed empty.

The three hydroprocessing units' simulator sheets had to make room for the taller reactors: one piece of U-300, six of U-400 and five of U-500 moved to other cells. The three stored cases were written again with the pieces' new places and the same results, no run repeated.

## The column's Compositions page

| Seen | Cause | Now |
|---|---|---|
| The feed shows no Contents | They were read from what the feed port holds between two cycles. A cycle takes all that has arrived where the column runs below its set feed, so the port is empty. | The feed reads what the last cycle took of it, as a product reads its last cycle (`ColumnOperation.Run.took`, memory only). |
| An amine or sour water column shows none for its feed, solvent and bottoms | Only the sour water outlet was read as water. | On water trays every liquid stream reads as free water: salt, dissolved solids, ammonia. Their pH is not shown: the cycle does not calculate it. |
| The Contents hang under the stream's frame | The frame closed after the components. | The frame closes round the Contents, and round a vessel sample's solids. The vessels' Overviews share it. |
| The Copy key covers the top of the pressure on a small window | The readings' line began under the key. | It begins below the key. |

An absorber's gas inlet and treated gas still show no Contents, as every vessel nozzle that passes gas alone.

## Choices open to the owner

- A program's lines hidden until it is picked.
- A sheet a player saved in the simulator keeps its places, so a taller reactor can cover what stood under it.
- The gas purifier and the ebullated bed lost their skirts too, to match the drum and the reactor. The gasifiers keep theirs.
- The process simulator still lays each line by itself, so there a line can pass behind equipment. Its sheets were not part of the report.

## Checks

- The classes `affected.mjs select --since 0e4feadac` picks, on the final code: `test` 51 classes, 436 tests; `holdGates` 6 classes, 46 tests; `equipmentGates` 1 class, 4 tests. No failure.
- Game test batch `review-reaction-start`: passed. It builds the world, writes each station's page and fails when a piece has no place on it. One valve of U-400 (V-404) moved 38 px on its page after that run; the renders and `UnitPageTest` have its new place.
- Renders of the six pages as the built world sends them, on a big screen of 11 by 6 panels and on the station at 944 by 524: no two pieces overlap. At 464 by 254 the names of the equipment drop out below the least size of the font, as before.
- Cost: a page is laid out again only when the sheet itself changes, not when a reading does. U-400, the largest, takes about 25 ms for lines, instruments and signal lines.
- After the column's fixes: the 67 lines `select --since fb3ce832b` picks, all in `test`. No failure.
- Not looked at in the game.

## Merge

- Tutorial: no change. No step names what a program's lines or a stream's frame show.
- Tools: `tools/heat-gui-renders/` extended; no tool folder added or removed.
- Translations: no change, `en_us.json` is as it was.
