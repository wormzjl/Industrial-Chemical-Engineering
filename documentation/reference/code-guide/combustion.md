# Combustion and gasification

`science/combustion/` is one kinetic model for burning and gasifying, shared by every later user: decoking, burners, flares
and char beds. It is pure and has no Minecraft code. The design is `COMBUSTION_PLAN.md` revision 2 of batch
`2026-11-16-solute-reaction-system`. Nothing in the game reads the module yet.

## The mechanism

`Mechanism.of(catalog)` reads the catalog's `kinetic` reaction records (`Reaction.Kinetic`, sorted by id) and the species'
`idealGasThermo` (see [materials.md](materials.md), the thermochemistry section).

- **Species:** the gas compounds the steps name, in the sorted order of their component ids: CarbonDioxide,
  CarbonMonoxide, Hydrogen, Methane, Oxygen, Water. Nitrogen and every other gas are inert.
- **Steps:** each record is a step, and each branch of a surface step counts as a step. That gives nine steps, in this
  order: carbon_dioxide_gasification, carbon_hydrogasification, carbon_oxidation (the CO branch), carbon_oxidation (the
  CO2 branch), carbon_steam_gasification, hydrogen_oxidation, methane_partial_oxidation, methane_steam_reforming,
  water_gas_shift.
- **Gas step rate:** `k T^n exp(-E/T) Π c^order`, in mol/(m³ s).
  - A reversible gas step subtracts `Π_products c^ν / Kc`, with `Kc = K (p°/(R T))^Δν` (K8).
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
- `Stirred.run`:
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
- A feed of no gas is refused ("feed: no gas").

## The integrator

`StiffMarch` is the one integrator.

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
