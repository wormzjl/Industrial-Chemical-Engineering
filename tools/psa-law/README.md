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

## The model in the script

- `Bed`: cells from the feed end to the product end, one pressure, per cell the gas (mol by compound), the loading (mol/kg) and a temperature. `step`: adsorption by a linear driving force toward the loading ratio correlation (one or two sites a gas: `k`, `k2`; a dual-site Langmuir is two sites with exponent 1), each compound implicit in its own partial pressure; the pressure and the two ends' flows from the gas balance (four kinds of end condition); transport with van Leer's limiter; the heat the gas carries and the work of the pressure. A step is halved until no cell gives more than half its gas.
- `cycle`: one bed's steps in order (adsorption behind a back-pressure valve, the first equalization given, purge gas given, further equalizations given, blowdown, purge, equalizations received, filling with product), on Batta's time shares (6, 1, 4, 1, 4, 5 of 24 for adsorption, each equalization, provide purge, blowdown, purge, final fill). The gas a step gives is kept and received later in the same cycle. Two beds purge with product and fill with feed. Test settings: `times` (a case's own step times), `purgeDrop` (purge gas over a stated pressure fall), `approach` (equalization left short).
- `steady`: cycles until product and tail repeat.
- `unit`: the booking on engine cycles: a table per bed cycle (product per mole of feed, what the beds hold), the tail closing the balance, the two step modes (time, feed volume), the hold without feed.

## History

- 2026-12-25: written for the design and run on 13 cases and 2 unit scenarios (results in the plan's section 5); two sizing cases of the test world's shared hydrogen unit and their unit scenarios added (`h2_shared`, `h2_shared_short`; plan section 11), then put on activated carbon alone with `h2_carbon`, the hydrogen process's pilot trial (a unit holds one adsorbent). The hydrogen constants on activated carbon and zeolite 5A read on the page; hydrogen's `k1` on carbon still recalled. Compared with Yang et al. 2008's seven measured runs. No `--fixture` mode yet: package A0 adds it.
- 2026-12-25, raw data check (owner: carbons differ; real recycle gas): the activated carbon and zeolite 5A constants replaced by the measured unit's own (Yang et al. 2008, Table 5, dual-site Langmuir on Calgon PCB carbon and W R Grace 5A; read on the page and checked against its Fig. 4 and 5). The reprinted four-constant Langmuir set is kept as `activated_carbon_langmuir` and `zeolite_5a_langmuir` for comparison only: it doubles hydrogen's loading and overstates carbon monoxide by half. A second isotherm site added to the script. `h2_purge` and `h2_recycle` now carry a real recycle gas (85 % hydrogen); a `beds` sweep keeps the feed per bed on feed and may name the equalization after which purge gas is given.
