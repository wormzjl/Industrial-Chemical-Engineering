# WP6 survey: the electric desalter

Batch `2026-11-16-solute-reaction-system`, 2026-11-18, on `f84f81576`. A survey: no production code. One probe ran: a test class that was not committed (`tmp/wp6-survey/`: source, output, table script), `./gradlew test --tests ...Wp6DesalterProbeTest --max-workers 4`, 1 test. Paths are under `src/main/java/com/wormzjl/icheme/`.

## Summary

- The plan's rate law fits the existing structure. Two items in the code do not exist yet: a rate `transfer` (today only at once) and a tag-pass term that moves a tag from the cuts to the water.
- The model's own oils give the plan's 90 % of water settled for the medium crude at 120 °C with a 1.19 mm drop. The plan's 1.3 mm gives N 9.96. The heavy crude does worse than audit F4 said: its oil is denser in PR78 than in the tool's Rackett mix.
- The salt on the water leaks out with the water dissolved in the oil: 0.9 % (medium, 120 °C) to 1.3 % (150 °C) of the water's salt per pass. This is the same rule as the open acid-gas finding.
- Five packages. Two of them can start now (the kind, the power); three wait for T3, WP9 and WP8.

## 1. The law's inputs in a vessel

- **Where it is evaluated.** `runtime/fluid/Reactions.java:739` (`vessel`) runs at the cadence on the island's last committed result (`View`, :314). The node gives `state()`, `inventory().geometry()`, `inventory().moles()` and `tags()` (:641-647). The window is read at :729.
- **Oil viscosity and densities.** `Separation.layer` (`science/fluid/network/Separation.java:303`) reads the oil layer and the water layer. Each layer has its volume, density (`PortStreams.phaseDensity`) and viscosity (`model.phaseCarrierViscosity` with the vessel's own particles, `model.particles(tags, moles)`, :291). `Reactions` can call the same reads, because the state and the model are in `View`.
- **Oil height and plan area.** `Separation.numbers` (:207-217) gives the oil layer's height (`geometry.heightAt`) and its plan area at mid height. `H` is the oil layer's height, top less split.
- **Wash ratio.** "What entered over the last slice" is the phase volumes of the pipe transfers (`Separation.plan`, :270-284). `Reactions.View.transfer(pipe)` has the same `PipeTransfer`s, with phase moles for mass (:847-856).
- **How `transfer` works today.** A `transfer` acts at once only: `Reaction.java:275-279` refuses `at_once: false`. `caustic_on_oil` and `caustic_in_water` use two tags and make `salt` on the same carrier (`placement: same`). They are listed (`Reactions.java:747`) and settled after the solve.
- **What the rate needs.** A node term is a loss `k dt N` on every carrier of its first used tag (`TagTransport.java:776`, `react` :1204). A record cannot use and make the same tag (`Reaction.java:46-47`). So "salt on the cuts goes to salt on the water" needs a term with a target carrier. The nearest is `TagPlan.Crack` (:69), a term for one carrier. The new term is: the tag on every cut carrier loses `k dt N` to the node's water carrier.

## 2. The law's table on the mod's own oils

The probe: `FluidTestSupport.networkModel()`, the bundled presets with their stated contents (WP5v particles), 10 bar, 5 % water by mass. There is no gas below 150 °C (at 150 °C, 4e-5 m³ in about 1 m³). Law: `Separation.settling` (5 passes of Schiller and Naumann), `N = v_s · 54 / 0.184`, `E = 1 − exp(−0.05/0.02) = 0.918`. "Settled" is `N/(1+N)`. "Salt (plan)" is `E·N/(1+N)`. "Salt (pass)" is what the tag pass gives with `k = E·v_s/H`: `E·N/(1+E·N)` (see decision 3). The hydrolysable chloride is at half `k`.

| Crude, °C | Oil ρ, μ | Water ρ | d mm | v_s mm/s (Stokes) | Re | N | Settled | Salt plan / pass | Hydr. pass |
|---|---|---|---|---|---|---|---|---|---|
| Medium 60 | 849.7, 4.24 mPa s | 983.5 | 1.3 / 0.5 | 19.9 (29.1) / 3.98 | 5.2 / 0.40 | 5.83 / 1.17 | 85 / 54 % | 78·84 / 49·52 % | 73 / 35 % |
| Medium 90 | 834.8, 2.25 | 965.6 | 1.3 / 0.5 | 28.1 (53.5) / 6.74 | 13.6 / 1.25 | 8.25 / 1.98 | 89 / 66 % | 82·88 / 61·64 % | 79 / 48 % |
| Medium 120 | 818.1, 1.39 | 943.4 | 1.3 / 0.5 | 34.0 (82.7) / 9.41 | 25.9 / 2.76 | 9.96 / 2.76 | 91 / 73 % | 83·90 / 67·72 % | 82 / 56 % |
| Medium 150 | 800.4, 0.98 | 917.1 | 1.3 / 0.5 | 37.1 (110) / 11.3 | 39.3 / 4.62 | 10.9 / 3.33 | 92 / 77 % | 84·91 / 71·75 % | 83 / 60 % |
| Heavy 60 | 909.2, 19.0 | 983.6 | 1.3 / 0.5 | 3.43 (3.61) / 0.53 | 0.21 / 0.01 | 1.01 / 0.16 | 50 / 13 % | 46·48 / 12·12 % | 32 / 7 % |
| Heavy 90 | 898.1, 6.47 | 965.7 | 1.3 / 0.5 | 8.05 (9.61) / 1.38 | 1.45 / 0.10 | 2.36 / 0.41 | 70 / 29 % | 64·68 / 26·27 % | 52 / 16 % |
| Heavy 120 | 885.8, 3.10 | 943.4 | 1.3 / 0.5 | 12.1 (17.1) / 2.36 | 4.48 / 0.34 | 3.54 / 0.69 | 78 / 41 % | 72·76 / 38·39 % | 62 / 24 % |
| Heavy 150 | 872.1, 1.80 | 917.2 | 1.3 / 0.5 | 13.8 (23.0) / 3.03 | 8.68 / 0.73 | 4.06 / 0.89 | 80 / 47 % | 74·79 / 43·45 % | 65 / 29 % |

Without power (0.1 mm): medium 120 °C, N 0.14, 12 % settled, 11 % salt; heavy 120 °C, N 0.03, 3 %.

- A drop of **1.19 mm** gives N = 9 (90 % settled) for the medium crude at 120 °C. The plan's 1.3 mm gives 91 %.
- The medium crude matches audit F4 within 1 point (F4 used the tool's viscosity, which is the game's for this crude). The heavy crude is 1 to 6 points under F4. F4's Rackett density at 120 °C is 844 kg/m³; PR78 gives 886 (`ContentViscosityTest:79-80` states the same gap). So Δρ falls from 74 to 45 kg/m³ between 60 and 150 °C. The stated contents make the heavy oil 0.78 to 0.89 times as viscous as the default (form A).
- The separator's law (`Separation.carried`, :135) is clean at N ≥ 1. With 1.3 mm every row is clean: the heavy crude at 60 °C is at 1.01. With 0.5 mm the heavy crude carries 84, 59, 31 and 11 % of its water.
- The hydrolysable chloride at half the rate: 76 to 83 % for the medium crude. The plan's source says 40 to 50 % for the chlorides other than sodium. Half the rate is too strong at high N (simplification S4).
- **The leak.** `salt` and `hydrolysable_chloride` on the water carrier are `dissolved` (scope LIQUID). The liquid moves of a carrier add its oil-phase and aqueous-phase moles (`TagTransport.java:367`). So the water dissolved in the oil takes its share of the brine's salt out through the oil outlet. In the probe the water in the oil is 0.49, 0.66, 0.88 and 1.29 % of the water (medium crude, 60 to 150 °C). For the heavy crude it is 0.40 to 0.94 %. At 5 % wash and 83 % removal, the oil outlet then has about 17.7 % of the salt, not 17 %. At 3 % wash the leak is 1.7 times larger. This is the same rule as the open finding, and the same fix applies: a `dissolved` tag on the water follows the free water only.

## 3. One drop size or two

- **The seam.** `Separation.plan` passes `DROPS` (:32, 0.5 mm water, 0.2 mm oil) for every vessel (:295). `of(geometry, drops, ...)` (:231) already takes the drops. The desalter needs one change in the dispatch hook: `Separators.dispatch` (`runtime/fluid/Separators.java:35-37`) passes a function from node to drops, built from the node's kind and its store's power. The drops are state: no format.
- **One diameter for both laws.** Both laws can read the same `Drops.water`. Each law computes its own `v_s` and `N`. The salt law never reads `Inventory.carried`, and the separator never reads a tag. So the owner's rule holds.
- **What differs.** The plan gives the salt law 0.1 mm "in any other vessel". The separator gives every drum 0.5 mm. In a drum these are two different drops: the crude's own fine brine against the free water that the feed carries in. In a desalter they are the same drop: the mix valve makes the brine meet the wash water. Decision 1.
- **No power or gas.** The plan and the separator plan 4.1 agree: 0.1 mm water drops, 0.2 mm oil drops. The separator then carries 86 % of the water at medium 120 °C.

## 4. The equipment

- **The kind.** `EquipmentShape.Kind` (`science/equipment/EquipmentShape.java:180`) is saved by name. `DRUM` has 19 switch sites (in `ConstructorColumn`, `EquipmentConstructorScreen`, `EquipmentNetwork`, `DataPorts`, `AssemblyMatcher`, `ShapeRasterizer`, `ShapeRepair`, `VesselPlacement`, `PortMarkings`, the relief and blanket valve geometry, `InstrumentWiring`, `ReferenceShapes`, `EquipmentFilms` and others). `PLUNGER_PUMP`, the newest kind, has 7 main and 5 test sites.
- **Reuse the lying drum with a boot.** Its geometry (`VesselGeometry`, `planArea`), the phase ports and the separator's laws stay as they are. `StructureRegistration.java:386` maps a booted drum's `LIQUID_OUTLET` to `BOOT_HC` and `BOOT_DRAIN` to `BOOT_WATER`. A desalter maps its top oil outlet to `BOOT_HC` and its brine outlet to `BOOT_WATER`. Then `Separation.acts` (:100) applies laws 1 and 2 with no change.
- **New.** A `DesalterDesign` (sized by plan area; 54 m² is a 3.5 m by 16 m drum, inside `MAX_DIAMETER` 10 and `MAX_TANGENT_LENGTH` 64, :114). Also the transformer housing, the electrode grids, the low inlet, the FE terminal cell, and the model and sound (`models-and-sfx`). The drawings are made by `tools/equipment-drawings/`. `rules/equipment.md` also needs a `FlowsheetCatalog` case (DRAWING_ONLY until P5).
- **The store.** `ElectricStores.Kind` (`runtime/fluid/ElectricStores.java:49`; append `DESALTER`) and `kind(id)` (:176). Also `ratedDraw` (:186), `draw(id, W, to)` (:379), which marks a store that runs short as unpowered, and `powered(id)` (:365). An electric still is the nearest consumer (`Kind.STILL`). The store's facts are the ones `ElectricStores` already saves.
- **Formats.** The new kind name goes in the shape facts: shape fields 14 (FORMATS row 19), reserved by the main thread if a number is needed. There is no new fluid facts field: the field (on or off), the drops and `k` are state. Fluid facts stay at 31.

## 5. Status and page

- `ViewBuilder.java:267` adds the store's status to a device's status line. So `NO POWER` comes free. `NO FIELD` is the desalter's word for an unpowered store. `GASSING` is `holdsPhase(state, GAS)`. `NO WASH WATER` is `W` below 0.5 % over the last slice. All three come from the server's view of the committed state.
- **Salt in and out, PTB.** `FluidView.Tank.contents` (`FluidView.java:257-259`, WP9 P1) gives the held stock's `salt` (:299). The outlet's salt is in the held oil (the phase draw takes the vessel's oil). The inlet's salt needs the last slice's inflow tags. These are in the island's tag pass and not on the view today: a `Tank` field, display only, so no protocol number (owner rule, 2026-11-18).

## 6. The simulator's unit

The nearest unit is `VesselUnit` (`science/flowsheet/unit/VesselUnit.java:78`, which calls `SheetTags.phases`, `SheetTags.java:133`, and `PhaseSplit`). `DrumSizing.rate` (`sizing/DrumSizing.java:177`) reads `Separation.numbers` with `DROPS`. A desalter unit needs: `UnitType.DESALTER` (`sizing/UnitType.java:16`), a `DesalterSizing` (N ≥ 9 Must; 110 to 150 °C and 3 to 8 % wash Should), a tile, a port rule and a lang line (`FlowsheetPaletteCoverageTest`, `src/test/.../client/gui/flowsheet/FlowsheetCatalog.java`), and the salt law as a pure function that the world and the sheet share (as `SoluteExchange.speciate` is shared).

## 7. Gates and tests

- `FlowsheetPaletteCoverageTest`, `SizingCoverageTest`, `EquipmentInfoCoverageTest`, `GuideCoverageTest` (new kind). `EquipmentLayoutGoldenTest` and `ProcessUnitTest` (layout). The shape corpus `compat/equipment/shapes-<n>.snbt`. `CertifiedReactionsTest` and the batch's tag tests for a new record. `affected.mjs select` gives the rest.
- Language: only `en_us.json`. Do not run `LanguageFilesTest` or `UnitTextTest`.

## 8. Conflicts and order

| Package | Files | Waits for |
|---|---|---|
| P1 the kind | `EquipmentShape`, `DesalterDesign`, the constructor and screen, `StructureRegistration`, block and model, drawings, a DRAWING_ONLY tile, `en_us.json` | nothing (the equipment lane; check that no thread holds `EquipmentShape`) |
| P2 power and drops | `ElectricStores`, `Separators`, `Separation.plan` (:295 only) | nothing in this batch. `Separation.java` is also on the dynamic-settling packages 1b and 2 (another batch): one line, merge order to settle |
| P3 the salt law | record `desalting` (and the hydrolysable one), `Reaction.Transfer` rate form, `TagPlan` move term, `Reactions.vessel`, `TagTransport`, the leak fix | T3's stages merged |
| P4 the page | `FluidView.Tank`, `ViewBuilder`, `DeviceColumn` and `DeviceMeters` lines | WP9 P2 and P3 |
| P5 the simulator | `UnitType`, `DesalterSizing`, a unit, `SheetTags` | WP8c and WP8d |

Order: P1 and P2 now, on one thread, one after the other. Then P3 after T3, P4 after WP9, P5 after WP8.

## 9. Design choices (my pick in bold)

1. **Drop sizes.** (a) `Drops` gains a third value, the salt law's brine drop: a drum (0.5, 0.2, brine 0.1), a powered desalter (1.3, 0.2, 1.3), an unpowered desalter (0.1, 0.2, 0.1). (b) One water drop for both laws in every vessel: the salt law in a drum then uses 0.5 mm (medium 120 °C in 54 m²: 67 % removed, not 11 %). **(a)**: the plan's physics, and one diameter for both laws in the desalter. The physics does not force this: owner.
2. **Where the salt law lives.** (a) A record `desalting` of law `transfer` with a rate form (`at_once: false`, site law `settling`). It is evaluated in `Reactions.vessel` from a pure `science/solute/Desalting` and applied as a `TagPlan` move term. (b) A vessel law beside `Separation`, applied in the dispatch hook. **(a)**: it keeps the ledger, the window, `reactions.enabled` and the cadence lag the batch already has, and the sheet calls the same pure function. (b) would put tags into the separator, which the owner's rule keeps out.
3. **The rate's form.** (a) One `k = E·v_s/H` on the oil's salt: the tag pass gives `E·N/(1+E·N)`. This is 90 % against the plan's 83 % (medium 120 °C), 48 % against 46 % (heavy 60 °C), and 100 % when the oil stands still. (b) Two pools: the share `1 − E` never moves, so it is exact to the plan's `E·N/(1+N)`. This needs a second amount per tag. **(a)**, as simplification S1: at most 7 points in the table's range. Owner.
4. **Wash ratio.** (a) Water to oil mass entered over the last slice, from `View.transfer`, or of the holdup when nothing entered (plan). (b) Always of the holdup. **(a)**: it is the plan's form, and it reads the same transfers as the separator.
5. **Power.** (a) The plan's `0.3 kW/m² · 2^((T − 100 °C)/40 K)` at the committed temperature, booked at the island's commit as fans are. For 54 m²: 8.1, 13.6, 22.9 and 38.5 kW at 60, 90, 120 and 150 °C. The rated draw (the store's size) is at 150 °C. (b) A fixed draw at the design temperature. **(a)**: the owner asked that temperature acts.
6. **Packages:** as in section 8.

## 10. Simplifications for the owner

- S1: the rate's form (decision 3). Up to +7 points against the plan's table.
- S2: the salt law (`N/(1+N)`, a stirred vessel) and the separator (clean at N ≥ 1) read the same `N` in two forms. At medium 120 °C the oil leaves dry, but 9 % of the brine is not "settled" for the salt. They are not coupled (owner's rule). The effect is only how the two readings appear on the page.
- S3: the leak with the dissolved water (section 2): +0.7 point of the inlet salt at 5 % wash. The fix goes with the open finding.
- S4: hydrolysable chloride at half `k` gives 76 to 83 % (medium crude), against 40 to 50 % in the source. A factor of about 0.1 on `k` would give about 50 %.
