# Steam generation: water tags, boiler units, steam services, tower makeup and blowdown

Up: [code guide](README.md). Beside it: [runtime-units.md](runtime-units.md) (the other cut unit, the desalter), [cooling-towers.md](cooling-towers.md) (the tower's fill and air), [solutes-reactions.md](solutes-reactions.md) (the water tags), [integrity.md](integrity.md) (fouling by hardness, the drum's wall), [column-run.md](column-run.md) (the column's side of a pumparound kettle), [heat-units.md](heat-units.md) (the kettle's tube side), [process-control.md](process-control.md) (the handles and channels), [simulator-units.md](simulator-units.md) and [simulator-sizing.md](simulator-sizing.md) (the sheet's drum and its rows), [equipment-designs.md](equipment-designs.md) (the shell boiler's design), [tutorial.md](tutorial.md) (the Steam chapter).

## Read this when

- A boiler's drum pressure, level, steam, feed, blowdown or firing is wrong, or it raises `LEVEL_LOW`, `BOIL_DRY`, `DRUM_PRESSURE_HIGH`, `HIGH_TDS`, `BLOWDOWN_HELD`, `NO_FUEL`, `LOW_FUEL`, `ASH_FULL`, `NO_POWER` or `NOT_COMBUSTIBLE`, or its safety valve lifts, or says `SET PRESSURE REFUSED`, `OTHER COMPOUNDS` or `NO STEAM TABLE`.
- A kettle in steam service moves no heat, or a column's pumparound kettle reads `PUMPAROUND_SHORT`.
- A shell boiler burns too much or too little fuel, items or power, or its feeder, item ports or ash go wrong ([batch-still.md](batch-still.md) for the slots the still shares, [client-screens.md](client-screens.md) for the feeder screen).
- A drum or a heat side scales too fast or not at all; the dissolved solids or hardness read wrong.
- A cooling tower's basin does not hold its level or its dissolved solids, or its makeup or blowdown line does not flow.
- You add a unit cut off the islands (the boiler and the tower follow the desalter's pattern).

## What it does

Minecraft water carries hardness and dissolved salts: the `minecraft:water` conversion rule and the water intake state 110 mg/kg of each (tags `hardness`, as CaCO3, and `dissolved_salts`, as NaCl, on the water; [solutes-reactions.md](solutes-reactions.md)). Hardness scales heated walls: an island's heat side by its fouling law scaled by the water's hardness ([integrity.md](integrity.md)), a boiler's drum by a scale mass.

A **boiler unit** is a drum cut off every island, as the desalter is. Its drum is no node; its contents are facts (water, energy, inert solids, tags). Its volume is the room its internals leave (`VesselGeometry` internals: a shell boiler's furnace and tubes, `EquipmentShape.shellBoilerDrum`; a steam kettle's bundle, `HeatSides.kettleDrum`). Each of its four valved nozzles, and a fitted safety valve's outlet, ends its line at a fixed boundary node with an account behind it. Every 100 ticks of committed time a cycle runs on the server thread, arithmetic only, on a steam table built once per model on a worker: it takes the feed, adds the heat, closes the drum on the table, releases steam, lays scale, blows down, and plans the next feed and firing. Three heat sources feed a drum:

- a **shell boiler** (kind `SHELL_BOILER`) fired by a solid grate, a fuel burner or electric elements;
- a **kettle in steam service** (shape field `Service.STEAM_GENERATOR`): its tubes' process stream gives its heat through the pair's heat in transit;
- a **pumparound kettle**: a kettle in steam service whose shell a running column holds as a pumparound's cooler; the column owes it the pumparound's duty.

A **tower unit** gives each cooling tower a makeup and a blowdown: four hidden ports and four accounts, a cycle on the same grid, the level law on the makeup and the salts law on the blowdown.

## Class map

Under `src/main/java/com/wormzjl/icheme/`. Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`runtime/fluid/BoilerCut`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerCut.java) | The line side on the `Ports` hook: `Nozzle` (FEEDWATER BULK 0, STEAM VAPOR 0, BLOWDOWN LIQUID 0, FUEL BULK 1, and RELIEF: VAPOR, no declared nozzle, `declared()` false, the safety outlet's node), `boundaries` (the port nodes), inlet plans, outlet generators (`outletRate`), the accounts' logs, `credit`, `cycled`, the sets in force (`drumSet`, `tdsSet`, `held`, `Plans`), `storedSet`, `pressureRefusal`, `heatRead`, `ready`, `inputThrough` (every port island's slices end at its unit's cycle ticks), `replayThrough` (a certified port island replays to its boiler's next cycle, D17 of batch 2026-12-10-test-world-utilities) and `reweigh` (after a cycle); `SCALE_TAG` | 530 |
| [`runtime/fluid/BoilerOperation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerOperation.java) | The units' cycles every `CYCLE_TICKS` (100): the eight steps below, `Heat` (a heat source: `give`, `fuel`, `lacked`, `through`, `buffer`), `FREE`, `Tables` (`INLINE` or a worker), `Reading` (with `relief` kg/s and `fuelBuffer`), `source`, `standing`, `fuelFlow`, `cycleDue` (the next cycle's tick for the replay bound, read without restoring the run); notices `OTHER COMPOUNDS`, `SET PRESSURE REFUSED`, `NO STEAM TABLE` | 523 |
| [`runtime/fluid/BoilerUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerUnit.java) | A unit's facts by the drum's identity: five accounts (the fifth, RELIEF, the safety valve's discharge), the drum's contents, `scaleKg`, `heatLeft`, `slots` (`ItemSlots`: three fuel slots, two ash slots, the pit's ash under one item); `State` (the cycle's samples and logs, saved as state) | 65 |
| [`runtime/fluid/BoilerFacts`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerFacts.java) | The units' facts section, inside facts schema 37 | 53 |
| [`runtime/fluid/UnitPorts`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/UnitPorts.java) | The port node identities of every cut unit (desalter, boiler): four slots a unit, a relief range apart (`reliefPort`, `reliefOwner`; `reliefNear`, the unit's side of its safety outlet, no node) | 41 |
| [`runtime/fluid/BoilerHeaters`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerHeaters.java) | The installed `Heat` of fired and electric drums: hands each ask to its heater (`items` with the ash refusal, `buffer`); the flue read | 83 |
| [`runtime/fluid/SolidBoilerHeat`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/SolidBoilerHeat.java), [`FuelBoilerHeat`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/FuelBoilerHeat.java), [`ElectricBoilerHeat`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ElectricBoilerHeat.java) | The grate (items from the slots through `heatLeft`; ASH_FULL where the pit refuses the next take, `StillFuelInventory.blocked`), the burner (what the firing asks burnt from the FUEL account, the rest its one-minute buffer, booked destroyed, its SO2 to `Releases.burnt`), the elements (`ElectricStores.Kind.BOILER`) | 43, 118, 36 |
| [`runtime/fluid/ItemSlots`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ItemSlots.java), [`AshPit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/AshPit.java), [`StillFuelInventory`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/StillFuelInventory.java) | A solid fire's slots (`FUEL` 3, `ASH` 2, the pit's ash under one item, kg), one item's ash split (`FLY_SHARE` 0.1, `ITEM_KG` 80), the engine inventory the still and the boiler share ([batch-still.md](batch-still.md)) | 56, 39, 323 |
| [`runtime/fluid/Heaters`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/Heaters.java) | What the still and the shell boiler share: the solid refill, the electric power check, a fuel's heat before its first burn | 36 |
| [`runtime/fluid/KettleHeat`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/KettleHeat.java) | A kettle in steam service: its facts (`boiler`, `DEFAULT_DELIVERY` 10 bar, `DEFAULT_SET` 10.2 bar), the bath its tubes read, the transit it takes, the waits both ways; `RESTATE_TEMPERATURE` 0.1 K, `RESTATE_FILM` 0.01 | 201 |
| [`runtime/fluid/PumparoundKettleHeat`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/PumparoundKettleHeat.java) | A drum a column's pumparound heats: takes `min(wanted, ColumnOperation.kettleTakes(owed, T_sat))`, books it with `taken`, waits on `cycledThrough` | 43 |
| [`runtime/fluid/ShellBoilers`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/ShellBoilers.java) | A shell boiler's boiler facts at registration and refresh | 36 |
| [`runtime/fluid/BoilerView`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/BoilerView.java) | The page (`FluidView.Boiler`): facts, the last reading, the contents split by the closure, a fitted safety valve's flow (`relieving`); cached data only | 94 |
| [`science/fluid/network/BoilerLaws`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/BoilerLaws.java) | Capacity, release, the safety valve's lift (`relief`), firing, the feed (no bound of its own), the blowdown's bound, the level, low-low and level-low volumes (`level`, `lowLow`, `levelLow`), scale, resistance, mid-wall temperature, and the constants below | 179 |
| [`science/fluid/network/BoilerTable`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/BoilerTable.java) | Pure water's saturation table on the network model (1 K rows up to `TOP_PRESSURE` 133 bar): `closure`, `releaseTo`, `marginalEnergy`, `energyAt`, `liquidEnthalpy`, `vapourEnthalpy`, `liquidState` | 184 |
| [`runtime/fluid/TowerCut`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/TowerCut.java) | A tower's makeup and blowdown on the `Ports` hook: the cycle, the four ports' plans, `replayThrough`, `crossed`, `overdrawn`, `tdsSet`, `held`, `Plans`, `rates`, `alarms`, `sample`; `VOID_PRESSURE` 0.8 bar, `GENERATOR_PRESSURE` 5 bar, `HELD_CYCLES` 2 | 374 |
| [`runtime/fluid/TowerControls`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/TowerControls.java) | The basin's two decisions on a sample, each paired with what moved since the last (`Booked`, with the makeup's water in transit; `Decision`) | 102 |
| [`runtime/fluid/TowerUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/TowerUnit.java), [`TowerFacts`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/TowerFacts.java) | A tower unit's facts by the basin's identity: `makeupIn`, `makeupGive`, `blowdownTake`, `blowdownOut`, accounts MAKEUP, GIVE, BLOWDOWN, OUT; `State` (with `giveBasis`, `outBasis`); the facts section after `BoilerFacts` | 58, 42 |
| [`science/fluid/network/TowerLaws`](../../../src/main/java/com/wormzjl/icheme/science/fluid/network/TowerLaws.java) | The basin's target, range, `tds`, the makeup (no bound of its own), the most blowdown, `steadyMakeup` (`LATENT`), `level`, `levelLow`, `high`, `steadyBlowdown` | 78 |
| `science/equipment/ShellBoilerDesign` | The kind's design ([equipment-designs.md](equipment-designs.md)): `RATED_FLUX` 26 kW/m², 130 kW per m³ of shell; one size, the diameter; the safety valve's place (`reliefFoot`; a steam kettle's `KettleDesign.reliefFoot`); the FUEL flange at the boiler's −x face at every size, layout revision 4 (D12 of batch 2026-12-10-test-world-utilities) | 486 |
| `science/equipment/BoilerElevation`, `client/gui/common/BoilerFigure`, `client/gui/screens/inventory/BoilerOverviewData` | A shell boiler's or a steam kettle's side elevation from its design (`ShellBoilerDesign.elevation`, `KettleDesign.elevation`; display data) and the Overview's figure on it ([client-screens.md](client-screens.md)) | 96, 850, 267 |
| `client/gui/common/BoilerColumn` | The boiler page's pane ([client-screens.md](client-screens.md)) | 203 |
| `science/flowsheet/unit/SteamDrum`, `ShellBoilerUnit`, `science/flowsheet/sizing/SteamGeneratorSizing` | The sheet's drum, tile and rows ([simulator-units.md](simulator-units.md), [simulator-sizing.md](simulator-sizing.md)) | 288, 67, 156 |

`FluidWorldAuthority` wires the units: `placeBoiler`, `placeTower`, the heat sources (`BoilerHeaters`, `KettleHeat`, the column source), the control plans (`BoilerCut.Plans`, `TowerCut.Plans`), the solid fires' fly ash (`Releases.ash` at the stack's top), the ash push each still cycle (`pushAsh`: ash items into the handler in front of the ash outlet) and the scheduler kind `BOILER_CYCLE` (`IslandScheduler`). `StructureRegistration` registers a shell boiler (`placeBoiler`), a kettle's shell with boiler facts, and a tower's basin with its four hidden ports. `WorldTopologyLedger` keeps `boilers()`, `towers()` and books a removed unit's holdings, the scale included, as destroyed.

## Main flow

**A boiler's cycle** (`BoilerOperation.cycle`), once its port islands and its heat source have booked through its tick and the table is in:

1. **Feed.** The FEEDWATER account goes whole into the drum. Every compound other than water, whatever its amount, passes on to the steam account with its tags at its share of the feed's enthalpy; above a trace, with the notice `OTHER COMPOUNDS`.
2. **Heat.** A fired or electric drum gets the firing planned at the last cycle, as its source gives it; a lack raises `NO_FUEL` or `NO_POWER`. A solid grate takes the first fuel slot that holds fuel; the item's ash splits in `AshPit` (fly ash to `Releases.ash`, the rest to the pit and the ash slots); where the ash slots cannot hold the take's ash items the take is refused and the lack raises `ASH_FULL` instead. A stream-heated drum (`PROCESS`, `COLUMN`) takes what its source gives, whatever it asks. Its rating is then the duty it just took (while its source gives none, `area × KETTLE_FLUX`), and its capacity is stated on the latent heat at its set, so it holds what any feed below saturation raises.
3. **Closure.** The table finds the temperature whose saturated mixture fills the drum's volume with its water and energy.
4. **Release.** Steam at `h_g` of the floor goes to the steam account: the lesser of what tops the account up to `2 C S_cap` and what takes the drum down to the floor. The floor is the delivery pressure for a fired drum and the drum set for a kettle.
   **Lift.** A drum still above its safety valve's set (`BoilerLaws.relief`) sends steam at `h_g` of the set to the RELIEF account: what takes it down to the set (`BoilerTable.releaseTo`), at most `RELIEF_CAPACITY` (1.1) times the rated steam per cycle, and never the account above `2 C × 1.1 S_cap`. A valve whose outlet no island holds vents to the air: the steam, and anything left on the account (also after the valve is removed), is booked destroyed. The relieved steam lays scale as the released does.
5. **Scale.** κ of the hardness the released steam leaves behind moves from the drum's tags to `scaleKg`.
6. **Blowdown.** The salts law (`InventoryControl.target` on the dissolved salts held) gives a rate, from 0 to `B_max`. Drum liquid at `h_f`, with its share of every tag and solid, goes to the blowdown account. Nothing is drawn below the delivery pressure, while the line is held, or while the low-low trip stands.
7. **Plans.** The level law gives the feed's target, with no bound of its own: the feed's line sets what arrives, its valve fully open where the line carries less than the target. The firing is `clamp(out − in + (U* − U)/τ, 0, cap)`, the cap the rating while the burners or heater are on and 0 while off (`Boiler.on`, `firingCap`), credits and takes counted above the drum's marginal energy at its set; 0 at `BOIL_DRY` or `DRUM_PRESSURE_HIGH`. A fuel heater plans its FUEL account's rate: what the firing asks, plus what the account lacks of its buffer over max(`Burners.RESERVE_SECONDS` 60 s, `C`) (less what it holds over the buffer), never below 0, and 0 at a trip. The buffer is one minute of rated firing in heating value (`Heat.buffer`, `FuelBoilerHeat`). The cycle burns what its firing asks. `LOW_FUEL`: the account after the burn below its buffer and the cycle's inflow under `Burners.SHORT` (0.98) of what burnt.
8. **Wall.** `Integrity.unitBooked` gets the drum's saturated liquid with its tags and the mid-wall metal temperature (0 for a kettle).

**The ports** (`BoilerCut` on `IslandCoordinator.Ports`): FEEDWATER is a void at `P_high` whose valve takes the level law's target; STEAM and BLOWDOWN are generators at the delivery pressure that give their accounts into their lines; FUEL is a void at 1.5 bar. A port's compounds are its unit's kind's, read from the compile's own registration; a generator whose island runs dry and has no water on its list grows the island (a new revision of the port) and never gives water into it. A fitted relief outlet ends at its own node: RELIEF, a generator at the valve's set (`FluidDeviceSpec.relief`; `PhysicalFluidTopology.Relief.generator`) that gives its account into the discharge line (`UnitPorts.reliefNear`, the cut connection counted by `PhysicalFluidTopology`). A steam kettle's valve sits on its shell, the pool's record (`Placement.reliefHost`). A header that takes less leaves the steam account full, so the release stops and the drum rises. The steam port gives the last credit's rate, scaled by the account held over one credit (at most twice), and at least half its account per cycle (`PortAccounts.outletRate`, under the slice's cap); the blowdown takes its whole account over a cycle at `TAKE_MARGIN` (1 − 1e-6).

**A kettle in steam service** (`KettleHeat`): the shell registers as a reservoir with boiler facts (heater `PROCESS`, no rating, area the tube surface), compiles no node or pool, and keeps its `HeatUnit(KETTLE, SHELL, tubes)`. The tube side reads a bath partner, `T_sat` of the drum's last cycle and the film `1/(1/BOILING_FILM + R)`. There is no partner before the first cycle, on a refused set, on an empty drum, at `DRUM_PRESSURE_HIGH` or `BOIL_DRY`. The cycle takes the pair's transit as of its tick into the drum and owes it back: no heat law and no `HEAT` boundary is added. After a load the bath is rebuilt from the drum's facts (`stated`).

**A pumparound kettle** (`PumparoundKettleHeat`): `BoilerOperation.source` hands it a drum heated by `COLUMN` and a kettle in steam service that a running column serves (`ColumnOperation.serves`). It takes the least of the pumparound's owed duty and what its stream gives cooled down to `T_sat + 5 K`; what it leaves stays owed, so the column reads `PUMPAROUND_SHORT` ([column-run.md](column-run.md)). A unit with no reading yet, or at `BOIL_DRY` or `DRUM_PRESSURE_HIGH`, takes nothing.

**A tower's cycle** (`TowerCut.decide`, from the coordinator's decision point): once every port island has booked through the tick, MAKEUP moves whole into GIVE and BLOWDOWN into OUT. `TowerControls` then decides the makeup by the level law on the basin's liquid volume with the water in transit in GIVE, and the blowdown by the salts law on its dissolved solids. A void takes its rate in force; a generator gives what its account held at the last cycle over a cycle. The makeup has no bound of its own. A give account above `HELD_CYCLES` cycles of what fills it stops the stream that fills it, also while the basin's island is held: OUT's measure is the most blowdown, GIVE's the makeup's plan in force over the cycle that filled it, at least `TowerLaws.steadyMakeup`.

## Contracts

- **Exact by construction.** Every credit is debited at the enthalpy it states, so mass, components, tags and energy close; the table's error shows only in the drum's pressure and temperature. The scale is a holding of the unit in the world's tag totals.
- **One booking path for the three cut units** (`PortAccounts.give`, boiler, desalter, tower). A generator's booking above 0 is taken from its account; below 0 (flow back into the port) it returns into the account, counted `RETURNED`, with its tags by the tag pass's direction (`tagsMoved`) and its solids by `solidDirection` (`PortAccounts.solids`; crystals melt into the account). The moles a clamp makes past an account, in a booking or in the cycle's own moves, and a void's back flow into its island, are booked as the port's `MINT` record (`WorldTopologyLedger.minted`), so the world's closure stays exact.
- **Reads behind the cycle.** A plan reads its accounts as of its slice start and waits until the cycle and the islands that write them have booked through it. A cycle waits for its port islands and for its source (`Heat.through`: a kettle's tube island, a pumparound's column cycle). A kettle's tube slice from `s` waits for the drum's cycles through `s`. Every port island's slices end at its unit's cycle ticks (`BoilerCut.inputThrough`), so an inlet takes the plan a cycle made from that cycle's tick on. So results depend on ticks, not on when a worker finished.
- **Port islands certify.** A plan's reads are island state (`IslandCoordinator.portRead`, saved with the island). A booking wakes other readers only past the deadband (`portWake`, `flushPortWakes`); `cycled` wakes a certified outlet at a cycle that credits nothing. A certified port island replays no further than its unit's pending cycle (`Ports.replayThrough`: a tower's, a boiler's and a desalter's, the last two from D17 of batch 2026-12-10-test-world-utilities), so its accounts are exact at each cycle tick with no logs; each cycle re-weighs its unit's port islands (`reweigh`), and a load restores the islands as stored, booking no replay before the ports stand (`PhysicalRegistry.load`, [runtime-engine.md](runtime-engine.md)).
- **Sets.** The stored drum set lies between the delivery pressure plus `SET_GAP` (0.2 bar) and `EquipmentShape.MAX_OPERATING_PRESSURE`. A controller only lowers it (`drumSet`). A set at or above a fitted safety valve's set is refused (`FluidDeviceSpec.pressureSet()`); the unit then takes and fires nothing and shows its drum as it stands. A change of the delivery or the set is a registration revision, which recompiles the ports. Player edits are queued device edits (`FluidNetwork.BoilerSets`, `Controls.towerTds`), shown as pending. An edit that turns a vessel into a cut unit or back (a kettle's Service, for one) is refused (`Placement.refuseUnitChange`): remove the vessel and place it again.
- **The low-low trip.** Below the low-low volume (`BoilerLaws.lowLow`) the firing and the blowdown stop; both resume when a cycle samples the level at the low-low or above.
- **The on/off switch.** A fired or electric drum's burners or heater are on or off (`FluidDeviceSpec.Boiler.on`, the page's switch, `FluidNetwork.BoilerSets.on`); off, the firing's cap is 0 and the drum cools. A kettle's is always on. No control handle sets the firing.
- **The heating value is on no energy account.** Fuel, items and electric power give heat into the drum; the burnt fuel's moles, energy and tags are booked destroyed, as every burner's.
- **The air break.** A tower takes flow only through SPRAY ports, so the makeup generator meets the basin by a SPRAY contact and the blowdown void by a LIQUID contact (`againstTower`, [cooling-towers.md](cooling-towers.md)).
- **Pages are cached data.** `BoilerView` and the tower's `TowerWater` are built from the last cycle; nothing is solved for a view. The drum's contents are shown as `FluidView.BoilerInventory`, never as an island state.

## Laws and constants

| Law | Form | File |
|---|---|---|
| Capacity `S_cap` | `rating / (h_g(floor) − h_f(ref))`, on or off, both on the model's datum; ref 105 °C for a fired or electric drum (2347 kJ/kg at 10 bar), `T_sat(set)` for a stream-heated drum (the latent heat, 2015 kJ/kg at 10 bar) | `BoilerLaws.capacity` |
| Release | `min(2 C S_cap − account, releaseTo(floor))` | `BoilerLaws.release`, `BoilerTable.releaseTo` |
| Firing | `clamp(out − in + (U* − U)/2C, 0, on ? rating : 0)` | `BoilerLaws.firing` |
| Feed | the level decision × density, from 0 up, no bound: the line sets what arrives | `BoilerLaws.feed` |
| Blowdown | salts flow / concentration, at most `BLOWDOWN_BOUND` 0.1 × `S_cap` | `BoilerLaws.blowdown` |
| Scale | `min(hardness held, KAPPA × steam × hardness/water)` | `BoilerLaws.scale` |
| Resistance | `scale / area / (SCALE_DENSITY × SCALE_CONDUCTIVITY)`, floored to 5e-5 steps, at most `FoulingLaw.CAP` | `BoilerLaws.resistance` |
| Mid-wall metal | `T_sat + q'' (1/BOILING_FILM + R + t/2k)`; q'' the firing share of `TUBE_FLUX` (200 kW/m², 15 mm steel at 45 W/mK) or `ELEMENT_FLUX` (100 kW/m², 1 mm sheath at 15 W/mK) | `BoilerLaws.midWall` |
| Drum's dissolved salts | `dissolved_salts` + 1.648 × the chlorine of `salt` and `hydrolysable_chloride` on the water; hardness left out (it precipitates) | `BoilerOperation` |
| Basin's dissolved solids | `hardness` + `dissolved_salts` + 1.648 × chlorine; intake water reads 220 mg/kg | `TowerLaws.tds` |
| Steady tower blowdown | `E / (N − 1)`, `N` = target / makeup solids | `TowerLaws.steadyBlowdown` |
| Steady tower makeup at the most | `referenceDuty / LATENT + B_max` (2441.7 kJ/kg at 25 °C; 9.50 kg/s on two 8 m cells): GIVE's floor | `TowerLaws.steadyMakeup` |

| Constant | Value | File |
|---|---|---|
| `CYCLE_TICKS` | 100 (5 s), staggered by the unit's identity | `BoilerOperation`, `TowerCut` |
| `FEED_TEMPERATURE` | 378.15 K | `BoilerLaws` |
| `TDS_DEFAULT`, `TDS_MIN`, `TDS_MAX` | 3000, 500, 5000 mg/kg (drum) | `BoilerLaws` |
| `HIGH_FACTOR` | `P_high` = 1.1 × the stored set: the feed void, `DRUM_PRESSURE_HIGH` | `BoilerLaws` |
| Level and low-low, a drum with internals | low-low `max(LOW_LOW_OVER 0.03 D, LOW_LOW_MIN 50 mm)` over the internals' top; level `max(BAND 0.05 D, BAND_MIN 100 mm)` over the low-low; each at most the height. From 2 m up a shell boiler's level is 0.83 D (internals to 0.75 D, 0.522 of the section there), a steam kettle's 0.755 Ds (top tubes 0.675 Ds); a smaller drum's stands higher | `BoilerLaws.level`, `lowLow`; `EquipmentShape.BOILER_INTERNALS_TOP`, `BOILER_INTERNALS_SHARE`, `HeatSides.KETTLE_TUBE_SHARE` 0.324 |
| Level and low-low, a drum without internals | the level at 0.65 of the height, the low-low half its volume (`PLAIN_LEVEL`, `PLAIN_LOW_LOW`) | `BoilerLaws.level`, `lowLow` |
| Level-low, a drum | the larger of 0.9 of the level's volume (`LEVEL_LOW_SHARE`) and the halfway point between the level's and the low-low's, so it stands over the low-low at every size. On every shell boiler and steam kettle the halfway point is the larger; 0.9 governs a drum without internals (halfway there is 0.75 of the level) | `BoilerLaws.levelLow` |
| `RELIEF_CAPACITY` | 1.1 × the rated steam per cycle | `BoilerLaws` |
| `HIGH_TDS_FACTOR` | 1.1 × target, with the blowdown at its most | `BoilerLaws` |
| `KAPPA`, `SCALE_DENSITY`, `SCALE_CONDUCTIVITY` | 0.015; 2000 kg/m³; 1 W/mK | `BoilerLaws` |
| `BOILING_FILM`, `KETTLE_FLUX` | 5000 W/m²K; 40 kW/m² | `BoilerLaws` |
| Heater efficiency | solid 0.75, fuel 0.85, electric 0.99, `PROCESS`/`COLUMN` 1 | `FluidDeviceSpec.Heater` |
| Kettle and shell boiler defaults | delivery 10 bar, set 10.2 bar, target 3000 mg/kg, on | `KettleHeat`, `ShellBoilers` |
| `FUEL_PRESSURE` | 1.5 bar | `BoilerCut` |
| Tower target | 550 mg/kg default (2.5 cycles on intake water), 250 to 5000 settable, a saved 0 the default | `TowerLaws` |
| Tower bounds | blowdown 0.02 × `referenceWater()`; the makeup none; the level the basin's 1 m operating volume | `TowerLaws` |

**Alarms** (`EquipmentAlarm.BOILER`): `LEVEL_LOW` (a plain level alarm: the liquid below the level-low volume, `BoilerLaws.levelLow`, the larger of 0.9 of the level's and the halfway point to the low-low, whatever flows in; it stands through a fill from empty), `BOIL_DRY` (below the low-low; firing 0), `DRUM_PRESSURE_HIGH` (above `P_high`; firing 0), `BLOWDOWN_HELD` (the blowdown account above `2 C B_max`; the blowdown stops), `HIGH_TDS`, `NO_FUEL`, `LOW_FUEL` (a fuel burner's buffer running down), `ASH_FULL` (a solid grate's ash slots cannot hold the next take's ash; it takes none), `NO_POWER`, `NOT_COMBUSTIBLE` (fuel arrives and gives no heat). A tower with a makeup line raises `LEVEL_LOW` (below 0.9 of its level, `TowerLaws.levelLow`, whatever flows in), `HIGH_TDS` and `BLOWDOWN_HELD` (OUT above `HELD_CYCLES` cycles of the most blowdown), with the boiler's keys.

## Formats

Numbers in [FORMATS.md](../FORMATS.md); the sections in [runtime-saves.md](runtime-saves.md).

- **Facts schema 37** (`FluidFacts.SCHEMA`, no new number): `FluidDeviceSpec.Boiler(area, rating, heater, delivery, set, tds, on)` (`on` in the field that held the firing limit: written 1 or 0, any saved share above 0 reads on), the heater by name, behind the spec's optional mark; `FluidDeviceSpec.towerTds` on the tower's record; `BoilerFacts` (a fifth account, RELIEF, appended: a list of four reads it empty; the item slots, appended: `StillFacts.slots`) and `TowerFacts`, last in `FactsSection.ALL`; a vessel geometry's internals (`internalsLow`, `internalsHigh`, `internalsShare`, written only where it has them) after the spec's optional mark, and the form `HORIZONTAL_CYLINDER` by name. Corpus images `compat/fluid/schema-37-boilers`, `schema-37-boiler-slot`, `schema-37-towers`, `schema-37-internals`, `schema-37-relief`, `schema-37-feeder`.
- **State format 57** (`FluidCheckpointCodec.VERSION`): an island's state names its tags; `BoilerUnit.State` after the desalter units', `TowerUnit.State` after the boilers'; the island's certification streak, port reads, its last interval's start states and its flow drift, appended. A state mismatch drops the state; the units rebuild from facts.
- **Shape fields 20**: `EquipmentShape.Service` (a kettle's), `BoilerHeater` (a shell boiler's), a column's `CoolerKinds`, each by name ([equipment-geometry.md](equipment-geometry.md)).
- **Protocol `icheme-42`** (`NetworkProtocol.VERSION`): the feeder's menu (`icheme:feeder`), `feeder_open` and `feeder_state` (`FeederNetwork`), the device page's `still_fuel` removed, and `FluidNetwork.BoilerSets` carrying the on/off switch in place of the firing limit. The page (`FluidView.Boiler`, `TowerWater`) and the edit forms are appended display or edit JSON with no number.
- **Layout revisions**: the shell boiler 3, the kettle 3 (the bundle on the shell's bottom, a steam generator's valves) ([equipment-designs.md](equipment-designs.md)).

## Tests and gates

All in `test` unless named.

| Rule | Test |
|---|---|
| The table and the laws | `BoilerTableTest`, `BoilerLawsTest`, `TowerLawsTest`, `VesselGeometryTest` (the internals) |
| The safety valve's lift: to the set within its capacity, through its pipe, to the air, a removed valve, a kettle's | `BoilerReliefTest` |
| Ash, slots and the feeder's rules | `SolidFireAshTest`, `FeederRulesTest`; GameTest batch `shell-boiler-ports` (the item ports are the only item faces) |
| The elevation, the probes, the port places, the service sizes | `equipmentGates`: `BoilerElevationTest`, `BoilerInstrumentsTest`, `BoilerPortPlacesTest`, `ServiceStepTest`, `HeatSidesTest`; `test`: `BoilerFigureTest` |
| The cycle: conservation, a shut header, a load step, the blowdown ratio, a cold drum, an empty drum's fill at its line's rate, an unpiped nozzle, certification, the heaters, a load | `BoilerOperationTest` |
| The cut: ports, a refused set, an EXACT load's continuation, a fill port asked more than its line carries | `BoilerCutTest` |
| A kettle in steam service: the bath, the transit across a load, the duty cap, a column's source | `KettleSteamTest`, `ExchangerRelayTest`; GameTest batch `kettle-steam` |
| A pumparound kettle | `ColumnRunTest` ([column-run.md](column-run.md)) |
| The shell boiler in a world | GameTest batch `shell-boiler` (`ShellBoilerGameTests`) |
| The tower unit: the decisions, the air break, the 10 MW audit, an empty basin's fill at its line's rate, the replay cap | `TowerControlsTest`, `CoolingTowerPortsTest`, `CoolingTowerRuntimeTest`, `ReplayThroughTest`; GameTest batch `cooling-tower` |
| The page and the edit | `BoilerViewTest`, `BoilerColumnTest`, `BoilerSetsTest`, `CoolingOverviewTest`, `DeviceTourTest` |
| Handles and channels | `ControlOutputsTest`, `ControlPlansTest`, `BuiltInInputsTest`, `ControlSystemTest` |
| Facts and state | `FluidFactsCompatTest`, `FluidCheckpointCodecTest`, `FormatsTableTest` |

## Traps

- **The network's datum is not the steam tables'.** At 10 bar the model's `h_g` is about 239 kJ/kg and `h_f` about −1785 kJ/kg. Take differences on one model (`capacity`, `marginalEnergy`), never a table constant.
- **Pair a sample with the flow that moved it.** The level law pairs the level's change with this cycle's feed; paired with the last cycle's, it alternates between its clamps. `TowerControls` follows the same rule.
- **A kettle's shell keeps its `HeatUnit`.** The pair's transit is saved by the lower-id side; a kettle in reboiler service is a reservoir with a pool, and its pumparound cooler takes nothing.
- **`EquipmentShape.volume()`** of a shell boiler or a kettle is its fluid geometry's capacity: the room the internals leave (a steam kettle's bundle; none in reboiler service).
- **A 0.75 m steam kettle** is below its service's least shell (`KettleDesign.STEAM_LEAST_SHELL` 1.25 m): the constructor and sizing offer none and the server refuses a draft of one (`UnitDesign.keepsServiceSizes`), but a placed one still loads and runs.
- **A save between a tower's cycle tick and its cycle** loses that tick's sample; the cycle keeps the rates in force.

**Snapshot:** `74a905f8c`, 2026-12-11.
