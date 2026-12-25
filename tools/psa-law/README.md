# psa-law

The law check of batch `2026-12-25-pressure-swing-adsorption` (`documentation/2026-12-25-pressure-swing-adsorption/PRESSURE_SWING_ADSORPTION_PLAN.md`, sections 3 to 6). Node only; no mod code. It runs the planned bed model, the cycle of one bed and the unit's booking on the engine's cycles, so that the laws' form and constants are checked on real inputs before a work package builds them.

## The source of the numbers

- `adsorbents.json` holds every constant: the gases' heat capacities, molar masses and viscosities (for the check only; the mod takes them from its package), the adsorbents (densities, voids, pellet size, heat capacity; per gas the six isotherm constants, the heat of adsorption and the linear driving force coefficient), and the cases.
- Each adsorbent carries a `mark`. READ: seen on the paper's own page by the main thread. READ-A: read by a search agent on the page image. TEXT: from a PDF's text layer. DERIVED: arithmetic on read values. RECALLED: from memory, to be read before the build. The plan's section 13 names the papers. A case's `measured` text is what the run is compared with.

## How to run

From the worktree root:

```bash
node tools/psa-law/law.mjs
```

Names after the script run only those cases or unit scenarios: `node tools/psa-law/law.mjs h2_reformer unit_feed`. `PSA_UPWIND=1` is a test: first-order transport, without the limiter.

It prints, for each case in `cases`: the steady cycle (purity and recovery of the light gas, cycle time, cycles to steady, the temperatures, bed volumes of feed a step, gas speed against the lifting speed, Ergun's drop, the equalization pressures, what a cycle leaves unbalanced, the product's impurities), the cost (milliseconds and steps a cycle, the state's size), what the beds hold, the tail's shares, then the case's sweeps (adsorption time, purge ratio, tail pressure, beds and equalizations, cells) and the purity by cycle from a new bed.

For each scenario in `units` it prints the unit as the lines see it, on 20 s engine cycles: per bed cycle the feed taken, the product with its purity and the tail, then what the unit holds and the component balance (fed less product, tail and held), which must be rounding only.

## The fixture

`node tools/psa-law/law.mjs --fixture [file]` writes what the Java port's tests replay. The default file is `src/test/resources/com/wormzjl/icheme/science/adsorption/psa-law.json` (about 510 kB; written by the tool, never edited by hand; it is committed with the test classes that name it, since the test selector runs everything for a test resource no class names). `fixture.json` lists its cases and unit scenarios. A fixture case has one adsorbent, no wall and the sequencer's own step times: `times`, `purgeDrop`, `approach` and `provideAfter` are tests of the check, not the law, and are dropped. A null number in the file is NaN (no gas left by that end, or no product).

- `constants`: `gas` (J/(mol K)), `atmosphere` (Pa), `gravity`, `courant` (the most of a cell's gas a step may move: 0.5), `startPascal` (the pressure a new unit's model bed starts at), `close` and `mostCycles` (the steady test).
- `chart[beds]`: `adsorbing` and `mostEqualizations` for 2 to 12 beds.
- `cases[name]`:
  - the bed: `compounds` (the order of every array by compound), `heatCapacity` (J/(mol K)), `molarMass` (kg/mol), `viscosity` (Pa s), `light`, `diameter` and `height` (m), `cells`, `maximumStep` (s), `adsorbent` (`bulkDensity` and `pelletDensity` kg/m3, `bedVoid`, `pelletVoid`, `pelletDiameter` m, `heatCapacity` J/(kg K), and per compound `sites`: one or two rows of the six constants, `heat` J/mol, `ldf` 1/s), `feed` (`flow` mol/s to the whole set as a mean over the cycle, `shares`, `kelvin`), `set` (`beds`, `equalizations`, `adsorption` s, `purge`, `high` and `low` Pa).
  - `first`: the first cycle of a new bed (clean adsorbent in the light gas at `low` and the feed's temperature): `steps` (the bed steps it took) and `result`, the cycle's return value.
  - `steady`: `cycles` (cycles of a new bed until product and tail repeat), `result` (the last cycle's return value), `readings`.
  - `steps` (four cases): after `warm` cycles of a new bed the next cycle is recorded as `groups`. A group is three bed steps in a row of one run: `run` (`adsorption`, `provide`, `give0`.., `blowdown`, `purge`, `take0`.., `fill`), `first` (the index of its first step in the run), `seconds` (the run's length), the end condition (`mode`, `a`, `b`, `P`, `only`, and `ramp` {`from`, `to`}: the pressure asked of a step is `from + (to - from) min(1, (elapsed + dt) / seconds)` with the `dt` the step takes after halving), `feed` and `back` (the streams that enter at the feed end and the product end), `feedEnd` and `productEnd` (the names of the sinks at the two ends; one name twice is one sink), `sinks` (their contents before the first step: `moles`, `heat`, `cap`), `states` (`P`, `T` by cell, `g` and `q` by cell then compound; `states[i]` stands before step i and `states[i + 1]` after it) and `steps[i]`: `index`, `elapsed` (s of the run before it), `ask` (the step asked), `dt` (the step taken), `a` and `b` (the end flows the step found), `sinks` (after it).
- `units[name]`: the bed as in a case, `set` with the sequencer's `mode` (`time` with `adsorption`, or `feed` with `volumes`), `kelvin` (the feed's), `engineSeconds`, `scenario` (parts of `cycles` engine cycles at `flows` mol/s by compound), `rows` (one a bed cycle: `cycle`, `at` s, `Tc`, `est` the feed flow it was solved on, and `fed`, `product`, `tail` booked while it ran), then `held`, `fed`, `product`, `tail` (the totals at the end) and `closure`.

A cycle's return value: `Tc` (the bed cycle, s), `unit` (the chart's time unit, s), `perBed` (mol/s into a bed on feed), `fed`, `product` and `tail` (mol/s by compound for the whole set, the product net of what the beds take back), `productKelvin`, `tailKelvin`, `eq` (the equalization pressures carried to the next cycle), `from` and `reached` (the pressure before and after each equalization received), `purged`, `wanted`, `used`, `madeMoles` (mol of one bed), `held` (mol by compound in all beds, the cycle's time mean), `bedKelvin`, `end` (one bed's inventory at the end), `tailEnd` (its pressure at the end).

## The model in the script

- `Bed`: cells from the feed end to the product end, one pressure, per cell the gas (mol by compound), the loading (mol/kg) and a temperature. `step`: adsorption by a linear driving force toward the loading ratio correlation (one or two sites a gas: `k`, `k2`; a dual-site Langmuir is two sites with exponent 1), each compound implicit in its own partial pressure; the pressure and the two ends' flows from the gas balance (four kinds of end condition); transport with van Leer's limiter; the heat the gas carries and the work of the pressure. A step is halved until no cell gives more than half its gas.
- `cycle`: one bed's steps in order (adsorption behind a back-pressure valve, the first equalization given, purge gas given, further equalizations given, blowdown, purge, equalizations received, filling with product), on Batta's time shares (6, 1, 4, 1, 4, 5 of 24 for adsorption, each equalization, provide purge, blowdown, purge, final fill). The gas a step gives is kept and received later in the same cycle. Two beds purge with product and fill with feed. Test settings: `times` (a case's own step times), `purgeDrop` (purge gas over a stated pressure fall), `approach` (equalization left short).
- `steady`: cycles until product and tail repeat.
- `unit`: the booking on engine cycles: a table per bed cycle (product per mole of feed, what the beds hold), the tail closing the balance, the two step modes (time, feed volume), the hold without feed.

## History

- 2026-12-25: written for the design and run on 13 cases and 2 unit scenarios (results in the plan's section 5); two sizing cases of the test world's shared hydrogen unit and their unit scenarios added (`h2_shared`, `h2_shared_short`; plan section 11), then put on activated carbon alone with `h2_carbon`, the hydrogen process's pilot trial (a unit holds one adsorbent). The hydrogen constants on activated carbon and zeolite 5A read on the page; hydrogen's `k1` on carbon still recalled. Compared with Yang et al. 2008's seven measured runs. No `--fixture` mode yet: package A0 adds it.
- 2026-12-25, raw data check (owner: carbons differ; real recycle gas): the activated carbon and zeolite 5A constants replaced by the measured unit's own (Yang et al. 2008, Table 5, dual-site Langmuir on Calgon PCB carbon and W R Grace 5A; read on the page and checked against its Fig. 4 and 5). The reprinted four-constant Langmuir set is kept as `activated_carbon_langmuir` and `zeolite_5a_langmuir` for comparison only: it doubles hydrogen's loading and overstates carbon monoxide by half. A second isotherm site added to the script. `h2_purge` and `h2_recycle` now carry a real recycle gas (85 % hydrogen); a `beds` sweep keeps the feed per bed on feed and may name the equalization after which purge gas is given.
- 2026-12-25, package A0: the `--fixture` mode and `fixture.json` (18 cases, 3 unit scenarios). The printed results are unchanged (h2_carbon 99.9987 % at 76.16 % before and after). Nitrogen with the sequencer's own step times (59 s, two beds): 12,300 ppm oxygen at a product of 0.52 of the feed with a purge ratio of 0.31, 4 ppm at 0.43 with 1. Oxygen on 13X at 0.8 of its 30 s step gives no net product, at 1.2 it gives 72 % at 57 %.
