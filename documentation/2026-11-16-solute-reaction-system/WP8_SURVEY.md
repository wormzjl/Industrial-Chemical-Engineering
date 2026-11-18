# WP8 survey: the simulator carries tags

Read-only survey for WP8 (plan section 11, row WP8 of section 15, D13; cracking plan 7.4, X2, T3). No run, no code. Branch `claude/solute-wp2b-f33791` at the batch tip d16cb16fb. The desalter unit is left out (WP6 on hold). Paths are under `src/main/java/com/wormzjl/icheme/` unless named.

## 1. A sheet stream today

- `science/flowsheet/FlowStream.java:18`: `FlowStream(temperature, pressure, amounts, enthalpy, mass, State state)`. The moles are on the sheet's one axis, mol/s, with the water last (:10). Solids ride in `state` (:50). There is no tag field.
- A unit is a `UnitModel` (`UnitModel.java:10`) that gives `Calculation`s. Each `Law` reads and writes streams on a `Board` (`Calculation.java:31`). Every outlet is built again from moles by `FlowThermo.atTemperature` (:106), `atEnthalpy` (:126), `heated` (:185) or `phase` (:296). Solids are passed through as an argument (`SolidInventory`), and tags would have to travel the same way.
- Copy points:
  - mixer sum: `unit/MixerUnit.java:40`, `:53`;
  - splitter share: `unit/SplitterUnit.java:74-76`;
  - vessel phase split: `unit/VesselUnit.java:76-78`;
  - heater: `unit/FiredHeaterUnit.java:96`;
  - valve and pump pass their moles through: one builder each (`ValveUnit`, `MoverUnit`);
  - column: `unit/ColumnBlockSolve.java` (9 builders);
  - in all, 17 unit files build outlets.
- A vessel splits each compound by phase. Rule A (plan 5.4) follows that split exactly: a tag on carrier c leaves with c's moles in each phase. The mixer, splitter, valve, pump, heater, cooler and exchanger keep each carrier's moles, so their tags pass unchanged or scaled.
- The column needs the batch's column pieces:
  - `TagSplit.split(model, pooled, pooledMoles, productMoles, liquid)` (`science/plant/column/TagSplit.java:39`): the sheet has the pooled feed and steam and the V3 product moles.
  - `TopSplit.split` (`TopSplit.java:55`): it needs a `SpeciationPlan` and the top's readings. The world takes them from `ColumnUnit.Probes`, built from the V3 inspection (`runtime/fluid/ColumnOperation.java:569`). The sheet holds the same `V3ColumnResult`, `inspection()` (`ColumnBlockSolve.java:145`, `:192`).
  - `BottomSite.apply(model, records, pooled, pooledMoles, bottoms, kelvin, tau)` (`BottomSite.java:56`): it needs `tau`, the sump's residence. The sheet has no sump until the column is sized (`sizing/ColumnSizing.java:199` reads the sump's hold).

## 2. A feed's crude

- `Flowsheet.Feed(temperature, pressure, Map amounts, List solids, unknown)` (`science/flowsheet/Flowsheet.java:115`) holds typed mol/s by compound id. Templates and the clipboard copy only amounts (`client/gui/flowsheet/StreamDoors.java:139-143`). No assay or grade id is saved.
- Today a crude's contents exist only on the world's side:
  - `MaterialCatalog.assayContent` (`science/material/MaterialCatalog.java:2260`, built at :2279-2324 from `contentProfile` :1618 and `ContentProfile.fit`, `contents`, `bounded`);
  - `FluidPresetCatalog.contents` (`runtime/fluid/FluidPresetCatalog.java:49`) turns them into the generator's `FluidDeviceSpec.contents`, a map of tag to compound to kg per kg (`runtime/fluid/FluidDeviceSpec.java:24-30`).
- D13 asks for cut amounts plus one factor per tag on the default profile: `ContentProfile.contents(profile, factors, caps)` (`science/solute/ContentProfile.java:21`). The generator's world form is the full contents map, not the factors.

## 3. The sheet file

- `FlowsheetFile.FORMAT = 2` (`science/flowsheet/FlowsheetFile.java:41`). An older or newer file is refused (:71-73). Unknown fields are kept and written back (`Flowsheet.java:15`). The feed is read at :125-132 and written at :219-237.
- Premise that did not hold: `FORMATS.md:26` lists format 2 with no reservation of 3. The "3 reserved" of the brief is not in `documentation/reference/`.
- By `rules/saves.md`, a feed's crude (its factors) is a fact the player typed. A stream's tags are computed state, never saved in the file.
- The block's run results are their own state format: `network/SimulatorResults.java:43` FORMAT 4, stream read at :360-364 (`FORMATS.md:28`). Tags on a stream would change that wire, and a mismatch drops the results (:116).

## 4. Reactions on a sheet

- Nothing on a sheet applies a reaction record today. `SheetMetallurgy.cokes` (`metallurgy/SheetMetallurgy.java:246`) only tests whether surface coking applies, to size the fouling.
- Callable as they are (pure): `Reaction.passage(k, tau)` (`science/reaction/Reaction.java:266`) with `FirstOrder.k(in, mid, out)`, `BottomSite.apply`, `TopSplit.split`, `TagSplit.split`, `Speciation.solve` (`science/solute/Speciation.java:61`), `Cracking.of(law, species)` (`science/reaction/Cracking.java:54`), and `ContentProfile`.
- Bound to the network:
  - the heat side's pass `Reactions.side` and `coking` (`runtime/fluid/Reactions.java:688-712`, :727), which read `PassiveNetwork` pipes and reservoirs;
  - `SoluteExchange.fugacityPerMole` (`science/fluid/network/SoluteExchange.java:482`), which is package-private;
  - the plug march of cracking (cracking plan 7.4.1, `Plug.run`).
- A sized passage exists in the run: `FlowsheetCompiler.java:183` gives each unit `SizedPassages.of(sizing, unit, thermo)`, the world's law of a held size (`sizing/SizedPassages.java:25`). A heater's coil volume, and with it `tau`, is known only for a unit with a size in the sheet's facts.
- X2 (cracking on the sheet): the place is `FiredHeaterUnit`'s outlet (:96), integrated along the sized coil's passage. The vessel law (7.1) goes on `VesselUnit` before its phase split (:76).

## 5. The Materials tab

- `SheetMetallurgy.rate(drawn, run, thermo, sized)` (:184) runs on a STEADY run. For each walled unit (:46) it digests every stream on the unit (`streamsOn` :294) with the five-argument static digest (`digest` :262-268, `CorrosionStandard.digest` :108: the standard's static contents). A column gets one row like any unit (:190-213).
- `ColumnParts.read(standard, products, weights, top, bottomPascal, kw, dew)` (`science/integrity/ColumnParts.java:90`) needs:
  - each product's moles, K, Pa and its sulfur and acid per kg (`Product` :66; null means static);
  - `Top(kelvin, pascal, refluxMoles)` (:74).
  - The world builds them at `ColumnOperation.java:692-703`. The sheet has the products and the V3 inspection, and the reflux from `V3ColumnResult` as `ColumnOperation.java:569` takes it.
- The tab draws in `client/gui/flowsheet/MaterialsPage.java` and `MaterialsGlass.java` (GUI, briefed apart).

## 6. Stream table and hover

- A stream's composition: `StreamDoors.contents` (:50) and `StreamDoors.table` (:145) on a stream's door; the Results list `ResultsPage.drawList` and `draw` (:153, :169).
- No Contents builder exists yet on either side. WP9 should add one pure builder (tags plus moles to rows) that `StreamDoors` and the device page both call.

## 7. Send to block

- `ProcessSimulatorNetwork.SendDesigns(container, CompoundTag designs)` (`network/ProcessSimulatorNetwork.java:96`, sent from `ProcessSimulatorScreen.java:625`) carries sized equipment, material and pump duty (CHANGELOG 0.35.1). It sends no fluid, so a crude or tags do not travel. A generator is set on its own page (`FluidDeviceSpec.contents`).

## 8. Tests and gates

- Sheet tests: 15 in `science/flowsheet/`, 12 in `science/flowsheet/sizing/` and `unit/`, plus `client/gui/flowsheet/FlowsheetPaletteCoverageTest`. The file corpus is `src/test/resources/compat/flowsheet/format-2*.json` (5 files), read by `FlowsheetFileTest`.
- Kept at default: a stream with no tags (null) means the default contents (D8), and every digest keeps its static form when the tags are null (`ColumnParts.Product` :70, `CorrosionStandard.digest` :108). A sheet whose feeds state no crude carries null tags and moves no number. Watch: the default profile is not the static standard, so "default" must stay null, not a computed `TagSet.defaults`.
- From the lane's load map (newest sets; JVMs share loads 8 to one): a change to `FlowStream` would select 135 test, 11 holdGates and 1 equipmentGates classes; `FlowsheetFile` 136, 9 and 1; `SheetMetallurgy` 58 test and 4 holdGates.

## 9. Cost

- A run is solved on the client, on its own thread `IChemE simulator run` (`client/gui/flowsheet/SimulatorRunner.java:35`), when the player presses Run. Tears close on moles and pressure (`FlowsheetSolver.java:34`).
- Tags per stream: 20 tag kinds (`data/icheme/materials/solutes/`, accounts included) on 33 carriers (the `refinery` package's 32 compounds and water): 660 doubles against 33 moles. 60 streams hold 40 k doubles. That memory is nothing beside a flash, but each tear also needs its tags to close.

## Design choices

1. **Stream tag shape.** (a) a nullable `TagSet` field on `FlowStream`, passed as solids are through `FlowThermo`; (b) a side map keyed by stream id beside the board. **(a)**: one record, one copy rule per builder, as solids already do.
2. **Mixer and flash rule.** (a) rule A: each carrier's tag follows its moles (mixer sum, splitter share, vessel per phase); (b) a tag bound to a phase. **(a)**: it is what `carries[t][c]` already defines. A phase-bound tag such as salt in water is a carrier choice, not a new rule.
3. **Tears.** (a) tags close with the moles in the same tear test; (b) tags in one pass after the moles close. **(a)** once a reaction changes moles (HCl), so start with (a).
4. **Feed's crude in the file.** (a) a `crude` object on `Feed`: assay id as a label only, and factors per tag (absent: 1); (b) the full contents map, the generator's form. **(a)**: it is D13, small, and a random crude is just numbers. Fact, inside format 2 (a new field, absent means none). Factors resolve with `ContentProfile.contents` on the sheet's axis.
5. **Reactions, first package.** None: tags only, with a check that a default sheet stays the same to the bit. **Second package**: the column's `TagSplit`, `TopSplit` with HCl to the top and `Speciation` on its free water, and the vessel's speciation. **Third**: heat sides' hydrolysis and coking at a sized passage, with no reaction where the unit has no size, plus `BottomSite` with the sized sump. **Later**: cracking on the heater (T3, X2). Physics simplification for the owner: an unsized heater or column applies no reaction (the effect is 0 conversion against the sized value; give the numbers on the medium crude preset in that package's brief).
6. **Column unit's parts.** (a) `ColumnParts.read` on the V3 result, with Probes built as `ColumnOperation.java:569` builds them (move that builder to `science/plant/column` so both call it); (b) one row as today. **(a)**, per plan section 9: one row per part, and the governing part chooses the material.
7. **Run results wire.** Tags on `SimulatorResults` streams: bump FORMAT 4 to 5 (state, dropped on mismatch). No migration.

## Packages

- **WP8a** (science): `TagSet` on `FlowStream` and through `FlowThermo` and the 17 unit builders by rule A; the feed's `crude` (file field, `ContentProfile`); tears with tags; the results wire FORMAT 5. Gate: every sheet test unchanged at default; one tagged sheet conserves each tag exactly.
- **WP8b** (science): the column unit's `TagSplit`, `TopSplit` and speciation; the vessel's speciation; the Probes builder shared with the world.
- **WP8c** (science): heat-side hydrolysis and coking and `BottomSite` at sized passages (the owner's numbers first).
- **WP8d** (science): Materials tab per part (`ColumnParts.read`) and the digest with the stream's tags.
- **WP8e** (GUI, `gui-creation`): the feed's crude entry, the Materials rows per part and a stream's Contents (shared with WP9).
- **T3 on the sheet** after WP8c.
