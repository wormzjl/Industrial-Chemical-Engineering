# The refinery stations' Flowsheet pages laid out again (2026-12-31)

**Status:** Built on branch `claude/priceless-wilson-7c161a`, not merged.

The owner reported, with a picture of U-300's big screen: "DCS page is messed up like hell in the test page in the reaction test world, redo layout". Then, on the reactor's symbol: "as big as column, also need to look better than current one, it looks like a gas cylinder right now", "no need to draw its skirt" and "drum needs their skirt removed as well".

## Documents

- [REACTION_WORLD_DCS_LAYOUT_REVIEW.md](REACTION_WORLD_DCS_LAYOUT_REVIEW.md): what was wrong, what changed, how it was checked.

## History

- 2026-12-31: the six pages arranged as flow diagrams (`UnitPages`); the lines of a DCS sheet laid by a router, its tees drawn as dots, its instruments and controllers placed by cost; reactors and purifiers drawn on a DCS; the trickle bed's symbol at a column's height.

- 2026-12-31: the column's Operation page, Compositions (owner: "Column GUI stream not showing feed's tags? Also this contents part needs to be encircled in stream's case. Check what else are wrong"): the feed reads what the last cycle took, the liquids of water trays read as free water, a stream's frame closes round its Contents, no reading lies under the Copy key.

## Code areas

`client/gui/flowsheet` (`DcsPipeRoute`, `SheetLayout`, `SheetPainter`, `Symbol`), `client/gui/control` (`PlantOverlay`, `WallPainter`), `runtime/control` (`PlantKinds`, `PlantSheet`, `PlantSources`), `testworld` (`UnitPage`, `UnitPages`, `UnitSheet`, the rigs), `tools/heat-gui-renders`.

## Open items

- Not looked at in the game. The pages were judged on renders of what the stations send.
- Before a merge: the changelog, the version, the owner's word. No line of `en_us.json` changed.
- An existing test world keeps the pages it was built with: a station's places are facts of its console. A new world shows the new ones.
