# Review of N1: the vessel's bound-gas exchange

Change set `git diff a1fa7349a cd29008a4 -- src`. Code read only; no build and no test run. **read** = seen in the code at the line
given. **computed** = worked out by hand or with `tools/amine-absorption/dm-law.mjs`, not with the Java code. **candidate** =
inferred, not confirmed. `SE` = `science/fluid/network/SoluteExchange.java`, `BGB` = `science/solute/BoundGasBalance.java`.

## 1. Summary

**One defect breaks conservation (F1).** When carbon dioxide displaces hydrogen sulfide and more CO2 binds than there was free
amine, `bind` clamps the free amine at 0 between the two gases. The sulfide's amine is then added on top, so amine is made from
nothing. Computed for 1000 kg of 30 wt% MEA at a sulfide loading of 0.8 with 3000 mol of CO2 in the gas: 987 mol (60 kg) of MEA
made. The SOLUTE transfer books the same kilograms, so the books agree with the error. No test displaces one gas by the other.

**A normal solvent strength switches the exchange off (F2).** Above the law's strength cap the vessel exchanges nothing. The
MDEA cap is 8.4 mol/kg and 50 wt% MDEA is 8.392, so losing 0.1 % of its water stops it. The law is built to extrapolate past
the cap, and `rules/physics.md` asks for extrapolation with a notice. The plan lists this as S25, for the owner's veto.

Other findings that matter:
- F3: the end temperature uses a heat capacity at constant pressure. In a drum near boiling it includes the water's latent heat,
  so the correction fades exactly where a rich flash drum works. The next intervals repair the overshoot.
- F4: a flash or closure that fails inside the exchange holds the island; it is not a skipped exchange.
- F5: in an open or slack vessel the ambient's work is neither applied nor booked, so "0 J" is right only for a rigid vessel.
- F6: the certificate test now solves the law on the server thread.

**Sound (read):**
- Energy in a rigid vessel: the inventory keeps its internal energy and the state is closed again at it (SE:496-497), so the heat
  in the compound's enthalpy moves the temperature and 0 J is right there. (Internal energy is the correct invariant, not enthalpy.)
- Carbon and sulfur: gas and compound move by the same number (SE:443). Bound gas cannot exceed the whole gas (BGB, last line of
  `settle`) or the amine (`BoundGas`, no term is a difference). F1 is in the booking, not in the balance.
- Order: accounts, wet salt, speciation, bound gas, dry salt, solids, cracking, each on the state the last one left (SE:79-91).
  One call per vessel per interval. Lines, junctions, fixed and empty nodes are skipped (SE:74), so nothing exchanges twice.
- No free water, no amine or no acid gas returns before any law solve (SE:408, 416, 423). A model without an amine costs a null test.
- The solve is bracketed and bounded at 400 law solves per answer. An answer that does not settle returns null, with no exception.
  Zero water, amine or gas does not reach a division.
- The set: `IslandSets.boundGas` runs last on both paths that build a list, `FluidFacts` (rebuild) and `PhysicalRegistry.compounds`
  (edit, merge, growth). The model puts the list in package order, so the hash set's order does not matter. A compound the package
  lacks gives place -1, and `binds(g)` guards each use of it. The refinery package has 41 compounds, under the limit of 64.
- Strong anion units: kg of chlorine over the tag's 0.035453 kg/mol gives mol, and `BoundGas.split` divides by the water's kg. A
  model without the tag reads 0.
- Nothing new is saved and no format number is due. No static mutable state, no array kept between intervals, no plain `Math.exp`,
  `log` or `pow` in the added code.

**Not checked:** how often F1 to F4 occur in a running plant; whether `InventoryEquilibrium.solve` converges after a very large
move; the molar masses' sum (the test's mass balance of 1e-10 kg covers it for MEA and MDEA).

Counts: 2 defects, 8 risks, 2 cleanups.

## 2. Findings

| # | Severity | Where | What the code does | Failing state | Proposed fix | State |
|---|---|---|---|---|---|---|
| F1 | defect | SE:439-444 (`bind`), used at SE:473 and SE:495 | **read** Applies the gases in turn and clamps the free amine with `max(0, amine - change)` after each. If CO2's change exceeds the free amine and the sulfide's is negative, the clamp loses the shortfall and the second step adds the sulfide's amine in full. The transfer is `amounts - moles` (SE:499), so it books the made mass. | **computed**, 313 K, fugacity per mole = P/(gas moles). MEA 30 wt%, 4912 mol: H2S loading 0.8, 1500 mol CO2: free 982, CO2 +1336, H2S −1589; right 1235, `bind` 1589: 21.6 kg made. With 3000 mol CO2: 60 kg. MDEA 50 wt%, H2S loading 0.7, 3000 mol CO2: 96 kg. At H2S loadings of 0.5 and 0.6 none is made. | Take the amine once, by the sum of both changes. Limit the changes before they are applied, so that no amount needs a clamp of its own and the three amounts always move by the same number. For the heat estimate (SE:473) bind at most the free amine and scale the heat per mole. Test: the first and third state above. | Fixed: `bind` moves the amine once, by the sum; a move that would take an amount below 0 by more than rounding is skipped. Test `oneGasDrivesTheOtherOffAndNoAmineIsMade` (the three states) |
| F2 | defect (against `rules/physics.md:14`; S25 is open to the owner) | SE:427, BGB:42 | **read** `outsideRange()` rejects a settled answer when the amine is above `interactionCapMolality` or the temperature is outside 273.15 to 423.15 K. `AmineLaw` (lines 82-89, 205-206) extrapolates past the cap by design (D1, S12). | **computed** MDEA at 50 wt% is 8.392 mol/kg, cap 8.4: 0.1 % less water stops it. DEA at 40 wt% is 6.341, cap 6.35. A drum that boils off a little steam stops releasing gas and keeps its loading; at the cap the exchange switches on and off. | Use the settled answer outside the range and keep the notice, as every other property does. Skip only on `littleWater()` or an unsettled law. The clamp at SE:477 then goes too. | Fixed: outside the data the exchange goes on by extrapolation, with the notice; only an unsettled law or `littleWater()` skips. Test `outsideTheLawsDataTheExchangeGoesOnWithANotice` |
| F3 | risk | SE:468-474 | **read** The heat capacity is `U(t+1) - U(t)` of two TP flashes at the vessel's pressure, and the heat per mole is also at constant pressure. A rigid vessel keeps its volume. | **computed** by hand, 100 °C, 1 bar, water at 0.88 bar, 40 mol of other gas: one kelvin evaporates about 125 mol, 5 MJ on top of 3.7 MJ/K of liquid. With almost no other gas one kelvin boils all the water (about 1.6 GJ), the estimated move falls under 1e-3 K and the loop is skipped. The answer is then the one at the starting temperature. At 100 °C the law loses 0.0049 of loading per K and a unit of loading is about 104 K: the move is about 1.5 times too large, and later starts take it back. | Take the heat capacity and the heat per mole from the phases as they stand (sensible heat, partial molar energies at the state). That needs no flash and also removes most of F4. | Accepted as it is; the comment gives the figure |
| F4 | risk | SE:468, 469, 473, 497; catches at SE:93-94; `runtime/ProcessSolveJobs.java:88-95` | **read** Up to four TP flashes, one at `t + 1` and two on stocks the vessel never holds, then a closure. `ThermoHold` and `Nonconvergence` are rethrown at the node; `IllegalArgumentException` is not caught there. All end as a failed interval, "HELD: ...". The other parts have the same shape, but N1 asks for states the vessel is not in. | **candidate** A state whose flash at `t + 1` or on a one-gas stock has no answer. The dry-end states that failed before H1 are now answered, so I have no failing state to name. | F3's fix removes the trial flashes. What is left is the closure of the real stock, as in the account part. | Fixed: a flash or closure without an answer skips the exchange, counted in `boundGasSkips`; it no longer holds the island. A cancelled solve still goes through. Test `anExchangeWithoutAnAnswerIsSkippedAndCounted` |
| F5 | risk | SE:496-501 | **read** The inventory keeps its internal energy and `solve` gets `NaN` for the bag's starting volume, so a vessel that is not rigid changes volume at the ambient pressure with no work. `VesselCrystals` books that work (`ambient * (bag after - bag before)`), and so does the step's transport. The account part omits it too, for small amounts. | **computed** Open tank of rich amine: each mole released pushes back RT, 2.6 to 3.1 kJ, against 79 to 85 kJ of heat: 3 to 4 % of the heat, unbooked. | Pass the bag's volume before the move to `InventoryEquilibrium.solve`, store the energy less the work, and book the work in the same transfer. It is 0 for a rigid vessel. Or state it as a simplification with this number. | Closed: the account part does the same, and the speciation, salt and cracking parts apply no work either; only `VesselCrystals` does. Simplification S27. Test `aSlackVesselKeepsItsInternalEnergy` |
| F6 | risk | SE:150 through `IslandCertificate.exchangeDue` (line 433), `due` (415-425), `Certificates.qualify` (140, 153) | **read** `pending` now solves the amine's law for each amine vessel. `due` calls it up to 2 log2(n) + 3 times per certificate, and its javadoc says this runs on the server thread. The test bounds a resting vessel at 10 law solves per call; the cap is 400. `due` returns early for an island without tags or a reaction plan, so those cost nothing here. | An island with 10 amine vessels, tags and a reaction plan, a horizon of 100 intervals: up to about 16 × 10 × 10 = 1600 law solves in one server tick. | Compute the pending answer in the worker with the interval's result, or decide it at the base only for the bound-gas part (a certified interval repeats its own exchange). Owner's rule: no process state on the tick loop. | Fixed: `pending` reads amounts alone, no law solve and no flash: due where a gas is all molecular or all bound. Limit under this table. Test `pendingReadsAmountsAndNeverTheLaw` |
| F7 | risk | SE:432 | **read** The floor is 1e-6 of the bound gas, not of the molecular gas. | **computed** Lean MEA, CO2 loading 0.1, 40 °C, 1 m3 of gas: equilibrium is 1.3 Pa, 5.0e-4 mol; the floor is 4.9e-4 mol, so the gas may rest at about twice its equilibrium CO2. For H2S at the same loading 0.8 %. It matters only for ppm-level treated gas. | Compare the change with the smaller of the bound and the molecular gas, with a trace floor. Check that a resting vessel still keeps every bit. | Accepted as it is |
| F8 | risk | SE:425 | **read** The strong anion is all of the water's `acid_chloride`. The water's `caustic` and `ammonium` are not subtracted, though `Speciation.netStrongAcid` exists for that. Ammonium is a weak base, so full netting is an approximation. | **candidate** Solvent that takes up ammonium chloride: its chloride is balanced by ammonium but is read as holding amine back, so the vessel binds too little. | Decide the netting once for the vessel and the column, and state it beside D9. | Closed: `caustic_in_water` consumes `acid_chloride` at once, so the tag is what caustic has not neutralised. Ammonium is not netted: simplification S28 |
| F9 | risk | SE:408, 411-416; `FluidThermodynamics.java:430, 440-441, 1557`; `DataRangeNotices.Notice.text` | **read** Three cases a player cannot understand. (a) Outside the range the status line says "Monoethanolamine acid gas absorption strength extrapolated above 9 mol/kg of water" while nothing is absorbed. (b) A lone liquid under half water by moles (MEA above 77 wt%) is not labelled aqueous: no exchange and no notice; with an oil layer beside it the same liquid is labelled aqueous and does exchange. (c) The smaller of two amines keeps its gas with no notice. Also, if the larger amine's bound compounds are not in the package, the smaller one is not tried. | (a) MEA at 36 wt%. (b) A reboiler sump concentrated to 80 wt%. (c) MDEA with some MEA. | (a) goes away with F2. (b), (c): one notice each from `amineRanges`. Choose the amine only among entries that bind a gas. | Fixed: two notices, too little water and a second amine, in full words in `en_us.json`; the amine is chosen among those that bind a gas present (`BoundGasPlan.takingPart`). Tests `aNearlyDryAmineKeepsItsGasAndSaysSo`, `ofTwoAminesTheLargerExchangesAndTheNoticeSaysSo` |
| F10 | risk | SE:482-494 against SE:150 | **read** `pending` tests only the balance at the vessel's temperature. `boundGas` also needs the balance at the end temperature and returns null if that one does not settle. | **candidate** A vessel that settles at t and not at the end temperature: always pending, never exchanged. On an island with tags and a plan no certificate is issued. No state found. | On an unsettled end temperature use the last settled answer, which `BoundGasBalance` keeps. | Fixed: an end temperature without an answer is halved toward the start; the last settled answer stands |
| F11 | cleanup | SE:455-458; test comment in `aLargeCapDoesNotMakeTheVesselSwing` | **read** The text gives 0.005 of loading per K at 40 °C and 220 K per unit of loading, a gain of about 1. **computed** The first uptake test's own numbers (396 mol warm 8.45 K, 4911 mol of amine) give 104 K per unit. The law gives 0.0020 per K at 40 °C and 1.4 bar of CO2, and 0.0049 at 100 °C and 0.3 bar. The gain is 0.2 to 0.5, so an exchange at the starting temperature would overshoot and settle, not swing. | - | Correct the numbers. Then weigh whether the end-temperature search (four flashes and up to 30 answers) is worth keeping against a plain exchange that later starts correct; the owner prefers fewer rules. | Fixed: comments carry the review's numbers; the end-temperature search stays |
| F12 | cleanup | SE:125-126 with 132-133; `ConservativeTransport.java:77-79` | **read** `pending`'s javadoc still says "No solve and no flash: tag sums and the aqueous slot only", then names N1's law solves. The `SOLUTE` kind's text still says its moles are the ion tags'. | - | Update both texts. | Fixed: both texts |

Limit of F6: a vessel that holds both free and bound gas is never pending by amounts, so a certificate does not see its drift
off the balance. A certified interval that books an exchange repeats it; one that books none was within the floor (1e-6 of the
bound gas) at its start, and the exchange is made up at the first start after the certificate ends.

The point below is fixed: `Reactions.boundGases` asks once for the island to grow where its list lacks a compound binding can
make. Test `BoundGasIslandTest`: a world's list, an older saved list, and a list rebuilt from the facts.
Limit, as for the ions: an island asks only where it holds a built closed vessel or a heat exchanger (a `Reactions` site); one of
plain or open tanks alone waits for an edit.

One more point, not counted: an island saved before N1 with an amine and an acid gas keeps its saved list (**candidate**; I did not
follow the whole load path). `Reactions` has growth requests for ions and cracking products and none for bound compounds (**read**),
so such an island would exchange nothing until an edit recompiles it. Only unreleased worlds of this batch can hold one.

## 3. Claims without a test

- One gas displacing the other (F1). `bothGasesShareTheAmine` starts with 80 % of the amine free, and both gases bind.
- "Of two amines only the one with more moles exchanges": no vessel holds two amines.
- "Little water exchanges nothing": the test covers steam without free water and a law that does not settle, not a liquid under
  half water and not `littleWater()`.
- "The balance is taken at the end temperature": tested at 40 °C with a large cap; the 100 °C drum has 40 mol of nitrogen and one
  exchange count, and no test has a cap that is nearly all steam (F3).
- "0 J" and the kept energy: every vessel in the test is rigid. No open tank and no slack vessel (F5), no liquid-full vessel, no
  oil layer, no solids.
- An island lists what binding can make: `BoundGasPlan.close` alone is tested. No test runs `FluidFacts` or
  `PhysicalRegistry.compounds` with an amine in one vessel and the gas in another, or a merge of two such islands.
- The vessel's chloride reaching the law in the right unit: `theWatersChlorideHoldsAmineBack` hands moles straight to the balance;
  `bindingMovesNoTag` has chloride in the vessel but checks only that the tag stays.
- A certificate on an island with a bound-gas exchange: `pending` is tested, `IslandCertificate` with it is not.
- DEA: no test in this file.
