# Steam generation batch: review before the merge to main

Reviewer: Fable (read-only, 2026-12-09). Tip `2c4b598c6` on `claude/advisor-fable-e02a62`; the batch alone is
`git diff 7e4087325 HEAD` (main 0.41.0, merged in at `6b656106c`). Nothing was run. Every claim is labelled **read**
(the code was read for it) or **candidate** (a mechanism or a consequence inferred, not confirmed by a run). Numbers
marked "mine" are hand arithmetic on steam-table values. Paths in the tables are under
`src/main/java/com/wormzjl/icheme/` unless they start with `documentation/` or `src/`.

## Summary

**Verdict: not merge-ready.** One blocker, four important findings, eight minor ones and three notes.

- **F1, blocker (the hold is the authors' record; the mechanism is a candidate, every link read).** The steam line of
  `KettleSteamGameTests` holds from its first slices with "Package ... holds no water", and the build review leaves it
  open. No world run shows a boiler's steam delivered into a line. Candidate cause: the island's compound list is
  formed before the batch that registers the boiler is applied, `BoilerCut` does not yet know the port, and the lookup
  falls to `DesalterCut`, which reads the port by slot number: slot 1, the boiler's steam outlet, is the desalter's
  wash inlet and names nothing. Nothing later repairs the list. Exposure in play is not determined. The blocker stands
  until steam is booked at the far end of a line, whatever the cause.
- **F2, important (read; consequence candidate).** While a tower's basin island is held, parked or suspended, the
  cycle keeps the makeup rate in force. The GIVE account grows without a bound and is planned whole over one cycle on
  release: up to 37 t in 20 s after one process hour on a 10 MW tower (mine).
- **F3, important (read; consequence candidate; an owner choice).** Choice C states a stream-heated drum's capacity on
  feed at 105 °C. Hotter feed raises more steam than the drum may release (8.2 % of the duty stays at 150 °C, mine);
  the drum climbs to `P_high`, loses its bath, falls and repeats.
- **F4, important by rule, tiny in size (read).** The boiler's cycle debits the feed account whole and drops other
  compounds of 1e-6 kg or less per cycle with their enthalpy share and tags: no account, no record, no log line.
- **F12, important (read; effect in game candidate; the coordinator's candidate 2, verified in code).**
  `ControlHosts.inputs` offers the BOILER channels only for a binding's node 0. A kettle registers its tubes first, so
  a steam-service kettle has set-point handles and no channels.
- **Minor, read:** a fuel boiler burns its whole fuel account whatever the firing asks (F6); three gaps in
  `FORMATS.md` (F7); a stale comment and a wrong unit name in a refusal (F8, F9); FLAME_OUT is offered on fired
  boilers and nothing raises it (F13, the coordinator's candidate 1, verified); the water ion product's law reads
  neutral water at 180 °C as pH 5.33, which is what Q7 B's gate patches (F15). **Minor, candidate:** the OVERDRAWN
  and REVERSED guards clamp and log and charge no account (F5); an edit that turns an island vessel into a cut unit or
  back is not handled, and no path to it was found (F14).
- **Notes:** the scale law is slow against play time (F10); the fuel line's island is compiled wet by F1's slot
  accident (F11); a tower's hidden ports raise the makeup from 0.8 to 5 bar with no work, about 4 kW (F16).

Read and found sound (no defect found):

- Conservation in the rest of the boiler's cycle, the kettle heats, the tower's accounts and the ledger's removal of a
  unit's holdings (not the solid fuel's `heatLeft`: the WP4 row). Clamps in steps 4 to 6 are bounded by their laws.
- Saves and formats: facts schema 37 behind the `optional` mark, state format 57, shape fields 20 by name,
  `icheme-41`, and a corpus image for each change.
- Engine schedule: edits are queued registration edits, views come from the published snapshot, unit cycles run at
  their 100-tick cadence from `ports.decide()`.
- The certified-replay cap and the tower's deadband wake; the save order (the one save route materialises first).
- Main's 0.41.0 against the batch: the same `owedOverSlice` arithmetic as WP6's `owed`, no double take at a kettle's
  shell, no circular wait, and the junction placeholder rule agrees with the mint rule.

Known open points: four verified (WP4's texture aside), one in part (save order verified, the two rates not
reproduced), one not determined (the desalter outlets' churn needs a run), one not checked (the power case's post).

What decides the merge: F1 fixed and shown by the kettle GameTest asserting steam booked at the far end of its line;
F2, F4 and F12 fixed in their stages (all small); F3 chosen by the owner.

## Findings

| Id | Severity | File:line | Defect | Physics or rule broken | Failure scenario | Proposed fix |
|---|---|---|---|---|---|---|
| F1 | blocker | `runtime/fluid/PhysicalRegistry.java:692,704`; `runtime/fluid/BoilerCut.java:70,291,347,376`; `runtime/fluid/FluidWorldAuthority.java:3140-3142`; `runtime/fluid/DesalterCut.java:40,391,522`; `runtime/fluid/FluidDeviceSpec.java:278`; `science/fluid/thermo/NetworkPhaseEngine.java:68` | **The hold is the authors' record; the mechanism is a candidate, each link read.** The island's compound list is formed (692) before the batch is applied (704). `BoilerCut.mine` (291) answers only for a boiler that is active or has a unit (70), so in the boiler's own batch `portCompounds` (3140-3142) falls to `DesalterCut.compounds` (522). `DesalterCut.mine` (391) reads the port by identity and slot alone: slot 1 (boiler STEAM) is the desalter's WASH, an inlet (40), and names no compound. Slot 2 (BLOWDOWN) reads as OIL and gets Water by accident, which fits a hold on the steam line only. A void at the line's end is a nitrogen charge whatever its composition (278), so nothing names Water and the island's model is dry. Nothing grows it later: a dry model's `components()` still ends in water, so `give` (347) plans the steam and `growOutlets` (376) finds Water on the list. | Thermo validity: holds are only for capability limits. The steam enters a dry island and `NetworkPhaseEngine.basis` throws "Package icheme:refinery holds no water" (68). The boiler cannot deliver its product. | Recorded: `src/fluidGameTest/.../KettleSteamGameTests.java` (kettle and lines placed in one call) holds the steam line "from its first slices"; the account fills, the release stops, the drum stands above `P_high` (the test's javadoc; `BUILD_REVIEW.md:1059-1066`; `README.md:170-171`). Exposure in play is not determined: whether a boiler placed onto an existing steam line, or its own nozzle stubs, are compiled in the boiler's batch was not read. Candidate: a reload cures it (the facts rebuild names Water, `runtime/fluid/FluidFacts.java:1113-1120`), so one world would run differently before and after a save. | In the list-formation stage: name a unit port's compounds from the registrations the compile itself holds, so the unit's kind decides and never the slot number; `DesalterCut.compounds` answers only for a desalter's port, and the slot fallback goes. Give boilers the tower's `stage()` then `install()` order (`TowerCut.java:349-358`). In the phase stage: water planned into a dry island queues a new revision of the port, as `growth` does for any other compound; it is never a hold. A check that decides the mechanism: the same world with the steam line placed in a second call should not hold. The blocker stands until the kettle GameTest asserts steam booked at the line's far end, whatever the cause. |
| F2 | important | `runtime/fluid/TowerCut.java:185,199-200,322,326,328`; `runtime/fluid/IslandCoordinator.java:773` | **Read; consequence candidate.** `through` is true for a held, parked or suspended island (773), so the tower's cycle runs. It moves MAKEUP into GIVE (322), finds no sample at the tick and returns with the rates in force (326). The makeup void keeps planning `run.makeup` (185); the GIVE generator on the stopped island gives nothing. GIVE has no bound; OUT has `BLOWDOWN_HELD`, but that test sits after the return (328). When the island solves again, GIVE is planned whole over one cycle (`TAKE_MARGIN*basis/cycle`, 200). | A makeup valve closes on a basin that takes nothing. Mass stays on its account, so conservation holds; the behaviour does not. Mine: 10 MW tower, about 256 kg/s circulating, most makeup 0.04 x 256 = 10.2 kg/s; one process hour stopped = up to 36.9 t (about half at a normal makeup rate); over one 20 s cycle = up to 1840 kg/s into the basin. | The cooling-water loop holds for an hour with the makeup line live. On release the basin is given up to 37 t in one cycle: an overflow, or a new hold on the same island. | In the cycle's account stage, before the sample test: GIVE above `HELD_CYCLES` cycles of the most makeup sets the makeup in force to 0, as OUT above its bound stops the blowdown; one rule for both give accounts, in one place. GIVE then holds at most three cycles of the most makeup (612 kg here). The standing rates stay for a cycle with no sample, so a load keeps its rates (the WP7 row). |
| F3 | important | `runtime/fluid/BoilerOperation.java:335-336`; `science/fluid/network/BoilerLaws.java:16,55-58,64-68` | **Mechanism read; consequence candidate.** For PROCESS and COLUMN heaters the rating is the duty just taken (335) and `S_cap` is that duty over `h_g - h_f(105 °C)` (336). The steady release cannot pass `S_cap`: the steam account is topped to `2 C S_cap` and the port gives half of it per cycle. No firing law absorbs a difference, because the stream sets the duty, and `S_cap` follows the duty, so the gap is the same at every load. | Energy balance at 10 bar (mine): `h_g` 2778, `h_f(105 °C)` 440, `h_f(150 °C)` 632 kJ/kg. Duty Q raises Q/2146 of steam from 150 °C feed; `S_cap` is Q/2338: 8.2 % of the duty stays in the drum. The gap opens at 105 °C feed with no blowdown, at about 108 °C with a 3.8 % blowdown. | 3 MW kettle, 7 t of drum water, 150 °C feed from a condensate return or an economiser: 246 kW surplus; 10 to 11 bar takes about 129 MJ, about 9 min of process time. At `P_high` the bath is withdrawn (Q2), the drum falls, the bath returns: a saw-tooth with DRUM_PRESSURE_HIGH at steady duty. | Owner options (it rests on the owner's choice C). Option 1: state a stream-heated drum's capacity on the latent heat at the drum's set, `h_g - h_f(set)` (2015 kJ/kg at 10 bar; covers every feed below saturation, 16 % room at 105 °C). Option 2: on the cycle's own feed enthalpy (exact, moves each cycle). Option 3: keep it and state the limit in the notice. Option 1 is recommended. |
| F4 | important (rule); size at most 1e-6 kg per cycle | `runtime/fluid/BoilerOperation.java:303,308-309,313-321` | **Read.** The feed account is debited whole (303). Water and `energy*(1-share)` go to the drum (308-309); the other compounds' tags are split off (313-314). The other compounds reach the steam account only if they pass `TRACE_KG` (316). At or below it their moles, `feed.energy()*share` and the `passing` tags go nowhere: not the drum, not the steam account, not booked destroyed, not logged. | Conservation of mass, energy, components and tags stays exact; a dropped quantity is a defect. | Feedwater with 1e-8 kg/kg of a hydrocarbon, 28 kg of feed per cycle: 2.8e-7 kg per cycle vanish, 5e-5 kg per process hour, and the ledger's balance leaves the inventories by that much (mine). | In step 1: pass every non-zero amount to the steam account; keep `TRACE_KG` for the notice only. The special case goes. |
| F12 | important | `runtime/control/ControlHosts.java:97-101,646-650,654-655,677-685,706-709`; `world/level/block/StructureRegistration.java:219-228` | **Read; effect in game candidate (the coordinator's candidate 2: verified in code).** The BOILER group is offered for `binding.node(0)` (647), or for a data-port host that has no binding (648-650). `boilerChannels` returns none unless that node is a boiler unit (706-709). A kettle places its tube sides at its first nodes and its shell at `nodes.get(sides.size())` (219-228), and a binding's host is its first node (97-101): node 0 is a tube side. The handles' lookup (`unitRecord`, 677-685) and the tower's channel (654-655) scan every node; the boiler's channels do not. Whether a data port can take the shell's own identity as its host was not read. | Plan 3.9: one channel set for every boiler kind. | A steam-service kettle (WP5): the DCS can set its drum pressure and its TDS target and reads no level, pressure, TDS, flow or alarm from it; a beacon cannot be bound to its BOIL_DRY. A column's pumparound kettle (WP6) was not read. | In `inputs`: find the drum as `unitRecord` does, the binding's first node that is a boiler unit, through one helper for handles and channels; the node 0 case goes. |
| F5 | minor | `runtime/fluid/BoilerCut.java:440,449`; `runtime/fluid/TowerCut.java:267,275` (the pattern: `runtime/fluid/DesalterCut.java:568,578`; `science/plant/port/PortAccounts.java:115-119`) | **Read; occurrence candidate.** REVERSED (a void port's transfer back into its island) and OVERDRAWN (a generator gave more than its account held) clamp the account, count and log. The island's side has its EXCHANGE record; no account is charged for the difference. | A clamped quantity that is only logged is a defect. A fill no source is charged for is one `MINT` boundary record. | None found by reading: the plans' `TAKE_MARGIN` and caps are built against both, and the tests assert both counters are 0 (`src/test/.../BoilerCutTest.java:159-160`, `CoolingTowerRuntimeTest.java:322`), which is why this is minor. If one fires in a world, the island holds mass no account gave. | In the shared debit (`PortAccounts.take` and its three callers): book the clamped moles as one `MINT` record at the port; keep the counters for the gates. |
| F6 | minor | `runtime/fluid/FuelBoilerHeat.java:80-93` | **Read.** `give` burns the whole FUEL account and returns efficiency x heating value x kg (93), whatever `wanted` asks. Fuel taken at an earlier, higher firing is burnt whole in the next cycle that fires. Bounded by one cycle's fuel. | A burner burns what the firing asks. 3 MW: one 20 s cycle of fuel is 60 MJ, about 1.9 K on 7 t of water, about 0.45 bar at 10 bar (mine); under the 1 bar to `P_high`. | Full fire, then the steam demand stops: the next cycle asks 10 % and gives 100 %. | In `give`: burn at most `wanted` over efficiency x heating value; the fuel port asks the firing's fuel less what the account holds. |
| F7 | minor | `documentation/reference/FORMATS.md:12,19,62-63` | **Read.** Line 19 (shape fields 20) names `Service` and `BoilerHeater` and not `CoolerKinds`, which `world/level/block/entity/ColumnDesignTags.java` writes. Lines 62-63 are two `icheme-41` paragraphs. Line 12 names `BoilerUnit.State` and not `TowerUnit.State` (line 13 names both). | A batch that changes a format changes its row in the same commit. | A later batch reads row 19 and reuses or misses the tag. | Three edits in the merge-prep commit: add `CoolerKinds` to line 19, one `icheme-41` paragraph, `TowerUnit.State` on line 12. |
| F8 | minor | `runtime/fluid/TowerControls.java:14`; `runtime/fluid/TowerUnit.java:26`; `runtime/fluid/TowerCut.java:258` | **Read.** The class comment says "Engine state, never saved". The last decision's sample is saved in `TowerUnit.State.sample`; the one lost at a save is the tick's sample `Run.sample` (258). | A comment states the opposite of the saved layout. | The next change to the tower's save follows the comment. | Correct the comment: which sample is saved and which is engine state. |
| F9 | minor | `network/FluidNetwork.java:1121` | **Read.** The safety valve's refusal reads `spec.pressureSet()`, which is now also a boiler's stored drum set, and its text names "the desalter's pressure control set". | A refusal names the wrong unit. | A player sets a boiler's safety valve below its drum set and is told about a desalter. | Name the unit's pressure set in the text. |
| F13 | minor | `runtime/fluid/EquipmentAlarm.java:53`; `runtime/control/BuiltInInputs.java:405-411`; `runtime/fluid/Flares.java:51`; `runtime/fluid/FuelBoilerHeat.java:85,90,98`; `runtime/fluid/SolidBoilerHeat.java:38` | **Read (the coordinator's candidate 1: verified).** FLAME_OUT is in `EquipmentAlarm.BOILER` (53) and offered as an alarm channel on fuel and solid fired boilers (407). In all of `src/main/java` only a flare raises it (`Flares.java:51`). The boiler heats raise NO_FUEL or NO_POWER through `lacked`, also for fuel that arrives and does not burn (`FuelBoilerHeat.java:90`). | A channel is offered that can never read true. | A player binds a beacon to a fuel boiler's FLAME OUT. Nitrogen reaches the burner: the boiler shows NO FUEL and the beacon stays dark. | In the heat's `lacked` stage, one of two. Option 1: raise the fired heater's existing NOT_COMBUSTIBLE at `FuelBoilerHeat.java:90`, keep NO_FUEL for an empty account (85), and drop FLAME_OUT from `BOILER` and `boilerAlarms`. Option 2: raise FLAME_OUT there and offer it on fuel boilers only. Option 1 reuses the heater's alarm for the same state. |
| F14 | minor | `runtime/fluid/PhysicalRegistry.java:588,638-642`; `world/level/block/StructureRegistration.java:344-347`; `runtime/fluid/BoilerCut.java:193` | **Candidate; no path to it found.** An edit whose old or new registration is a boiler unit skips the contents step (588). Vessel to unit: the vessel's node is left out of the compile (638), nothing books it destroyed and the unit starts empty (193). Unit to vessel: no node exists for the vessel and the compile throws "Topology event reached boundary ... outside the islands it fenced" (642). The one writer of such an edit is the kettle's restate, where the shape's service decides `withBoiler` (344-347). A built kettle's service was not found to change in place: the constructor's `Field.SERVICE` edits a design (`network/EquipmentNetwork.java:243`). | Conservation; never discard a fact (a vessel's contents). | If a built reboiler kettle holding liquid is ever restated in steam service, its shell's liquid leaves the world with no record; the reverse stops the registry's apply with an exception. | In the edit stage (`Placement.edit`'s validation): refuse an edit that changes a registration between an island vessel and a cut unit, for the desalter and the boiler alike; a service change is then a rebuild. One rule in place of two unhandled cases. |
| F15 | minor | `src/main/resources/data/icheme/materials/reactions/water_ionisation.json:9-14`; `science/reaction/Reaction.java:406-408`; `science/integrity/CorrosionLaw.java:116` | **Read; arithmetic mine; water's real value recalled, not checked against a source.** Water's ion product is a constant-slope law stated on 25 to 100 °C (its source line: pKw 13.24 at 50 °C, 12.04 at 100 °C): Kw = 1e-14 exp(-6710 (1/T - 1/298.15)). At 180 °C it gives pKw 10.66 and a neutral pH of 5.33; water's pKw there is about 11.4 (neutral about 5.7). Neutral water so reads under the chloride law's 5.5 onset above 157 °C, and Q7 B's `strongAcid` gate exists to stop that. The data file predates the batch; the gate is the batch's. | Physics first; a fix goes in the stage it belongs to. The gate patches a reading and leaves the law's extrapolation. | Hot neutral boiler water reads acid. With the gate, the first trace of strong acid steps the rate from 0 to 0.42 mm/y at 180 °C (the Q7 B row). | Owner options. Option 1: the chloride law reads the pH against neutral at temperature (pH + 7 - pKw(T)/2); the gate goes and the Kw law's absolute error stops mattering. Option 2: a Kw law with curvature (a data change with a new `water_ionisation` revision); the onset still sits 0.2 pH under neutral. Option 1 is recommended. |
| F10 | note | `science/fluid/network/BoilerLaws.java:34,36`; `science/equipment/ShellBoilerDesign.java:37` | **Read; numbers mine.** With κ 0.015, 110 mg/kg feed hardness, the 3000 mg/kg blowdown target and the rated 26 kW/m², 28 % of the incoming hardness lands on the wall: 1 kg/m² (5e-4 m²K/W) after about 775 process hours, and a 540 °C mid-wall at the 200 kW/m² peak after about 2230 h. | None broken. With the time factor 4 that is about 190 real hours of firing before FOULED. | A player never meets scale, so the softener never matters. | For the owner: keep, or state κ on the design's time scale. No change proposed inside the batch. |
| F11 | note | `runtime/fluid/DesalterCut.java:40,391,522` | **Candidate.** By the slot accident of F1, a boiler's FUEL port (slot 3) reads as the desalter's BRINE outlet in the boiler's own batch, so the fuel line's island is named Water it never holds. | None broken; a wet model on a dry gas line costs solver work. | A fuel gas line compiled with the boiler. | Falls away with F1's fix. |
| F16 | note | `runtime/fluid/FluidWorldAuthority.java:1117-1158`; `runtime/fluid/TowerCut.java:181-205` | **Read; numbers mine.** A tower's makeup is taken by a hidden void at 0.8 bar and given into the basin's island by a hidden generator at 5 bar, at the account's own energy. Mass and energy are conserved; the pressure rise has no pump and no work on any account. The blowdown pair has the same form. | A small physics simplification goes to the owner with its number: (5 - 0.8) bar over 1000 kg/m³ = 420 J/kg, 4.3 kW at the 10.2 kg/s most makeup of a 10 MW tower. | A low-pressure intake line feeds a tower's spray with no makeup pump. | For the owner: accept it with this number in the batch review, or give at the pressure the makeup arrived at. No change proposed inside the batch. |

## Known open points

| Point | Result |
|---|---|
| Q7 B's gate is a step | **Verified (read; arithmetic mine).** `science/integrity/CorrosionLaw.java:116` opens on `strongAcid` (net strong acid above 0, alkalinity not in it) and pH at most 5.5. The code's own Kw law reads neutral water under 5.5 above 157 °C (5.33 at 180 °C, F15), so the first trace of strong acid at 180 °C steps the rate from 0 to 2.5 x 10^(-0.35 x (5.33 - 2.25)) x 2 = 0.42 mm/y. The proposal is F15's option 1: read the pH against neutral at temperature; the gate is then not needed and the rate is continuous. |
| Desalter oil and brine outlets certify, then refuse | **Not determined.** It needs a run. Nothing read contradicts the authors' measure (one certificate issued and ended per hour). |
| WP4: fuel and electric heat on no energy account; flue leaves out solid fuel mass; item texture | **Verified (read); the texture not checked.** `runtime/fluid/FuelBoilerHeat.java:88,93`: the fuel is booked destroyed and its heat appears in the drum with no record; the electric elements debit the store by the draw and give 0.99 of it; the solid fuel's `heatLeft` is not booked when a boiler is removed (`runtime/fluid/WorldTopologyLedger.java:690-693`). It is the fired heater's convention (`Burners.perKilogram`): the same gap and no new one. Flue: `runtime/fluid/BoilerHeaters.java:66-67` gives a solid fuel a fuel flow of 0, about 8 % of the stack flow on coal (mine). |
| Drum water volume uses the 2:1-head volume | **Verified (read).** `world/level/block/StructureRegistration.java:145` passes `shape.volume()`, and `science/equipment/EquipmentShape.java:1200-1210` gives a shell boiler the cylinder plus two 2:1 heads: D/(3L) more, 13 to 14 % on the three layouts; the tubes are not deducted. A 2.6 m by 6 m shell: 36.5 m³, about 25 m³ of water at the level, against about 16 m³ in a fire-tube shell (mine). The effect is thermal inertia, not conservation. It stays an owner decision. |
| Mid-cycle load: 0.252 against 0.682 kg/s; save order | **Save order verified (read); the two rates not reproduced.** `runtime/fluid/FluidWorldAuthority.java:2772` takes `coordinator().snapshots()` (materialises every certified island, `runtime/fluid/IslandCoordinator.java:723`) before `topology.snapshot()`, and `capture` is the only save route (line 184). `ColumnRunTest` (1204-1212, 1557-1564) and `ColumnTagsTest` (678-686) encode `world.ledger.snapshot()` alone: their round trip skips that step, a fixture difference and no game path. They should save through the authority, or call `materialiseAll()` (line 404) first. |
| Electric shell boiler's power case on its own post | **Not checked** (models were not read). The build review states it with its reason (`BUILD_REVIEW.md:1881-1883`: no free cell from a saddle for the second gland's lead). The owner's rule on service cases decides it. |
| WP7: tick sample lost at a save; salts law follows the inventory | **Verified (read).** `Run.sample` is set in `booked` (`runtime/fluid/TowerCut.java:258`) and is not in `TowerUnit.State`; after a load the pending cycle returns at line 326 with the rates in force, one cycle of 20 s, bounded. The same return is F2's cause where the island stays stopped. The salts law is built as stated: `runtime/fluid/TowerControls.java:58` targets `target x liquidWater`, the inventory law on the salts held. |

## Checked, no defect found (read)

- Facts: `FluidFacts.SCHEMA = 37` (`runtime/fluid/FluidFacts.java:47`); the spec's seven boiler fields, the boiler and
  tower sections and the fuel slot are read after the record's `optional` mark; the heater is saved by name.
  `BoilerFacts.fuelStack` is a last field written only when it holds something: a field appended after it needs care.
- State: format 57 holds `BoilerUnit.State`, `TowerUnit.State`, the streak and the port reads; no reader for 56.
  `IslandScheduler.Kind.BOILER_CYCLE` sits mid-enum (`runtime/fluid/IslandScheduler.java:35`); it is state under a new
  format number.
- Shape fields 20: `Service`, `BoilerHeater` and `CoolerKinds` by name, an unknown name reading the default.
- Corpus: `src/test/resources/compat/fluid/schema-37-boilers`, `schema-37-boiler-slot`, `schema-37-towers`,
  `compat/equipment/shapes-20.snbt`, `compat/layouts/layouts.txt` (the towers' new cells, three shell boilers).
- Engine schedule: `FluidNetwork`'s boiler sets and tower TDS are queued registration edits; towers poll
  `nextCycle <= now` each tick (one comparison per tower) and calculate only at their cycle.
- Replay cap: `runtime/fluid/Certificates.java:52`, `runtime/fluid/IslandCoordinator.java:1246,1386`,
  `runtime/fluid/TowerCut.java:167-171`. Boilers need no cap: their accounts are read as of the tick from their logs.
- 0.41.0 (`git diff c8db37fe0 7e4087325`): `ColumnOperation`'s `owedOverSlice` on every utility side against WP6's
  `owed`, `serves` and `kettleTakes`; `PassiveStepSolver`'s changes and the batch's port generator sit in separate
  regions.

## Not covered

- Anything that needs a run: the hold of F1 itself, the desalter outlets' certificates, the two mid-cycle rates, every
  GameTest's result, the hold-fuzz changes.
- GUI pages (boiler, tower, WP8's control pages beyond `ControlHosts.inputs`, `unitRecord` and `unitHost`), tutorial
  texts and lang files (translation-gated failures ignored, as told).
- Models, drawings, sounds, the item texture, the power case's post.
- The process simulator's sizing (WP9) and `ShellBoilerDesign` beyond its volume and rating constants.
- WP1 and WP2 data (conversion rule contents, tag data, `StockContents`); WP12 beyond `Releases` (`SoilWater`,
  `GroundSnapshot`, the pollution store's `tag:<id>` names).
- `StructureRegistration` beyond lines 120-236 and 332-352: the refresh of placed boilers and towers (a tower placed
  before the batch rebuilt to the new layout), and whether a structure's nozzle stubs register in its own batch (F1's
  exposure in play). `ControlHosts.unitPlan`.
- Test code, except the lines cited.
- `BUILD_REVIEW.md` outside lines 368-762, 922-1078 and 1702-2045; plan sections other than 0, 3, 7, 8 and 8a.

## Dispositions (main thread, 2026-12-09)

| Finding | Disposition | Where |
|---|---|---|
| F1 | Fixed: a unit port's compounds from the compile's own registration; water into a dry island grows the port. Steam booked at the line's far end in three GameTests | WP7 `d3ece924e` |
| F2 | Fixed: a give account above `HELD_CYCLES` stops its stream | WP7 `d3ece924e` |
| F3 | Fixed, option 1: a stream-heated drum's cap on the latent heat at its set; the calculator's kettle rows match | WP4 `07eb3823a` |
| F4 | Fixed: every non-zero amount passes to the steam | WP4 `07eb3823a` |
| F5 | Fixed: a clamp booked as MINT; then its mirror, a generator's return credited to its account (RETURNED), decided after this review | WP7 `d3ece924e`, `a75a745dc`, `4c1bd1f22` |
| F6 | Fixed: the burner burns what its firing asks | WP4 `07eb3823a` |
| F7 | Fixed in FORMATS.md | WP11 `aa98db466` |
| F8 | Fixed (`TowerControls`' class comment; `TowerUnit` unchanged) | WP7 `d3ece924e` |
| F9 | Fixed: the refusal names the drum set on a boiler | WP8 `3c88df299` |
| F10 | Owner note: κ slow | README open items |
| F11 | Falls away with F1's fix (the port's kind no longer read by slot) | WP7 `d3ece924e` |
| F12 | Fixed: a kettle's BOILER channels found at its shell | WP8 `3c88df299` |
| F13 | Fixed, option 1: NOT_COMBUSTIBLE replaces FLAME_OUT on boilers | WP4 `07eb3823a` |
| F14 | Fixed: vessel to cut-unit edits refused (`Placement.refuseUnitChange`) | WP7 `d3ece924e` |
| F15 | Kept for a later package (pH against neutral at temperature moves every hot acid reference) | README open items |
| F16 | Owner note: the makeup pump's 4.3 kW not drawn | README open items |

Verified by the threads' targeted runs, the final lane at `4c1bd1f22` and the second lane's selected reruns, and read
by the main thread at each merge.

## Fable re-read of the fixes (2026-12-09, `0d6606a6c..f14dfbd16`, `src/main` without `lang/`; read only)

Verdict: no blocker. F1 to F9 and F11 to F14 closed (read); F5's mirror closes moles, energy and tags for the boiler and
the desalter (the energy is the booking's signed sum; components netted per booking, so no double credit with MINT; tag
directions as `TagTransport`). Saves, formats and the engine schedule untouched by the fixes. Whether a generator port
books reverse flow in a sound run is not settled: no run has logged RETURNED.

| Id | Severity | Where | Defect (read unless marked) | Disposition |
|---|---|---|---|---|
| G1 | important, latent | `TowerCut.java:275,290`; `TowerUnit.java:26-28`; `TowerControls.java:69` | A net return at the makeup-give port makes `run.given` negative; `TowerUnit.State` then throws on save, uncaught on the booking path. Reaching it needs the basin above the makeup generator's 5 bar (candidate) | Fixed `a50b6382b`: `given` signed in the state stage, the level law on the signed net volume; a 20 kg return saves, loads and decides |
| G2 | important by rule | `BoilerCut.java:425,451`; `DesalterCut.java:552,583`; `TowerCut.java:239,273` | A return's solids are debited from the generator's account instead of credited (up to 2 S, no record); only on a return | Fixed `a50b6382b`: solids by direction in `PortAccounts.solids` and `give`; a return with solids closes exactly |
| G3 | minor | `BoilerCut.java:246`; `DesalterCut.java:304` | The cycle's own clamps (`moved`) book no MINT | Fixed `a50b6382b` |
| G4 | minor | `WorldTopologyLedger.java:707-713`; `PortAccounts.java:164-168,196` | `minted` carries moles only; a clamp's tags and a void's back-flow tags have no record (both counters 0 in every run, reported) | Owner note |
| G5 | minor | `BoilerCut.java:379-387,403-409`; `FluidFacts.java:1113-1118` | The steam and blowdown islands name the FUEL account's compounds (solver cost, no conservation error) | Owner note |
| G6 | minor (cleanup) | `BoilerCut`, `DesalterCut`, `TowerCut`, `PortAccounts` | Methods dead since F1, orphaned javadoc, `HELD_CYCLES`' javadoc | Fixed `a50b6382b` |
| G7 | note | `ColumnOperation.java:1964-1976,2013`; `Stills.java:563` | The column and the still are not on `give` and `tagsMoved` | Later package (owner note) |
| G8 | note | `PortAccounts.java:164-168,196-197` | The mirror also acts in normal runs: an account-row debt at a void, a generator giving a debt, now with the right sign. Final lane after the mirror: chain-100 exact, GameTests green, campaign as 0.41.0 (reported) | Stated here |
| G9 | note | `TowerCut.java:326-333` | A makeup held by F2's bound raises no alarm | Owner note |
| G10 | note | `BoilerOperation.java:342-343` | Option 1's cap: a feed above saturation at the set (10 bar, 200 °C) raises Q/1926 against the cap's Q/2015, 4.6 % of the duty left in the drum | Owner note (option 1's stated limit) |
| G11 | note | `Placement.java:305-308`; `StructureRegistration.java:347,761` | F14's refusal is uncaught on the structure refresh; no refresh flips a unit today | None now |

Not covered: anything that needs a run; whether a port's valve passes a reverse drive; the desalter's and tower's
return branches and the dry-island growth path have no run or test; the alarm and channel reader; `lang/`, GUI, models.
