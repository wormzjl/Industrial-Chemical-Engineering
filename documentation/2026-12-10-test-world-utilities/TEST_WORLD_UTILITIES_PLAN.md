# Test world utilities: plan

The owner asked on 2026-12-10: "Complete the test world with a fuel fired steam generator for steam, and a water cooling
tower to cool the condenser water". Asked how the start should wait for the boilers' first fill, the owner answered:
"Filling rate should not be limited".

Two work packages, each in its own sub-thread and worktree, with no shared files:

- **WP1:** no cap on a fill. The boiler's feed and the tower's makeup are limited only by their lines. This is a law
  change, so it applies to every world.
- **WP2:** the test world's utilities: fuel-fired shell boilers for the column's steam, and an induced-draft tower, a
  circulation pump and a closed loop for the condenser's water.

WP2 builds alongside WP1. It is judged by its GameTests only after WP1 is merged into its branch, because the start's
waiting time depends on the uncapped fill.

**The owner's decisions (2026-12-10).** These supersede the text below where it differs.

- **D1, both caps:** remove both the boiler's feed cap and the tower's makeup cap ("Both caps").
- **D2, `LEVEL_LOW`:** a plain level alarm for both the boiler and the tower ("reaches low level"). It stands while the
  level is below 0.9 of its level volume, with no condition on the inflow, so a fill from empty raises it until the
  level is reached.
- **D3, the tower's held account:** bounded by 2 cycles of the makeup's plan in force, with a floor of 2 cycles of the
  steady makeup.
- **D4, steam:** saturated steam; no superheater.
- **D5, water:** the intake water's tags in both the boiler feedwater and the tower makeup.
- **D6, the sheet:** **the boilers and the tower loop go on the sizing sheet** ("Put them on the sheet"). This reverses
  section 3's "Scope" and section 4's "Ruled out" line. The sheet now carries:
  - two shell boiler tiles (`ShellBoilerUnit`, heater `fuel`), each with its feedwater feed and its blowdown, and their
    steam joined by a mixer (`MixerUnit`) into the column's steam port;
  - an induced-draft tower tile (`CoolingTowerUnit.INDUCED`, 6 × 8 m cells) whose cold water runs through a circulation
    pump tile into the column's `CONDENSER_IN`, with `CONDENSER_OUT` back to the tower: a recycle, which the solver tears;
  - the tower's makeup and blowdown as the tile models them.

  Size all sizes the boilers, the pump and the lines. The tower keeps the tile's geometry (`CoolingTowerSizing`: no
  Auto), and its cells follow section 3's rule. The rig then builds from the sized sheet, not from sizing in code. The
  bundled "Crude unit (CDU)" example (`src/main/resources/assets/icheme/flowsheet_examples/`), the simulator case at spawn
  and their tests change. The sheet's column now sees the boilers' saturated steam, so its sized results move: state each
  moved reference in the review (`rules/physics.md`, "Results that move").
- **D7, the closed loop on the sheet:** the tower tile gets a basin ("Closed loop"). Today's tiles cannot close the loop: the
  tower tile has only `in` and `out`, no tile sets a loop's flow, and a tear starts from no flow, so the loop would close at
  zero water. So `CoolingTowerUnit` gets an optional `makeup` inlet, an optional `blowdown` outlet and a door number `flow`
  (the circulation, kg/s). A water-only sheet feed on the makeup is the tower's to set: `makeup = flow − (in − E) + B`. The
  blowdown is `treat`'s B as a stream. Size all sets `flow` from the condenser's duty at the 10 K range. A sheet without the
  new ports runs as before, bit for bit. Mass and energy stay exact on the sheet's boundary.
- **D8, the steam row (the main thread's, from D4):** the column door's steam row states the steam the boilers deliver,
  the mixer's outlet temperature from a run of the boilers and their mixer, not the preset's 533.15 K, on the bundled example
  and the world column's design specs.
- **D9, the sheet follows the world ("Sheet follows world"):** the sheet's fired drum states its steam at h_g(T_sat(delivery)),
  saturated at the delivery pressure, as `BoilerOperation` releases it (Q1 B), with the difference in the drum's heat; a
  kettle stays on its set. The sheet's sizing states a fired drum's capacity on the same floor,
  h_g(T_sat(delivery)) − h_f(105 °C), as `BoilerOperation` does (WP2's, accepted by the main thread as part of D9: a kettle
  stays rated on its set).
- **D11, the kettle's steam rule ("Fix the rule", the owner's choice):** `ColumnSides.steam` held a kettle's steam to
  condense above the column's bottoms. A stripped column's bottoms can sit under the kettle's boiling liquid, so steam
  could pass the rule and still be too cold for the kettle. The rule now compares the steam's T_sat with the hottest point
  the kettle's liquid boils at (the bottom tray's liquid boiled by the reboiler's duty, as the sizing rates the kettle),
  plus the kettle's approach, `HeatSides.WATER_APPROACH` (5 K). Below that, the steam keeps its typed flow with
  `column.steam_low`. The kettle gate's steam goes from 100 to 160 bar at 800 K.

Labels: [code] read in the code at `34fe76e29`; [log] read in `run/logs/latest.log` of 2026-12-09 (the test world's sizing
lines); [est] my arithmetic on steam-table values, for the build to check on the network model.

## 1. What the plant does today

- Steam comes from a fluid generator at 5 bar (`SUPPLY`) and 533.15 K, at the end of the column's steam boundary line
  (`Rig.layout`, `line(column, Role.STEAM, …, generator, "steam1")`) [code]. The column's design steam is 330.7 mol/s at
  stage 41 (`column_medium_crude.json`), which is 5.96 kg/s [est]. The sized line is 0.3 m [log].
- The condenser is one exchanger shell, 2.0 × 6.0 m crossflow [log]. Its tubes take water from a generator at 4 bar and
  298.15 K and send it to a void (`Rig.water(Vessel, …)`) [code]. The sized flow is 683.5 kg/s on a 0.6 m line
  (`CrudeUnitPlant.water`, at `DesignBasis.DEFAULT`'s design flow) [log]. Cooling water runs 10 K (`HeatSides.WATER_RANGE`),
  so the condenser's duty is about 28.6 MW [est].
- The pumparound coolers' cold sides carry the crude, so the plant has no other cooling water. Wash water and fuel gas
  come from generators [code].
- The column takes no feed without condenser water: `ColumnCycle` gives `COOLING_SHORT` with share `condenserRoom / duty`
  [code]. Under rule A, a short steam cuts every input in the same ratio. A refused zero-steam solve switches the column
  to rule A (`ColumnOperation`, line 1283) [code]. **So steam and cooling water must both flow before the crude is
  opened.**

## 2. WP1: no cap on a fill

### Physics

A drum or a basin fills as fast as its supply pushes water through its line. A real fill is limited by the pump or the
main and by the line, not by a set share of the rating. The level laws already close the gap over two cycles
(`InventoryControl.target`, horizon `2C`). The caps only shape a fill. In steady operation they never bind: a drum feeds
about `S`, against a cap of `2 S_cap`, and a basin's makeup is about 17 kg/s against a cap of 0.04 of its reference water.

### Changes

1. **`BoilerLaws`:** remove `FEED_BOUND`. `feed(decision, density)` returns `max(0, decision × density)`, or 0 when the
   result is not finite. Drop the `capacity` argument and its caller's (`BoilerOperation`, line 410).
2. **`TowerLaws`:** remove `MAKEUP_SHARE` and `mostMakeup`. `makeup(decision, density)` has no upper bound. The blowdown
   bound (`BLOWDOWN_SHARE`) and the boiler's `BLOWDOWN_BOUND` stay: those are draws, not fills.
3. **`LEVEL_LOW`, boiler and tower.** Both rules lose their meaning once the cap goes. The boiler's (`BoilerOperation`,
   line 412: the level below 0.9 with the feed short of its plan) would stand through every fill, since the plan is then
   far above what the line gives. The tower's (`TowerControls`, line 76: "the makeup at its most") has no most left.
   State one rule for both: **the level below 0.9 of its volume and not rising** over the last cycle, meaning the inflow
   booked does not cover the outflow. A fill that rises raises nothing. A dry supply, a shut valve or a line too small to
   keep up raises it. Record the change in the review.
4. **`TowerCut`, line 327:** a give account above `HELD_CYCLES` cycles of the makeup's most stops the stream that fills
   it. Bound it instead by `HELD_CYCLES` cycles of the makeup's **plan in force**, with a floor of `HELD_CYCLES` cycles of
   the steady makeup, so the bound is never 0 while the basin sits at its level. The rule exists so that a held basin
   island cannot gather the line's water without end. A filling basin's plan is large, so its account may hold that
   much. Write the choice into the review.
5. **The port under a large target.** A feed or makeup void is a `PortPlan` whose boundary valve is regulated to
   `massTarget`. When the line cannot carry the target, the valve should open fully and the flow fall short, as a column's
   feed port does at `FEED_SHORT` [code: the `PortPlan` doc]. **Check this first**, with an empty drum and an empty basin
   on a small line (asking about 1 000 kg/s of a 0.05 m line): the island must not hold, and conservation must stay
   exact. If the target is solved exactly rather than as a bound, stop and report to the main thread before going on.
6. **Overshoot.** With no cap, a cycle that asked for a big fill can overfill before the next decision. Check the level
   over the fill of a 40 t drum on a 0.1 m line at 15 bar, and of a 430 m³ basin on a 0.2 m line at 4 bar. State the
   largest overshoot over the level in numbers. An overfilled drum is not a hold: the level law asks 0, and the release
   and blowdown take it down. Do not add a new rule unless the overshoot reaches the spill or `DRUM_PRESSURE_HIGH`.
7. **Documents:**
   - `steam-generation.md`: the Laws table's Feed row, step 7, the tower bounds row and the TowerCut row's text;
   - `cooling-towers.md`: "Makeup and blowdown";
   - the javadocs ("an empty basin fills in hours, not seconds");
   - the Steam chapter's text, if it names a fill rate (`grep` `guide.json` and the English lang file);
   - `CHANGELOG.md` waits for merge prep.

### Tests

- Edit `BoilerLawsTest`, `TowerLawsTest`, `TowerControlsTest` and `CoolingTowerRuntimeTest`, which use `mostMakeup`.
- Add a boiler fill case to `BoilerOperationTest`: an empty drum fills at its line's rate with mass and energy exact.
- Add a basin fill case: a basin fills through its makeup at the line's rate.
- Then the classes `affected.mjs select --since 34fe76e29` picks, and the GameTest batches `shell-boiler` and
  `cooling-tower` by name (`-PfluidGameTestBatches`).

## 3. WP2: the test world's steam and cooling water

### Scope

- The sizing sheet, the bundled "Crude unit (CDU)" example and the simulator case at spawn **stay as they are**. On the
  sheet the steam stays a feed row and the condenser keeps its water rating. The sheet's tile has no parallel count for
  a boiler, and a tower loop would add a recycle to a run that must be STEADY. This is my choice, open to the owner's veto.
- The utilities are a new nullable part of `CrudeUnitPlant.Options`, `Utilities`, on the pattern of `Preheat` and
  `Desalting`. Only `review(SizedPlant)` sets it, so `Options.REVIEW` (the column gates and the failure-mode plants)
  keeps its generators, and no gate test moves.

### Sizing, in code, on the existing laws

**Boilers (kind `SHELL_BOILER`, `BoilerHeater.FUEL`)**

- The design steam `m` is the sum of the input's steam feeds × the molar mass of water: 5.96 kg/s.
- The capacity per kW follows `BoilerLaws.capacity`: `Δh = h_g(SUPPLY) − h_f(BoilerLaws.FEED_TEMPERATURE)` on the
  network model, about 2 308 kJ/kg [est].
- The total rating is `R = SteamGeneratorSizing.EXCESS × m × Δh`, about 16.5 MW [est]. The largest drum, 3.8 × 9 m, rates
  13.3 MW (`SteamGeneratorSizing.drums()`), so the count is `n = ceil(R / 13.3 MW) = 2`. Each drum is
  `new SteamGeneratorSizing.Size(R / n).shape()` with its heater set to FUEL. `Size.shape()` gives the solid grate's
  shape.
- Each drum holds about 40 t of water at its level (0.69 of the shell) [est].
- Delivery is `SUPPLY` (5 bar). The drum set stays at its default of 10.2 bar, so `P_high` is 11.22 bar. Edit the spec
  through `FluidDeviceSpec.Boiler.withDelivery` in one queued edit, as the boiler page's `BoilerSets` does.
- **Feedwater:** a generator at `BoilerLaws.FEED_TEMPERATURE` (378.15 K, deaerated) and 15 bar, one per boiler. It stands
  for the boiler-water battery limit, as the crude's and the fuel's generators stand for theirs. It is no pump (my choice,
  open to veto). Bore 0.1 m, or the nozzle's largest if smaller: about 19 m/s at 3.8 bar of drop, so roughly 140 kg/s
  for a fill once WP1 is merged [est].
- **Water tags.** A generator's `FluidDeviceSpec.water(catalog)` is pure H2O with no tags [code]. Pure water lays no scale
  (`FoulingLaw`: the water row scales by hardness over `INTAKE_HARDNESS`), and no drum or basin would ever blow down. Give
  the feedwater and the tower's makeup the intake water's contents: hardness 110 mg/kg as CaCO3 and dissolved salts
  110 mg/kg, the `minecraft:water` conversion rule's (`withContents`, as the crude carries its assay's). Then the drums
  scale and blow down on TDS, and the tower concentrates its water to its 550 mg/kg target, about 2.5 cycles. The
  condenser's tube side then fouls at the hardness it carries, about 2.5 times the intake's TEMA row. This is untreated
  water, because the mod has no softener yet. My choice, open to veto.
- **Fuel:** methane at `FUEL_SUPPLY` into each boiler's `FUEL` nozzle, at the bore `fuelBore(R / n)` gives. The fuel port
  is a void at 1.5 bar.
- **Blowdown:** the `DRAIN` nozzle runs straight to a void at the atmosphere.
- **Steam:** each boiler's `VAPOUR_OUTLET` joins one header that runs to the open end of the column's steam line (laid
  with no end, as the feed line is, `toOpen`). The column's steam valve stays where it is, and the header takes the
  sized steam bore, 0.3 m.
- **Saturated steam.** A fired drum's steam leaves saturated at the delivery pressure (Q1 B of the steam batch), 425 K
  instead of the design's 533 K. That is about 233 kJ/kg less, or 1.4 MW less into the column's sump: 2 % of the
  heater's 70.6 MW [est]. Build no superheater. Report the column's bottoms temperature and the stripping against the
  last run, in numbers.

**Tower (kind `INDUCED_DRAFT_COOLING_TOWER`)**

- Pick the cells as the least area `w² × n`, with `w` from 8 to 14 m (even) and `n` from 1 to 8 in one row, that holds
  `m_cw / CoolingTower.DESIGN_LOADING` (2 kg/s per m²). `m_cw` is the condenser's sized water at design flow, which
  already carries the design basis's spare. For 683.5 kg/s that needs 342 m², so 6 cells of 8 m (384 m²): a reference
  water of 768 kg/s and a reference duty of 32 MW, with the spray inlet 7.5 m up. The first estimate here, 3 cells of 12 m
  (432 m²), was not the least area; WP2 found it on 2026-12-10, and the main thread kept the rule's result.
- Shape: `CoolingTowerSizing.Size(INDUCED_DRAFT_COOLING_TOWER, w, 2, new TowerBank(n, 1)).shape()`, with the target at
  its default of 298.15 K.
- **Circulation pump:** one centrifugal pump of about 2 470 m³/h, at most 0.6 m of discharge (3 054 m³/h at 3 m/s,
  `UnitRatings.pumpFlow`). Head is the lift to the spray nozzle (8.5 m above the base at `w = 12`), plus the condenser's
  tube side, plus the loop's piping: about 20 to 25 m [est]. Build it with `PumpSizing.built(Size, Duty)` from that duty,
  with a motor on FE, its own power source, and a data cable from the drive to the pump.
  - **Drive:** `REGULATE_FLOW` at the sized flow (683.5 kg/s at the suction's density). The loop has no valve, so a head
    set gives whatever flow the loop's curve allows, and `COOLING_SHORT` cuts the column's feed in direct ratio to the
    water short. Keep the pump out of `pumps`: `prepareColumnDrives` arms every entry of that list in `REGULATE_HEAD` at
    `DRIVE`. It has its own field, and its motor goes in `motors` and `motorSources` for the power cable only.
- **Loop:**
  - `COLD_WATER_OUTLET` to the pump's suction;
  - the discharge to the condenser's `TUBE_INLET` (every shell's, in parallel, as `Rig.water` lays them);
  - each `TUBE_OUTLET` to the tower's `HOT_WATER_INLET`;
  - every leg at the sized 0.6 m (`laidBores`, as the lines are today).
- **Makeup:** fresh water from a generator at `WATER` (4 bar) and 298.15 K into the tower's `WATER` nozzle, on a 0.2 m
  line (or the nozzle's largest). Once WP1 is merged, an empty basin then fills in about 2 min of play [est].
- **Blowdown:** the `BLOWDOWN` nozzle runs straight to a void at the atmosphere.
- **Fans:** a power source at the tower's terminal (`power(tower)`).

### Layout

The north side holds the spawn and the control yard, so place the utilities **south or east** of the box.

- The boilers stand east of the column, near its steam nozzle (the steam and draws already leave east).
- The tower and its pump stand south-east, near enough the condenser for the 0.6 m loop. The condenser stands north-west,
  so a short loop may put the tower west of the condenser instead. Pick by the loop's length, but keep north clear.
- Grow `Layout.below()` and `above()` to the new extents, with the same margins. The review GameTest's `rig()` searches
  clear ground by box depth, so the box must stay in one piece.

### Rig

- `Rig` gets fields `boilers`, `tower`, `cwPump`, `feedwater` (generators), `makeup`, and `boilerFuels`.
- `steam` and `water` become null when `Utilities` is set. Make every reader null-safe:
  - `Rig.report` (`List.of(feed, steam, water)` throws on a null);
  - the report's water line;
  - `finish()`'s `steam` supply and its `condenserWater` loop.
  `grep` the whole tree for `rig.steam`, `rig.water`, `condenserWater`, `utilities` and `coolingWater`, the GameTests
  included. On 2026-12-10 only `CrudeUnitPlant` read them.
- Every new nozzle gets a line, so `SETTLE`'s `unjoined()` finds none: the four nozzles of each boiler and the four of the
  tower.
- `finish()`:
  - sets the boilers' delivery and resizes every new line;
  - switches on the feedwater, fuel and makeup generators **at once**, so the drums and the basin fill and fire from the
    build;
  - points the voids at the atmosphere, as the others.

### Start (`ColumnTestWorld.Start`)

Add a step `UTILITIES` between `CHECK` and `DRIVE`, in this order:

1. Wire the circulation pump's motor and the tower's fans (call `motorsWired` here; it lays every motor's cable once).
2. Wait for the basin to stand at 0.9 of its level volume or more. Then lay the pump's data cable and start its drive in
   `REGULATE_FLOW`. The suction stands empty until the basin fills, so the drive never starts before.
3. Wait until both of these hold:
   - water flows in the condenser's tubes at half its design flow or more;
   - every boiler's last reading stands at or above its delivery pressure with no `BOIL_DRY`, `NO_FUEL`,
     `NOT_COMBUSTIBLE` or `DRUM_PRESSURE_HIGH`.
   Wait on the pressure, not on a steam flow. Until `rig.start` in `DRIVE`, the header may end at a closed column valve:
   the steam account then fills, the release stops and the steam reading falls to 0. Read what the column's steam valve
   passes before the start, and write it in the review.
4. Reset `waited` on progress, as `FILL` does: a drum's level or pressure, or the basin's level, rising. On a stop, log
   which condition was not reached and the readings.
5. Then `DRIVE` as today.

Update the javadoc's start order, and `ColumnOperationReviewWorld`'s and `ControlYardGameTests`' doc lines that say the
steam and water come from generators. Expected first steam once WP1 is merged: the feed fills about 40 t at about
140 kg/s (5 min of process), then the drum heats from 105 °C to 152 °C at full firing (about 1 000 s of process). That is
about 5 to 6 min of play [est]. Measure it and report the step's ticks.

### Probes before the rest of the build

1. **The column's check with the condenser on a loop.** `rig.complete()` (the multistructure check in `CHECK`) must pass
   with the condenser's tube side on the pump-and-tower loop instead of a generator and a void. Read how
   `AssemblyMatcher` treats a member's utility side first (around line 656: `PortState.UTILITY`).
2. **Steam on the test world's package.** One fuel boiler must deliver steam into a line on the test world's network
   package (`icheme:tjl20_methane`) with no `NO STEAM TABLE` notice. Read the steam batch's `BUILD_REVIEW.md`, WP5
   choice C ("a world's steam line holds on the refinery package"), and the follow-up "cut-unit outlets certify".

Report either one that fails at once, with the reading.

### Shared lists

Find the readers of the rig's shared lists before adding to them: `sinks`, `ends`, `pumps`, `motors`, `motorSources`,
`driven()`, `utilities`, `laidBores`, in `CrudeUnitPlant`, `ControlYard`, `YardStation`, `ControlExamples` and the
GameTests. `finish()` re-specs every sink to the atmosphere. `prepareColumnDrives` arms every pump in `pumps` except the
charge pump. The control yard may list units.

### Verification

- `compileJava`, then the classes `affected.mjs select --since <start commit>` picks.
- After merging WP1's branch into WP2's: one named run of the review batch `review-operation` (`aCrudeColumnRuns`) and one
  of the control yard's batch, through `runReviewWorldServer` (namespace `icheme_review`; see `build.gradle` line 137 and
  `ReviewBatch`). Each runs once. A held seed or a stop is diagnosed from its log, not rerun.
- Report the `column_test_world step=… reached t=… ticks=…` lines; the boilers' readings at `UTILITIES` (pressure, level,
  steam, firing, fuel); the basin's level, makeup, blowdown and fan share; the condenser water's flow and its return
  temperature; and the column's report lines against the last run.
- No final lane, campaign or full suite. A `FULL` line from `select` goes to the main thread.

### Documents

The code guide's `testworld/` row in `README.md` and `verification.md`, if they name the generators; `CrudeUnitPlant`'s and
`ColumnTestWorld`'s javadocs; this batch's `README.md` history. `FORMATS.md` is unchanged: the flag keeps format 1, and no
saved field is added.

## 4. Ruled out

- **A superheater:** not asked. The steam batch keeps superheat to existing coils. The 1.4 MW is reported, not built.
- **A startup steam generator:** the owner chose to fill fast rather than to keep a creative source.
- **The boiler and tower on the sizing sheet:** the sheet has no parallel boiler count, and a tower loop would be a
  recycle in a run that must be STEADY. The bundled example would move. Open to veto.
- **A natural-draft tower:** the smallest is 40 m across, and a refinery's condenser loop runs on fan cells.
- **A boiler feed pump:** a generator at the battery limit, as for the crude and the fuel. It could be a later step.
- **New saved fields:** none. The plant is built from code, and its parts save as every placed unit does.

## 5. Pitfalls

- A void at `P_high` behind a supply at or under it gives no feed. Feed at 15 bar for a set of 10.2 bar. If a controller
  or an edit raises the set, `P_high` follows.
- `SteamGeneratorSizing.Size.shape()` is the solid grate's drum. Set FUEL on the shape, or the boiler waits for items in
  its slot.
- The tower takes flow only through its spray inlet (`againstTower`). The makeup reaches the basin through its hidden
  ports, never by a pipe into the basin's outlet.
- A tower's fans with no FE stop at `fanLimit` 0, and the basin then cools by natural draught only. Wire the fans.
- `Rig.report` and `finish()` dereference `steam` and `water`.
- The circulation pump's suction stands empty until the basin fills, so start its drive in `UTILITIES`, not earlier.
- The box grows. Check that `ControlYard.build` still finds its ground beside the spawn (north), and that the box's
  chunks stay forced (`plant.chunks()`).
