# Safety signs (S-A) and one socket standard (K-A): plan

Batch `2026-12-01-equipment-visual-refinements`. Owner's picks of 2026-12-01: **S-A** and **K-A**, after the option sheet [options/signs-and-sockets.html](options/signs-and-sockets.html) (true-scale panels) and the render of the standard case (`tmp/equipment-visuals/case/socket-case-sheet.png`). Owner's rules on the way: signs where the player can reach and interact, placed as in real plants; the player drawn at true scale; larger equipment covered; nothing may block a socket a player plugs into.

Two packages, K-A first in file order (it moves the case S-A does not touch). Each has its own worktree; the hot files and their hunks are named per package.

## Package K: the standard service case (K-A)

### What it is

One case on every equipment that has a data or FE socket, the same everywhere:

- Body 0.40 wide x 0.40 high x 0.25 deep (`SERVICE_CASE`), centre 1.2 m above the ground the equipment stands on (y = 0 of its frame), never scaled by the equipment's size.
- Lid 12 mm proud, inset 25 mm (`SERVICE_COVER`, the existing cover sprite), four corner screws (`BOLT_FACE` relief discs, not prisms), a tag plate across its top (the plant tag's existing plate material if there is one, else a light flat material).
- A rain hood 5 mm thick over the top, 30 mm past the front and both sides, with a 40 mm front lip (`SERVICE_CASE`).
- Two horizontal channel brackets behind the body (41 mm, `STEELWORK`) onto its support; or, where no support face is at hand (pumps, small machines), its own 60 mm square post from the ground with a 0.2 m base plate.
- **Data gland on the case's left side, FE gland on its right side**, seen facing the lid; both at the case's mid-height; both the existing gland of `SocketGeometry.polygons` (no junction box). A kind with no FE has only the data gland.
- **Nothing in front of either gland**: any feed from the case to a machine (the desalter's transformers, a motor's terminal box, a heater's fan motors) leaves through the top at the back (behind the hood) or through the back, never from a side gland (owner: the conduit on the FE gland was "blocking the power socket").

### Where it goes (per kind, `EquipmentServices.build`)

Keep each kind's anchor search (`support`, `mountingPoint`, `ray`) and its clearance zones; change the height to a 1.2 m centre (1.0 to 1.4 m body) and the size to the standard one. Where a kind's anchor cannot hold the standard case (the face is too small, or `fits`/`clearOf` fails), use the post form on the ground inside the frame on the front side. Today's forms that change:

| Kind | Today | K-A |
|---|---|---|
| Drums, desalter, columns, tanks, spheres, exchangers, kettles, heaters, compressors | one face, 0.28 to 0.5 m by size, 1.3 or 1.5 m | standard case at 1.2 m on the same support |
| Steel stack, brick chimney, flare | flush box in the foot, 0.5 m | standard case on the foot's side at 1.2 m |
| Cooling towers | 1.0 m on a panel or the shell | standard case at 1.2 m |
| Pump, centrifugal compressor | on the baseplate deck | standard case on its own post beside the plinth (data only) |
| Low-voltage motor, generator | on the terminal box, data and FE on opposite faces | standard case on a post beside the machine, FE fed to the terminal box from the case's back |
| High-voltage motor, generator | two cases on opposite sides | one standard case, as the low-voltage form |
| Air cooler | two side boxes on the front posts | one standard case on the front post |
| Steam turbine, electric still, converters | their native housings | the standard case beside the housing, fed from its back |
| Desalter | data on the saddle; FE on each transformer's LV box (this batch's item 4) | both glands on the case on the front saddle; the transformers fed by one conduit from the case's top, up the saddle and the shell, along the crown, to each LV box (render: `desalter-case-whole.png`) |

### FE terminals

Every powered kind's FE terminal cell becomes the cell inside the case behind its FE gland (the rule the fired heaters already follow in `ShapeRasterizer`, "A fired heater's FE port ... is its service enclosure's"). `ProcessUnit.terminal`, `moreTerminals` and `terminalBoxes` stop being FE ports: remove `moreTerminals` and `terminalBoxes` (the desalter's two transformers share the case's one port; its store was already one), keep `terminalBox` for drawing. `PowerTerminals`, `PowerPorts.eligible` and `SocketGeometry.power(shape, cell)` follow; `Plan.powers` returns to one socket (`power`). Check `PowerNetwork` for a generator's POWER_OUTPUT port and a motor's shaft-unit lookup (`terminals.terminal(shaft)`): the cell changes, the unit does not.

Saves: no saved field changes. Saved data ports remount (`DataPorts.remount`); the mod is unreleased, so no old-world work (owner, 2026-11-24). `FORMATS.md` unchanged.

### Instrument raceway

`Plan.instrumentEntry` points at the new case (top, back half, left of the FE feed): `InstrumentWiring` routes from there. Check the desalter's, a drum's and an exchanger's runs reach it (`InstrumentWiringTest`, `DesalterInstrumentsTest`).

### Pitfalls

- A case on a post must stay inside the placement frame (`fits`); a small motor's frame may have no room on its front: then the case goes on the side with room, and the test lists the kind.
- The case's cell can collide with a nozzle's pipe block (`necks`, `clearOf`): keep the existing fitting search.
- The low-detail plan reuses the physical plan's first case (`physical.cases.getFirst()`): keep the data case first.
- Removing the motor's case-on-terminal-box changes `EngineeringExport`'s `nativeTerminalBounds`; update the drawing tool with the code.

### Tests (when no dev client runs; classes from `node tools/merge-lane/affected.mjs select` after `testClasses`)

- New: every kind with a socket has exactly one case of the standard size, centre 1.2 m (+-0.02) over its ground, data gland on the case's left face and FE on its right, and no polygon of the equipment within 0.3 m in front of either gland (the owner's blocking rule as a gate).
- `EquipmentServicesTest`, `InstrumentWiringTest`, `DesalterInstrumentsTest`, the power and data port tests, `EquipmentLayoutGoldenTest` (`equipmentGates`; every moved row listed with its old and new value in the review).
- Drawings: `update.ps1 -Only` the kinds above; look at every iso.

## Package S: safety signs (S-A)

### Coverage

| Pictogram | Families |
|---|---|
| W012 electricity | desalter transformers; motors and generators above `MotorDesign.LOW_VOLTAGE`; the electric still |
| W017 hot surface | cabin and vertical heaters, boilers, steam and gas turbines, combustion engines, the fired still |
| W018 automatic start-up | pumps, compressors, motors, gearboxes, air cooler and cooling tower fans |
| M003 ear protection | compressors, steam and gas turbines, combustion engines |
| W021 flammable, P003 no open flame | storage tanks and spheres (both); the flare stack's foot (W021) |

### Placement rule (S-A)

For each pictogram of a kind:

1. **On the hazard, where reached**: on the part that carries it (the coupling guard, the casing beside the firebox or peep doors, the fan guard, the motor's frame), when that part has a face whose sign centre can stand 1.5 to 2.0 m above a standing surface (the ground, or a deck from `ProcessUnit.decks()`), within 4.5 m of a player's eye (1.62 m over that surface) and in sight from it. A low part (a coupling guard at 1.3 m) takes its sign at the part's height.
2. **Else at the approach**: at the foot of each ladder or stair that leads to it (`ProcessUnit.ladders()`, `Access.Climb`; a tank's and a sphere's stairs), 1.75 m centre, facing out of the climb; and on each deck from which it is reached, 1.75 m over the deck. The desalter's W012 goes on its front saddle beside the case, facing the case's side.
3. One plate a pictogram a place; two pictograms at one place stand side by side, 0.05 m apart.

### Form

A plate 0.32 m square, 20 mm thick, on a short bracket: front face one sprite per pictogram, back and edges `STEELWORK`. Six new `Mesh.Material` values (`SIGN_W012`, `SIGN_W017`, `SIGN_W018`, `SIGN_M003`, `SIGN_W021`, `SIGN_P003`), period 1, no paint channel; their sprites drawn by a new script in `tools/` from the simplified shapes of the option sheet (own drawings, redistributable), 64 x 64, with `_flat` variants; the `equipment_shell` model JSON maps them. Two quads a plate face; follow the models skill's polygon rule.

### Click card

Right-click with an empty hand on a sign (its box, from the same sign plan the mesh uses) opens a card for 6 s, client-side only: the pictogram, its name and one line of advice (en_us keys only), and, where the client already holds a value for the unit from the last published snapshot, one live line (a heater's wall or flue temperature, a tank's contents being flammable, a machine's running state). It sends nothing and requests no update (AGENTS.md, engine schedule). Read the `gui-creation` skill before the card; it is a HUD element of the game's GUI scale.

### Tests

- New: every sign's centre is within 4.5 m of an eye 1.62 m over a standing surface of its equipment, in sight from it, 1.0 to 2.0 m above that surface (1.0 for a low part's own sign); every kind of the coverage table carries its pictograms; no sign stands in front of a socket or inside a nozzle's pipe block.
- `EquipmentLayoutGoldenTest` (cells a plate adds), `ShapeRasterizerTest`; `LanguageFilesTest` waits for the translation commit.
- Drawings for one kind of each family, small and large (the option sheet's set).

## Order and hot files

- K edits `EquipmentServices`, `SocketGeometry`, `ShapeRasterizer` (terminal section), `PowerPorts`, `PowerTerminals`, `ProcessUnit` (remove two lists), `DesalterDesign` (terminal boxes and the transformer feed), `MotorDesign`, `AirCoolerDesign`, `CoolingTowerDesign`, `DataControlRenderer`, `InstrumentWiring`, the drawing tool.
- S adds `science/equipment/EquipmentSigns`, `Mesh` (six materials), textures and the model JSON, a client card class, `en_us.json`, and one hunk in `ShapeRasterizer` (adding the sign polygons where the services' polygons are added); it reads `ProcessUnit.decks()` and `ladders()` and adds hazard anchors to the designs it needs (`ProcessUnit.hazards`, a new list).
- `ShapeRasterizer` and `ProcessUnit` are touched by both, in different hunks; K merges first, S merges K before its own tests.
