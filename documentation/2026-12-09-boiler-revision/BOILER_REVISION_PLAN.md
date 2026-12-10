# Boiler revision: plan

The owner's review of the 0.42.0 shell boiler and kettle steam generator (README, "The owner's requests" and "Owner
decisions"). Branch `claude/boiler-revision` from main `34fe76e29`. Labels: **[read]** read in the code or a source,
**[cand]** a candidate value, **[est]** an estimate.

## 0. Summary

| Item | What changes |
|---|---|
| One dimension | Shell boiler: the diameter; the length follows (2.3 D). Steam kettle: the shell's diameter; bundle and tubes follow |
| Safety valve | A place on the shell boiler's and the steam kettle's top; the valve lifts above its set and vents steam |
| Water holdup | Flat-ended shell; the tubes displace water below a height; the level and the low-low trip move above the tubes |
| Kettle | The bundle on the shell's bottom (TEMA K), every kettle |
| Figure | A drawn boiler and kettle on the Overview, with instruments, valves, the PSV and the level |
| Feeder | An item inlet and an ash outlet on the solid boiler and solid still; a feeder screen with slots |
| Ash | Ash by fuel record; bottom ash as items at the ash outlet; fly ash as particulate at the stack; ASH_FULL |
| Liquid fuel | The fuel nozzle on the burner at reach; a one-minute fuel buffer in the burner; Low fuel |
| Names | Solid fuel fired, Liquid fuel fired, Electric |
| Look | Port valves, fuel train, feeder, details and textures from the references (section 8) |
| Labels | Two lines beside the box in every GUI (running: thread `gui-two-line-labels`) |

## 1. What the code does today

- The shell boiler has two sizes (diameter, length; `ShellBoilerDesign` Sizes) [read]. The steam kettle has two (bundle,
  tubes; `KettleDesign`), the shell 1.6 bundles rounded to 0.25 m (`UnitRatings.kettleShell`) [read].
- A safety valve fits only on DRUM, DESALTER and GAS_CONVERTER (`ReliefValveGeometry.of`) [read]. A cut unit's relief
  node is a closed boundary: it passes nothing (`PhysicalFluidTopology` ~906, `BoilerCut.boundaries`) [read].
- The drum is a 2:1-headed cylinder, 13 % over the drawn flat plates (`EquipmentShape.fluidGeometry`); the level is 0.65 D
  (`BoilerLaws.LEVEL_SHARE`), 0.69 of that volume; the low-low trip is half the level's volume (`LOW_LOW`). Water at the
  level is 0.78 of the shell's cylinder [read, `holdup.py`].
- The kettle's bundle is centred in its shell (the cone concentric; its lowest tubes 0.19 Ds up, its top 0.81 Ds). In
  steam service the bath's film counts the whole bundle wet above low-low, though the level (0.65 Ds) leaves its top
  quarter dry (`KettleHeat.stated`) [read].
- The game draws a shell boiler's Overview figure as a plain rectangle: `VesselOverview.supports` leaves SHELL_BOILER out,
  so `FluidDeviceScreen` (~588) takes `ProcessOverviewData.any(RESERVOIR)` and `ProcessEquipmentFigure.tank` [read]. The
  render tool's boiler sheets drew a drum the game never draws (`VesselOverviewRender.drawBoiler`).
- The solid fuel slot is one stack, served on every face of every shell cell, insert and extract
  (`EquipmentShellBlockEntity.fuel`, `IChemE` ~340 ignores the side) [read]. No menu in the mod has item slots [read].
- A solid still or boiler books no emission [read]. The fuel records hold no ash [read].
- The liquid fuel nozzle points down under the front plate in the first row, near the ground [read]. The FUEL account is a
  5 s buffer: `FuelBoilerHeat.fuel` plans the rate as the cycle's need less what the account holds [read].

## 2. Physics in numbers

### 2.1 Water holdup (`tmp/boiler-revision/holdup.py`)

Datasheets (research report, section 1): water at the normal level is 0.45 to 0.55 of the shell's cylinder at 0.5 to
5 t/h, 0.4 to 0.5 at 10 to 20 t/h; the steam space 11 to 22 % of the flooded volume; the normal level 0.80 to 0.88 D.
Flooded 0.55 to 0.62 of the cylinder: the gas side (furnace, reversal chamber, tubes) takes about 0.42.

**Model.** The shell is a flat-ended cylinder D × L (as drawn). Internals displace a share φ of the section between two
heights (a band): the displaced area at height y is φ times the section's chord there.

| Unit | Band | φ | Normal level | Low-low | Water at level | Steam space |
|---|---|---|---|---|---|---|
| Shell boiler | 0 to 0.75 D | 0.522 | 0.83 D | 0.78 D | 0.467 of the cylinder | 0.113 of the cylinder, 19 % of flooded |
| Steam kettle (bundle on the bottom) | 0.05 to 0.675 Ds | 0.324 | 0.755 Ds | 0.705 Ds | 0.57 of the section | 0.19 of the section |

- The shell boiler's φ: 0.42 over the band's section share 0.805. The kettle's: the tubes fill 0.58 of the bundle circle
  (triangular pitch 1.25), 0.227 of the shell's section, over the band's 0.70.
- One rule for both: the normal level stands 0.08 D over the band's top, the low-low trip 0.03 D over it (the lowest water
  level 50 to 100 mm over the highest heating surface: 36 to 114 mm on 1.2 to 3.8 m shells). Normal level to low-low
  holds 0.042 of the cylinder: 6 minutes of a 2.4 by 6 m boiler's 10 t/h with no feed, 10 minutes on the 1.2 by 3 m one.
- The kettle's weir: 0.08 Ds over the top tubes is 13 cm on a 1.6 m shell (sources: 5 to 15 cm).
- The 2.4 by 6 m boiler held 21.2 m³ of water at its level; it holds 12.7 m³ (flooded 15.7 m³).
- A geometry without internals (any other vessel, or a drum saved before) keeps today's 0.65 H and half its volume.

**A saved drum with more water than its new capacity** (a 0.42.0 boiler holds 0.78 of its cylinder; the new flooded
volume is 0.58). The water is a fact: none is removed. `BoilerTable.closure` already treats a drum whose water does not
fit as liquid at saturation, its liquid volume over the capacity [read]. The level reads over the top, the feed stays shut
(the level law sees the level over its set), and the steam release takes the drum down. Totals exact. Tested on the
corpus image `schema-37-boilers`.

### 2.2 The safety valve lifts

- A fitted valve's default set is 1.1 times the drum set (`Placement.fittedRelief`) [read], P_high, where the firing trips
  (DRUM_PRESSURE_HIGH). A stream-heated drum holds at P_high by taking less duty (WP5's choice C) [read]. So the valve lifts
  when the player sets it under P_high, or when heat comes that the trip cannot cut.
- The cycle's new step, after the steam release: where the drum stands over the valve's set P_r, release the steam that
  takes it down to P_r (`BoilerTable.releaseTo(water, energy, V, P_r, h_g)`), at most the valve's capacity over the cycle.
  The capacity is 1.1 times the drum's rated steam (EN 12953 sizes the valves for full output) [cand].
- The steam goes to a fifth port account, RELIEF, whose port is a generator like STEAM's: into the outlet's pipe, or to
  the air where the outlet is open (water vapour; no pollution booking).
- The drum set stays under the valve's set (the existing refusal, `BoilerCut.storedSet`) [read].

### 2.3 Ash

| Fuel record | Ash, as fired [cand] | Source |
|---|---|---|
| `coal` (bituminous, broken) and `coal_block` | 10 % | EIA 2025 average for bituminous, 10.3 % as received |
| `charcoal` (lump) | 3 % | FAO, charcoal as sold 0.5 to over 5 % |
| `coal_coke` (lump coke) | 10 % | 8 to 12 % (search snippet: the work package opens the source) |
| `logs` (air-dry wood) | 0.8 % | about 1 % dry at 20 % moisture (search snippet: the package opens the source) |
| An item with no record | 0.53 g per MJ of its heat | the wood rate: 0.8 % of 15 MJ/kg |

- **The ash item** (`icheme:ash`, "Ash"): 80 kg, coal bottom ash at 720 kg/m³ loose (FHWA 720 to 1600; Engineering
  ToolBox "ash, coal, dry" 561 to 721) and the fuels' 9 items per m³. Stacks to 64.
- **Fly ash: 10 % of the ash** for both the stoker boiler and the still's grate [cand]. AP-42 Table 1.1-4 gives 15 to 16
  lb/ton for underfeed, chain-grate and hand-fed coal; at 10 % ash that is 7 to 12 % of the ash, unburnt carbon included.
  Hand-fired wood: no source, 5 to 15 % [est]. Booked as PARTICULATE at the stack's top (the still: its flue's top).
- **Rates.** The largest boiler (13.3 MW) on coal burns 2.55 t/h: 255 kg/h of ash, 230 kg/h at the ash outlet (2.9 items
  per hour), 26 kg/h to the stack. The smallest (0.44 MW) on logs: 1.1 kg/h, an ash item every 72 hours.
- **The pit.** The unit keeps the ash below one item as a saved remainder (kg), so totals stay exact; each 80 kg becomes an
  item in the ash slots. With the ash slots full and the remainder at 80 kg, the firing stops: ASH_FULL.

### 2.4 The liquid fuel buffer

- Capacity: one minute of rated firing, in heating value: 60 s × rating / 0.85 [as the fired heaters' `RESERVE_SECONDS`].
  On the 13.3 MW boiler, 0.94 GJ: 22 kg of oil at 42 MJ/kg.
- It is the FUEL account itself: its plan becomes the cycle's need plus the shortfall to full over 60 s, never below 0.
  The burner draws the firing's share from it, as today.
- Low fuel: the buffer below full and the last cycle's inflow under 0.98 times the fuel burnt (the fired heaters'
  `Burners.SHORT`). NO_FUEL when it is empty (exists). The page shows the buffer's fill in %.
- No new saved field: the account exists; its capacity follows the rating.

### 2.5 Simplifications for the owner

| Simplification | Effect |
|---|---|
| Internals as a uniform share of a height band | Water at the level within the datasheets' spread (0.47 against 0.38 to 0.55); the level-volume curve is smooth through the tubes, where a real nest steps |
| One fly-ash share, 10 %, for stoker and still | Within AP-42's 7 to 12 % for coal stokers; the still's grate has no source (5 to 15 % est) |
| One ash item mass, 80 kg, for coal and wood ash | Wood ash is lighter (400 to 650 kg/m³ est): a wood item would be 44 to 72 kg |
| Ash appears when an item is taken, not as it burns | Items are taken up to 30 s ahead (`Heaters.refill`); the ash leads the fire by at most that |
| The valve's capacity 1.1 times the rated steam | A real valve's capacity follows its orifice and set; it never limits in normal service |

## 3. Design

### D1. One dimension (the owner: the shell's diameter)

- `ShellBoilerDesign`: `lengthRow` null, `fixedProportions()` true (precedents: `CabinHeaterDesign`,
  `VerticalHeaterDesign`, `ConverterDesign`); `defaultLength(D) = clamp(ceil(2.3 D))` as today. The constructor sets
  `tangentLength = defaultLength(D)` on a diameter step (`EquipmentConstructorScreen` ~796). `minLength` stays, so a saved
  boiler of another length loads as it is (`ShapeRepair` clamps to min..max). Do not add SHELL_BOILER to
  `UnitDesign.requireCatalogLength`: it would throw on such a save.
- `KettleDesign` in steam service: the size row shows the shell's diameter (0.75 to 3.25 m, the seven shells
  `kettleShell` gives); the stored size stays the bundle (`diameter()`, no change of meaning); the tubes follow at
  `clamp(ceil(3.1 × shell), minLength, 10)`: 3, 4, 5, 7, 8, 9, 10 m. In reboiler service, two rows as today. `UnitDesign`
  gains service-aware forms of `lengthRow`, `fixedProportions`, `defaultLength` and the size row's text; the constructor's
  service switch sets the length.
- The simulator already sizes the shell boiler at its default length (`SteamGeneratorSizing`) [read]; the steam kettle's
  sizing takes the same tubes.

### D2. The kettle's bundle on the bottom (every kettle)

- `KettleDesign.build`: the bundle's axis 0.05 Ds + rb over the shell's bottom; the channel on that axis; the cone an
  eccentric frustum, flat along the bottom (a new `Mesh` loft between two circles of different centres, if none exists);
  the tube nozzles move with the channel. Layout revision 3; golden rows updated (the owner approved the move).
- `HeatSides`: the bundle's bottom at 0.05 Ds (today half the difference); `Pool.wetted` reads it. A reboiler kettle's
  wetted share at a level moves: stated in the review with old and new values.
- The steam kettle's drum gets the internals of 2.1; the reboiler's pool keeps its volume without internals.

### D3. Water holdup

- `VesselGeometry`: a new form `HORIZONTAL_CYLINDER` (flat ends) and internals: `internalsLow`, `internalsHigh` (m) and
  `internalsShare` (0 for none). `capacity`, `volumeAt`, `heightAt` honour them; the constructor's check compares with the
  form's volume less the internals. Saved in the facts' geometry record as appended fields (absent: none); FORMATS.md row
  in the same commit; a corpus image.
- `EquipmentShape.fluidGeometry()`: the shell boiler a flat cylinder with the 0 to 0.75 D band at 0.522; the steam kettle
  the kettle's drum with its bundle band. `volume()` follows.
- `BoilerLaws`: `level(geometry)` and `lowLow(geometry)` replace `LEVEL_SHARE` and `LOW_LOW`: 0.08 D and 0.03 D over the
  internals' top; without internals today's 0.65 H and half its volume. Every reader moves to them: `BoilerOperation`
  (`standing`, `cycle`, the LOW_LOW, LEVEL_LOW and dry checks), `KettleHeat.stated`, `BoilerView`,
  `ProcessOverviewData.inventoryTank`, the render tool. LEVEL_LOW halfway between the level and the low-low [cand].
- The overfull rule of 2.1, tested.

### D4. Safety valve place and lift

- Place: `ReliefValveGeometry.of` gains SHELL_BOILER (a foot from the design, on the top's axis behind the steam valve, as
  `ConverterDesign.reliefFoot`) and KETTLE in steam service (a foot on the shell's top behind the steam outlet). The feet
  come from the look (M).
- Instrument probes: `EquipmentInstruments` gains SHELL_BOILER and the steam KETTLE (PT on the top front, LT on the side at
  the level). The shell boiler's shell is drawn in `Material.CLADDING`, which the probes' rays (`BODY = {HEAD, SHELL}`) miss.
- The kettle's host: its structure binds the tube side's identity at the fluid cell, so `world.reliefValve(identity, …)`
  would reach the tube side. Route a kettle's valve to its shell's pool record.
- Lift: section 2.2. `BoilerCut.Nozzle` gains RELIEF (generator); `BoilerUnit` a fifth account (facts appended);
  `BoilerCut.boundaries` compiles the relief node as a generator where a valve is fitted; `PhysicalFluidTopology`'s cut
  connection counts it. A new reading: relieving, kg/s.

### D5. The Overview figure

- A boiler figure family, Minecraft-free, on `FurnaceFigure`'s pattern: `BoilerFigure` (draw and hit tests) and
  `BoilerOverviewData` (from the shape, the view's `Boiler` and its supply), chosen in `FluidDeviceScreen.identify` for a
  shell boiler and a steam kettle.
- A shell boiler: its elevation: the shell cut away to show the furnace tube and the tube passes, the water to its level
  with the level set's mark, steam above; for solid fuel the hopper (items, fuel left) and the ash pit (fill); for liquid
  fuel the burner with the buffer's fill; for electric the elements' box; the smoke box and stack where fired; the saddles.
- A steam kettle: the channel, the bundle low in the shell, the level over it, the weir.
- On both, as the drum's figure: PT-1 with the pressure, LT-1 with the level and its set, TT-1, the PSV with its set (and
  its flow when it relieves), the valves on their lines (feed control valve and its opening, steam valve, blowdown valve and
  its opening, fuel valve), the nozzles' captions (Feed water, Steam, Blowdown, Fuel, Ash), the phase words Steam and Water.
- Render through the game's own builder: a new `BoilerOverviewRender` (light, dark; 464 by 254 and 320 by 240; each heater
  and the kettle); `VesselOverviewRender.drawBoiler` removed.

### D6. Names

- English text only (`en_us.json`): the constructor's heater keys `boiler.heater.{solid,fuel,electric}` read "Solid fuel
  fired", "Liquid fuel fired", "Electric"; the datasheet lines `vessel.shell_boiler.heater.*`, the variants
  `vessel.kind.shell_boiler.*`, the shell boiler's hint ("a fuel burner"), and the simulator door's options. The still's
  heater keys (`still.heater.*`, "Solid", "Liquid") take the same three names (the main thread's choice, open to veto).
- The enum constants stay (saved by name); `BoilerColumn`'s "FUEL" comparisons stay.

### D7. Feeder, item ports and ash

- **Marks** (from the look, M): `ProcessUnit.itemInlet(point, normal)` and `ProcessUnit.ashOutlet(point, normal)`; in
  `ShapeRasterizer` records `ItemPort(cell, dx, dy, dz)` as `ForgePort` is built [read]. The inlet: the feeder hopper's open
  top in a cell with nothing of the structure above it, so a hopper, chute or funnel stands on it; also its outward face.
  The ash outlet: the ash discharge's outward face with room for a container beside it.
- **Capabilities** (`EquipmentShellBlockEntity`, `IChemE` ~340 passes the side): the inlet's faces insert only, into the
  fuel slots, fuel items only; the ash outlet's face extracts only, from the ash slots. Every other cell and face: none
  (this also ends the drain from any shell cell). `FluidNetwork.stillFuel` takes the slots through `world.stillFuel(id)`,
  not `shell.fuel()`. `level.invalidateCapabilities` on bind and on registration, as the converter's port.
- **Ash push**: at each cycle the unit moves ash items into the item handler of the block in front of the ash outlet
  (hopper, chest, chute, belt), as far as it takes them; the rest stays in the ash slots.
- **Slots**: three fuel slots and two ash slots. `fuelStack` stays the first fuel slot; two fuel stacks, two ash stacks and
  the ash remainder (kg) append to `StillFacts.still` and `BoilerFacts.unit`. Pitfall: `fuelStack` is written only when not
  null and last; a field after it needs the stack always written (""), or the reader takes the next field as the stack.
  The runtime merges (`FluidWorldAuthority` ~1291, `FluidFacts` ~1006) carry the new components. Corpus images for both.
- **Take**: `StillFuelInventory.burn` returns the heat and the ash (kg, from the record: mass × ash share; no record: the
  wood rate per joule). Before a take, the pit's room is checked: a take that would overfill reports "blocked", which
  raises ASH_FULL, not NO_FUEL (`SolidBoilerHeat`, `Stills`). The ash splits: 90 % to the pit, 10 % to a new
  `Releases.ash(position, kg)` (PARTICULATE, never throws, as `burnt`), at the stack's top or the still's flue top.
- **Alarm** ASH_FULL: `EquipmentAlarm` (boiler list, `BuiltInInputs.boilerAlarms` for SOLID; the still's status before
  DISTILLING), its key `gui.icheme.control.alarm.ash_full`.
- **Item**: `icheme:ash` in `ModItems` and the tab; model, a 16 by 16 texture (grey powder), `item.icheme.ash`,
  `tutorial.icheme.item.ash.serves` (`EquipmentInfoCoverageTest`).
- **Records**: `ash_fraction` in every fuel record, revision r2, sources in `source`; `SolidFuelCatalog.SolidFuel` gains
  it; `BatchStillTest` pins the energies (unchanged).

### D8. Feeder screen

- The mod's first menu with item slots: a `MenuType` and a screen drawn through the kit, light and dark; the slots a new
  kit well (`Skin`), the items drawn by the screen. Three fuel slots, two ash slots, the player's inventory; readings from
  the published view: firing, fuel left (time), the burning fuel's ash share, the pit's fill.
- Opened by using the feeder's cell, and from the boiler's and still's Fuel group (an Open feeder key in place of Load and
  Take out). Item moves act at once (as today's Load); readings follow the engine's schedule; opening replays.
- Prototype first (`GuiPrototypes`): two or three slot looks for the owner to pick.

### D9. Liquid fuel

- The fuel nozzle leaves the burner's +x flank horizontally at the furnace's height (1 to 2 m over the ground), still the
  second BULK nozzle in declaration order (`BoilerCut.Nozzle.FUEL`). The fuel train drawn on the burner (two solenoid
  valves, a regulating valve). Layout revision with M.
- The buffer: section 2.4, in `FuelBoilerHeat` and `BoilerOperation`'s fuel plan; LOW_FUEL in `EquipmentAlarm` and
  `boilerAlarms` for FUEL; the page's Fuel buffer reading (`FluidView.BoilerSupply`, display data).

### D10. Look (main thread, section 8's references)

- Shell boiler, every heater: the steam stop valve with its handwheel on the steam nozzle; the feed line's isolating
  valve, check valve and control valve; the blowdown valve; the safety valve's foot; the PT and LT probes' stubs.
- Solid: the feeder hopper and its screw, the ash outlet (ash door and chute); liquid: the burner's fuel train and the
  moved nozzle; electric: the elements' terminal box (kept).
- Kettle: the eccentric cone; in steam service the same port valves and the PSV foot.
- Still (solid): the feeder hopper at the firing door, the ash outlet at the ash-pit door.
- Detail in normal textures (straps, bolts, louvres, plates), polygons only for silhouettes; no weld seams; the manway on
  the axis. Drawings for the smallest, largest and each option (`tools/equipment-drawings`).

## 4. Formats

| Format | Change | Number |
|---|---|---|
| Fluid facts (schema 37) | geometry: form `HORIZONTAL_CYLINDER`, internals (3 fields); boiler unit: RELIEF account, fuel and ash stacks, ash remainder; still: fuel and ash stacks, ash remainder | appended behind the optional mark, no new number (as WP3 and WP4 did); corpus images |
| Layouts | SHELL_BOILER 3, KETTLE 3, BATCH_STILL +1 | `layouts.txt` rows, owner-approved moves |
| Fuel records | `ash_fraction`, revision r2 | schema_version 1 |
| Menus and payloads | the feeder menu | protocol `icheme-42` reserved on main |

## 5. Work packages

Two Gradle invocations at most on the machine: the label thread holds one; the main thread's drawings the other.

| Package | Who | Starts | Holds |
|---|---|---|---|
| L: labels | thread `gui-two-line-labels` (Opus, medium) | running | the kit's `Column`, gates, the skill |
| M: look and layout | main thread | now | the designs (`ShellBoilerDesign`, `KettleDesign`, `BatchStillDesign`), `ProcessUnit` marks, `ShapeRasterizer` records, drawings, golden rows, D1's design side |
| A: holdup and sizing | thread (Opus, high) | after L merges | `VesselGeometry`, `EquipmentShape` geometry, `BoilerLaws` level rules, `HeatSides`/`Pool` bundle, D1's constructor side, the overfull test |
| B: feeder, ash, ports | thread (Opus, high) | after M's marks | D7: records, `StillFuelInventory`, `SolidBoilerHeat`, `Stills`, `Releases.ash`, alarms, item, facts (still and boiler), capabilities |
| C: valve lift and fuel buffer | thread (Opus, high) | after B's facts merge | D4's lift and place, D9's buffer, the RELIEF account (facts after B's) |
| D: figure and names | thread (Opus, medium) | after A and C | D5, D6, the render |
| E: feeder screen | thread (Opus, medium) | after L and B | D8, prototype first |
| Review | Opus xhigh | when code is final | the whole batch |

Each thread: its own worktree from the batch branch; tests by `affected.mjs select --since <its start>` PICK lines only;
`--max-workers 4`; GameTests by name for the boiler and still batches it touches; English lines only; a BUILD_REVIEW.md
section; the owner's reporting cadence. Merges into the batch branch without asking; the merge to main on the owner's word.

## 6. Ruled out

- A gas receiver on an island for the liquid buffer (the fired heaters'): a liquid holds no pressure reserve, and the
  boiler's FUEL is a cut-unit port.
- Changing the meaning of a saved field (`fuelStack` stays the first slot; the kettle's `diameter` stays the bundle).
- Renaming the heater enum constants (saved by name).
- Solid fuel CO2 and SO2 at the stack: not asked; a later package.

## 7. Pitfalls

- `VesselGeometry`'s constructor throws unless the capacity matches the form's volume: extend the check with the
  internals, not around it.
- The FUEL nozzle must stay the second BULK port; the saddles avoid the bottom pipes through `under`.
- `fuelStack`'s conditional write (D7).
- `Heaters.refill` takes up to 64 items at once: check the pit's room before the take.
- The probes' rays miss `CLADDING`.
- The kettle's PSV host (D4).
- Moved results to state: gate 6, `ShellBoilerGameTests` (the 1.2 by 3 m drum's low-low at about 18 000 ticks),
  `BoilerViewTest`, the kettle reboiler's wetted share, the render tool's boiler sheets.

## 8. References

- Trypass brochure (Unical, 3-pass wet-back, 2 to 25 t/h): the top with the steam valve and two safety valves, level
  gauges, pump group, blowdown; water contents. https://www.o-m.gr/image/catalog/products/levites/viomixanikoi-levites/atmolevites/trypass/bro_X378allegatoDEPLIANT1-2X_trypass_en-.pdf
- Viessmann Vitomax 200-HS datasheet: every nozzle labelled; water and steam volumes.
  https://atria.sk/user/documents/navody-cenniky/Viesmann/prospekty/vitomax%20200-hs.pdf
- Cleaver-Brooks CBLE Boiler Book 2017: water at the normal level and steam volumes.
  https://rfmacdonald.com/wp-content/themes/skt-naturo-pro/pdf/CBLE%20Boiler%20Book%202017.pdf
- Solid fuel: DZL single-drum chain-grate boiler (https://www.oshima.com.tw/coal-fired-boiler/dzl-single-drum-chain-grate-coal-fired-boiler),
  Hurst chain-grate stoker with de-ashing (https://www.hurstboiler.com/boilers/solid_fuel_fired/hybrid-water-wall-chain-grate-super-heated-stoker-system).
- Electric: Bosch ELSB (https://www.bosch-industrial.com/gb/en/ocs/commercial-industrial/electric-steam-boiler-elsb-19175285-p/).
- Ash: EIA Electric Power Annual table 7.2; FAO charcoal (https://www.fao.org/4/X5328E/x5328e0b.htm); AP-42 1.1
  (https://www.epa.gov/sites/production/files/2020-09/documents/1.1_bituminous_and_subbituminous_coal_combustion.pdf);
  FHWA bottom ash (https://www.fhwa.dot.gov/publications/research/infrastructure/pavements/97148/014.cfm).
- Kettle: NPTEL kettle reboiler lecture (bundle 40 to 60 % of the shell, weir 5 to 15 cm over the top tubes)
  (https://archive.nptel.ac.in/content/storage2/courses/103103027/module1/lec6/3.html).
- Light oil fuel train: https://www.boiler-planning.com/en/hotwater/technology/components/combustion-installations-for-liquid-fuels
