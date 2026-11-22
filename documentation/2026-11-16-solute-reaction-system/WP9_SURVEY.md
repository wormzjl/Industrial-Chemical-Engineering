# WP9 survey: the device pages show a stock's contents

Read-only survey, 2026-11-18, on the batch branch at `cab8eed3f`. No run, no code change. Paths are under `src/main/java/com/wormzjl/icheme/` unless named. Plan: [SOLUTE_REACTION_PLAN.md](SOLUTE_REACTION_PLAN.md) 5.6 item 5 and section 15, row WP9.

## 1. A device page's data

- The server builds one `FluidView` per device at its island's 100-tick bucket: `FluidPresentation.flush` (`runtime/fluid/FluidPresentation.java:189`) calls `ViewBuilder.view`. A vessel's `Tank` comes from `TankOutlets.tank` (`runtime/fluid/ViewBuilder.java:253-254`, `runtime/fluid/TankOutlets.java:49-64`) and reads the committed graph only.
- The menu entry is cached in `publishedMenuData` (`runtime/fluid/FluidWorldAuthority.java:2071`). A menu open replays it. The live payload is the `FluidView` as Gson JSON (`network/FluidNetwork.java:71,216,363`).
- So the contents go into `TankOutlets.tank` beside `carried`, the precedent of the separator batch (`FluidView.java:256-288`). No handler and no menu open computes anything.
- Stocks with tags: every network node's `Inventory.tags` (`science/fluid/network/PassiveNetwork.java:214-219`), so tanks, drums, the separator and the reflux drum, and junction buffers (`PassiveNetwork.java:127-135`). Only a `RESERVOIR` view has a `state` and a `tank`.
- A pipe, a filter and a heat side show a stream: `PipeInfo.contents` and `Heat.ports` (`FluidView.java:309,408`). They carry moles, no tags. The tag pass keeps per node boundaries only (`science/fluid/network/TagTransport.java:57`), so a stream's contents would need a new per pipe tag flow. That is not in WP9.

## 2. What a stock knows, row by row

- `TagSet` is kg per `[tag][carrier]` on the island's compounds, then the water (`science/solute/TagSet.java:5-12`). Accounts may be negative (a debt). `total(t)` is at `TagSet.java:64`. There is no `perKg` or `mol` on `TagSet`. `Integrity.Contents` has both privately (`runtime/fluid/Integrity.java:202-217`).
- A null `tags` is the default profile: `model.tagModel().defaults(moles)` (as in `runtime/fluid/FluidDeviceSpec.java:169`). The axis is the island model's `tagModel()` (as in `Integrity.java:708`).
- 20 records are bundled (`data/icheme/materials/solutes/`): the plan's 13, `asphaltene_cores` and six `*_account`. The cracking plan adds `cracked` and `hydrogen_given` (`THERMAL_CRACKING_PLAN.md:67`).
- pH: `Speciation.acidSidePh` (`science/solute/Speciation.java:95-115`), called by `CorrosionStandard.digest` (`science/integrity/CorrosionStandard.java:159-162`) with the inputs `Integrity.digest` makes (`Integrity.java:871-890`). The result goes into `CorrosionDigest.ph` (`science/integrity/CorrosionDigest.java:18-24`). A wall `Record` does not keep it (`Integrity.java:125-145`). No vessel keeps a pH. The speciation solve keeps the ions, not `h`.

| Row | Numbers (on the stock) | Unit |
|---|---|---|
| Sulfur | Σ over carriers `sulfur` kg / oil kg (oil: the hydrocarbon carriers' moles × M) | wt% |
| Nickel, vanadium | the same × 1e6 | mg/kg |
| Asphaltenes, resins | the same × 100 | wt% |
| Salt | (`salt` + `hydrolysable_chloride`) kg Cl / oil m³ (`State.phaseVolumes[0]`, at the stock's T and P: the code has no 15 °C volume) / 1.731e-3 kg Cl per m³ per PTB (plan 5.1) | PTB |
| Hydrolysable chloride | its kg Cl / oil kg × 1e6 | mg/kg |
| Acid number | `acid` kg KOH / oil kg × 1e6 | mg KOH/g |
| Water's pH | `acidSidePh(acid compound + ion mol, base + ion mol, caustic mol, aqueous water kg, Kw(T))`, NaN without free water | none |
| Coke fines | kg / oil kg × 1e6. In a vessel it turns to the solid `icheme:coke` above 1 mg/kg (plan 5.5), so the Solids table shows most of it | mg/kg |
| `cracked` | kg / oil kg × 100 | wt% |

## 3. The door's rows

- Door order (`client/gui/common/DeviceColumn.java:282-326`): first the widgets, then Level, Valve, Readings, Separation, Carry-over (`:322`), Power. A group of meters after Readings follows the "stable widgets" rule (gui-creation skill).
- The meters come from `DeviceMeters` (no Minecraft classes): `carried()` turns `Tank.carried` into `Meter`s with literal units (`client/gui/common/DeviceMeters.java:290-312`).
- The glass on the Overview: four phase keys, Oil, Water, Gas and Solids (`client/gui/screens/inventory/FluidDeviceScreen.java:463-467`). Under them is the composition table: component, mole % or mass % by the basis key, kmol, kg (`:970-982`). It is drawn in the screen itself, not by a builder. No tag is shown anywhere today.
- Tabs: a drum with an accessory already has four (Overview, Outlets, Datasheet, Accessory), and the accessory is added only while `tabs.size()<4` (`FluidDeviceScreen.java:393`). A Contents tab does not fit.

## 4. The column's Operation page

- `Run.sourPh` (WP7c) and `Run.residence` and `Run.conversions` (WP7d) are memory only (`runtime/fluid/ColumnOperation.java:172-182`). They are set at `:1108,1132,1149`. `sourPh(unit)` and `residence(unit)` exist (`:232,236`); `conversions` has no reader.
- `ColumnOperation.view` builds the `OperationView` from cached cycle data (`:463-512`). `FluidWorldAuthority.columnView` reads it without a solve (`FluidWorldAuthority.java:1413-1416`).
- WP7f already shows a pH per wet part, `Wear.Part.ph` (`science/plant/column/OperationView.java:108-114`), as "cause, pH x" (`client/gui/common/OperationColumn.java:430-433`). That is the digest's acid side pH of the top zone (`ColumnOperation.java:711`). The sour water pH is the speciation solve at the receiver. They are different numbers.
- To publish: `OperationView` gains `sourPh` and a `Bottom(residence, conversions by record id)`, filled in `view`. `OperationColumn.tables` gains one table (`OperationColumn.java:468-472`).

## 5. A generator's contents

- `FluidDeviceSpec.contents` (WP2c, D-o): kg of tag per kg of compound, by tag id and compound id. It is a saved fact (`runtime/fluid/FluidDeviceSpec.java:20-31`).
- The player sets it only through a preset. `Controls.contentsOf` names the preset's id, and the client never sends numbers (`network/FluidNetwork.java:97-101,466-472`). The screen sets it when a preset loads (`FluidDeviceScreen.java:478,490`). `Preset.contents` comes from the assay (`runtime/fluid/FluidPresetCatalog.java:12-49`).
- Gap: `Controls.from` returns no contents (`FluidNetwork.java:138-145`) and the view has none. A generator's page cannot say what it makes. The node's own `Inventory.tags` (a fixed node: contents per mole, `PassiveNetwork.java:214-216`) would give it through the same path as a vessel.

## 6. Releases of a tag with a hazard

- `TagKind.hazard` is parsed (`science/solute/TagKind.java:20,30`). No bundled solute record has one (grep of `materials/solutes/`). A compound's hazard is toxic or corrosive with an IDLH in ppm (`science/material/MaterialCatalog.java:192-206`). Hydrogen chloride: toxic, 50 ppm (`data/icheme/materials/properties/chemsep_hydrogen_chloride.json:53-56`).
- `Releases.book` reads only `result.boundaries()`, the moles (`runtime/fluid/Releases.java:157-229`). It never reads `Result.tagBoundaries` (`science/fluid/network/PassiveIntervalSolver.java:62`), so no tag reaches the air.
- The exact gap is three items. (1) A flare, a burner or an engine fuel makes SO2 only from the sulfur in formulas (`Releases.java:222-229,301-306`). A fuel oil's `sulfur` tag burns to no SO2. (2) `coke_fines` (`particulate: true`) leaving by a chimney or a vent is no particulate: only solid populations are (`Releases.java:189,222`). (3) An ion tag in spilled or vented water (`acid_chloride`, `ammonium`) gives nothing. That is right in physics: its gas is the compound, which the speciation solve already holds as moles.

## 7. The tutorial

- The guide is data: `assets/icheme/tutorial/guide.json`, the steps, the `en_us.json` lines and one advancement file per step (`documentation/reference/code-guide/tutorial.md`, "How to add").
- Nearest: chapter `crude`, step `barrel`, the card `Barrel` (`client/gui/tutorial/cards/Barrel.java:18,102`). Its one "unwanted guests" line reads a grade's `sulfur_mass_percent` from `recordings/crude_barrel.json:7`. It is keyed by a named grade, which the randomized crude rule (plan 5.6) moves away from.
- Gates: `GuideFileTest`, `GuideCoverageTest`, `TutorialTextTest`, `CardViewTest`, a card test, `HelpCoverageTest` for a tour (code guide `tutorial.md:102-115`). Equipment only in pictures, no people (owner rule).

## 8. Units and texts

- `ClientConfig` has temperature, pressure, flow time and basis (`client/ClientConfig.java:106-145`). It has no setting for concentration. The device meters write units as literals ("%", "kW": `DeviceColumn.java:270-273`, `DeviceMeters.java:292`).
- `en_us.json` has no text for wt%, mg/kg, PTB or pH, except `assembly.operation.part.cause_ph` ("%s, pH %s", line 1268). `UnitTextTest` checks the constructor's and the vessel's words (`src/test/.../science/equipment/UnitTextTest.java:35-36`), not the device door. Do not run it or `LanguageFilesTest` before the translation commit.

## 9. The wire

- One `NetworkProtocol.VERSION`, `icheme-8` (`network/NetworkProtocol.java:29`). `FORMATS.md:33` says a change to a packet that only carries display data does not bump it. WP7f added `Wear.parts` with no bump. The separator's `carried` did take `icheme-7`, before the rule (`NetworkProtocol.java:24-25`).

## 10. Gates and renders

- `DeviceColumnTest`: the width sweep, `assertInLine` (`src/test/.../client/gui/common/DeviceColumnTest.java:303`), and the template `aVesselTheLawActsOnShowsItsCarryOverUnderReadings` (`:345`). Also `DeviceMetersTest`, `FluidPacketCodecTest` (round trip, bounds) and `OperationColumnTest`.
- Renders: `tools/heat-gui-renders/GuiPrototypes.java`, `separator()` (`:1414-1444`) draws the carry-over drums. `OperationPrototypes.wall()` draws the Operation wall (`GuiPrototypes.java:98`).
- Samples a Contents sheet needs: the medium crude tank (S 1.5 wt%, Ni 15 and V 40 mg/kg, asphaltenes 3 and resins 9 wt%, salt 50 PTB); a sour water drum at pH 2.56 and 5.90 (plan 7.4 table); a default profile stock; water only; a door at 300 px.

## 11. One builder for two screens

- The simulator's stream door reads `StreamProps.of(FlowStream, Fluids)` (`client/gui/flowsheet/StreamProps.java:18,67`). `FlowStream` has no tags yet (`science/flowsheet/FlowStream.java:18`). WP8 adds them, and the simulator runs on the client.
- So the builder must be pure and outside `client/`: `science/solute/StockContents.of(TagModel, kg[tag][carrier], moles, molar masses, oil m³, aqueous water kg, ion mol, Kw)` gives the rows of section 2. The server calls it in `TankOutlets.tank`. The client's sheet calls it on a stream. `DeviceMeters` turns its record into `Meter`s for both doors.

## Design choices (pick in bold)

1. Where the group sits: (a) a **Contents group of meters on the door, after Readings and before Separation and Carry-over**; (b) a fifth glass key beside Oil, Water, Gas and Solids, with a table of every tag. Reason: panel rule 4 (meters on the door), and a drum has no free tab (section 3). Owner sheet: (a) and (b).
2. Rows: (a) **always for a stock with oil: sulfur, nickel, vanadium, asphaltenes, salt; pH whenever there is free water; resins, acid number, hydrolysable chloride, coke fines and `cracked` only above 0**; (b) every tag, always. Reason: five rows read a crude; the rest are noise until present. Owner sheet.
3. Units: **fixed: wt% of the oil, mg/kg, PTB at the stock's own volume, mg KOH/g, pH**. No new client setting. Reason: refinery practice, and no unit key exists (section 8).
4. Basis: **the oil is the hydrocarbon carriers' mass, water left out**. A stock with water and no oil shows the pH only. Empty: no group. Default profile: the default numbers, the hover saying so.
5. Wire: **the view carries the numbers (`Tank.contents`, about ten nullable doubles), not the `TagSet`**. No protocol bump, by `FORMATS.md:33`. Reason: the client has no tag axis, and the JSON stays small. The owner confirms that the rule covers process readings.
6. pH: **computed at the bucket with `acidSidePh` on the stock**, as the digest does (section 2). Not kept on the wall record. Reason: one law and one place, and no new state.
7. Device kinds first: **vessels (`RESERVOIR`), then generators** (their own node's tags), and streams after WP8. Reason: pipes carry no tags per pipe (section 1).
8. Column: **one Operation table "Reactions": sour water pH, sump residence time, one row of conversion % per bottom record, after Wear**. The parts' acid side pH stays in Wear. Owner sheet with the option of rows in Wear.
9. Releases: (a) **a burn law, not a hazard: a burnt `sulfur` tag becomes SO2 (corrosive, `so2Reference`) at flares, burners and engines; `coke_fines` leaving to the air is particulate by mass; ion tags stay in the water**; (b) give tags a `hazard` and release them by it. Reason: physics; no tag is a gas by itself. Owner decision: the plan row says "hazard".
10. Tutorial: **a card `contents` after `crude/barrel`, drawing a value-stated crude's five rows and what each harms (catalyst, corrosion, coke)**, not a photo. Reason: no grade keys, no people. Owner sheet of the card.
11. Packages: **P1** `StockContents` with tests, and the vessel's `Tank.contents` on the wire; **P2** the vessel door group with sheets (1, 2); **P3** the column's Reactions table with sheets (8); **P4** the generator's contents; **P5** releases (9); **P6** the tutorial card (10). P1 first. P2, P3 and P5 can then run side by side. P4 after P2.
