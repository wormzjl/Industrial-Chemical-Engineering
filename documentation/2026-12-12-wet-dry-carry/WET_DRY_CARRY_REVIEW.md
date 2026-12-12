# Wet/dry carry review

Batch `2026-12-12-wet-dry-carry`. The 0.43.0 crash "Water in a phase of a list without water", its trigger, the fix, the
owner's check of two islands on different lists joined, and the runs.

## Expected behaviour

- An island runs on its own compound list (V2), with water in its cubic only where it can hold water (W3b option A). A
  topology edit that leaves an island's lines as they were (a generator's or valve's spec edited in its screen, a restated
  heat side) changes nothing that flows: the replacement starts from the island's solved junction states and last result
  (`TopologyChange`, owner decision 2026-10-19), and everything those states hold must be on the replacement's list.
- Editing a generator from water to methane changes what it delivers from now on. What its island already holds (the old
  water in its node, junctions and result) is still there until it flows out, so the list keeps water.

## What the code did (read, then reproduced)

- `PhysicalRegistry.compounds` formed a replacement's list from what its stock holds now (`IslandSets.held`, junctions
  skipped), the ports of running columns, and the whole list of each island it takes a non-fixed device from, unless the
  batch splits that island. A fixed boundary (a generator or a void) is skipped: it may belong to several islands.
- `TopologyChange.topology` then carried the original's graph and result onto the replacement whenever the lines are the
  same (`PassiveNetwork.sameLines`), assuming "its list holds the original's".
- An island of a lone generator (nothing piped to it, no pipes) owns no non-fixed device, so its replacement's list came
  from the generator's new spec alone. Edited from water (a placed generator's default) to methane, the list was nitrogen
  and methane, dry; the carry evaluated the generator's old water state on it and `HydrocarbonModel.kernelAmounts` threw.
  Edited from methane to water, the old state's methane met a list without methane: `IslandSets.amounts` threw "Island
  compound set: amounts hold ... of a compound the new list does not carry". Both escape `FluidWorldAuthority.tick` and stop
  the server.
- The owner's log matches: islands=0 at load, no vessel built, only screen use in the 2.5 min before the crash.

## How it was found

- A scratch probe (`WetDryCarryProbeTest`, last held by `ab852730a`, removed here): random builds, breaks and generator edits
  (water or methane, 2 to 4 bar) on a 6 by 4 grid in `EventPathWorld`, 50 steps a seed, 1 to 200 ticks after each.
  Before the fix: 150 seeds, 71 ended on the water message and 61 on another exception (the 25 of seeds 1 to 42 all the
  amounts message; the later seeds' messages were not kept). Seed 6, the
  shortest: a lone water generator, edited to water, then to methane. With the fix: 150 seeds, no exception.
- The plain wet/dry joins and parts below passed before the fix: a join takes the union of its originals' lists (none is
  split), and a part that does not keep its original's lines carries nothing, its junctions minted anew (D46).

## The fix (`ab852730a`)

- `PhysicalRegistry.apply` keeps each affected island's graph; a compiled island on the same lines as an original
  (`PassiveNetwork.sameLines`, with the heat sides the batch restates) takes that original's whole list, water included
  (`compounds`, `keep`), whatever owns its devices. That is the condition under which `TopologyChange` carries the
  original's junction states and result, so the carry's assumption now holds by construction, for the states and for the
  result (`IslandSets.result` meets the same list).
- No other path changes: an island that does not keep an original's lines forms its list as before. The rule only adds
  compounds, so a list still only grows while its island lives. A list grown past `MAXIMUM_COMPOUNDS` holds as the
  capability limit it already was.
- Effect in numbers: the edited lone generator runs on {nitrogen, methane, water} instead of crashing. Its list keeps water
  until its lines change; per the aqueous-solvents kernel measurements a dry list costs 70 to 80 % of a wet one. Not
  measured here.
- Ruled out: converting only the junction states in `TopologyChange` (the carried result needs the same list); dropping
  the carry when the lists differ (it discards the junctions' water, and the carry's condition then lives in two places).

## The owner's check: two islands on different lists joined (`WetDryIslandsTest`)

- `aWetIslandAndADryIslandJoinAndPartMovingNoMole`: a water rest line (water charged into its two tanks) and a nitrogen and
  methane rest line, both certified at rest, joined by a three-pipe run, then parted by removing its middle pipe. The join's
  list is the union with water; the parting gives each part water exactly where its stock holds it; no vessel's moles or
  energy move at either edit; every island runs on 400 ticks with no hold.
- `flowingLinesJoinedPartedAndEditedCarryOnlyOntoListsThatHoldThem`: a flowing water line and a flowing methane line, each
  generator to a void with a tank branch, joined while flowing, a generator edited, parted, both generators edited to
  methane: every island keeps up with no hold.
- `aWaterLineEditedToMethaneCarriesItsWetJunctions`: water only in the junctions (voids, no vessel), the generator edited to
  methane: the replacement is wet and runs on.
- `aLoneWaterGeneratorEditedToMethaneKeepsItsWater` and `aLoneMethaneGeneratorEditedToWaterKeepsItsMethane`: the crash and
  its mirror, each island solved once before the edit (asserted), its list after the edit holding both feeds.
- `randomBuildsBreaksAndGeneratorEditsNeverThrow`: the probe at 40 seeds (2.3 s).

## Runs

- Before the fix (the probe, and `WetDryIslandsTest`'s first three methods): as above.
- `ab852730a`, `select --since 0b53c269f`: 452 `test` and 37 `holdGates` lines (332 classes and 6 class patterns to run,
  151 left-out methods); a sub-thread ran them once: 341 result files, 2434 tests in `test` and 80 in `holdGates`, none
  failed, 9 min 36 s.
- After the probe became a test: `select --since ab852730a` picked `WetDryIslandsTest` only: 6 of 6 passed.
- Final lane: not run (a fix-only patch whose selected classes passed; the owner's word on small fix merges, 2026-12-07).

## Merge checklist

- CHANGELOG: 0.43.4, Fixed. `mod_version` 0.43.4 (patch: a fix only).
- Translation: no change (`en_us.json` untouched).
- Code guide: `runtime-engine.md`, the island compound sets paragraph, snapshot `ab852730a`.
- Tutorial: no change (nothing a player meets changed).
- Tools: none made; the probe is removed (last commit holding it: `ab852730a`).
