# Air pollution

Up: [code guide](README.md)

## Read this when

- A release (vent, spill, chimney, flare, burst pipe, breached vessel) does not reach the air, or reaches the wrong cube.
- A cube's index, its spread, its decay or the ledger looks wrong; `/icheme pollution` answers oddly.
- A player or mob gets no effect or the wrong one; a cloud does not ignite, a blast is too strong, a chain does not follow.
- The handheld meter or the fixed monitor reads wrong; a breached vessel will not repair.
- A respirator protects wrongly or its filter lasts too long or too short.
- The FTB Chunks map shows no pollution squares, or the wrong ones.
- The ground of a chunk column looks wrong, a crop will not grow, or a swimmer is harmed.
- A log line starts with `pollution status=` or `pollution_store status=`.

## In one paragraph

Each 16 m cube holds four amounts for toxic, combustible, corrosive and particulate pollution. For gases the amount is the sum of released moles divided by each compound's reference. Toxic and corrosive references describe acute health effects. Combustible references use the lower flammability limit and particulate uses 1.75 g/m³. The cube's **index** divides its amount by the air it holds, so index 1 means the reference is reached. Every 100 ticks a worker takes queued releases and steps the field through exchange, upward drift, settling, decay and truncation. The server installs the result. Effects, ignition, the meter and the monitor read the installed field. Guarded entry points keep pollution failures from refusing a world or stopping the server. A part that fails three passes in a row disables itself for the session.

The first combustible warning is at index 0.1, or 10% of the lower flammability limit. The material catalog uses a health-based IDLH, an AEGL-3 or another sourced acute health reference for toxicity. Fire-capped IDLH values describe the combustible warning. Ground deposits use the same health weights as the air and retain their separate compound inventory.

## Class map

Paths are relative to `src/main/java/com/wormzjl/icheme/`.

| Class | Role |
|---|---|
| **Standard and field (`science/pollution/`, pure)** | |
| `Channel` | `TOXIC`, `COMBUSTIBLE`, `CORROSIVE`, `PARTICULATE`; saved by name. |
| `HazardStandard` | Moles on the world's compound list to amounts: `toxic`, `corrosive`, `combustible` (Le Chatelier: Σ n/LFL), `particulate(kg)`; `volatileShare`, `volatileMoles` for a spilled liquid. Built from `MaterialCatalog.Hazard` and `flammability` ([materials.md](materials.md)). |
| `CubeKey` | A cube as a long, packed as `SectionPos.asLong`; `offset`, `inside(key, minY, maxY)`. |
| `PollutionField` | Immutable sorted keys and amounts. `step` (one pass), `burn`, `capped` (drops cubes outside the height, booked dissipated), `index`. `CUBE_AIR_MOLES` ≈ 167 400. |
| `PollutionSettings` | Exchange 0.12 per face and 20 s, half-lives 300 s open and 3600 s enclosed, rain factor 4, settling 0.05, cutoff 1e-3, at most 8192 cubes. |
| `Environment`, `Cell` (the map-backed `MapEnvironment` fixture lives in test sources) | A cube's air share, whether it is above the surface and whether its terrain is known. |
| `PollutionLedger` | Per channel: `RELEASED`, `DECAYED`, `DISSIPATED`, `BURNT`, `GROUND`; `closure` = released − stored − the rest. |
| `ExplosionLaw` | `flammable` (index ≥ 1), `burntIndex` (at most 2), `energy`, `tntKilograms`, `power`, `strengthAt(power, distance)`, `reach`. |
| `Exposure` | Levels at 0.1, 0.3, 1 and 3; the effects and damage of each kind. |
| `Reading` | The meter's words and numbers. |
| `Respirator` | The respirator's law: breathed index = index / 50 while the filter has capacity; the filter load of a pass, Σ of the channels' indices at or above 0.1 × pass seconds, from 600 index-seconds; `protect` returns the cube's levels array itself when no working gear is worn. |
| `GroundField`, `GroundSettings`, `GroundLedger`, `GroundEnvironment` | The ground: one entry per chunk column, one amount and a compound inventory (name → moles); `step` (land, spread, decay, truncate, cap), `draw` (a water draw, G5 law); reference 100 × `CUBE_AIR_MOLES`; ledger `DEPOSITED` = stored + `DECAYED` + `DRAWN` + `CAPPED`, for the amount and per compound. |
| `GroundSpoil` | The block changes' law: limits 0.3 and 0.1, 0.2952 picks per pass and unit index (half a column in 10 min at index 1), at most 8, random rounding. |
| `GroundSnapshot`, `GroundEffects` | The published ground: column → one byte (the map's scale) and its soil water pH (`ph(column)`, NaN where the column holds no entry the pH reads), built on the worker; growth stops at index ≥ 0.3; the water acts on the toxic table at the ground index. |
| `SoilWater` | The solute tags that reach the ground and the soil water's pH: `tag(id)`, `entry` (`tag:<id>`), `isTag`, `index`, `ph`. See [The ground](#the-ground). |
| `MapColumns` | The map overlay's summary: per chunk column the largest index of each kind, one byte each (steps of 0.02, 255 = 5.1 or more); the 32-chunk radius, the cap of 4096 columns (nearest first), the square's colour and alpha. |
| **Runtime (`runtime/pollution/`)** | |
| `PollutionService` | One per server, server thread. `tick` (pass every 100 ticks, effects every 20, ignition every 10, blasts every tick), `release`, `burn`, `index`, `field`, `cell`. Damage reads `measuredIndex` from cubes with known air volumes. |
| `PollutionTerrain`, `CellCache`, `WaterCache` | Terrain snapshots from live sections or the existing saved chunk palettes and surface heightmaps through `SavedChunkData`. A missing heightmap can be derived from its saved block states. Reads never ticket or generate a chunk. |
| `PollutionEngine` | One dimension: installed field and ground, their ledgers, pending releases and deposits, the pass in flight (`begin`, `complete`, `failed`), `burn`. A pass's `Outcome` carries the air's result, the ground's and the ground's `GroundSnapshot`, which `complete` installs. |
| `PollutionStore` | `icheme_pollution` on the overworld, for every dimension. Never throws. |
| `PollutionCommands` | `/icheme pollution get|add|clear|ledger`. |
| `PollutionEffects` | Status effects, damage and corroded armour in up to 256 cubes per pass. `water` handles exposure while swimming in a polluted column. |
| `GroundGrowth` | Crop, tree and bonemeal events on polluted ground. |
| `GroundSoil`, `world/level/block/PollutedSoilBlock` | The picks on the world pass (kills, then spoils, along a 4-block walk; plain `setBlock`); the soil's recovery on its random tick. |
| `Ignition`, `Blasts` | Ignition sources in flammable cubes, combustion and the chain queue. Fully loaded footprints use the normal explosion. Partial footprints use the same vanilla block rays over live and saved terrain for registered standalone devices: `PlantExplosion` runs its own copy of Minecraft 1.21.1's ray march in `explode()`, never `Explosion.explode`, so a mod that rewrites that method (Moonrise, Lithium) neither changes it nor collides with it; there is no mixin. |
| `BurstPipes` | Marks standalone blast removals and aggregates their committed release sounds by cube and tick. |
| `Breaches` | The vanilla `Detonate` listener and pollution blasts share the structure damage law. Recorded builds supply shell geometry. Unrecorded registrations from older saves use saved shell cells in the blast footprint. |
| `PollutionMeters`, `MonitorSignals` | The handheld meter's server side (with the worn respirator's segment; under the ground line the column's soil water pH, one decimal, `pollution.icheme.meter.ground_ph`); the fixed monitor's lamp and alarm levels. |
| `RespiratorGear` | `worn(Player)`: the helmet slot's respirator, else a Curios slot's; `protect`: the levels a pass uses for effects and damage, and the filter load, booked by the cube the player stands in. |
| `PollutionMaps` | The map overlay's server side: subscriptions by player, one answer on request and one per pass, access by `pollution.mapOverlay`. |
| **Hooks elsewhere** | |
| `runtime/fluid/Releases` | On `ShaftTrains.booked`: turns what an island let out into releases. At a flare's tip the liquid's burnt share books its soot (`Flare.liquidSoot`) and the unburnt share falls at the foot by the spill law (all of it with the flame out); a liquid's mass from its formula (`formulaMass`). The listed solute tags join a spill-law deposit as `tag:<id>` entries. `burnt` books the SO2 of a fuel a unit burnt off every island (a shell boiler's fuel account, through `BoilerHeaters`; [steam-generation.md](steam-generation.md)). `ash` books a solid fire's fly ash (`AshPit.FLY_SHARE`, 10 % of an item's ash) as particulate at its stack's or flue's top (`EquipmentShellBlockEntity.fireTop`), a solid still's and a solid shell boiler's ([batch-still.md](batch-still.md)); like `burnt` it never throws. |
| `FluidWorldAuthority` | `releasePollution` (the sink), `flames` (the plant's own ignition sources), `releaseContents` (a burst device), `breach`, `repair`. |
| `ProcessSolveJobs.PollutionCommand` | The pass as the fourth job family ([runtime-engine.md](runtime-engine.md)). |
| `world/item/PollutionMeterItem`, `world/level/block/PollutionMonitorBlock` | The meter; the monitor, a data host `AT-nnnn` ([wired-control-power.md](wired-control-power.md)). |
| `world/item/RespiratorItem`, `RespiratorFilterItem`, `RespiratorFilterCodec` | The respirator (an `ArmorItem` of the material `icheme:respirator`: no armour, no durability) and its filter; the fitted filter's capacity is the item component `icheme:respirator_filter` (absent: no filter). |
| `compat/curios/CuriosGear`, `CuriosRespiratorClient` | The only classes that name Curios types: the Curios slot lookup and the worn model drawn from a Curios slot, reached only after `ModList.isLoaded("curios")`. |
| `client/RespiratorClient`, `RespiratorModel`, `RespiratorGeometry` | The worn model, one for both slots (the helmet slot through `getHumanoidArmorModel`); `RespiratorGeometry` and its texture are generated by `tools/respirator-sheets/model.mjs --write`, never edited by hand. |
| `network/PollutionMapNetwork` | `Request(watching)` and `Answer(dimension, denied, columns, values)`. |
| `client/pollution/PollutionMapClient`, `PollutionMapStore` | Finds the map integration once; asks while the map is open; holds the last answer. |
| `client/pollution/ftbchunks/FtbChunksOverlay`, `ColumnIcon` | The only classes that name FTB Chunks, FTB Library or Architectury types. |

## Main flow

1. **Release.** `Releases` reads an island's booked boundary transfers and its tag boundaries (a tag is a share of its carrier's mass: a booking only, no stream changes), maps its compound list onto the world's by name and calls `PollutionService.release(dimension, position, channel, amount)`. The release waits in the engine's pending list. A release outside the dimension's height is dropped.
2. **Pass.** Every 100 ticks `begin` hands the installed field, pending releases and terrain of the active cubes to a worker (`PollutionField.step`). The server thread reads at most 256 sections (the core first) and 256 ground columns, sharing each saved chunk read across both snapshots. The caches retain readings for 60 s and refresh when a source changes between live and saved. Positions over budget use their last reading. Terrain that has never been generated or cannot be read remains unavailable. Process time per pass is 5 s × `fluid.timeScale`.
3. **Step.** Releases are added. Each face exchanges `k × min(φa, φb) × (index difference)` with k = min(1/7, 0.12 × dt/20) and φ the air share. An open cube with known terrain drifts `r × min(φa, φb) / φa` of its amounts to the cube above if the destination terrain is available and permits flow. Here r = min(1/7, `riseShare` × dt/20), and `pollution.riseShare` defaults to 0.12. Drift above the world's height books `DISSIPATED`. Particulate settles 0.05 downward and to `GROUND` at a floor. Each amount decays by its half-life (rain ×4 for corrosive and particulate). An amount below the cutoff with no neighbour above it is dropped and booked `DISSIPATED`. Above 8192 cubes the smallest are dropped.
4. **Install.** `complete` replaces the field and the ledger. Burns made while the pass was in flight are applied again to its result.
5. **Read.** `PollutionEffects`, `Ignition`, `PollutionMeters`, the monitor's block entity and `ControlHosts.readMonitor` read `index` of the installed field. None of them steps it.

## Sources

| Source | Where | Released |
|---|---|---|
| Open vessel vent and spill | `Releases`, at the roof and the foot | The gas, and a particulate tag at the vent; a liquid's volatile share (its ion tags stay with its water) |
| Chimney | `Releases`, above the stack top | Gas and solids; a particulate tag (coke fines) by its mass |
| Flare | `Releases` | Burning: SO2 (formula sulfur and a tag that `burns_to` SO2) and soot (yield 0.01). Flame out: the gas; a tag, nothing |
| Flush, cooling tower air | `Releases` | As booked |
| Burner, a liquid-fired still's burners and engine fuel | `Releases` | The SO2 of the fuel's sulfur, formula and tag (1.998 kg per kg of the sulfur tag) |
| A fuel-fired shell boiler's stack | `Releases.burnt`, above the unit | The same SO2 of the fuel account it burnt at its cycle |
| Waste outfall | `Releases` (`outfall`), at its own cube | The spill law (`Releases.spill`, also used by an open spill and a destroyed device) on all it discharges (a gas at 25 °C whole): the vapour to the air; the rest (toxic, corrosive) and its solids (particulate) to the ground of its chunk column (`Sink.deposit`, `PollutionService.deposit`; the air ledger books it `RELEASED` and `GROUND` together), never the air field |
| A pipe, valve or one-block tank a blast destroys | `FluidDeviceBlock` / `PlantExplosion` → queued rupture → `PhysicalRegistry` at the removal fence | A vessel node's inventory; a line block's holdup, estimated from its last interval. One dense fluid splits by its liquid-like weight `w` instead of its slot (`DenseReadings.release`, `moved`: a line's side by the node it left), and the volatile share of its liquid-like part counts as the gas heard (`DenseReadings.heard`): dense carbon dioxide reads gas, a dense heavy cut liquid |
| A breached vessel | It stands open, so the first row applies | |

Not sources: the blanketing vent, a still pot and a still's outlet, a relief run, a device a player breaks, a plain fluid void (only a void whose spec is `ambient`, the waste outfall, books), clean water at an outfall (water has no reference; the hardness and dissolved salts it carries deposit as tags, below).

## The respirator

- Worn in the helmet slot, or Curios' `head` slot when Curios is installed (`data/icheme/curios/entities/respirator.json`, `data/curios/tags/item/head.json`), with a filter that has capacity: the effects and damage of every channel use the breathed index, the cube's over 50 (effects from index 5, MEDIUM 15, damage 50, EXTREME 150).
- `PollutionEffects.dimension` keeps each cube's indices beside its levels and calls `treat(entity, levels, RespiratorGear.protect(...), sources, pass)`. Armour corrosion still reads the cube's own corrosive level; ignition and blasts never look at the gear. Without working gear `protect` returns the same array, so the pass is the one before.
- Each pass takes Σ (index of each channel at or above 0.1) × 1 s from the filter. The pass is protected by the capacity before its own load. Only the cube that holds the player's block position books the load, so a player whose box touches two cubes pays once.
- Players only; creative and spectator players take neither protection nor load. A filter is fitted by using the respirator with a filter in the inventory (only when none works), or by using a filter while wearing one (a part-used filter is lost).

## The ground

- Deposits: the spill law only (`PollutionService.deposit`, queued like a release); the amount is the sum of its channels' amounts, which the air ledger books `RELEASED` and `GROUND` each. The air's settling does not reach the ground store (owner, 2026-11-18: off for now); the ground gives the air nothing.
- Each pass lands deposits, spreads to the four face columns (5e-4 per 20 s, ×4 in rain, ×4 across a water face, each face at most 0.2) and decays the column (half-life 4 h, ÷4 in rain). Spread and decay use columns with known terrain. Amounts and compounds move by the same donor share. The pass truncates below index 1e-4 (booked decayed) and caps at 16 384 columns (lowest peak first, booked capped).
- Water columns: a surface mostly water (9 of 16 samples), read at most 256 columns a pass and cached.
- `GroundSnapshot` is built on the worker with the pass and installed with the field; the map, the meter, `GroundGrowth`
  and `PollutionEffects.water` read only it.
- Solute tags (`SoilWater`): a tag the spill law lets out lies on the ground as an inventory entry `tag:<id>` in moles and
  adds its index to its column's amount on its channel. An open vessel's spill and a waste outfall deposit them whole; a
  flare's foot its water's liquid share at the tip (times the unburnt share while it burns); a vent, a chimney and a
  destroyed device deposit none. Coke fines at a spill or an outfall go with its solids, by mass. The listed tags:
  - `acid_chloride` and `caustic`, CORROSIVE: index 0.3 at the moles that take the natural column to pH 5.0 and 9.0
    (7216 and 353 mol at index 1, solved at class load by bisection on the law below);
  - `ammonium`, TOXIC: index 1 at 3.5 mg N/kg (256 mol), so 0.1 at the EPA chronic criterion of 0.35;
  - the ions of the other acids, by the water chemistry's records (`SoilWater.ion`), CORROSIVE: one that ionises alone (bisulfite) at the acid's reference; a weak one (bicarbonate,
    bisulfide) at no index of its own; a mercaptide not at all;
  - `hardness`, `dissolved_salts`, `salt`, `hydrolysable_chloride`, TOXIC, as total dissolved solids (the chlorine of the
    last two as sodium chloride): index 1 at 10 000 mg/kg (10 238 kg per column).
- The soil water: a column holds 1.024e6 kg of water (`GroundField.REFERENCE_WATER`) at 298.15 K, Kw 1e-14, with 110
  mg/kg of natural hardness (1125 mol). Its pH is `Speciation.acidSidePh`'s closed bicarbonate law on the column's ions, each by its charge and
  strength in the records (strong acids, weak acids, ammonium as a base, caustic), and the natural hardness plus `tag:hardness` ([solutes-reactions.md](solutes-reactions.md)):
  8.32 untouched. A weak acid's ion takes a cation and buffers as bicarbonate, so spent caustic reads 8.3, not 10. `SoilWater.ph` is NaN for a column with no such entry. The index stays the amount's.
- `GroundField.waterShares` (the intake's status line) leaves the `tag:` entries out.
- `clear` books the cleared ground as capped.
- Block changes (`pollution.groundBlocks`): each world pass a column at or above 0.3 gets random picks; a pick removes `icheme:pollution_kills` blocks with no drops and turns the first `icheme:pollution_spoils` block into polluted soil; polluted soil turns back to dirt on a random tick below 0.1. Nothing is taken from the ground.
- The dirty water intake's draw law (`GroundField.draw`) is built; nothing calls it. A water intake's status names its column's compounds as x = moles / 5.68e7 (`FluidWorldAuthority.groundWater`), display only.

## Ignition, blasts and breaches

- A cube with known air volume ignites at a combustible index ≥ 1. A tagged live block (while lit if it has a `lit` state), a burning or tagged entity, or a detonation can trigger ignition. The plant's cached flames (`FluidWorldAuthority.flames`, a flare, a fired heater or still, an engine or gas turbine) can ignite clouds in unloaded chunks.
- The blast burns up to index 2. Energy: 44 kJ per mole of mixture, yield 3 %, TNT 4.6 MJ/kg; power = 4 × (m/50 kg)^(1/3), capped by `pollution.explosionPowerCap`. Below power 0.5 the pocket burns without a blast.
- Each flammable face neighbour with known terrain follows 3 ticks later, with at most 4 blasts per tick and dimension. Vanilla explosions use a live footprint for terrain, fire and entity damage. The combustion ledger, chain and registry-based equipment damage also run when the blast reaches unloaded chunks.
- One-block fluid devices use the vanilla resistance rays (ordinary resistance 3.5), including across a loaded boundary. Protection listeners can cancel the blast or remove targets. An unavailable palette blocks the ray. Vanilla terrain destruction, ordinary block loot, fire and entity damage still require live blocks as applicable.
- A destroyed tank releases the stock removed at the topology commit. A moving pipe uses its segment volume and the last aligned interval's phase transfer. Each removal edit carries the rupture intent. Schema 33 records the retired identities at each position so later chunk promotion or reload can clear the old cell without a second spill. A new device at the same coordinates keeps its own identity.
- Constructed equipment loses no block. A blast of strength ≥ 2 at one of its cells (`strengthAt`) sets `FluidDeviceSpec.breached` on its closed vessels: the graph sees them open (`vented()`), through the registry's respecify edit, so they keep their contents and then vent and spill by the open-vessel law. A machine with a health record fails; heat sides close and release their holdup once. Every device of the structure is wrecked (`Integrity.wreck`): the Equipment Constructor refuses to repair it, it is deconstructed and rebuilt ([integrity.md](integrity.md)). Not breached: still pots, kettle shells, members of a running column.

## The map overlay (FTB Chunks, optional)

- FTB Chunks, FTB Library and Architectury are compile-only dependencies. `PollutionMapClient` reaches `FtbChunksOverlay.install()` only when the mod `ftbchunks` is loaded, inside a `LinkageError | RuntimeException` guard. A failure in any FTB call turns the overlay off for the session with one warning (`pollution status=MAP_OVERLAY_OFF`).
- The client sends `Request(true)` when FTB's large map opens and `Request(false)` when it closes. The server answers at once (at most once a second per player) and then every 100 ticks while the subscription lasts. A subscription ends at close, logout, a dimension change or server stop. With no subscriber the server does one map check per tick.
- An answer is a read of the installed field and the cached cells. It holds the columns within 32 chunks of the player whose largest index is at least 0.1, at most 4096, 12 bytes each.
- `pollution.mapOverlay`: `METER` (default; the player carries a pollution meter anywhere in the inventory), `ALL`, `OFF`. A player without access gets a refused answer and the client shows nothing.
- FTB gathers the large map's icons when its panel builds (at opening, at a dimension switch, on `LargeMapScreen.refreshIconsIfOpen`), not each frame. Each column is one `ColumnIcon` that reads its colour from the store when it draws; a changed set of columns asks FTB for a refresh. The square is one chunk, drawn below FTB's own icons, coloured by the worst kind, with a tooltip of the four values.
- There is no minimap line: the store is empty while the large map is closed.
- Layers (`MapLayer`): a key (`key.icheme.pollution_layer`, unbound) cycles Air, Ground, Both (the air's worst channel or the ground, whichever index is higher; the ground in brown); kept in `icheme-client.toml` (`gui.pollution_map_layer`). The tooltip names the layer shown and always lists the four air lines and one ground line. Without FTB Chunks the meter and `/icheme pollution ledger` are the only views of the ground.

## Formats

- `PollutionStore#SCHEMA` 2 (2 adds the ground: `ground_columns`, `ground_amounts` (one per column), `ground_ledger`, `ground_ledger_compounds`, `ground_compounds`, `ground_pending`, absent for a dimension with no ground; damaged ground arrays drop that dimension's ground alone; unknown compound names are kept). The store is state the engine cannot compute again, so it is saved, but under its own rule: a store of another schema (1, below the baseline, or a newer one) is set aside as a damaged store is, copied aside (`icheme_pollution.damaged-<n>.dat`) or, when that fails, erased, and the dimension starts clean. A damaged cube is dropped alone. Corpus: `src/test/resources/compat/pollution/`.
- `FluidDeviceSpec.breached` is a fluid fact (schema 26, [runtime-saves.md](runtime-saves.md)); `wrecked` is one of the integrity facts (schema 29).
- The monitor adds no control fact: its socket is an ordinary sensor port; `Sensor.Kind.ANALYSER` and `Sensor.Unit.INDEX` are appended and saved by name.
- The map answer's ground bytes are display only: no protocol number.
- The map payloads ride `NetworkProtocol#VERSION`; they add no saved format.
- Rows: [FORMATS.md](../FORMATS.md).

## Config (`pollution`)

`enabled`, `halfLifeOpenMinutes`, `halfLifeEnclosedMinutes`, `cutoff`, `maxActiveCubes`, `effects`, `explosions`, `blockDamage`, `explosionPowerCap`, `equipmentBreach`, `mapOverlay`, `groundGrowth`, `groundWater`, `groundBlocks`.

## Tests and gates

| What | Test |
|---|---|
| The standard, the hazard records | `HazardStandardTest`, `MaterialHazardTest` |
| The step, the ledger's closure, the height cap | `PollutionFieldTest`, `CubeKeyTest` |
| Blast numbers, strength at a cell | `ExplosionLawTest`, `BlastsTest` |
| Engine passes, a burn during a pass | `PollutionEngineTest` |
| The store, damaged images | `PollutionStoreTest`, `PollutionStoreCorpusTest` |
| Releases from the network | `ReleasesTest`, `OutfallReleasesTest` |
| Breach and repair, schema 26 | `VesselBreachTest`, `FluidFactsCompatTest`, `MachineHealthTest` |
| Levels, readings, monitor signals, data files | `ExposureTest`, `ReadingTest`, `MonitorSignalsTest`, `PollutionDataTest` |
| The respirator's law, its data, its component | `RespiratorTest`, `RespiratorDataTest`, `RespiratorFilterCodecTest` |
| The monitor on a bus | `ControlSystemTest` |
| The soil water and its tags, the snapshot's pH, the tag deposits, a boiler's burnt fuel, a solid fire's fly ash | `SoilWaterTest`, `GroundSnapshotTest`, `ReleasesTest`, `OutfallReleasesTest`, `FlareRuntimeTest` |
| The ground: step, closure, draw; its store; layers; effects; spoiling; the layer key | `GroundFieldTest`, `GroundStoreTest`, `MapLayersTest`, `GroundEffectsTest`, `GroundSpoilTest`, `MapLayerTest` |
| The map summary, its payloads, access | `MapColumnsTest`, `PollutionMapNetworkCodecTest`, `PollutionMapsTest` |
| In a server | `Pollution*GameTests` in `src/fluidGameTest` (batches `pollution…`) |

## Traps

- One cube filled alone loses about 84 % in one pass: 0.12 to each face and 0.12 more upward. A test that needs an index after a pass fills the cube and its neighbours.
- `PollutionService.tick` returns early when pollution is off; the meters and the monitor's ticker run outside it so they can show "off".
- A burn must go through `PollutionEngine.burn`, never straight to the field: a pass in flight would overwrite it.
- Equipment cells have a resistance of 3.6e6. The plant damage collector checks the shell against the blast falloff and keeps the strongest hit per structure per tick. For an older build without a structure record, it looks for saved shell cells in reach and checks each affected device against its own shell tag and registration identity.
- A layout refresh that rebuilds a spec must carry `breached` (`StructureRegistration`), or a reload repairs the vessel.
- Pollution code never loads a chunk and never throws to its caller. A new entry point gets its own guard and log line.
- `Math.log10` and its like are banned here as everywhere (`DeterministicMathSourceTest`).
- No class outside `client/pollution/ftbchunks/` may name an FTB or Architectury type: the mod must load without FTB Chunks. No test or GameTest loads those two classes; only a dev client with FTB Chunks proves the overlay's look.
- No class outside `compat/curios/` may name a Curios type (`RespiratorDataTest`). Curios is compile-only; no test loads it, and only a dev client with Curios proves the Curios slot and its look.
- `LargeMapScreen` and `refreshIconsIfOpen` are FTB internals, not its API. A new FTB version that moves them turns the overlay off, not the game.

**Snapshot:** `9a9fd2ca2`, 2026-12-10.
