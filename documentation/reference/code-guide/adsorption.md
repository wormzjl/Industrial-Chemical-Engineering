# Adsorption: the pressure swing beds (`science/adsorption`)

Up: [code guide](README.md) · the set in the world: [runtime-units.md](runtime-units.md) · the simulator's tile:
[simulator-units.md](simulator-units.md) · the shop that makes adsorbents: [catalyst.md](catalyst.md)

## Read this when

- An adsorber set or its tile gives the wrong purity, recovery, bed cycle or tail gas.
- You add an adsorbent or an adsorption process, or a record is refused.
- You change the bed model, the step chart, the sequencer or the law check's fixture they are pinned to.

Not here: the set's lines, accounts, notices and shutdowns ([runtime-units.md](runtime-units.md)), its pages
([client-equipment-screens.md](client-equipment-screens.md)), its handles, readings and alarms ([process-control.md](process-control.md)),
its shape ([equipment-designs.md](equipment-designs.md)), its sound ([effects.md](effects.md)).

## What it does

A pressure swing adsorption set parts a gas at one temperature by pressure alone. A bed on feed holds back what its
adsorbent takes up and lets the lightly held gas through as the product; the bed is then let down in pressure, gives back
what it held as tail gas, is purged and is filled again while other beds take the feed. The package calculates one bed in
time, one cycle of it, the steady cycle, and the set as its lines see it: a continuous unit with a feed, a product and a tail
gas. It is pure: no Minecraft class and no `runtime` class. Nothing in it searches for a purity or a size; it runs the
settings it is given.

Every bed of a set is the same model bed, shifted in time. Three callers build that bed through `AdsorbentBed`: the sheet's
tile (`AdsorberUnit`), the catalyst shop's pilot trial (`AdsorbentTrial`) and the world's set (`SwingJob`).

## Class map

Lines at the snapshot.

**Records** ([source](../../../src/main/java/com/wormzjl/icheme/science/adsorption/))

| Class | Role | Lines |
|---|---|---|
| [`Adsorbent`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/Adsorbent.java) | An adsorbent record: the bed's and the pellet's densities and voids, the pellet diameter, the heat capacity and, by component id, `Gas`: one or two sites of six constants, the heat of adsorption, the uptake rate | 78 |
| [`AdsorptionProcess`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/AdsorptionProcess.java) | A process record: the product, its one adsorbent and a pilot `Trial` (feed, pressures, beds, equalizations, times, bed size) | 62 |
| [`AdsorbentJson`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/AdsorbentJson.java) | The two records' JSON readers and their field checks | 100 |
| [`AdsorbentCatalog`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/AdsorbentCatalog.java) | Both kinds by id: `parse` (a process's adsorbent exists and has an entry for each trial gas), `checkComponents` (each gas is a component) | 80 |

**Laws**

| Class | Role | Lines |
|---|---|---|
| [`SwingSolid`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingSolid.java) | The adsorbent on a compound axis: `loading` (the isotherm), `light` (the gas a bed keeps least of: the product) | 171 |
| [`SwingBed`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingBed.java) | One bed in time: `step` (uptake, pressure, flow from cell to cell), its end conditions `End` and `Sink`, `fill`, `state` and `restore`, `stored` (the energy beside its gas's) | 452 |
| [`CycleChart`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/CycleChart.java) | The step chart for a bed count: `Phase`, `steps`, `adsorbing`, `mostEqualizations`, `cycleSeconds`, `largestStep` | 112 |
| [`SwingSettings`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingSettings.java) | What a cycle runs on: beds, equalizations, adsorption time, purge ratio, the high and the low pressure | 15 |
| [`SwingCycle`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingCycle.java) | One cycle of the bed: `run` gives a `Result` (flows by compound, temperatures, what the beds hold, the reservoir) | 271 |
| [`SwingSteady`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingSteady.java) | Cycles until the cycle repeats (`MOST` 1500), with jumps along a slow temperature drift | 158 |
| [`SwingReadings`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingReadings.java) | Purity, recovery, gas speed, lifting speed, pressure drop and bed volumes of a result | 44 |
| [`AdsorbentBed`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/AdsorbentBed.java) | The bed from a record: `CELLS` 20, `PRESSURE_DROP` 0.5 bar, `Gases`, `fill` for a new bed, `readings` | 78 |
| [`AdsorbentTrial`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/AdsorbentTrial.java) | A process record's trial, to its steady cycle, at 0.8, 1 and 1.2 times its adsorption time | 79 |

**The set in the world**

| Class | Role | Lines |
|---|---|---|
| [`SwingSequencer`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingSequencer.java) | The continuous unit on the engine's cycles: `program`, `due`, `request`, `start` or `again`, `book`; what it holds, its place in the bed cycle, its reservoir; `saved` and `restore` | 374 |
| [`SwingJob`](../../../src/main/java/com/wormzjl/icheme/science/adsorption/SwingJob.java) | One bed cycle solved on a worker: `Job` (with the model bed's `Profile`) to `Solved` or `Refused`, with its `Readings` | 185 |
| [`PurifierCut`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/PurifierCut.java) | The line side: three nozzles with an account each (`FEED`, `PRODUCT`, `REGENERATION_OUTLET`), their pressures, the feed's valve, the controllers' plans | 260 |
| [`PurifierOperation`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/PurifierOperation.java) | The engine cycle: whether the set may run (`standing`, `Notice`), asking and answering a bed cycle, the booking, `Shown` | 601 |
| [`PurifierUnit`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/PurifierUnit.java) | The set's facts (accounts, `Charge`, `Holdup`) and state (`State`, `Swing`, `Basis`) | 174 |
| [`AdsorberCharge`](../../../src/main/java/com/wormzjl/icheme/runtime/fluid/AdsorberCharge.java) | The adsorbent in the beds, moved as items while the set takes no feed | 212 |
| [`AdsorbentItem`](../../../src/main/java/com/wormzjl/icheme/world/item/AdsorbentItem.java) | 100 kg of one adsorbent, by its record's id | 72 |

`science/purifier/GasPurifier` is not this model: it is the fixed split the simulator's `adsorber` tile still runs for the
reaction test world's three sheets ([simulator-units.md](simulator-units.md)).

## Main flow

**Records.** `data/icheme/materials/adsorbents/` (`activated_carbon`, `carbon_molecular_sieve`, `zeolite_13x`) and
`adsorption_processes/` (`hydrogen_purification`, `nitrogen_from_air`, `oxygen_from_air`) → `MaterialReloadListener` →
`MaterialCatalog.parse`, which calls `AdsorbentCatalog.parse` and then `checkComponents` → `MaterialCatalog.adsorbents()`. A
refusal names the file and the field and aborts the reload ([materials.md](materials.md)).

**From a charge to a booking.**

1. A player makes `AdsorbentItem`s in the catalyst shop and loads them (`AdsorberChargeMenu`, `AdsorberCharge.load`): the unit's
   `Charge`, a fact.
2. `PurifierOperation.standing` reads the settings (`FluidDeviceSpec.Purifier`, a controller's plan in a setting's place), the
   charge and the structure's beds. It gives a `Basis` (adsorbent and revision, beds, diameter, adsorbent height, held gases)
   and a `SwingSequencer.Program`, or the notice that keeps the set shut.
3. Every engine cycle (100 ticks) `PurifierOperation` takes the whole feed account. Where `SwingSequencer.due` says that a bed
   cycle starts within it, the unit's cycle waits: `request` makes the bed cycle to solve on the mean feed since the last one,
   and `SwingJob.solve` runs one cycle of the model bed on a worker from the `Profile` the last one left.
4. `start` takes the result as a `Table`: product per mole of feed, what the beds hold, the cycle's length and feed. `again`
   runs the table in force once more where the solve was refused.
5. `book` splits the feed: the product by the table's yields, the holdup toward what the table's beds hold, the tail gas the
   rest. `PurifierOperation.cycle` puts the three on the nozzles' accounts with their energy, and writes the holdup and the
   state in one write.

**On a sheet and in the shop** the bed runs to its steady cycle instead (`SwingSteady.solve`).

## Contracts

- **Every compound and the energy close** in every engine cycle: the tail gas is what is left. A gas the adsorbent has no
  entry for never reaches the model; it leaves with the tail gas, as do solids and contents.
- **No entry and an entry of zeros differ.** No entry: unknown, off the model's axis (`NOT HELD`). An entry of zeros (argon on
  the carbon molecular sieve): known to pass, and it leaves mostly with the product.
- **A set holds one adsorbent.** An uncharged set is shut. It runs from a quarter of a full charge
  (`PurifierOperation.LEAST_CHARGE`) and from two beds; a one-bed set builds and never runs.
- **A shut or stopped set** takes no feed and keeps what its beds hold. An engine cycle without feed stops the clock of the
  bed cycle in the same way.
- **A new set fills its beds first.** As a rule the first bed cycle gives no product (`NO NET PRODUCT`),
  and the product rises over the next ones. The world's new bed starts in the feed's own gas at
  `START_PASCAL` (1 kPa); a sheet's and a trial's starts in the light gas at the tail pressure.
- **A changed program waits for the next bed cycle** (`pending`). Run and stop act at the next engine cycle, and so does a
  changed product or tail gas pressure at its nozzle.
- **A bed cycle is worth something only for its `Basis`.** Another adsorbent, revision, bed count, diameter, charge or gas list
  drops it: the holdup stays, and a new model bed starts.
- **An engine cycle that spans two bed cycles is split**, each part booked by its own table.
- **A repeated bed cycle is a frozen bed**: it holds what it held, its reservoir stands, and its product leaves with the feed's
  molar enthalpy.
- **`SwingBed` and `SwingCycle` own their working arrays**: one thread uses an object at a time, and `step` allocates nothing.
  Between bed cycles a set keeps only its `Profile`.

**Defaults and ranges** (`FluidDeviceSpec.Purifier`)

| Setting | New set | Range |
|---|---|---|
| Product pressure | none: the set takes nothing | above 0, at most `EquipmentShape.MAX_OPERATING_PRESSURE` |
| Tail gas pressure | 1.5 bar | at least 0.05 bar, at most half the product's (checked at the edit) |
| What ends a step | a time (`TIME`) | `TIME`, `FEED_VOLUME` |
| Adsorption time | 150 s | 10 to 3600 s |
| Feed per step | 1.4 bed volumes | 0.2 to 20 |
| Purge ratio | 1.2 | 0 to 3 |
| Equalizations | the most the beds have (-1) | 0 to 4, at most `CycleChart.mostEqualizations` |
| Sequencer | on | on, off |

A step that a volume of feed ends stays within `SHORTEST_STEP` and `LONGEST_STEP` (10 s and 3600 s, a set time's own range).

## Laws and constants

- **Isotherm** (`SwingSolid.loading`), per site: `q = qm a / (1 + Σ a)`, `qm = k1 + k2 T`, `a = k3 exp(k4 / T) p^n`,
  `n = k5 + k6 / T`, `p` in atmospheres; the sites add.
- **Uptake:** a linear driving force toward the isotherm at the record's rate, each compound implicit in its own partial
  pressure.
- **Bed:** an ideal gas, one pressure for the whole bed, one temperature per cell for gas and solid, no heat lost to the
  outside. A step is halved until no cell gives more than half its gas (`COURANT`).
- **Step chart:** a bed's steps are adsorption, equalizations given, provide purge, blowdown, purge, equalizations received and
  final fill. Beds on feed at once: 1 up to 5 beds, 2 up to 9, else 3. Most equalizations: 1 up to 3 beds, 2 with 4 beds.
  Two beds purge with product and are filled by the feed, so they have no provide purge and no final fill. Four beds with two
  equalizations and 150 s on feed: a bed cycle of 600 s.
- **Speed limit:** Wen and Yu's lifting speed; the world's set takes no more feed than that. **Drop:** Ergun, a reading only;
  the feed always stands `AdsorbentBed.PRESSURE_DROP` over the product.
- **Reservoir** (`SwingCycle.Result.reservoir`): the beds' energy less that of the same moles as gas at the tail's temperature.
  The booking keeps it apart, so the heat of adsorption is not taken out of the tail gas.
- `exp` and `pow` go through `DeterministicMath`.

## Formats

Numbers and fields: [FORMATS.md](../FORMATS.md).

- **Facts** (schema 37, appended): the settings in the device's spec; the unit's charge and holdup (`PurifierFacts`).
- **State** (format 60): `PurifierUnit.State` with the bed cycle in force. A mismatch drops it: the next feed starts a new model
  bed on the holdup that stands.
- **Wire** (`icheme-52`): the charging menu, the settings on the page's edit form (`FluidNetwork.PurifierSets`), the shop's
  Make adsorbent.
- **Item component** `icheme:adsorbent_id`: the record's id. An id with no record is kept and charges no set.
- **Shape:** the kind `ADSORBER` at layout revision 5 (`AdsorberDesign`). A saved set refreshes to it, and its nozzles stand in
  other cells.

## Tests and gates

| Area | Tests (`src/test`) |
|---|---|
| The records | `AdsorbentJsonTest`, `AdsorbentCatalogTest` (the bundled numbers against the law check's) |
| The laws against the fixture | `SwingSolidTest`, `CycleChartTest`, `SwingBedTest`, `SwingCycleTest`, `SwingSteadyTest`, `SwingSteadySlowTest`, `SwingSteadyOxygenTest`, `SwingSequencerTest`; helper `SwingLaw` |
| The callers | `AdsorbentTrialTest`, `AdsorberUnitTest`, `SwingJobTest` |
| The set in the world | `PurifierWorldTest` (balances, starts, stops, saves, refusals), `AdsorberMemoryTest`, `AdsorberChargeTest`, `PurifierSetTest`, `AdsorbentItemTest` |
| A saved set | `FluidFactsCompatTest`, image `schema-37-adsorber` |
| The screens | `PurifierColumnTest`, `AdsorberChartTest`, `AdsorberChargeLayoutTest`, `CatalystShopColumnTest`, `AdsorbentTestRunnerTest` |

GameTest batch `adsorber` (`AdsorberGameTests`): a set is charged through its menu, and a removed set drops its adsorbent. Batch
`hydro-purifier` runs a set of the reaction test world without a charge, so that set stays shut and the test does not pass.

The fixture is `src/test/resources/com/wormzjl/icheme/science/adsorption/psa-law.json`, written by
`node tools/psa-law/law.mjs --fixture` ([tools/psa-law](../../../tools/psa-law/README.md)); never edit it by hand.

## Traps

- The laws are the law check's line by line: the order of a sum or a product decides the last bits. Change `law.mjs` and the
  Java together, then write the fixture again.
- `StepMode` exists twice: the saved one in `FluidDeviceSpec.Purifier`, by name, and the sequencer's own.
- The world's classes are named `Purifier*`, and two classes are named `PurifierUnit`: the runtime's record and the simulator's
  placeholder tile.
- `SwingSteady` returns the mean of two cycles, since some sets settle on two that alternate.
- The feed's temperature in a `Request` is a guess: the job finds it from the feed's energy, and a step a volume ends takes
  its time from it.

**Snapshot:** `e88b2d8d1`, 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption).
