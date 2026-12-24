# Combustion and gasification

Up: [code guide](README.md)

`science/combustion/` is one kinetic model for burning and gasifying coke and gas. It is pure and has no Minecraft
code. Its users are decoking (`Decoke`, below) and a hot coil's light cracking steps (`Mechanism.of(catalog, CRACKING)`,
[solutes-reactions.md](solutes-reactions.md)).

## The mechanism

`Mechanism.of(catalog)` reads the catalog's `kinetic` reaction records of the set `combustion` (`Reaction.Kinetic`, sorted by
id) and the species' `idealGasThermo` (see [materials.md](materials.md), the thermochemistry part). `Mechanism.of(catalog,
CRACKING)` reads the light compounds' cracking steps instead (a hot coil's plug, [solutes-reactions.md](solutes-reactions.md)); `Integrity` and
`Reactions` read only the combustion set.

- **Species:** the gas compounds the steps name, in the sorted order of their component ids: CarbonDioxide,
  CarbonMonoxide, Hydrogen, Methane, Oxygen, Water. Nitrogen and every other gas are inert.
- **Steps:** each record is a step, and each branch of a surface step counts as a step. That gives nine steps, in this
  order: carbon_dioxide_gasification, carbon_hydrogasification, carbon_oxidation (the CO branch), carbon_oxidation (the
  CO2 branch), carbon_steam_gasification, hydrogen_oxidation, methane_partial_oxidation, methane_steam_reforming,
  water_gas_shift.
- **Gas step rate:** `k T^n exp(-E/T) Π c^order`, in mol/(m³ s).
  - A reversible gas step subtracts `Π_products c^ν / Kc`, with `Kc = K (p°/(R T))^Δν`.
  - A fractional order is linear below 1e-9 mol/m³.
- **Surface step rate:** `k exp(-E/T) max(0, p - p*)`, in mol of carbon per m² of exposed surface and second, with `p` in
  bar.
  - `p*` is the driving gas's pressure at equilibrium with the products present. Under a root (hydrogasification), the
    product pressure is at least 1e-12 bar.
  - A surface step never lays carbon down.
- `K` comes from `ReactionEquilibrium.lnK` on the records' thermochemistry, with the solid at unit activity.
- `rates` writes the nine rates in mol/s and counts its calls in a `Tally`. The Tally also flags a gas step that ran below
  `fitted_from_kelvin` (1 000 K), which the caller reports as a notice.

## The reactors

- `Plug.run`:
  - Volume `τ N_in R T_in / P`, with the surface spread evenly along it.
  - The state holds the species' amounts, then the carbon used by each surface step. It marches over the length, from 0
    to 1.
- `Stirred.run` (in `src/test`, beside `StirredTest`: no game path uses a stirred zone):
  - Volume `τ N R T / P` at the zone's own state.
  - The steady state is `F = feed - state + change = 0`. It is found by marching `dθ` from the start (`FEED`, or `LIT`)
    until `|F|₂ < 1e-9` of the feed's moles. There is no direct Newton solve: a zone can have more than one steady state,
    and the march defines which one is returned.
  - `LIT` starts from the feed's atoms as complete products, as far as the oxygen lasts: carbon to CO, then hydrogen to
    water, then CO to CO2.
- **Temperature:**
  - `Energy.adiabatic()`: Newton on `Σ n H(T) + inerts H(T) + C (T - T_in) - carbon H_C(T) = H_in`, held inside 200 to
    6 000 K.
  - `Energy.isothermal(T)`: the temperature is fixed.
- `Result` gives:
  - the outlet amounts, and the carbon used, in all and by step
  - the outlet temperature, and the standard heat on the records' formation enthalpies
  - the evaluations, and the steps rejected, forced and tried
  - whether the run is complete (a plug: the march reached the zone's end; a stirred zone: it came to rest), and whether a
    gas step ran below its fit
- `N`, the gas moles, counts the species and the inerts, never the carbon states.
- A feed of no gas is refused ("feed: no gas"). A feed's diluent (gas without thermochemistry) counts in `N`; its heat is
  in the feed's constant heat capacity flow.

## The integrator

`StiffMarch` (`science/math`, shared with the cracking plug and the trickle bed) is the one integrator. An accepted state's first Newton round serves the full step, the first half step and the retries, so a field answers the same for the same state.

- **Step:** backward Euler with step doubling (one full step and two half steps), and Richardson extrapolation when no
  entry goes negative.
- **Newton:** each implicit step is a Newton solve with a forward-difference Jacobian. The difference step is
  `max(1e-11 scale, 1e-6 |z|)`, and the linear solve is `SmallDenseSolve.solvePivoted`.
- **Solution rule:** an amount a round would take below 0 is held at 0. A round counts as a solution only if its last
  round held nothing. That keeps the element balances exact to rounding.
- **Step control:** a step is accepted at error ≤ 1 (of `tolerance × scale`). The step grows by at most 4 times and
  shrinks by at least 0.3 times. A failed solve divides the step by 4. A step below `1e-12` of the length is taken as it
  is and counted as forced, and the next step is 4 times larger.
- **Budget:** a march tries at most `STEPS` (20 000) steps, and a forced step whose state is not finite and at or above 0
  ends it with the state before that step. Either end is not `complete`; the state still balances its elements.

## Decoking

`Decoke` gives a coked heat side's term per kg of what passes.

- `Setup.of(model, mechanism, reactions, thermo)`: per species its `account` record's tag on the model's axis and the
  tag's molar mass; per other compound of the model its thermochemistry (an inert) or none (a diluent). Null where a
  species has no account.
- `passage(model, last, pipeId, setup, heatCapacity)`: from the pipe's transfer in an interval, the direction with the
  larger mass. Per species the gas row's moles (`GAS_ROW`) per second plus the donor's account (kg per kg of the donor,
  times the mass flow, over the molar mass), at or above 0; the other gases with thermochemistry are inerts, the rest the
  diluent. The temperature and pressure are the inlet end's, the donor the gas came from; where the donor is
  empty at the interval's end, the other end's. A fixed node is never empty. The heat capacity flow is the inlet end's
  frozen heat capacity (its enthalpy on its own phase amounts at `T ± 0.05 K`, `FluidThermodynamics.state`) times the mass flow, less
  the species' and the inerts' `n cp`, at or above 0. The residence time is the pipe's volume over the volume flow of every
  phase. Null where no gas or no volume passed or both ends are empty.
- `flux(mechanism, feed, pascal, area)`: the surface steps' rates at the feed's state, kg of carbon per m² and second; a
  side is left out below `NEGLIGIBLE` (1e-9).
- `term(mechanism, passage, area, accountMolarMass, cokeKg)`: `Plug.run` (adiabatic, 1e-4). `kgPerKg[i]` is the change of
  species `i` times its account's molar mass over the mass flow; the coke used is their sum, so the mass of wall and stream
  closes exactly; the heat is the standard heat over the mass flow (the engine's datum is 0 for every gas). The cap (S4)
  `f = min(1, 0.5 cokeKg / (cokePerKg massKg))` scales all three. A clean wall holds at most `CLEAN` (1.2e-6 kg/m²,
  1 nm of coke). Where the coke left would be at or below `CLEAN × area`, the slice takes all of it:
  `f = min(1, cokeKg / (cokePerKg massKg))`. The wall still falls only by what the tag pass books. Null where the coke used
  is not above 0.

In the engine:

- The screen, `Reactions.screen`, runs at the walls' cadence on the server thread for each heat side whose wall holds
  more than `CLEAN` (`Reactions.cokeLoads`, from `Integrity::cokeLoad`). It makes one passage (without the heat capacity) and one
  `flux` call on its island's last booked result, and counts `decokeScreens`. The side is burning when the flux is at or
  above `NEGLIGIBLE`. A change of the flag wakes the island (`IslandCoordinator.decokesMoved`). The server's plan holds
  no burns, so `plansMoved` would not see the change.
- The dispatch reads `Reactions.decokes(island)`. For each burning side it builds a `Decoke.Request`: the pipe, the
  coke (load × clean wall, read at that moment) and the area. With them goes the island model's `Setup`, cached per
  model. All of it rides in `FluidIslandCommand.decokes`.
- The job, in `RetainedSolver.solve` before `replayStart`, calls `Decoke.apply` on the island's committed interval.
  Per request it makes the passage with the heat capacity, then the term. The job's snapshot takes
  `withReactionHeat(joulePerKg)` on that pipe, and the plan takes `withBurns` (the six accounts' tags and `kgPerKg`).
  The heat and the accounts of a slice so come from one term. The job counts `decokeEvaluations`. With no committed
  interval, there is no term.
- The terms of the accepted slice stay on the island as state (`IslandCoordinator.decokeTerms`; never saved). The
  side's status line reads them: `DECOKING: <kg> kg of coke left`, then `burn: gas steps below their fit` and
  `burn: integration cut short` (`Reactions.decokeStatus`, English words like every heat side's status, no lang key).
- A slice with a reaction heat is not certified (`IslandCertificate`). The next dispatch's `ShaftPlan.apply` sets the
  heat to 0 on every pipe without a `REACTION` plan, so a side that stops burning stops being heated. A checkpoint
  saves the accepted graph's `reactionHeat` with it. After a load the sites' flags are rebuilt by the first screen, so
  the first slice after a load has no term.
- The tag pass runs for a plan with a burn even where no node holds a tag (a decoking gas of steam and air holds none
  before its first slice). `Integrity` books the burn ([integrity.md](integrity.md)).

**Snapshot:** `1460e820a`, 2026-12-24 (batch 2026-12-23-test-world-hydroprocessing).
