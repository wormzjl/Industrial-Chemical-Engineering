# Integrity: corrosion, erosion and fouling laws

Up: [code guide](README.md)

## Read this when

- A wall's corrosion rate, its governing mechanism or its life looks wrong for its material and fluid.
- A hydrogen or oxygen service limit, or a material factor, needs a number.
- A valve trim, a heat-side wall or a pump erodes too fast or not at all; the `SOLIDS` wear fault; a trim worn by cavitation
  or flashing.
- A heat side's fouling deposit, its asymptote or its level steps; an oil side's surface coking (the threshold law).
- A crude cut's sulfur, acid number or fouling number (`corrosion` sub-record).

## What it does

`science/integrity/` holds the pure laws (their numbers and sources:
`documentation/2026-11-16-fouling-corrosion/FOULING_CORROSION_PLAN.md`): no Minecraft types, no state. A
`CorrosionStandard` built per compound list turns a node's state into a `CorrosionDigest` (temperature, wet and oil
flags, the oil's sulfur and acid numbers, partial pressures of H2S, CO2, SO2, NH3, O2, H2, each with its ions in the water, the aqueous pH and whether strong
acid is left after the bases). `CorrosionLaw`
gives a wall's inside rate on it for one of four materials (`Metallurgy`) and the outside rate from the corrosive air
index; `ErosionLaw` gives particle erosion; `FoulingLaw` the Kern–Seaton deposit; `WallState` the stage and life.

`runtime/fluid/Integrity` books them on the walls of constructed equipment: a device a structure registers with its
nozzle ports (never a one-block device, a pipe or a port lane) that is a closed vessel, a heat side or a machine that
wears. Each has a wall loss (mm), a fouling deposit (m²K/W) and `wrecked` as facts; its rates are state. A fired heater's
two coils share one wall: the radiant coil's record holds it (`holder`, `member`) and wears at the faster coil's rate
(`wallRate`, `wallMechanism`); the convection coil keeps its own deposit and saves no loss. A wall through
fails by the failure its kind already has; a blast wrecks the structure for good; the Equipment Constructor's repair
is a queued engine event, accepted only while every device is idle and every vessel empty. No player key clears a deposit: the Clean keys are removed (owner, 2026-11-29), and cleaning procedures (decoking, washing) are designed in `documentation/2026-11-29-process-cleaning/`, on hold. Only `set` (the `/icheme integrity` command) and the tests set a deposit back. A control
valve's trim (particles, cavitation and flashing) and a mover's `SOLIDS` fault wear the machine health of
[shaft-trains.md](shaft-trains.md).

## Class map

Paths are relative to `src/main/java/com/wormzjl/icheme/`.

| Class | Role |
|---|---|
| `science/integrity/Metallurgy` | The four materials (saved by name, append-only, `byName` defaults to carbon steel): allowance, overheating limit, cost index, factors of table 6.3, the hydrogen and oxygen limit lines |
| `science/integrity/Mechanism` | M1 to M11 and erosion; the status names the governing one |
| `science/integrity/CorrosionDigest` | The digest record; `strongAcid` (acid left after all bases, amines too) gates M12; `Solvent` the amines of the water; the thirteen-field form (a pH given by hand) sets it true |
| `science/integrity/CorrosionStandards` | The one builder of a package's standards per compound list, by name (`of`, `on`): the world's walls (`FluidWorldAuthority.corrosionStandards`) and the simulator's Materials tab read the same compounds the same way |
| `science/flowsheet/metallurgy/SheetMetallurgy` | The process simulator's Materials tab: the same laws on a solved sheet's streams, on the client ([simulator-sizing.md](simulator-sizing.md)) |
| `science/integrity/StockDigest` | A state and its tags to a digest: `of` (static without tags; else sulfur and acid per kg, the ions scaled by the state's moles over the holdup's), `Indices` (with the water's ions); `Integrity.digest` and `SheetMetallurgy` both call it; the `hardness` index and `hardness(...)`, the water's hardness tag in kg per kg of the state's free water on the state's basis (0 without tags, tag or free water) |
| `science/plant/column/ColumnPartsInput` | What a column's spots read, from a V3 inspection and tagged products: `inspected` (top, bottom and reflux T and P, reflux and top vapour kg/s), `Tags` (with the water's ions), `product`, `top`, `dew`; `ColumnOperation.probes`/`spots` and `SheetMetallurgy.spots` both call it |
| `science/integrity/CorrosionStandard` | Per list: molar masses, sulfur (formula, else the sub-record), acid and fouling numbers, the gases the mechanisms are named after found by exact formula; `digest(...)`, with the stock's ions; `chemistry`, the list's `WaterReader` |
| `science/integrity/CorrosionLaw` | M1 to M7 on carbon steel (`rate`), the material's M8, M10, M11, the inside rate (`inside`), M9 (`outside`) |
| `science/integrity/ErosionLaw` | Wall erosion, trim speed and trim wear by particles (`trimSolids`), cavitation (`cavitation`, `incipient`) and flashing (`flashing`), each per corrosion year (`perYear`); the pump's solids intensity |
| `science/fluid/network/StepObservations.valveWear`, `PipeObservation.ValveWear` | A throttling control valve's σ where it cavitates under the highest incipient damage (Pv by `MoverSuction.release`), or its outlet stream where it flashes (α, the liquid mass share, the speed in its first section's bore); observational |
| `science/integrity/FoulingLaw` | `Rf∞` from the digest (`asymptote(digest, solidShare, hardness, boilsDry, keyTemperature)`; `PLACEHOLDER_SHARE`, half the TEMA anchor; the water rows times hardness over `INTAKE_HARDNESS`, 1.1e-4 kg/kg; an oil's base 0), the exact exponential step, levels of 5e-5, thickness, `DEPOSIT_DENSITY` |
| `science/reaction/Reaction.ThresholdDeposit`, `science/fluid/network/SurfaceCoking` | An oil side's coke: the threshold law `dRf/dt = s p max(0, F − R)` of the record `surface_coking` (Re, Pr and wall shear on a 20 mm bore; `s` = 500 h / `fouling.asymptoteProcessHours`; `p` from asphaltenes and cores); the oil liquid's properties and precursors at the hotter end |
| `runtime/fluid/Reactions.depositRate`, `Integrity.deposits` | The rate each heat side's last evaluation gives (m²K/W per process second); the walls read it at each booking |
| `science/integrity/ColumnParts` | The spots a running column's one wall is read at: `Kind` (`FEED`, `BOTTOM`, `DRAW`, `TOP`, `CONDENSER`, never saved), `Part` and its `label`, `Stream` (the feed and the outlet ports), `Product`, `Top`; `read` gives each spot its digest through `CorrosionStandard.digest`'s twelve-argument form (`Product.hardness`, mol, summed over a spot's products); `rating` the column's one rating, the largest spot's: see [Columns](#columns) |
| `science/integrity/WallState` | `SOUND`, `THIN`, `WEEPING`, `THROUGH` at u = 0.5, 0.9, 1; the life in process seconds |
| `science/machine/Wear.Fault.SOLIDS` | The pump's erosion-class fault; its intensity is `ErosionLaw.solidsIntensity` |
| `science/material/MaterialCatalog.Corrosion` | The `corrosion` sub-record; `corrosion(...)`, `sulfurShares`, `acidNumbers`, `foulingNumbers` |
| `runtime/fluid/Integrity` | The walls: `kind`/`constructed` (which devices), `booked` (keeps an island's last result), `unitBooked` (a cut unit's contents and metal temperature), `cadence`, `wreck`, `queueRepair`/`apply`, `Settings`, reads `wall`, `fouling`, `foulingLevel`, `wrecked`, `kindOf`, `status`, `fires`; `set` for the command and the tests |
| `runtime/fluid/WorldTopologyLedger.IntegrityFacts`, `IntegritySection` | The facts: one entry per device away from new (loss, fouling, wrecked), the last facts section |
| `runtime/fluid/FluidDeviceSpec.metallurgy` | A device's material, a fact (carbon steel by default) |
| `runtime/fluid/FluidWorldAuthority` | Builds `Integrity` with its `IntegrityHost` (close = breach, open = repair, release = `releaseContents`, the corrosive air index, `corrosionStandards`); `queueStructureRepair`, `closable`; drains the events at the tick, runs the cadence after the health's |
| `runtime/fluid/PhysicalRegistry.closedSides` | A breached heat side's passage compiles with fitting mask 3 (closed both ways) |
| `runtime/fluid/MachineHealth` | `trim`, `tracked`, `solidShare`; trims (the three terms summed, the fault the largest: `SOLIDS`, `CAVITATION`, `FLASHING`) and `SOLIDS` in `booked`; `ShaftPlan.trim` in `plans`; `trimStatus`; `renew`; a kit only while `idle` |
| `science/fluid/network/ShaftPlan.Kind.TRIM` | A failed trim stands as `ControlValve.unconfigured()`; a repaired one takes its registered control back |
| `runtime/pollution/Breaches` | Wrecks every device of a blasted structure; heat sides close and release once |
| `runtime/pollution/IntegrityCommands` | `/icheme integrity get`, `set <loss> <fouling> <wrecked>`, `clear`, by `id <device>` or `at <pos>` |
| `world/item/RepairKitItem` | Refused on constructed equipment (`USE_CONSTRUCTOR`); queues a `MachineHealth.Repair` on an in-line pump's, compressor's or control valve's pipe block |
| `world/level/block/EquipmentRepair` | The constructor's repair of the structure on its line: `repair` (its node devices to `queueStructureRepair`; a column to `FluidWorldAuthority.queueColumnRepair`; another structure with no fluid device answers `NOTHING_TO_REPAIR`), `key` (answer text), `state`, `column` and `words` (worst used allowance and `THIN WALL`, `WEEPING`, `LEAKING`, `FAILED`, `WRECKED`, a column's `TRAYS FOULED`) |
| `science/integrity/ColumnWear`, `runtime/fluid/ColumnOperation` | A running column's trays and wall: see [Columns](#columns) |
| `world/level/block/EquipmentDeconstruction.checked` | The removal group's shared check (reach, build rights, target origin and stamp, loaded and interactable cells; break events only for a removal) |
| `network/EquipmentNetwork.Repair`, `RepairAnswer`, `StructureState`, `StructureStateAnswer` | The Repair key's request and its answer from the event's reply (dropped when the player left); the state, a read answered at once |
| `client/gui/common/ConstructorColumn.Removal`, `EquipmentConstructorScreen` | Repair beside Deconstruct; the state line after the keys; asks the state when the target changes and after a repair's answer |
| `runtime/fluid/FluidView.Integrity`, `FluidView.Trim`, `ViewBuilder.wall`, `trim` | The page's wall (used share, rate, mechanism, life in play seconds, material) and a trimmed control valve's trim (health, life, the fault that wears it most) |
| `client/gui/common/DeviceMeters.wall`, `trim`, `DeviceColumn.integrity`, `trim`, `closing` | The Integrity group after the Phases (its names wrap, so it stands below the basis key) and last: it and a control valve's Trim close every column and pane, after Readings and the instruments (`closing`, `beforeWall`); names under `gui.icheme.mechanism.*`, `gui.icheme.metallurgy.*` and `gui.icheme.fluid.trim_wear.*` |
| `Integrity.weeps`, `Host.weeping`, `EquipmentShellBlockEntity.weeping` | A weeping wall marks its node's shell cell at every cadence (the cell sends its update tag only when its flag changes; never saved) |
| `client/WallWeeps` | Drips from the structure's lowest shell cells (one per 10 ticks a structure, at most 16 a tick) and the `wall_weep` loop through `FxSounds`, both within 8 blocks |
| `science/fluid/network/HeatCurve.Films.fouled`, `PipeResistance.Geometry.narrowed` | The deposit's effect: each film `h/(1 + h Rf)`; the passage less twice `FoulingLaw.thickness`, at least half its bore; the same instance at 0 |
| `science/equipment/HeatSides.heatSide(..., fouling)`, `HeatUnit.heatSide(double)` | The fouled law of a side: an exchanger's, a kettle's tubes', a still's water side's films; an air cooler's `AirCooled.Air.process`; a convection coil's `1/U' = 1/U + Rf`; a radiant or exhaust coil's heat reads no film (passage only) |
| `runtime/fluid/PhysicalRegistry.fouling`, `PhysicalFluidTopology.compile(..., fouling)` | The levels the compile reads, from the ledger's facts (`FoulingLaw.level`; none with `fouling.enabled` off); a fouled side's pipe carries the fouled law and the narrowed passage |
| `Integrity.flushAndRestate`, `Host.restate`, `FluidWorldAuthority.restate` | When a side's level moves (cadence, `set`): the facts to the ledger, then the side's registration again, unchanged, at revision + 1, which recompiles its island; the island carries its junctions and committed interval through the level step (`Replacement.restated`) |
| `HeatControlColumn.deposit` | The heat page's Deposit group (fouling, UA left: the unit's UA over its clean UA), readings only; `FluidView.Heat.fouling`, `ua`, `uaClean`; `Integrity.fouled` says `FOULED` from 0.0005 m²K/W |

## Flow

1. Every commit or replay reaches `ShaftTrains`, which hands the island's result to `MachineHealth.booked` (wear of
   movers and trims) and `Integrity.booked` (keeps the result and its end tick; no arithmetic).
2. At the cadence (`MachineHealth.CADENCE`), after the health's: discovery sweeps at most 4096 registrations; every record
   books `rate × Δt / year` and a flowing heat side its deposit (`FoulingLaw.step` on scale and coke together, its
   growth to the scale; then, where the tag pass does not book the coke, the surface coking rate × Δt to the coke, scale
   and coke up to the cap; on an oil side the step never lowers the deposit), Δt in process seconds at the time
   factor. One round-robin evaluates up to 256 records whose island booked a new span: the digest of the vessel's node or
   the hotter end of a heat side's passage or a machine's connection, the inside rate and a heat side's erosion on an island
   that moved solids or carried `coke_fines`. A heat side also digests its colder end: the wet mechanisms read it,
   the dry ones the hotter end (`CorrosionLaw.inside(material, hot, cold)`), and M13 joins on its salt load; the
   asymptote, `oil` and the erosion keep the hotter end's digest. The asymptote also reads the hardness of the water
   arriving (`StockDigest.hardness` at the colder end), whether the side boils dry (`boilsDry`: its colder end wet, its
   hotter end not, the flow leaving the colder end) and its key temperature (`HeatSide.hottestWall` where the law is a
   coupled heat side with cells, else the hotter end's). Another round-robin samples corrosive air
   (`PollutionService.measuredIndex`, `CORROSIVE`) for up to 256 registered walls regardless of their islands' bookings
   or their chunks' presence. Both `corrosion.enabled` and `corrosion.external` must be on to book outside wear. A wall through fails
   once: a vessel's spec is breached, a heat side's spec is breached (its passage compiles closed) and its holdup released,
   a machine's health is breached. The facts go to the ledger.
3. A repair is queued (`queueStructureRepair`) and applied at the tick drain: `WRECKED`,
   `NOTHING_TO_REPAIR`, `NOT_IDLE` (a connection at the device's node, or a heat side's passage, moved more than 1e-10
   kg/s over the island's last slice, or a mover of it runs), `NOT_EMPTY` (a vessel with 1 % of its volume liquid or
   more than 0.2 bar from the ambient), else `REPAIRED` (loss 0, breach closed, machine health 1). A repair leaves the deposit, salt and coke.

4. The player side: the constructor's Repair re-checks the structure (`EquipmentDeconstruction.checked`, no break
   events) and queues one event (`EquipmentRepair.repair`); the reply sends `RepairAnswer` and plays the smithing table sound at
   the structure on `REPAIRED`. `StructureState` reads `Integrity.wall`, `wrecked`, `MachineHealth.failed` and the breach
   of the structure's node devices. `ViewBuilder` adds `FluidView.integrity` and `trim` to every view it builds; their words
   stay on the status line, said once. At each cadence and after a repair, `Integrity.weeps` tells the host each weeping
   wall; the shell cell carries `Weeping` on its update tag to the clients that track it, and `WallWeeps` drips and plays.
5. The deposit's effect: the graph sees a side's deposit only in whole steps of 5e-5 m²K/W. Each record keeps the
   level its graph was compiled with (state; on a load, the facts' level, which the restored graph and its pending events
   carry). After the cadence or a `set`, `flushAndRestate` hands the facts to the ledger, then queues one
   `restate` for each side whose level moved; the registry's next compile of that island reads the level from the ledger
   (`PhysicalRegistry.fouling`). Between steps nothing the solver reads changes; a clean side compiles as before. A
   restate is the same line: the registry gives each replacement the passages of the sides it restated
   (`Replacement.restated`), and the island's fittings (`LineCarry`) and committed interval (`TopologyChange`) carry across the
   step, the passage's narrowed bore and fouled law swapped in (runtime-registry.md, step 4). The next job starts warm.
6. The wall's salt: `Record.salt`, kg of salt per m² of the side's
   wetted wall, a fact (`IntegrityFacts.saltLoad`). `booked` moves it by each `DEPOSIT` boundary at the side's passage
   (`sideIdentity`, inverted to the device): the salt record's first used account's moles times the salt's molar mass over
   the clean wall's area (`Integrity.cleanWall`: `pi d L` x channels of the registration's passage, never the compiled
   one a deposit narrows), onto the wall where it left the stream and off where a wash entered it; within 1e-9 of 0
   it is 0, further below it is set to 0 and counted (`saltOverdrawn`). Its resistance `10 load / (1530 x 1)`
   (`FoulingLaw.saltResistance`) adds to the deposit in every read of a level (`level`, `fouling`, `fouled`,
   `foulingLevel`, `PhysicalRegistry.fouling`); the deposit's fact and cap stay the deposit's.
   A wet side washes it back: `Reactions.plan` adds a `TagPlan.Wash` of `load x area` at the dispatch, the tag pass books what
   the water dissolves as a `DEPOSIT` entered ([solutes-reactions.md](solutes-reactions.md)), and the booking lowers the load before the
   island's next dispatch (one slice at a time).
   The wall's coke: `Record.coke`, kg of coke per m² of the clean wall, a fact (`IntegrityFacts.cokeLoad`, 0 to
   2.4); its resistance `load / (k_d rho_d)` (`FoulingLaw.cokeResistance`, 0.06 kg/m² per step) adds to the scale and
   the salt in every read of a level. On the static path (a stock without own contents) the rate grows it in `book`. Where
   `Reactions.booksCoke` says the tag pass carries the coking term, `booked` adds each `DEPOSIT` of the surface coking
   record's used tag (`asphaltenes`, direction -1) at the side's passage over the clean wall, up to what the scale leaves
   below the cap; the kilograms above are counted (`cokeOverCap`, `Integrity.cokeOverCapKg`). `Reactions.coking`'s `X`
   reads the same clean wall. A burn ([combustion.md](combustion.md))
   lowers the coke: `booked` reads, at a heat side's passage, the `DEPOSIT` boundaries of the account tags whose record's
   compound the combustion mechanism names. It finds them through the axis's account plan, not by name. Entered less
   left, summed and divided by the clean wall's area, comes off the wall's coke. A burn that would take the coke below 0
   sets it to 0; the kilograms beyond are counted (`cokeOverBurn`, `Integrity.cokeOverBurnKg`) and logged once.
7. The acid side and the salt's attack: the digest carries the aqueous
   liquid's `ph` by the one water chemistry (every acid, base and strong ion the stock holds, and its hardness), which the engine read with the node's state
   (`Reservoir.pH`, NaN for none: no wall solves a water, and without a reading M12 alone does not act;
   `Integrity.digest` scales the ions by the state's total over the inventory's moles, the junction's relaxation basis), `strongAcid` and `steam`. M12
   `ACID_CHLORIDE` reads `ph` where `strongAcid` holds (hot neutral water draws none); M13 `SALT_DEPOSIT` is
   `CorrosionLaw.underSalt` on the colder end with `Record.salt`. A side's solid share adds the `coke_fines` its liquid
   carried (`View.fines`, per kg of carrier at the hotter end), capped at 1 with the solids'.
8. A cut unit's wall: a desalter or a boiler drum is no island node, so its operation hands each cycle's contents to
   `Integrity.unitBooked(id, node, model, end, metalTemperature)`; the round-robin evaluates the record once its end is
   past the last evaluation, as a vessel's node. A fired boiler (`Heater.fired`: solid, fuel, electric) passes its heated wall's mid-wall metal temperature
   (`BoilerLaws.midWall` through the drum's scale); the inside rate is then the larger of the digest's and M8
   (`CorrosionLaw.overheating`) at that metal, named `OVERHEATING`. A desalter and a kettle's drum pass 0. The drum's scale
   is the boiler's own fact, not this chapter's deposit: see [steam-generation.md](steam-generation.md).

## Columns

A distillation column is no fluid device: its `ColumnUnit` carries its own wear as facts (`trayFouling` 0 to 1,
`wallLoss` mm, its one wall's, `material`, taken from its shape at Start by `ColumnStarts`), and `ColumnOperation` books
them in the cycle's own ledger update, beside the totals (numbers in `ColumnWear`).

1. `φ` = the inert solids the cycle moved to the bottoms over the feed mass it took plus those solids.
2. Fouling: `f` approaches `min(1, φ/0.02)` with `fouling.asymptoteProcessHours`; it never falls by itself. The cycle's
   `Rooms.trays` is `1 − 0.4 f`: `ColumnCycle.step` divides both flood fractions (the FLOODING share and HIGH LOAD) by it;
   1 leaves the cycle as before, bit for bit. `TRAYS_FOULED` (notice) from `f` ≥ 0.5.
3. Wall, one for the column, read at its spots (`ColumnParts.read` on the
   cycle's own feed and products after `TopSplit` and their tags, read as `Integrity` reads a stock's: the sulfur and acid
   tags per kg of each compound and the water's ions in mol; a liquid that is a water keeps its gases and amines, `WaterReader.part`,
   and a distillate that is one wets the condenser):
   `FEED` the feed the cycle took, at the table's feed temperature for its enthalpy and the feed device's pressure (as the
   page's feed row), flashed there once a cycle (`FluidThermodynamics.flashTP`, counter `columnFeedFlashes`): its liquid
   oil the oil and its free water the aqueous liquid wet the wall (all vapour: dry, no oil, rate 0), its tags the feed
   station's available tags times the share taken, each carrier's by its liquid share; a failed flash keeps the last feed
   spot (`columnFeedFlashFailures`), never a hold; a steam inlet is no spot; `BOTTOM` the bottoms product at the probes' bottom pressure (its water
   aqueous, the rest oil; an amine solvent is aqueous whole, `CorrosionStandard.solventPart`, unless its water and amine are a trace); `DRAW` j each side draw, alike; `TOP` the off gas, distillate and sour water with the reflux
   (the probes' kg per mol of feed over the distillate oil's molar mass) at the probes' top temperature and pressure, wet
   below 15 K over the water dew point of that vapour (`V3WaterProperties.saturationTemperatureKelvin` at `y_w P`), then a
   tenth of its water liquid and holding all the acid; `CONDENSER` the same three at the sour water's temperature and
   pressure, all the sour water aqueous. On water trays `TOP` is the top tray's water under its vapour, and a condensate that goes back is read at `CONDENSER`
   as the distillate the column does not have: no product holds either, so `ColumnPartsInput.overhead` has them from the off gas, the products and the probes' reflux
   (`WaterReader.under`: the water that stands under a vapour). Without probes no `TOP`. `ColumnParts.rating` rates each spot by
   `CorrosionLaw.inside` on the column's material (where corrosion is on), the solids part (`min(5, 0.5 φ/0.01)` × the
   erosion factor, where erosion is on) added to the bottom spot alone, and takes the largest, the first in the order on a
   tie: `Run.wallRate`, with its mechanism (`EROSION` where the solids' share is the larger), wet flag and pH. A cycle that
   took no feed keeps the last rating (memory only; after a load none until feed comes). Booked as `rate × dt / year` on
   `wallLoss` for each cycle that ran. Stages by `WallState`, naming no spot: `THIN_WALL`, `WEEPING` (notices); through,
   `LEAKING` (TRIP, "the wall is through", derived from the saved loss at every cycle while corrosion or erosion is on):
   the inlets close and no solve is asked.
4. Repair (the constructor) is queued on `ColumnOperation` (`queueRepair`, `apply` at the tick drain): `NOT_IDLE`
   while the unit runs, else the wall loss 0 (`REPAIRED`), or `NOTHING_TO_REPAIR`. A repair leaves the trays' fouling;
   no key clears it (the Clean trays key is removed, owner 2026-11-29). A stopped unit keeps its record, so
   the facts survive a Stop. The view (`OperationView.Wear`) carries the wall left, the rate, the material and the
   attack (mechanism, wet, pH; none while stopped), no spot named; `OperationColumn.wear` draws it as a table on the
   glass.

Tests: `ColumnWearTest` (the numbers), `ColumnPartsTest` (the spots' table on the four materials, the dew point's two
sides, no probes no top, the bottom as the static digest, the feed dry above saturation and wet below, the rating's
largest spot and tie order, erosion only where the bottom governs), `ColumnTagsTest` (the one wall's loss per cycle at the
worst spot's rate, the conditions with no spot named, LEAKING, the repair, the facts, ammonia hands the wall to the feed
or the bottom), `ColumnCycleTest` (capacity 1 exact, 0.8 floods at 80 %), `ColumnRunTest`
(solids foul and limit the feed; corrosion alone without solids; LEAKING, repair refused running, accepted
stopped and leaving the trays' fouling, the column runs again), `FluidFactsCompatTest` (the facts, older images, an unknown material refused),
`OperationColumnTest`, `ConstructorColumnTest`. Not built: a leaking column's release to the air; blasts on columns.

## Formats

- Fluid facts (`FluidFacts.SCHEMA`): `FluidDeviceSpec.metallurgy` (by name) and the `IntegritySection`, per entry its wall
  loss, fouling, `wrecked`, salt load and coke load (absent 0); a column unit's tray fouling, wall loss and material
  (`ColumnFacts`). See [runtime-saves.md](runtime-saves.md) and [FORMATS.md](../FORMATS.md). Rates, mechanisms, asymptotes and the cursor
  are state and are not saved; so is the level a side's graph carries (the level is read from the facts).
- Fluid checkpoint state format 52: an air cooler's law (tag 3) carries its process films; a heat side's films (tag 1) and
  the cooler's process films are followed by the deposit they hold, and each of the two laws ends with the unit's UA as
  last planned (a flag, the UA, the clean UA). A narrowed passage is the pipe's own geometry.
- Config: `corrosion.enabled`, `corrosion.yearProcessHours` (500), `corrosion.external`, `erosion.enabled`,
  `fouling.enabled`, `fouling.asymptoteProcessHours` (500). The two defaults live once, in
  `WallState.DEFAULT_YEAR_PROCESS_HOURS` and `FoulingLaw.DEFAULT_TIME_PROCESS_HOURS`. A switch off stops its part of the rate at once and nothing
  fails while corrosion and erosion are both off.

## Laws and constants

- Rates in mm/y; one corrosion year is `corrosion.yearProcessHours` (500 process hours by default). Every rate is finite, 0 for NaN
  or negative inputs, at most `CorrosionLaw.MAX_RATE` (1e4 mm/y).
- M1 sulfidation `1.3 exp(−8698 (1/T − 1/643)) (S_e/0.6)^0.4` from 503 K; M2 naphthenic acid; M3 to M7 the wet
  mechanisms, each a partial-pressure term times a temperature term. Material factors multiply M1 to M7 and M9;
  `p_H2` ≥ 7 bar lifts chrome steel's sulfidation factor from 0.06 to 0.6.
- M12 acid chloride, wet at `pH ≤ 5.5` with strong acid left after the caustic and every base:
  `min(25, 2.5 · 10^(−0.35 (pH − 2.25))) · 2^((min(T, 366) − 311)/55)`;
  the pH is the water chemistry's (`WaterReader`, [solutes-reactions.md](solutes-reactions.md)). M13 under the salt 2.5 where the load
  is above 0 and the colder end's vapour holds water. Both factors 1, 1, 0.3, 0.02.
- M8 `0.25 · 2^((T − limit)/25)`; M10 `0.5 · 2^((T − T_H)/25)` above `max(T_floor, T_7 − s log10(p/7))`; M11
  `50 p_O2 / p_limit` above `max(0.3, p_150 2^(−(T − 150 °C)/100))`.
- M14 loaded amine (`CorrosionLaw.loadedAmine`), wherever the aqueous liquid holds an amine: `CorrosionDigest.Solvent` has the amines' `primary` and `limit` (the records of type `attack`, the mean over the moles of a mixture), their strength `w` in wt% (free and bound, over amine and
  water), the loadings `a` of carbon dioxide and of hydrogen sulfide (bound and dissolved, mol per mol) and the salts `S`
  in wt% (the acid chloride's chlorine). Carbon dioxide service, a primary amine (MEA, `primary` 1):
  `0.225 (w/30)^2.33 (a/0.4) exp(−3190 (1/T − 1/333.15)) (1 + 0.95 S)`; a tertiary one (MDEA, 0) 0.14 flat times the same salts; between them the first to the power `primary` times the second to the
  rest (DEA 0.5, the geometric mean). With hydrogen sulfide of 1/20 of the carbon dioxide or more a film holds 0.04 up to a total loading of `limit` (0.35; MDEA 0.5), times
  `1 + 1.4 (S − 1.4)` above 1.4 wt% of salts; past the limit the film goes in line over 0.05 of loading, to the carbon dioxide form at the
  whole loading, and from 1/40 to 1/20 of hydrogen sulfide it comes on in line. Carbon and chrome
  steel take it whole, stainless steel and nickel alloy at most 0.005. The hotter end or the colder one, the larger. The
  amine holds acid mole for mole: `unheld = max(0, 1 − amine/(strong acid left by the bases + CO2 + H2S))`. M14 acts by `1 − unheld`
  and the gases' own M3 and M4 by `unheld`; M12 acts whole at its pH, which counts the amine; M14 and the largest of the three add up to one wall rate, named after the
  larger. Without amine the water's mechanisms act whole.
- Erosion `(φ/0.01) (v/10)^2.6` mm/y; a trim `(φ/0.01) (v/30)^2.6` health per corrosion year, `v = sqrt(2Δp/ρ)`; a pump
  `clamp((φ − 0.001)/0.05, 0, 1)`.
- A trim's cavitation (Tullis, NUREG/CR-6031): `((V − V_id)/6.30 m/s)^5` per corrosion year for `1.3 ≤ σ < σ_id`, V the
  water speed of the drop `sqrt(2Δp/1000)`, `σ_id = 1 + 0.8 (min(P1 − Pv, 20.7 bar)/5.97 bar)^0.11`; from σ 1 to 1.3 the
  value at 1.3 times `(σ − 1)/0.3`. Its flashing `α w_l (v_m/30)^2.6`. The trim books the three summed.
- Fouling cap 0.002 m²K/W, step 5e-5, `FOULED` from 0.0005, deposit conductivity 1 W/mK; the end value `Rf∞` is half the
  TEMA anchor (`PLACEHOLDER_SHARE`): water 0.000175 (0.00035 above 50 °C) times its hardness over the intake's 110 mg/kg
  (`INTAKE_HARDNESS`; read per kg of free water at the side's colder end), oil 0, plus half of `min(0.0005, 0.02 φ)`
  for solids. The 50 °C key is the side's hottest solved wall cell where its law is a `HeatSide` with a partner, else the
  hotter end's temperature. A side whose water arrives liquid at its colder end and leaves as vapour at its hotter end
  (the flow from the wet end) ends at `0.002 min(1, hardness/110 mg/kg)`. An oil's coke is the threshold law's: `F = a Re^-0.66 Pr^-0.33 exp(−4811/T)`, `R = c τ_w`, a 0.001763,
  c 4.875e-12 per Pa (the medium crude at 623.15 K and 1 m/s: Re 56 442, Pr 8.18, τ_w 1.65 Pa, FOULED in 500 h), from
  473.15 K. On a heat side its converted mass splits: the part `max(0, F − R)/F` goes to the wall (a `DEPOSIT` boundary of
  the tag ledger, 1200 kg/m³ at 1 W/mK), the rest leaves as `coke_fines`. The sizer designs a coking oil side on `FOULED`
  plus its particulate part (`SheetMetallurgy.designFouling`).

## Tests and gates

`src/test/java/com/wormzjl/icheme/science/integrity/` (`MetallurgyTest`, `CorrosionLawTest`, `ErosionLawTest`,
`FoulingAndWallTest`, `CorrosionStandardTest`) hold every anchor of plan sections 3.1, 5, 6.2 and 8 (to 1 %, or the
formula's own value where the plan rounds further), the factor table, monotony and the NaN guards.
`MaterialCorrosionTest` holds the twelve records, the assays, refusals and the no-identity check; `WearTest` the
`SOLIDS` row; `LayeringTest` keeps `science/integrity` below the machine, network, column, plant, sheet and equipment
packages. `runtime/fluid/IntegrityTest` holds the runtime (rates at the time factor, the 256 bound and the round-robin,
failures once by kind, wrecked, idle-and-empty, corrosive air, the switches); `MachineHealthTest` the trims (particles, cavitation, flashing); `ValveCavitationTest` a valve's σ and outlet flash;
`HeatSideTopologyTest` the closed passage; `IntegrityGameTests` a corroded drum repaired once drained and a failed trim
standing open, and the constructor's repair path mending a weeping drum (the cell's flag set, then cleared); `PollutionBreachGameTests` a
wrecked drum; `PumpHealthGameTests` the kit refused on a casing. `IntegrityTest` also holds the weep calls; `EquipmentRepairTest`
the answers' lines and the words; `EquipmentNetworkCodecTest` the four payloads; `DeviceMetersTest` the wall and trim readings
and their JSON; `DeviceColumnTest` and `ConstructorColumnTest` the groups and the Repair key at every width.
`FoulingEffectTest` the films, the passage and each law against plan section 3.2's table; `HeatSideTopologyTest` the fouled
compile and the levels from the facts; `IntegrityTest` one restate per step after the facts, none on a restore, the switch;
`SheetSizingTest` a dirty service's design deposit and a water side on the stream's own hardness; `IntegrityTest` the
hardness of the colder end, a junction's hardness on its state's basis, a side that boils dry, the hottest solved wall
picking the water row and a boiler's metal temperature reaching `OVERHEATING`; `FoulingEffectTest` hardness scaling the
plan's water rows; `CorrosionStandardTest` the hardness buffering the pH, the strong-acid gate and a gas counted with its ions; `IntegrityGameTests` a fouled air cooler moving less heat until its deposit is set back;
`FoulingStepCarryTest` a deposit step that keeps its line (the junction states and the committed interval carried, no cold restart).
`SurfaceCokingTest` the threshold law's benchmark, its calibration and factor; `HeatSideCokingTest` a hot crude side's
deposit and its mass in the ledger, a fast side's fines, a distillate or cool side, the deposit never shrinking, the switch.

## Traps

- A line has no wall record: only constructed equipment and columns wear, so a pipe with rich solvent never thins.
- `CorrosionStandard` finds the amines and their bound compounds by formula, not by name.
- Build a `CorrosionStandard` per compound list: an island's view has other indices than the world's.
- The water is the last conserved entry and has no dataset record; its arrays read 0.
- A compound with sulfur in its formula (H2S, mercaptans, COS) takes the formula's sulfur, never a sub-record.
- The digest's `wet` and `oil` are flags: a side with both reads the oil's row (base 0).
- The cuts' `corrosion.fouling` number is read into `CorrosionStandard`; no law uses it (an oil side's coke is the threshold law).
- `Metallurgy` and `WallState.Stage` are saved by name later: append, never rename.
- The crude cuts' `corrosion` sulfur and acid number are smooth forms of the cut's mid boiling point, scaled to the
  medium crude (`corrosion-form-r3`, `tools/fouling-corrosion/cut-forms.mjs`): the static values a stock without contents
  reads (its default profile). A stock with contents reads its tags; each assay meets its own sulfur and acid number by a
  factor on these values.
- Facts are keyed by device identity. A layout refresh keeps the identity (`world.edit`), so the walls follow; a respec
  that rebuilds a `FluidDeviceSpec` from its fields must carry `metallurgy` as it carries `breached`.
- An island keeps the controls its last slice solved with: a failed trim's island holds the unconfigured valve until the
  `TRIM` plan carrying the registered control restores it.
- A heat side is a connection, not a node: its idle test reads its passage (`sideIdentity`), not a node's pipes.
- A failure is applied once per record (`failed`), whatever the timing of its queued edit; a wall set below through and
  through again fails again.
- `Integrity.idle` and `MachineHealth.idle` read the island's stored last result; nothing solves.
- The Repair packet handler only queues; send the answer from the reply and check the player's connection there (the player may
  have left before the engine's drain).
- The weep flag is never saved: a loaded cell learns it at the next cadence, because `Integrity.weeps` tells the host every
  weeping wall each time and the cell sends only a change.
- `FluidView.Integrity` shadows the runtime `Integrity` class inside `FluidView`; name the runtime class in full there.
- A restored island runs on its checkpoint's graph, not on the load's compile: every fouled law must round-trip through
  the checkpoint (`FluidCheckpointCodec`), as the air cooler's process films do (state format 52).
- `Placement.edit` returns null for an unchanged registration: a recompile for a compile-only input goes through
  `FluidWorldAuthority.restate`, the flowmeter's way.

**Snapshot:** `209ee086c`, 2026-12-25 (batch 2026-12-25-amine-absorption).
