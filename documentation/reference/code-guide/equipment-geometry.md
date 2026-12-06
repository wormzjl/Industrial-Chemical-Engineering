# Equipment: shapes, cells, collision and the drawn fittings

Up: [code guide](README.md). The kinds' designs (units, columns, storage, machines): [equipment-designs.md](equipment-designs.md). Placement in the world, saves, refresh and the constructor's packets: [equipment-structure.md](equipment-structure.md). The client models that draw these shapes: [client-rendering.md](client-rendering.md). Model and sound rules: the `models-and-sfx` skill ([SKILL.md](../../../.claude/skills/models-and-sfx/SKILL.md)).

## Read this when

- A vessel, column or unit is shaped, collided with or climbed wrong, or a pipe does not meet a nozzle.
- A tool refuses a pipe at a column's or a plunger pump's nozzle as too large (the nozzle's largest pipe, `NozzleBore`).
- You change cell keys, nozzle codes, the 1/8-block solids, ports, the fluid node cells, the outline, the flow arrows (`PortMarkings`), paint channels or the Low detail drawing.
- You change the drawn shape of a pipe or a fitting (valves, sight glass, basket strainer, in-line movers), a gauge dial, a drum's blanketing or safety valve, a tank's level gauge, the service housings, sockets or instrument wiring.
- You change which heat sides a unit has (`HeatSides`), where a nameplate sits, or the name rule.

## What it does

`science/equipment` is Minecraft-free and deterministic. An `EquipmentShape` is a vessel's record: its kind, sizes, frame, heading, support, nozzles and the kind's own fields. `ShapeRasterizer` turns a shape into what the world needs, one block cell at a time: the layout of shell and interior cells, a **cell key** per shell cell (what its model and collision are built from), the surface polygons clipped to each cell, the 1/8-block solids, the climb zones, the ports and fluid node cells, the moving parts and the outline. Every surface polygon is clipped to its own cell, so a chunk bakes each shell cell like a normal block and no cell reads another. `Mesh` holds the planar convex facets with a material (a paint channel or none) and a moving-part index. The same package draws pipes, fittings, dials, the drums' valves and the service housings, and states the rules that are not drawing: a name, a nameplate's place, a nozzle's largest pipe, which way a stream passes a nozzle, a unit's heat sides.

## Class map

Paths under [`src/main/java/com/wormzjl/icheme/science/equipment/`](../../../src/main/java/com/wormzjl/icheme/science/equipment/). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| **Shape and cells** | | |
| `EquipmentShape` | A vessel's record: `Kind` (`unit`, `storage`, `designed`, `reservoir`, `mover`), diameter, tangent length, `Orientation`, `Heading` front, support, `ColumnTrays`, drum `Connection`s, `Bank`, boot (`Boot`, `bootFor`), `outlet`/`outlets`, `TowerBank`, `MachineDuty`, still options, the material of construction (`Metallurgy`, `withMaterial`; not part of the layout), a drum's `demister` (`withDemister`, shape fields 14; not part of the layout, a drum only), `ShaftEnd`s; validation, with the least diameter (`minDiameter`: a column 0.5 m, a standing drum 1 m, a lying drum 1.5 m); the frame and `transform`; `nozzles` (`Nozzle`, `Role`, `PortClass`); `clashes`; volume, area, `levelHeight`, `fluidGeometry`; `fluidDevice` (also by kind); `floatingRoof` (a storage tank, and a liquid converter from `ConverterDesign.FLOATING_ROOF` 4 m: open interior cells colliding up to the roof, its node cell among the level's roofs); `MAX_VOLUME`, `MAX_SUPPORT` | 1518 |
| `ShapeRasterizer` | Shape to `Layout` (shell and interior `Cell`s), `CellKey`, `surface`/`fixedSurface`, `solid` (`Box`es), `ports` (`Port`), `nozzleCells`, `fluidCell`, `fluidCells`, `outline`, `climbable`, `hides`, `moving`, `floating` (`Floating`), `skylight`, `marks`, `stillParts`, `forgePort`, `terminal` (the FE terminal cell: inside the service case behind its FE gland), `signs` (the safety sign plan), `tankGauge`, `blanketValve`, `reliefValve`, `reliefValveOnPipe`, `layoutRevision` (`DRUM_LAYOUT_REVISION` 2, `COLUMN_LAYOUT_REVISION` 3), `legacyStamp` (the layouts' FNV digest, which the layout golden and tests compare); the bounded `Geometry` cache; `serverOnly` | 2394 |
| `Mesh` | Planar convex facets with a `Material` and a part index; primitives (prisms, frustums, rings, discs, boxes, elbows, spheres, hoops, tori); quarter-turn `Transform`; the cut into one cell's polygons; `headHeight`; `box` with a cover face, `fitted` (a rectangle with its sprite stretched once, on any axes), `band`; `boltLand` (the land a body flange needs past its shell for its nuts) | 1553 |
| `Part` | Blender OBJ parts from `assets/icheme/parts/`, flat triangle pairs merged into quads | 195 |
| `PipeSizes` | Drawn OD from bore, flanges, Class 150 bolting, `code` (the nozzle code), `drawn`, `MIN_OUTSIDE`, `MAX_OUTSIDE`, `MAX_BORE` (0.8 m, a machine's nozzle), `MAX_LINE_BORE` and `MAX_LINE_OUTSIDE` (0.95 m, a line), `lineFlange` (uncut above 0.8 m) | 127 |
| `NozzlePorts` | The one rule for a pipe meeting a nozzle: `at(shape, x, y, z, dx, dy, dz)`, the port at that flange cell and outward step, and `front(port)`, the pipe block in front; used by the shell cell, the assembly walk, the column start and the fluid world's `StructureNozzles` | 30 |
| `NozzleBore` | The largest pipe a nozzle takes: `largest`, `fits`, `proposed`, `clear`; `STEP`, `SURFACE`; cached, never saved | 149 |
| `Paint` | Body and structure colours, the RAL swatches, the common construction palette (`CONSTRUCTION_DEFAULT`), fallback paint (`DEFAULT`), `tint`, a laid line's single colours or `BARE`, `line` | 106 |
| `VesselPlacement` | The box origin from the constructor (`forward`, `right`, `up`); `Form`; `front` | 109 |
| `PortMarkings` | Which way a stream passes each nozzle (`Flow` IN, OUT, NONE; `flow(kind, role)`), the pass-through `partner`, and the word-free arrows (`surface`, `fitting`, `fittingOverhanging`; `SHORTEST`) | 377 |
| `BoundedCache` | The one cache of the equipment: a count and a weight bound, second-chance eviction, hits without a monitor | 165 |
| `RenderDetail` | `NORMAL`, `LOW` or `FINE`: drawing only | 19 |
| `RoundOutline` | The highlight outline of a round body along a frame axis between `lo` and `hi`, shared by the units (`ProcessUnit.round`) and the vessels (`ShapeRasterizer`): `rims` (two rings of `STEPS` 48 circumscribing the shell, r / cos(π/48), so they never dip under a facet), `silhouette` (the two lines along the body where the sight lines touch it); nothing over a head | 64 |
| `EquipmentSigns` | Safety sign plates: `Sign` (W012 electricity, W017 hot surface, W018 automatic start-up, M003 ear protection, W021 flammable, P003 no open flame; each a `SIGN_*` material and a language key), `signs(shape)` (the kinds' coverage table), `Plan` (`plates`, `polygons`, `hit` for the click card), `Plate`, `Hazard` (a part a design names, `ProcessUnit.hazard`); `PLATE` 0.32 m, `EYE` 1.62 m, `REACH` 4.5 m, `LOW`, `HIGH`, `PREFERRED`, `OWN`, `SMALL_MOTOR`, `smallMotor`; built once per shape from its mesh, decks, climbs, service cases and hazards | 832 |
| `HeatSides` | A unit's heat sides: `unit(kind)` (`Unit`), `of(shape)` (`Definition`, `Side`), `pool`, `kettleShell`, `kettleBundle`, the passages, the air (`AIR`, `NATURAL_DRAUGHT`, `fanPower`), the shared cooling numbers (`AIR_SPLIT_TEMPERATURE`, `airSplit`, `TOWER_WATER_TEMPERATURE`, `WATER_RANGE`, `WATER_APPROACH`, `coolingWaterOutlet`), `coilDuty`, `CONVECTION_U`, `heatSide` (with a deposit, `fouling`), `airFilms` (clean or fouled) | 265 |
| `DeviceName` | A placed device's name rule: `clean`, `MAX`, `NONE`, `valid`, `titled` | 50 |
| `PlantTag` | A built structure's default name: `prefix(kind)` (an exhaustive switch, ISA / PFD letters), `next(prefix, taken)` (the lowest free number from `FIRST` = 101), `tag` | 59 |
| `Nameplate` | Where a named structure's plate sits (`of`) and a one-block device's tag (`tag`); `EYE`, `SIZES`, `STAND_OFF`, `CLEAR`, `LIFT` | 141 |
| **Pipes, fittings, instruments** | | |
| `LineGeometry` | One fluid-device block's drawn shape: runs, elbows, tees (off-centre with fitted sweeps), reducers, flanges with a seam, valve, the in-line filter (`filterPolygons`: a cast basket strainer, its pot under the line, `strainerLength` 2.5 OD + 0.115 m face to face; bolted to spools welded to the line at the block faces up to 0.25 m, `strainerSpools`, else flanged at the faces; from about 0.35 m a fabricated tee strainer, `teeBody`; beside a vertical line its pot or branch to the north), `fittingEnd`, `overhanging`, `beyond` (a line above 0.8 m keeps its whole mesh, each piece in its cell; an elbow there turns in the ball), `SPOOL`; transition pipes (`Key.offsets`, `OFFSET`, `transition`) | 1229 |
| `ValveGeometry` | Check, shutoff (with `shutoffLever`, `shutoffStem`, `shutoffPivot`), pressure valve castings (scaling on with the line above 0.8 m); the automated shutoff valve's package (ball body, open ISO 5211 bracket, a rack-and-pinion actuator under `SCOTCH_YOKE` 0.3 m and a scotch yoke with spring can and air cylinder from it, the limit switch box with its position dome, the NAMUR solenoid pilot carrying the data gland, `actuatedSocket`; `ACTUATOR_*`, `SWITCH_BOX_*`, `POSITION_DOME*`, `SOLENOID_*` sprites); the diverter's actuator apart (`diverterActuator`, `diverterAxis`) | 426 |
| `InlineMoverGeometry` | In-line pump and geared compressor; `supports`, `boundaryJoints` | 249 |
| `WaterIntakeGeometry`, `OutfallGeometry` | A water intake's strainer (`BASKET` drawn; `BELL`, `TEE` for the option sheets); a waste outfall's open end (`GOOSENECK` drawn; `APRON`, `HEADWALL`); placeholders until the owner picks (batch 2026-11-18-water-intake-outfall) | 103, 92 |
| `IntakeGeometry`, `HopperGeometry` | A gas intake's louvred filter house under a rain hood; a liquid hopper's square funnel on a short body; each with flanged stubs to its joined faces (`FluidDeviceModel`, `"body"`) | 55, 75 |
| `SightGlassGeometry` | Round-window housing by bore; `supports`, `towards`, `window`, `bubbles` | 168 |
| `BlanketValveGeometry` | A drum's gas blanketing valve on its reservation: `of`, `bounds`, `face` | 139 |
| `ReliefValveGeometry` | A pressure safety valve on a drum or a pipe (`onPipe`): `of`, `face` | 210 |
| `TankGaugeGeometry` | The level gauge's proportions (`CHAMBER_RADIUS`, `BAND_HALF`, `GLASS_HALF`), `draw`, `bounds`, `bandFaces`, `markerFaces` | 129 |
| `GaugePlace` | A level gauge's place, kind-neutral | 30 |
| `InstrumentGeometry` | Dial housing, needle, process connectors; adapts `EquipmentInstruments` for mounts | 112 |
| `EquipmentInstruments` | The probe locations and the manual or built-in policy, shared by placement and drawing | 585 |
| `InstrumentWiring` | The instruments' wiring finish (roots, drops, surface runs; on a lying vessel whose case sits on a saddle's web, along the shell to the case's back); no network node | 796 |
| `EquipmentServices` | The standard service case (K-A: 0.40 x 0.40 x 0.25 m, centre 1.2 m, data gland left, FE gland right, nothing within 0.3 m in front of either): its place on the kind's support, turned round it to another face where a gland's lead would stay in the equipment (`roundSupport`), further along the equipment (the kind's other supports, `ServiceSurface.supports`; a large natural-draft tower's basin wall further round), on an air cooler's front corner leg's front face where a beam at the motors' level runs through the inner face's cells (`legFront`), and only then its own post (`Fit`, `necks`, `clearances`); each gland's lead, walked as `DataPorts.create` walks it, finds a free cell within the cable's 4 m reach (`LEAD_REACH`); on a rotating machine at its coupling-end shaft (`atShaftEnd`: a driver's on its +x, a driven machine's on its -x and mirrored, the data gland toward the coupling so both cases of a train share one cable block; on brackets or a short post on the machine's base, a large machine's base stepped beyond it, `MotorDesign.stepped`); the DATA and FE datums, the FE feed to the machine, the instrument entry; `powered` (the kinds with an FE gland), `electricStill` | 1293 |
| `ServiceSurface` | Queries on the native facets for mounting; never a bounding box | 206 |
| `TubeSupport` | Draws a saddle, strap and fastener faces from a tube frame and an available mounting face; `footHalfLength`, `seatingRadius` | 42 |
| `SurfaceSection`, `SurfaceJoints` | Sparse cross-section and facet graphs the wiring and mounts follow | 212, 228 |
| `SocketGeometry` | Data and FE sockets: the datum a line enters at and the gland drawn there; `all` (every socket of a medium: the service case's one, or none) | 113 |
| `ShaftGeometry` | The six-sided steel profile of shaft blocks and machines' shafts | 58 |
| `VisualRotation` | A presentation clock for rotation: readable angle with a continuous response to rpm | 53 |
| **Owned by other chapters** | | |
| `PipeRoute`, `RackGeometry`, `LineSelection` | The laying tool's route, the rack cell (horizontal and tower), pipe picking ([pipe-laying.md](pipe-laying.md)) | 670, 1469, 47 |
| `ConduitGeometry`, `CableMedium`, `DcsGeometry` | Conduits, cable media, the DCS console ([wired-control-power.md](wired-control-power.md)) | 352, 27, 162 |
| `CoolingTowerBasin` | A tower basin's surface mesh ([cooling-towers.md](cooling-towers.md)) | 32 |

## Main flow

1. A design (`UnitDesign.of(kind)`, [equipment-designs.md](equipment-designs.md)) builds the shape's mesh in its own frame; `ProcessUnit.of` caches it for the shape facing north.
2. `ShapeRasterizer` builds a `Geometry` once per shape (bounded cache): `transform` turns the frame to `front` and shifts the box to start at 0; the cells are sampled into shell and interior; each nozzle's cells, the ports and the fluid node cells are found; the surface is cut into each cell.
3. The world reads `layout`, `key`, `solid`, `ports`, `fluidCells`, `climbable` and `layoutRevision` ([equipment-structure.md](equipment-structure.md)); the client reads `fixedSurface`, `moving`, `floating` and `outline` ([client-rendering.md](client-rendering.md)).
4. A pipe's model key (`LineGeometry.Key`) gives its polygons, with the fitting geometries for a fitted pipe.

## Contracts

- **Frames.** 1 block = 1 m. A vessel is built in its own frame, axis along +y; the front (liquid outlet, skirt opening) is frame −z; a lying drum's frame x is up, y its axis. `width` is odd, so the axis and every nozzle's centre line run through cell centres, and a flange face lies on a block face. The origin is the box's lower north-west corner. The **controller** is a role: the lowest shell cell, then westmost, then northmost.
- **Cell keys.** `CellKey(shape, x, y, z, nozzles)` is the model's and the collision's key. A body cell (wholly in the shell or skirt, clear of every opening, support, ladder column and nozzle) replaces its axial coordinate with `BODY − class` (eight classes: skirt or shell, four course phases), so callers build each class once.
- **Nozzle codes.** A key holds a 7-bit code per nozzle reaching the cell (`PipeSizes.code` of the drawn OD; 0 = unconnected, drawn at its default size under a blind flange); at most `KEYED_NOZZLES` reach one cell. A nozzle's cells are those of its largest size, so the layout never depends on what is connected.
- **The largest pipe** (`NozzleBore`): `PipeSizes.MAX_BORE` for every kind but a column and a plunger pump (and a boot drum's oil outlet beside its saddle, `EquipmentShape.Boot`); on a column or a plunger pump, the largest bore in `STEP`s whose neck stands clear of the rest of the unit beyond `SURFACE` from the vessel, never less than the design pipe. `proposed` gives the same for the simulator's sizing without keeping the geometry.
- **Collision.** `ShapeRasterizer.solid(key)` samples the cell at 8³ voxel centres (`SOLID_RESOLUTION`) and greedy-merges them; both sides compute the same shape; a wall a player must meet is at least one voxel thick (`Access.RAIL_BAND`, `RUNG_FACE`, `NARROW_BAND`). A handrail's fence collides up to the drawn top rail, `Access.FENCE` = `RAIL` (1.07 m), so a player can jump onto it; a line that passes over a deck's rail keeps `Access.OVER_RAIL` (1.4 m, the fence's old height) over the deck, so no layout moved with the fence (`GrateBoilerDesign`'s steam drum line, `HydroprocessingParts.topNozzle`). Cells sampled by a `ProcessUnit.shellSolid` solid are shell cells even where no facet reaches (the induced-draft tower's fan disc). A unit's tube collides at a radius of at least `MIN_TUBE_COLLISION_RADIUS` (√2/16 m), so it reaches a voxel centre. Climb zones (`climbable`) are shell cells, drawn or not.
- **Narrow walkways.** `Access.NARROW_SIDE` keeps the side guards of the cabin heater's convection walkway one voxel thick or more, and gives walking room between opposing guards. `Access.NARROW` selects the same thickness for end guards.
- **Light.** Shell cells pass light; interior cells are opaque, but `skylight` vessels (a skirt that shows its inside) and a tank's interior pass it ([equipment-structure.md](equipment-structure.md)).
- **Ports and nodes.** A port is a nozzle's flange-face cell, its outward face, its class and role. `fluidCells` gives one node per registration: a heat unit's sides at their first inlets' port cells, then a kettle's pool node.
- **Flow arrows** (`PortMarkings`): every kind's IN and OUT necks carry one band of four arrows pointing with `flow(kind, role)`, stopped where the neck is hidden (`hides`); a tank's or sphere's ports carry none. Drawing only: the network enforces no direction; the assemblies read the same `flow`.
- **Determinism.** All trigonometry goes through `DeterministicMath`, so layouts, stamps and solids are bitwise equal on client and server and on every JDK (`DeterministicMathSourceTest` scans this package).
- **Server only.** `serverOnly()` (dedicated server) drops facets once laid out; layout, keys, ports, solids and revisions stay; `surface`, `fixedSurface` and `moving` throw.
- **Low detail** (`RenderDetail.LOW`) changes drawing only: facts, collision, layout, nozzle and shaft positions are those of Normal.
- **Fine detail** (`RenderDetail.FINE`) is the shells' chunk drawing under a shader pack (`EquipmentShellModel`, FLAT variant): a round of 24 sides or more doubles them, a head its bands too, since a pack lights each quad with its face normal. A finer facet stands up to r(1 - cos(pi/n)) outside the normal one; its piece in a cell no normal facet reaches is drawn by the shell cell beside it (`ShapeRasterizer.fineBodySurface`, `Geometry.finePieces`; `FineDetailTest`).
- **Names.** `DeviceName.clean` drops formatting codes and control characters, trims and cuts to `MAX` code points; empty is no name; two devices may share one. `PlantTag` gives a new whole structure a default name (`V-101`, `P-102`): only names exactly `prefix-n` count as taken. A nameplate fits where its corners stand within `STAND_OFF` of the surface and `CLEAR` before it holds no solid or climb zone; drawn, never a cell.
- **Rooted nozzles** (`ProcessUnit.rootedNozzle`, `NozzleRoot.keepFootprint`): a fixed equipment pipe whose root starts inside its carrier and tapers to the connected size. The nozzle's cells and packed bore slot come from its largest neck without the root, so a root never moves a layout. The root's drawing start (`drawStart`) may lie later than its collision start.
- **Connected-finish pipework** (`Mesh.pipework(Role)`): an equipment pipe run fed by one nozzle carries that role in its facets' `finish`. Its cells join that nozzle's `finishReaching` slots (no bore code; at most 16 slots in a cell); it is drawn per nozzle slot with the connected line's paint and is left out of body keys and fine pieces. A role needs exactly one nozzle, else building the `Geometry` throws.
- **Risers.** A horizontal neck may start from a riser (`Nozzle.riser`): a vertical line from a vessel above (a skirted drum's bottom outlet) or from one below (a desalter's oil outlet over its crown), turning into the neck through a 1 D elbow, all at the neck's size; its cells are the neck's.
- **Nozzle faces** (`NozzleFaces`): where a shape's nozzle of a role meets its plant pipe, its port cell and exposed face on the rotated layout; the pipe tool's connection markers and the constructor's ghost read it ([pipe-laying.md](pipe-laying.md)).
- **Service case and FE terminal.** Every kind with a data or FE socket carries one standard service case (`EquipmentServices`); its sockets are the shape's only ones (`SocketGeometry.all`). The FE terminal cell (`ShapeRasterizer.terminal`) is the cell inside the case behind its FE gland, the unit's one FE port, a desalter's two transformers included; the conduit from the case to a machine's terminal box or a transformer is drawn only.
- **Safety signs** (`EquipmentSigns`): a plate stands on the part that carries the hazard where a player reaches a face of it, else at its approach (the foot of each ladder or stair and the deck it leads to); its centre `LOW` 1.0 to `HIGH` 2.0 m over a standing surface (the ground or a deck), within `REACH` of an eye `EYE` over that surface and in sight from it; never in a nozzle's neck or its pipe block, in a shaft end's shaft block, outside the frame, or within `SOCKET_ROOM` in front of a socket. A motor to `SMALL_MOTOR` 11 kW carries its plate on its terminal box from `OWN` 0.4 m. Plates are facets of the shape's mesh, so they can reach a cell and move a layout row.
- **Valves on drums** have no cells: they are drawn, and the host's registration takes their inlet and outlet as its `BLANKET` and `RELIEF` ports ([instrument-accessories.md](instrument-accessories.md)).

## Laws and constants

- Shell facets: `max(12, 4⌈k π D⌉)`, k = 0.75 for a drum, 1 for a column; heads facets/4 bands; a unit `ShapeRasterizer.MIN_UNIT_FACETS` and 3 bands (`ShapeRasterizer`).
- Pipe OD = 1.1 × bore within `PipeSizes.MIN_OUTSIDE` and `MAX_OUTSIDE`, so a flange stays in one block; above a 0.8 m bore the wall is drawn thin (OD = bore, at most `MAX_LINE_OUTSIDE` 0.95 m) and its flanges and valves pass the block; codes in 1/64 m steps (`PipeSizes`). A nozzle is drawn at most 0.8 m; a larger pipe beside it draws the reducer in its own block.
- A flange face stands at least `STAND_OUT` beyond the surface (`EquipmentShape`).
- `Paint.tint` scales a neutral sprite by 255/`SPRITE_VALUE` (`Paint`).
- A component family draws with its own material and relief sprite, not the catch-all `MACHINE`, `CLADDING` or `STEELWORK`: `DUCT` (ducts, hoods, hoppers, chutes), `CONVEYOR`, `FAN_HOUSING`, `FAN_GUARD`, `BURNER`, `CABINET`, `TRANSFORMER`, `GEARBOX_CASING`, `TURBINE_CASTING`, `COMPRESSOR_FRAME`, `VALVE_BODY`, `INTAKE_SCREEN` (`tools/pbr-textures/family_textures.py`). `MACHINE` is left for the other castings (pump and engine bodies, ejectors), `STEELWORK` for structural members. A material keeps the paint channel of the sites it took; one split from `STEELWORK` joins the mask sets that ray-cast for mounts and wiring (`EquipmentServices`, `InstrumentWiring`, `ServiceSurface`).
- A tiled family sprite carries only its surface finish (cast grain, fins, ribs, stiffeners), so nothing repeats like
  wallpaper. A feature the real part has once (a door, a cover, a flow arrow) is placed once on its face with its own
  material, its sprite stretched over that face: a box's cover face (`Mesh.box` with `coverFace`), `Mesh.band` round a
  body, or a face with its own `Uv`. They are `GEARBOX_COVER`, `GEARBOX_FLANGE` (tiled along, stretched over its depth),
  `COMPRESSOR_DOOR`, `CABINET_DOOR` and `VALVE_ARROW`; `GEARBOX_FINS` is the finned lower casing's finish.
- Own sprites, unpainted and stretched once or banded round their part: the automated shutoff valve's package (`ACTUATOR_BODY`, `ACTUATOR_CAN`, `ACTUATOR_COAT`, `ACTUATOR_CASTING`, `ACTUATOR_CAP`, `SWITCH_BOX_LID`, `SWITCH_BOX_SIDE`, `SWITCH_BOX_FRONT`, `POSITION_DOME`, `POSITION_DOME_TOP`, `SOLENOID_BODY`, `SOLENOID_COIL`; `tools/pbr-textures/actuator_textures.py`), the basket strainer in blue epoxy (`STRAINER_BODY` tiled, `STRAINER_POT` with its label, `STRAINER_COVER`), the sign faces (`SIGN_W012`, `SIGN_W017`, `SIGN_W018`, `SIGN_M003`, `SIGN_W021`, `SIGN_P003`; `tools/safety-signs`). A generator's top box faces (`GENERATOR_BOX`) and its round inlet grille (`GENERATOR_GRILLE`) take the body paint.
- A body flange reaches past its shell at least `Mesh.boltLand(od)` (a nut across its flats and 10 mm either side: 66 mm on a 0.5 m shell, 81 mm from 1 m), so the exchanger's and the kettle's small flanges show their bolts.
- Caches (`BoundedCache`): the geometry caches of `ShapeRasterizer`, `ProcessUnit`, `NozzleBore`, `ColumnStructure`, the world's collision and roof caches and the client renderers' caches all use it; a bound of N holds N entries; a null is not kept.
- An 80 000-quad ceiling for one unit at its largest size is the drawing budget; no test pins it (offline sweep `tools/new-units/`).

## Formats

The shape's saved fields, the shell cell NBT and the layout revision are in [equipment-structure.md](equipment-structure.md); revisions and numbers in [FORMATS.md](../FORMATS.md). Nothing in this package is read from disk but the OBJ parts.

## Tests and gates

In `equipmentGates` (`src/test/java/com/wormzjl/icheme/science/equipment/`; run `equipmentGates --tests '*Name*'`):

| Test | Proves |
|---|---|
| `ShapeRasterizerTest` | Grid refusal; cell pieces add up to the faceted area in their cells; body keys repeat; interior sealed; solid matches the volume; fluid node a shell cell; controller order; turning the front; nozzles on block faces; ports by position; nozzle sizes by pipe; outline; a heat unit's nodes; the tank and sphere; the roof and ladder apart; the skylight; the drum valves and a pipe's safety valve; the server view equals the drawing side's; a drum's outline rims its tangent lines and crosses no head, a unit's round rim never dips under its shell; a fan unit's terminal is an outside cell at its case |
| `LineGeometryTest` | Pipe pieces in their cell, watertight, outer faces only; reducers, flanges, blind flanges; sight-glass necks; transition pipes and their rims; the basket and tee strainers |
| `PortMarkingsTest` | Flow per role, pass-through partners, every arrow on its neck pointing with the stream |
| `PaintTest`, `VesselPlacementTest`, `BoundedCacheTest` | Paint and tint; where a build lands; eviction keeps a used entry |
| `PlantTagTest` | Every kind has a prefix; 101 first, gaps filled, near misses ignored; a tag passes the name rule and the registry's record |
| `DeviceNameTest`, `NameplateTest` | The name rule; plates clear of nozzles and ladders, turning with the structure, a tag towards the eye |
| `HeatSidesTest` | Each unit's sides, surfaces and passages |
| `EquipmentSignsTest` | Every kind of the coverage table carries its pictograms; every plate is read from a standing surface in reach and in sight; none in front of a socket, in a pipe block or outside the frame (a shaft block: `ProcessUnitTest.everyShaftEndMeetsAFreeBlockForItsShaft`); small motors' plates on the terminal box; a plate's face carries its pictogram |
| `EquipmentServicesTest`, `InstrumentWiringTest`, `EffectMarksTest`, `RenderDetailTest` | One standard case per kind with a socket, clear in front of its glands (`everySocketSitsOnOneStandardCaseClearInFront`); wiring; effect marks; Low detail keeps the facts |
| `ProcessUnitTest` | Every neck at its own largest pipe clears; a column's nozzle takes the largest pipe its place clears ([equipment-designs.md](equipment-designs.md)) |
| `PipeRouteTest`, `PipeRackGeometryTest` | The route and the rack ([pipe-laying.md](pipe-laying.md)) |
| `science/fluid/DeterministicMathSourceTest` (`test`) | No non-deterministic math in `science/` |

## Traps

- `CellKey` coordinates are not always cell coordinates: a body cell's axial coordinate is negative.
- `Kind.unit()` is `ordinal() >= EXCHANGER` and `designed()` is `ordinal() >= TANK`: a new vessel of revolution goes before `TANK`, a new storage vessel between `SPHERE` and `EXCHANGER`, a new unit after it.
- `EquipmentShape.diameter`, `tangentLength` and `support` are a unit's own sizes (a bay's width, a compressor's throws, a machine's power); only a drum and a column read them as a vessel's.
- A 10th nozzle reaching one cell throws when the geometry is built.
- Fittings, dials and a tank's roof are not baked from a cell key alone: fittings from the pipe's state and drawn geometry, the roof, ladder, level bands, sight-glass liquid and needles per frame ([client-rendering.md](client-rendering.md)).
- `NozzleBore.proposed` keeps no geometry in the cache: proposed sizes are shapes no world places.

**Snapshot:** `dca421f4e`, 2026-12-04.
