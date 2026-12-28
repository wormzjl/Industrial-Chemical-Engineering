# One water chemistry for the whole network and every column: plan

Batch 2026-12-25-amine-absorption, second part. Written 2026-12-26 by the main thread, for the threads that build it.
Facts of today's code: `NETWORK_SOLUTE_SURVEY.md` (by reading). Numbers of the law: `tools/amine-absorption/aqueous-law.mjs`
and the two planning checks in section 4. A statement is *measured* (a script was run), *read* (in the code), or a *candidate*.

## 0. What decides it

The owner, 2026-12-26, in order:

1. "why SWS need dedicated module, shouldn't it be handled by the thermo engine?"
2. "when the player put a mixture of everything inside the column what will happen": he chose **"One model for all"**.
3. "All reaction model needs to be developed with this in mind. Actually computed combination in practice can be based on
   compound matrix of a given system for the sake of performance."
4. Asked whether that is a column's tray liquid alone: **"Yeah I mean whole network"**.

His decision D12 of the solute batch (2026-11-16) already said it: one speciation law, records and not rules, at an interval's
start and in units on accounts, never inside the step's Newton; "later acids and bases (H2S, CO2, amines) add records, not
rules". The amine law and the sour water law of this batch's first part were written as two classes with a service a player
sets. This plan takes them back to D12.

**The rule this plan builds.** Species and reactions of the water chemistry are records. One solver solves them. For each
system (a network island's compound list, a column's axis) a plan is compiled once from the compounds it lists; at a solve the
compounds that are present pick, from that plan, the species that exist and the cheapest exact algebra. No equipment has a
chemistry setting.

## 1. Today, in six lines (*read*, survey sections 1 to 6)

- Three laws: `Speciation.solve` (network vessels, column receivers; one pH over ammonia, hydrogen sulfide, hydrogen chloride,
  caustic; bisection; Bromley; no carbon dioxide), `AmineLaw` (one amine, both gases, one strong anion; Weiland 1993),
  `SourWaterLaw` (ammonia, both gases, strong ions; Edwards 1978). Three activity forms, two sets of constants.
- A vessel runs two solves in sequence, speciation and then the amine's bound gas, each with its own pH. The amine sees chloride
  alone; of two amines the larger takes part.
- A column runs the law its service names, and refuses the rest. Its bottoms are split by the network's law, 7 to 13 % from the
  trays' in fugacity.
- Ions paired with ammonium are tags (kg of the element on the water, no mass, no heat). An amine's bound gas is six compounds
  with moles, whose enthalpy carries the heat of absorption.
- A plan per compound list exists (`SpeciationPlan`, `BoundGasPlan`, built in the `FluidThermodynamics` view's constructor,
  cached per ordered list). It holds indices and chooses no algebra.
- Records exist for four ionisations (`Reaction.Ionisation`): one exponential constant each, one per volatile. The amine and
  sour water constants are Java constants.

## 2. The model

### 2.1 Records

All in the reaction module (D15), loaded by `MaterialCatalog`, each with `id`, `revision`, `source`. Five kinds:

| Kind | Says | Today's content it takes |
|---|---|---|
| **Master** | A neutral compound that has a total in water: its compound id; whether it has a Henry constant (a gas) or stays in the water (an amine); its ion tag, if its ionised part has one; its bound compounds by amine, if it is a gas an amine binds; its cap on molality for the pair terms | MEA, DEA, MDEA, ammonia, carbon dioxide, hydrogen sulfide, hydrogen chloride |
| **Species** | One ion made from masters: the masters and their counts `nu`; protons released `p` (−1 for a protonated base); water molecules `w`; charge `z`; ion size in ångström; its constant as a product of constant records with integer powers; optionally a rate constant (2.8) | protonated amines, carbamates, bicarbonate, carbonate, bisulfide, ammonium, ammonia's carbamate, chloride, hydroxide |
| **Constant** | `ln K = a/T + b ln T + c + d T + e T² + ln scale` (the prototype's one form for Weiland's and Edwards' rows), or a Henry constant in Pa kg/mol | Weiland 1993 Table I, Edwards 1978 for ammonia, the hydrogen chloride record's lumped constant |
| **Pair term** | `beta` for two species, kg/mol | Weiland's fitted table (`AmineLaw.Interaction`); one new term for H+ with Cl− (section 4) |
| **Strong ion** | A tag whose charge is given and does not react | `caustic` (cation); the anion left of a heat stable salt |

Molality of species i: `m_i = K_i(T) · a_w^w · prod_M a_M^nu · h^(−p) / gamma_i`, with `a_M` the activity of master M's molecule
in the water, `h` the activity of H+, `a_w` water's.

Example, in masters: MEA's carbamate is `MEA + CO2 = MEACOO− + H+`, `nu = {MEA: 1, CO2: 1}`, `p = 1`, `w = 0`, `z = −1`, size
4.5, constant = Weiland's carbonic constant to the power 1 times his carbamate reversion constant to the power −1. Ammonia's is
`NH3 + CO2 = NH2COO− + H+` with Edwards' carbamate constant times the carbonic constant, `w = 0`.

The four `reactions/*_ionisation.json` files and `Reaction.Ionisation` go: their content becomes species and constant records.
No saved format names them (*read*, survey section 8).

### 2.2 The law

Unknowns: `a_M` for each master present, `h`, the activity coefficients. Equations:

- A balance per master: `T_M = c_M · a_M + sum_i nu_iM · m_i`, per kg of water. `c_M` is the **molecule's capacity** (2.4).
- Charge: `sum_i z_i m_i + h/gamma_H − m_OH + S+ − S− = 0`, `S` the strong ions.
- Activity: `ln gamma_i = −A z_i² sqrt(I) / (1 + B a_i sqrt(I)) + 2 sum_j beta_ij m_j`, A and B from water's density and
  dielectric constant at T, as `AmineLaw` has it; water's activity as `AmineLaw` has it. A master's molality above its cap
  enters the pair terms at the cap (*read*: `AmineLaw.java:82-88`; MEA 9, DEA 6.35, MDEA 8.4 mol/kg).

This is the Deshmukh-Mather form the amine law already uses, with any number of bases. One amine alone is today's amine law.

### 2.3 The plan and the compound matrix

`AqueousPlan.of(records, compounds, tags)`, built where `SpeciationPlan` is built today and cached with the same key:

- the masters the list holds, with their indices; each master's homes (tag index, bound compound indices); the strong ion tags;
- the species whose masters are all listed; **the matrix**: one row per species, one column per master, with `p`, `w`, `z`;
- the pair terms among those species; the scratch sizes.

At a solve, the masters with a total above zero are the **active set** (a bit mask). The plan keeps, per mask it has met, a
sub-plan: the rows of the matrix whose masters are all active, their coupling graph (a species with two masters couples them),
and per connected part the algebra:

| Structure of a part | Algebra at a given `h` | Where |
|---|---|---|
| One master, no coupling | Linear in `a_M`: closed form | water with ammonia and sulfide, MDEA alone with H2S |
| A star: every coupling meets in one hub master | One monotone equation in the hub's `a`; with one coupled species the quadratic, in the root form `2 T / (b + sqrt(b² + 4 a T))` | one amine with CO2 (today's law to rounding); several bases with CO2 (hub CO2) |
| Anything else | Newton in `ln a_M` with a line search: the balances are the gradient of a convex function | no record set has it today; proved on a made-up set |

Outside it: Newton in `ln h` inside a bracket on the charge balance; passes over the activity coefficients until no molality
moves by 1e-13, at most 200; flags `converged` and `outsideRange`; no allocation, into a caller's state (as `AmineLaw.State`).
A list without a master costs one null test, as today. A vessel whose active set cannot make ions is not solved (2.6).

Why the mask and not the list alone: an island's list is completed and grown, so it names compounds a vessel holds none of.
MDEA alone in a list that also names MEA and ammonia must take the closed form, at today's cost.

### 2.4 Two links to the phases, one algebra

| Where | The molecule's capacity `c_M` | What it means |
|---|---|---|
| A tray (the column's liquid model) | `1 / gamma_M` | only the dissolved molecule counts; the gas's fugacity is `H_M · a_M` |
| A vessel, a gas | `H_M / (F_M · W)` | `F_M` the fugacity per molecular mole in the whole vessel from the flash (*read*: `SoluteExchange.java:807`), `W` the free water: the molecule in every phase counts |
| A vessel, an amine | `1 / gamma_M` | the free amine is in the water |
| Hydrogen chloride | 0 on a tray, `101325 / (F_M · W)` in a vessel (`F_M` in Pa/mol) | a strong acid has no molecule in the water; its activity is its fugacity in atm, the unit of its lumped constant |

So a vessel takes one solve where it takes two today, with one pH, and the amine sees ammonium and caustic. The ions' side is
the same law with the same constants on a tray and in a drum; only the molecule's own solubility differs (S38).

### 2.5 Where the ions live

The state is each master's total. The split into homes is redone after every solve:

- **A carbamate of amine A** holds its gas in the bound compound A·CO2.
- **Every other anion of a gas G** (bicarbonate, carbonate, bisulfide, ammonia's carbamate) is shared over the cations by
  charge: the share `[AH+] / (sum_A [AH+] + [NH4+] + S+)` goes to the bound compound A·G, the rest to G's tag.
- **Ammonia's ionised part** is the `ammonium` tag. **Hydrogen chloride's** is `acid_chloride`.
- A new tag, **`bicarbonate`** (kg of carbon on the water, dissolved, anion), holds carbon dioxide's ions that no amine pairs.

With one amine and no other cation the share is exactly 1: all ionised gas is bound, as today. With a trace of amine in sour
water the bound compounds hold a trace (T-701's case: 1 mol of amine to 2 million of ammonia). A bound compound never exceeds
its amine: `carbamate + [AH+] · (anions / cations) <= T_A`.

### 2.6 When a vessel is solved

With free water (the aqueous slot, as today), and one of: a home holds something (a tag, a debt, a bound compound); a base and
an acid are both present; a strong ion is present with any master. Else nothing is solved (S40; since package W a master whose own
first ion has a constant above 1e-4 mol/kg at 298.15 K, sulfur dioxide, is solved alone too). This is today's rule
(*read*: `SoluteExchange.java:322-323`) with the amine's joined to it.

### 2.7 Constants

| Constant | Source | Why |
|---|---|---|
| Carbonic, bicarbonate, sulfide dissociation; water; Henry of CO2 and H2S; A and B | Weiland 1993 (the amine law's) | the pair terms were fitted with them; one amine alone stays to rounding |
| Each amine's acid and carbamate constants, pair terms, ion sizes, caps | Weiland 1993 (the amine law's) | as today |
| Ammonium's acid constant, ammonia's carbamate, ammonia's Henry | Edwards 1978 (the sour water law's) | as today; NH4+ size 2.5, NH2COO− 4.5; no pair terms (S44) |
| Hydrogen chloride | today's record's lumped constant, against its fugacity; `beta(H+, Cl−) = 0.132`; Cl− size 3.0 | section 4, S39. Its master has no molecule in the water: its activity is its fugacity, its capacity 0 on a tray and `101325 / (F · W)` in a vessel |

### 2.8 Rates

`TrayRateLaw` holds a rate constant per amine in code (*read*, survey section 7). It becomes a field of the species record of
the reaction it belongs to (the carbamate's, or MDEA's bicarbonate), and the enhancement sums `k_b · [B_b free]` over the bases
that have one. A base without a rate (ammonia) adds none. `V3AbsorberEfficiencies` then works where a base has a rate, not
"for amines".

## 3. Ruled out

| Not this | Why |
|---|---|
| A law written for four named bases (my first prototype) | The owner's rule: a new chemistry is new records |
| A service, a mode or a chemistry choice on a column or a drum | The owner's decision |
| The solve inside the step's Newton, or in pipes and exchangers | D12 and D7 stand |
| Every ion as a tag | A bound gas is 7 to 10 % of an amine solution's mass and carries the heat of absorption (owner, 2026-12-25) |
| Every ion pair as a compound | One compound per pair of every cation with every anion; each would need a property record |
| Edwards' constants for all | Weiland's sulfide constant is 0.73 of Edwards' at 100 °C (*measured*); every amine result would move and the pair terms would need a refit |
| The compound records' Henry constant inside the law | IAPWS against Weiland: up to 8 % at 120 °C (*measured*, section 4); one amine alone would move |
| Weiland's Henry constant for the cubic's water pair | It would move every wet gas of the network by 2 to 8 % |
| Three liquid phases on a tray | The tray model has one liquid; a capability limit (S43) |
| Two transfers' worth of solves per vessel | One solve, booked as two `SOLUTE` transfers so the tag pass reads them as today (section 6, A2) |

## 4. Numbers behind it

**The merged law** (*measured*; the prototype's hard-wired version, and its records version run again by the main thread):

- One amine alone, hard-wired, against `dm-law.mjs`: 3,402 states and the 232 measured loadings, equal to the last bit.
- **Records against hard-wired: equal to rounding, not to the bit.** Largest relative difference 1.3e-14 on 6,804 one-amine
  states, 1.8e-14 on sour water and mixtures, 3e-11 on 20,000 random states (a few take another number of passes). The
  master form multiplies the same constants in another order. So a column of one amine moves at rounding; a path written out
  for one amine to keep the bits would be a rule beside the records, and is not built.
- The general solve forced on 17,495 states that have a closed form: 0 failures, within 3.6e-14. On two made-up record sets
  that have none (an amine that also binds H2S; a dimer, a species of three masters and a ring): 5,000 states each, 0
  failures, balances within 6e-16, at most 27 Newton steps.
- Cost per solve, counted: 42 to 47 activity passes in every system; balance evaluations per value of `h`: 2 (one amine, sour
  water), 3 (MDEA with ammonia), 7 (three bases, star) or 3 (the same, general). The script brackets `h` by bisection, 81
  exponentials a pass; the Java law takes Newton in `ln h`, as `AmineLaw` does.
- 20,000 random states of up to four bases: 0 failures with the stable root (38 with the other); at most 105 passes; the inner
  equation rises and is concave, Newton at most 9 steps.
- Sour water, today's law to the new: stripper water (ammonia 0.30, sulfide 0.20 mol/kg, 95 to 125 °C, anion 0 to 0.10)
  ammonia's pressure +1.3 to +6.8 %, hydrogen sulfide's −1.4 to +9.9 %; with CO2 0.05 its pressure −10 to −14 %.
- 45 wt% MDEA with ammonia 0 to 0.5 mol/kg: both gases' pressures fall at every row (40 °C, sulfide loading 0.15: 4,545 to
  3,726 Pa). MEA with MDEA, and MEA, DEA and ammonia together, solve. A trace of ammonia is continuous down to 1e-12.

**Henry constants, three sources** (*measured*, `tmp/amine-law-check/henry-compare.mjs`; Weiland over IAPWS G7-04, which the
cubic's water pair is derived from at 25 and 100 °C):

| °C | 25 | 40 | 60 | 80 | 100 | 110 | 120 | 125 |
|---|---|---|---|---|---|---|---|---|
| CO2 | 1.019 | 1.019 | 1.029 | 1.046 | 1.063 | 1.070 | 1.075 | 1.077 |
| H2S | 0.991 | 1.022 | 1.039 | 1.029 | 0.993 | 0.967 | 0.937 | 0.920 |

**Hydrogen chloride's activity** (*measured*, `tmp/amine-law-check/hcl-gamma.mjs`, 25 °C): the new form with one pair term
against today's Bromley form, as a ratio of the pressure over the acid (the coefficient squared):

| mol/kg | 0.01 | 0.1 | 0.5 | 1 | 2 | 3 | 4 | 6 |
|---|---|---|---|---|---|---|---|---|
| new / today | 1.008 | 1.026 | 1.041 | 1.049 | 1.015 | 0.946 | 0.865 | 0.702 |

## 5. Simplifications (open to the owner's veto) and what moves

| # | Simplification | Effect |
|---|---|---|
| S38 | The molecule's own solubility is the cubic's in a vessel and the law's Henry constant on a tray | At most 8 % apart at 25 to 125 °C, on the molecular share alone: under 0.1 % of an amine's gas at a loading of 0.3. The ions' side is one law. **Ammonia** (*measured* by the column thread, 2026-12-26): the cubic's is 0.72 of Edwards' at 40 and 110 °C at infinite dilution (its pair with water is E-PPR78's constant, not a Henry record). Built: ammonia's compound record holds the law's own constant (`henry_in_water`): 1.02 and 1.00 of Edwards' (S46 of `AMINE_ABSORPTION_PLAN.md`) |
| S39 | Hydrogen chloride's activity in the one form | Its pressure within 5 % of today's up to 3 mol/kg (10 wt%), −14 % at 4, −30 % at 6. A notice above 3 mol/kg |
| S40 | A weak acid or a base alone in water is not solved | At most 0.4 % of the dissolved gas is ionised (CO2 or H2S at 1 bar, 25 °C; ammonia at 1 mol/kg). Today's rule |
| ~~S41~~ | ~~Strong ions stand at the sump's strength per kg of water on every water tray~~ **Struck 2026-12-27, not built.** In force: a salt goes with what does not boil. Where the feed's amines outweigh its strong anion, a tray's strong ions are in proportion to its amines, else to its water | *Measured* (`UNIFIED_AQUEOUS_A3_DESIGN.md`, section 3): S41 makes the wash water over a regenerator's feed an acid of pH 1.1 that holds every mole of ammonia (0.0008 Pa for 391). What the rule leaves out: a salt is in the liquid from its feed tray down. The rule reads that from the amine or the water on the tray, not from the tray's own flow. So a wash tray's trace of amine holds its share of salt (0.0042 mol/kg of MEA on the top tray), and a feed with nearly as much anion as amine switches from one measure to the other. None where a column holds no strong ion |
| S42 | Ions that no amine pairs are tags: no mass, no heat (S5 and S24, now for carbon too) | As S5 and S24; in an amine solution with 1 mol of ammonia to 980 of amine, 0.1 % of the heat of absorption |
| S43 | A column's trays hold one liquid: water trays where the feeds' aqueous liquid outweighs their oil liquid, oil trays else; the other liquid joins the bottoms at its nozzle (D10). The choice in force stays until the other side is twice as heavy | A notice where the lighter side is above 5 % of the heavier: a second liquid on the trays is not modelled |
| S56 | Hydrogen sulfide gives off one proton: no sulfide ion (its second pK is about 13.4) | Strong caustic holds up to twice the hydrogen sulfide a mole; none under pH 10 |
| S44 | Ammonia's species have no pair terms | Edwards' measured points fit as before: total pressure 0.54 to 1.42 of measured at 3 to 9 mol/kg (*measured*) |

**References that move.** Old value, new value and bound go into each stage's review.

| What | Why | Expected |
|---|---|---|
| A column of one amine, no strong ion | the same constants multiplied in another order | the law within 1e-11 relative; the column's products at its solve tolerance |
| A vessel's amine split | another numeric path to the same balance | within 1e-8 relative |
| The network's sour water (drums, receivers, sheets) | the lumped records give way to the one law | pressures by about −13 to +3 % (*candidate*: 1.07 to 1.13 today against the sour water law, 0.99 to 1.10 new against it) |
| Sour water trays, the stripper's products | constants and activity | ammonia's pressure +1 to +7 %, sulfide's −1 to +10 % |
| `u300.case` to `u700.case`, their sizes and set points | the three rows above | made again in A5; the H2S record alone moved a furnace set point from 733 to 678 K |
| `SpeciationTest`'s hydrogen chloride pin (1 %) | S39 | 5 % to 3 mol/kg |
| A water's pH on screens, walls and sheets | the one law's pH is on the hydrogen ion's activity | higher by 0.08 at an ionic strength of 0.1 mol/kg, 0.13 at 1 |

## 6. Stages

One build thread runs Gradle at a time. Every stage ends with a report and a stop. Tests: only what
`node tools/merge-lane/affected.mjs select --since <last pass>` picks, by the rule in `AGENTS.md`; left-out tests by name where
a stage names them. Rules files to read first: `rules/physics.md`, `rules/saves.md` (A1, A2, A3), `rules/measurement.md`.

### A1. The law, its records and its plan (no caller changes)

- **New**, package `science/aqueous`: `AqueousRecords` (the five kinds, immutable, from `MaterialCatalog`), `AqueousPlan`
  (2.3, with its sub-plans per mask), `AqueousLaw.solve(plan, kelvin, totals, capacities, strongAnion, strongCation, state)`
  (2.2, 2.3), `AqueousState` (molalities, activities, pH, ionic strength, each gas's pressure, the homes' split of 2.5, the
  flags, the counts). `DeterministicMath` for every `exp`, `log`, `pow`. No allocation in `solve`.
- **Data**: the records of 2.7, in the reaction module's folder. Values copied from `AmineLaw.java:106-143`,
  `SourWaterLaw.java:61-73` and the four ionisation files, each with its source line.
- **Twin**: `tools/amine-absorption/aqueous-law.mjs` in its records form; its `point` command prints reference states.
- **Tests** (`AqueousLawTest`, `AqueousPlanTest`):
  1. One amine alone, 72 states of `AmineLawTest`: within 1e-11 relative of `AmineLaw`, for MEA, DEA, MDEA, with a list that
     also names the other bases at zero.
  2. 40 states of the script (sour water with and without CO2 and strong ions; MDEA with ammonia; MEA with MDEA; MEA, DEA and
     ammonia): within 1e-10 relative (the script's passes stop there), at the engine's density of water.
  3. The vessel link: a state solved with `c = H/(F W)` gives the same ions as the tray link at the same fugacities.
  4. The homes: one amine alone, all ionised gas bound, share exactly 1; a trace of amine in sour water; bound never above its
     amine over 5,000 random states; each element closes to 1e-12.
  5. The plan: the matrix printed for "MDEA, NH3, CO2, H2S" as the script prints it; the structure chosen per mask; a list
     without a master gives null.
  6. Hydrogen chloride against the table of section 4.
- **Shared files**: A1 changes neither `MaterialCatalog.java` nor `Reaction.java`. `AqueousRecords` has its own reader and its
  files stand in `data/icheme/materials/aqueous/`, which the catalog does not read. The catalog's hook (about 10 lines) comes in
  A2: the pressure swing adsorption batch held the file as its hot file and released it on 2026-12-26 (its commit `7f0f570c4`
  on `claude/psa-look`); that batch merges this one and resolves where the two changes meet.
- **Pitfalls**: the root form (2.3); a share that must be exactly 1.0 with one cation; `-0.0` in a total; a master at zero
  must not enter a logarithm; the cap applies to the pair terms alone.
- **Done**: the six tests pass; `AmineLaw` and `SourWaterLaw` untouched and still used.
- **Reviewed** 2026-12-26 (`UNIFIED_AQUEOUS_A1_REVIEW.md`): constants, mass action, charge balance and the four algebras found
  right; four defects (an amine's cation booked on a tag it does not have where its list holds no acid gas; a throw on an
  absent gas's capacity; pair terms without a revision; the cap untested) and five risks, ruled and fixed in A1.

**As built** (2026-12-26; compiled with javac, tests run without Gradle). What differs from the text above, or was open in it:

- The 41 record files stand in `data/icheme/aqueous/` and `AqueousRecords.parse` reads them; the catalog does not in A1 (its file is another batch's).
  `data/icheme/materials/` is no place for them until its hook exists: `MaterialReloadListener` and `verifyMaterialIndex` take every file below it, and an unknown kind refuses the world.
- A carbamate's constant is the formation constant times the amine's acid constant, both to the power 1 (`AmineLaw`'s `Kc = AmH AmCOO / (Am² CO2)`).
- A pair term is scaled by the cap of the master its two members are made of; a pair of two capped masters by the lower scale.
- Anions beyond the cations that pair them (a trace of amine under much carbon dioxide) stand with the hydrogen ion: they count
  as the gas's molecule. So a bound compound cannot exceed its amine, and with one amine above that the share is exactly 1.
- Ammonia's tag counts the nitrogen of its carbamate too; the carbon goes by the share rule.
- The plan's masters stand in the order of the system's list; it is null without `Water` too.
- Measured: one amine alone within 3.9e-14 of `AmineLaw` on the 72 states, 3.1e-14 with a strong anion up to twice the amine; the script's 40 states
  within 6.0e-11 at the engine's density of water (the script's stand-in moves a pressure by 1.6e-5 at 40 °C and 1.1e-4 at 125 °C); the vessel link within 1.4e-14 of the tray; 5,000 random
  waters: elements to 5e-16, charges to 9e-16, no failure. Hydrogen chloride's pressure over today's: 1.050 at 1 mol/kg, 0.947 at 3.
- Balances solved in the charge equation, 40 to 120 °C: 26 for one amine (as `AmineLaw`), 31 for sour water, 32 for MDEA with ammonia, 31 for MEA, DEA and ammonia with 115
  steps of the star's equation; at most 247 in the random waters.

**After the review** (2026-12-26; its points F1 to F4 and R1 to R5, compiled with javac, tests run without Gradle):

- F1: whether a master is an amine that a gas binds comes from all the records; a master without an ion tag keeps the ions no
  compound holds. F2: a capacity is read only where the total is above 0. F3: a pair set is a record with id and revision, and
  `AqueousPlan.revision()` joins `id@revision` of all a plan reads, sorted. F4: twelve states above the caps, within 3.1e-14 of `AmineLaw`.
- R1: each activity coefficient has its own step. Where it swings back by `r` of its last distance, `r` above 0.5, the step is
  divided by `1 + r` (half for an even swing); it grows again where the coefficient goes on the same way. A plain halving did
  not do: 30 mol/kg took 153 passes and mixtures with an amine reached the cap of 200. Hydrogen chloride over a film of water
  to 12 mol/kg, 0 to 150 °C: at most 61 passes. The balances a solve takes stay (three bases: 32 for 31).
  Past about 140 mol/kg of ammonium or amine chloride the law gives no answer; the solid forms far below that.
- R2: `pair_range_mol_per_kg` of a species, the ion's molality (chloride: 3). R5: `converged` needs the charges balanced.
- R3: in a vessel, the pressure over today's at the same fugacity per mole, to 3 mol/kg: 0.95 to 1.04 at 25 °C, 0.89 to 1.00 at
  60, 0.81 to 0.97 at 100. The constant is the same; the new Debye-Hückel slope follows the temperature, today's does not. Today's
  three passes do not settle there: at 3 mol/kg its pressure is 0.80 of its own form's, so that row compares the form.
- The range that raises the notice is a model's (*ruled*): `minimum_kelvin` and `maximum_kelvin` of a pair set that names its `masters`, each
  amine's and `ammonia_set` (no terms), 273.15 to 423.15 K as `AmineLaw` and `SourWaterLaw` state; the fitted data's own range is still to be read
  from the sources in Weiland's tables. A constant keeps its source's printed range as a fact (`source_minimum_kelvin`, `source_maximum_kelvin`), read by no solve. As printed (Weiland Table I, Edwards Tables 1 and 3 and equation 20): the acid constants of MEA and DEA 0 to
  50 °C, MDEA's 25 to 60, the carbamates' 18 to 120 (MEA), 18 to 100 (DEA), 20 to 60 (ammonia).
  Hydrogen chloride's source prints no range, so it has none.
- `AqueousPlan.capacity(master, F, W, T)` gives a vessel's capacity, hydrogen chloride's in atm.

### A2. The network on it

**Written 2026-12-26** (design and results: `UNIFIED_AQUEOUS_A2_DESIGN.md`), not yet run with Gradle.

Step 0, before code: read `SoluteExchange` (273-360 speciation, 396-553 bound gas, 749-822), `TagTransport.java:561-574`,
`IslandSets.java:250-312`, `IslandCertificate.java:167-173, 397-440`, and send the main thread the closure's design in at most
40 lines. Then:

- `FluidThermodynamics` (534-548): `AqueousPlan` in place of `SpeciationPlan` and `BoundGasPlan`.
- `SoluteExchange`: the parts "speciation" and "bound gas" become one. One closure per vessel, the bound gas's of today (on the
  end temperature, internal energy kept) with the one law inside; where no bound compound moves it ends as the speciation's
  does. Booked as two `SOLUTE` transfers, molecules to tags and molecules with free amine to bound compounds, so the tag pass
  and the certificate read them as today. `pending` keeps its amounts-only test on the plan's homes.
- `IslandSets`: what an ion or an amine brings to a list comes from the master records, not from `BoundGasPlan.AMINES`.
- `TopSplit`, `SheetTags`: the one law with the vessel link.
- The tag `bicarbonate`; `Speciation.solve`, `Speciation.gamma`, `SpeciationPlan`, `BoundGasPlan`, `BoundGasBalance`,
  `Reaction.Ionisation` removed. `Speciation.acidSidePh` stays until A4.
- Counters: `speciations` and `boundGasSolves` become one count; the budget per vessel is at most today's sum.
- *Measured* 2026-12-26: the cubic's ammonia is 0.72 of Edwards' at 40 and 110 °C and infinite dilution, 0.79 and 0.76 at 1 mol/kg.
  Its pair with water is E-PPR78's constant k = −0.276; the two gases have pairs from a Henry record. Ruled: a Henry record (next line).
- **First**: ammonia's Henry record (S38; measured 0.72). Print the source of every pair of ammonia before and after (only the
  water pair may change), then the cubic against Edwards at 40 and 110 °C, at infinite dilution, 1 and 5 mol/kg. More than 10 %
  off at 1 or 5 mol/kg: stop and report.
- A sheet's drum closes as the world's vessel does, bound gas included: one closure, called from both.
- No answer from the law (also above 100 mol of ions per kg of water): the vessel keeps its split until the next start,
  counted, and `pending` skips it. A debt is clamped by the caller and stays on its tag.
- The range that raises the out-of-range notice stands on a set record (each amine's pair set, ammonia's set): 0 to 150 °C, as
  the two laws state today. A constant's printed range (the amines' acid constants end at 50 to 60 °C) is a fact of its source.
- **Tests**: the survey's section 9 list, moved to the one law; a vessel that holds MDEA, ammonia, both gases and chloride
  (one pH, every element closes, the amine's bound gas falls as ammonia rises); the left-out save and compatibility tests by
  name (a tag is added).
- **Done**: no class of the network names an amine or a gas by id outside the records; moved references listed.

### A3. The columns on it

- `V3AqueousProperties` becomes the one concrete class on `AqueousLaw` with the tray link; `V3AmineProperties` and
  `V3SourWaterProperties` go. Enthalpy as `V3AmineProperties` has it, for every amine.
- `V3Chemistry`: no kind, no amine id. It holds the strong ions per mole of amine or per kg of water (the rule in force beside S41); the bases come from the axis.
- `ColumnService` goes, with its saved fact, its wire flags and its selector. `SolventService` and `SourWaterService` join
  `AqueousService`: ion tags and bound compounds to totals at the inlet, the homes of 2.5 at each liquid product.
- Water or oil trays by S43, decided at each request from the feeds, stated on the column's screen with the bases and acids it
  found. The refusals that were a service's become capability limits of water trays, with what the player can do.
- `TrayRateLaw` and `V3AbsorberEfficiencies` by 2.8.
- Formats: state 59, shape fields 22, `icheme-51`, results 5 keep their numbers (this batch's, never on `main`: check with
  `git grep` on `main` first); `FORMATS.md` rows changed in the same commit.
- **Tests**: the regenerator, absorber and stripper runs; one amine at the solve tolerance; an absorber whose gas brings ammonia; a
  regenerator whose reflux gathers ammonia (T-601's case, `TEST_WORLD_TREATING_PLAN.md` 7.3); a stripper with a trace of amine;
  two amines; the four left-out sweeps by name.
- **Done**: no code or text names a service; the reader list of the column thread (five groups) is empty.

### A4. One pH for the readers

**Written 2026-12-28** (`UNIFIED_AQUEOUS_A4_REVIEW.md`), not yet run with Gradle.

`StockContents` (239-250) and `CorrosionStandard` (240-245) read the law's pH where a vessel was solved, and count the ionised
sulfide. `SoilWater` keeps `acidSidePh`. The units on accounts (desalter, boiler drum, tower basin, reactor, purifier) are
unchanged: noted, not built.

### A5. The test world settled again

`u300.case` to `u700.case`, sizes and set points made again; every unit's marks within 6,000 ticks; the joined world.

### A6. Guide, screens, review

The chapter "Gas treating" without a service; the software renders of the column's screens; one review of the whole (Opus
xhigh); then the batch's remaining items. The final lane only on the owner's word.

## 7. Every other reaction model against the rule (*read*, survey section 7; nothing here is built in this batch)

| Model | State |
|---|---|
| Combustion, gasification, reforming, shift, decoking; light cracking; salt; tag reactions; surface coking | Records, chosen from the mixture by a plan: follows the rule |
| The catalytic bed | Records in a closed set of forms; products limited to three compounds |
| Thermal cracking of cuts | One record, its algebra written for it |
| Oxygen in a reactor; catalyst sulfiding, stripping, burning, wear | Code with constants in the class |
| The desalter; the gas purifier (fixed shares, a placeholder) | Code |
| Corrosion, fouling, erosion, scale | Code, mechanism by mechanism |

## 8. Order and threads

1. A1: the column thread, now, written and checked without Gradle while the plant thread proves T1.5 to T1.8.
2. A2, then A3: the column thread, with Gradle, after the plant branch is merged.
3. A4: with A3. A5: the plant thread. A6: both, then the review.

Estimate: 4 to 6 days of thread work.
