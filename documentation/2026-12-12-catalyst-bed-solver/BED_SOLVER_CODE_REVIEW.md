# Bed solver code review (K3R): findings and outcomes

The K3 code review (`K3_REVIEW_REPORT.md`, a read-only review of `science/reactor` at the K3 merge) found 15 items. The
main thread ruled on each (2026-12-21). The fixes landed on the W2 branch `claude/catalyst-reactor-engine` on top of the
wired reactor, as their own commits with their tests. This table gives each finding's outcome. "Report wrong" names where
the review read the code wrongly.

## Findings

| Id | Kind | Finding (short) | Outcome |
|---|---|---|---|
| K3R-01 | defect | `Axis.of` keeps -1 for a missing light compound or tag, and every cycle read indexes it unguarded | `e0c5b5323`. `BedCycle.Laws` is built once per axis and record set, with all indices, and names what is missing. A refused `Laws` gives a `Refused` solve, not an exception. `BedCycle.step` throws on refused laws, and W2 wraps it: `CYCLE FAILED` stops the unit's cycle (no booking, the table kept), not the tick. `BedLawsTest`. |
| K3R-02 | defect | The bed takes the quench at the solve's price, not at its account's energy | `d0a4c8085` (the quench enters with its own account's energy; `quenchPrice` gone) and `1f868be99` (each zone compares with its own inlet). W2 debits the account by `CycleResult.quench`, the exact share taken (moles, tags, energy). Tests: `BedCycleConservationTest` (the quench's energy is the account's share over 1,000 cycles); `BedShiftTest.aQuenchAccountWarmerThanTheTablesClosesOnTheAccount` (a table priced at 50 °C, an account at 150 °C, closes on the account). |
| K3R-03 | latent mint | The table's metal extents use the total cut mass, the march uses the liquid cuts; `depositPerKilogram` is a second deposit | `635a79fd1`: one basis, the liquid cuts. `d92a3f30a`: `Zone.depositPerKilogram` removed; W2 (and W3) wear only from `CycleResult.deposits`. `BedShiftTest.theCycleLaysTheMarchsMetals`: on the table's own feed the cycle lays the march's V and Ni to 2e-6 (the TP-against-PH flash). On that residue the cuts' vapour share is 0.022 %, so the old basis was off by that much; on a lighter oil, by more. |
| K3R-04 | risk | Every zone gets the inlet's shift; a quench take that differs from the table's moves no lower zone | `1f868be99`. A zone keeps its inlet per kg of feed (enthalpy, hydrogen, hydrogen's molar enthalpy, heat capacity). The cycle shifts each zone on the stream reaching it. `BedShiftTest.halfTheQuenchWarmsTheLowerZone`: a 50 °C hydrogen quench at half its 0.05 kg/s set moves the zone-2 well by 19.44 K; the quench's own heat, Δh/(ṁ cp), gives 18.62 K. |
| K3R-05 | risk | The mixture's enthalpy per kg reads a composition change as a temperature change; no bound; NaN possible | Measured first, on the diesel's table at 618 K and 6 MPa, with the hydrogen moved. The mixture form gives -9.10, -2.26, +2.25 and +8.96 K at ×0.8, ×0.95, ×1.05 and ×1.2: over 1 K at ±5 %. So `1f868be99` compares at one composition, built here rather than proposed (open to the main thread's veto). Hydrogen beyond the table's counts at pure hydrogen's molar enthalpy at the zone's temperature: two scalars a zone, 16 B, against the proposal's array of reference enthalpies a table. The residual is 0.11 K at ±5 % and 0.45 K at ±20 % (dissolution). Its limit: any other composition change still reads its datum enthalpy as temperature. A feed cut mix at the composition band's edge (1 % of the moles from pc05 to pc07) reads 0.027 K (`BedShiftTest.aCutMixAtTheBandEdgeReadsASmallShift`). A quench of something other than hydrogen, off its set, is not measured. The rate shift is bounded at ±100 K (`SHIFT_BOUNDED`, a notice, a new table asked); an extent of 0 reads no Arrhenius term; the readings and the energy take the shift unbounded. `BedShiftTest.aShiftPastTheBoundGivesNoNaN` (±2000 K: finite). The unit's band check reads the cycle's own top-zone shift. |
| K3R-06 | cost | A new `Laws` per cycle, string lookups and allocations in the per-entry loops | `e0c5b5323`. `Laws` is shared through `BedShared` (LRU 64, keyed by axis identity and records). Tag, kernel and cut indices are precomputed; the plans are primitive arrays; the crack order is a stable insertion sort. No number moved (26 BITS lines equal). `3c215e4b0`: the ramp test reads `SolverDiagnostics.bedCycles`: 100 cycles over 100 periods. Allocation, counted by the thread's allocated bytes (not timed), on the warmed diesel table: 44,528 B a cycle (18 components, 38 tags, one zone; `BedShiftTest.aCycleAllocatesLittle`, printed, not bounded). |
| K3R-07 | risk | Shared tables hand out mutable arrays | `e0c5b5323`. `Axis` and `StangelandKernel.Row` clone in their constructors and hand out copies; index readers (`molarMass(i)`, `cut(i)`, `tagMolarMass(i)`, `partOf(i)`, `row.entry(i)`) serve the hot paths. No per-table clones. The per-table arrays (`Entries`, the wells, the `Reference` arrays) are left as they are: one owner each, never shared. |
| K3R-08 | risk | `Catalysts.reference` is a lazy unsynchronised map over the catalog; one `EngineBedThermo` workspace | `791e4d58d`. Every catalog design's pellet is resolved eagerly into an immutable map, and no catalog is kept. A record whose reference catalyst is missing gives a refused solve (`BedLawsTest.aMissingReferenceCatalystIsRefused`). `EngineBedThermo` states one instance per solve, or one per thread. W2 builds both per solve job. |
| K3R-09 | owner rule | The march stops 100 K above the catalyst's limit and caps a runaway | Option A, `f70c8929c`. The march runs the whole zone. `EXCURSION` is a notice, and the wear reads the zone's temperature. A march that cannot complete is a refused solve, and the unit keeps its last table. No anchor moved: every anchor BITS line is equal. The hottest case, new in `BedSolveAnchorsTest.aRunawayMarchesTheWholeZone` (Mohanty's gas oil once through silica-alumina, adiabatic, every record, 0.22 kg/s), reads an outlet of 925, 954 and 984 K at inlets of 400, 425 and 450 °C (rises of 252 to 261 K, three flashes). It is marked EXCURSION, DRY_ZONE, SOLUBILITY_EXTRAPOLATED and LOW_WETTING. The half-way flash finds no liquid, so the second half has no rates (`DRY_ZONE`: the bed has no law for vapour-phase hydrotreating). The runaway is still capped at the half, now by the dry rule and not by the stop. The test is named `aRunawayRunsPastTheOldStop`. Its 431 to 465 march steps are over the target of 400 a zone (no assertion there). |
| K3R-10 | risk | A refused solve leaves the reactor without a table | Not a defect in W2: `ReactorOperation` already kept the last table with `TABLE REFUSED: <reason>`, and with no table yet it passes its intake unconverted (`297826b13`, `ReactorCutTest`). |
| K3R-11 | risk | `sulfurHydrogen` NaN at reference 0; `saturationShare` NaN at k = ∞ | `791e4d58d`: `saturationShare` is 1 at k = ∞ (`BedLawsTest.saturationAtAnOverflowingConstantIsWhole`). Report wrong on the rest: the records' reference pressures are validated positive and finite (`Reaction` 315-316, 345-355); `sulfurHydrogen` reads one only where the sulfide constant is above 0; the lines "RateTerms 217, 243" do not exist (the file has 63 lines). |
| K3R-12 | cleanup | `Set.copyOf(notices)` iterates in a per-JVM salted order | `791e4d58d`: `BedTable.enums` makes an unmodifiable `EnumSet` copy, used for the table's notices and the unit's shown conditions and notices (`BedLawsTest.noticesIterateInTheirOrder`). |
| K3R-13 | cleanup | An asphaltene conversion whose `becomes` tag is missing drops that tag mass | `e0c5b5323`: refused where the table is born (`Laws` names the missing tag; `BedLawsTest`). |
| K3R-14 | cleanup | Rigs and dead code; stale docs | The probes became a package-private `Probes` argument (step 0, `934d1ba2f`). The hydrogen `* 0` went in `e0c5b5323`; the dead zone-shift logic in the readings and the duplicate javadoc in `1f868be99` and `635a79fd1`; the stale "Simpson's / straight lines" doc and the cut loop's comment in `791e4d58d`. The `ThermoRefusal` mention is right (the report says so too): unchanged. |
| K3R-15 | cleanup | The bed's mean temperature and `BedLife`'s means are unweighted | `1f868be99`: weighted by each zone's catalyst kg. With equal zones it is the plain mean, as before, so no anchor or life row moved. `BedShiftTest.theBedsMeanWeightsTheZonesByCatalyst` (zones of 1500 and 500 kg at 639.18 and 657.02 K) reads 643.64 K: the weighted mean, not the plain 648.10 K. `BedLife.run` keeps its signature; a new overload takes the masses. No caller uses it yet, and no test has unequal zones for the life means. S1 and C1.6 must switch to the overload to get the weighting. |

## Results that moved

- **BITS (26 lines at `e0c5b5323`).** All equal through `635a79fd1` and `791e4d58d`; three new lines for the runaway case.
  At `d92a3f30a`, the 22 lines that hash a solved table moved: `BedBits` no longer hashes the removed deposit field. This
  is a change of the hash, not of a number. The 4 lines that hash a cycle's effluent or a life row are equal.
- **Memory.** A loaded four-zone reactor keeps 24,632 B (was 24,640); its table 2,312 B (was 2,400). A zone gained four
  scalars and lost its deposit array. `BedMemoryTest` counts 11 zone scalars (was 7).
- **The cycle's rates under a composition change.** At ±5 % hydrogen the shift is now 0.11 K (was 2.26 K), so the
  Arrhenius factor no longer reads about 2 K of false temperature.
- **A quench that differs from its set** now moves the zones below by its own heat (19.4 K at half the set in the test
  case; before, 0 K).

## Cost

A zone now makes a fourth property call: a TP flash of pure hydrogen at its inlet temperature, for the hydrogen's molar
enthalpy. It is not counted in `bedFlashes`, so "three flashes a zone" still holds for the mixture flashes.

## Open

- No W2 test reaches `CYCLE FAILED`: refused laws give a refused solve first, so a cycle that throws is not seen in a test.
- The life loop's catalyst weighting waits for its callers (S1, C1.6) to pass the masses.
- An off-set quench that is not hydrogen keeps the mixture form's datum error (not measured).

## Signatures

`BedSolve.Inputs`, `BedSolve.solve` and `BedLife.run` keep their signatures. Changed:

- `BedTable.Zone` gained 4 components (`inletEnthalpyPerFeed`, `inletHydrogenPerFeed`, `hydrogenMolarEnthalpy`,
  `inletCapacityPerFeed`) and lost `depositPerKilogram`.
- `BedCycle.Readings` gained `zoneShift`.
- `BedCycle.Condition` gained `SHIFT_BOUNDED`.
- `BedTable` gained a sixth component, `laws`; a 5-argument constructor stays.
