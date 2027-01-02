# Industrial Chemical Engineering (IChemE)

The **Industrial Chemical Engineering (IChemE)** mod aims to introduce scientifically accurate chemical process simulation to Minecraft, starting with common crude oil refining processes. It is built with both education and entertainment in mind. While having some fundamental knowledge of chemical engineering is preferable, you can still dive right in by following the **built-in tutorial**, which guides you through your first plant step by step.

**Join the discussion on Discord:** [discord.gg/HHNZzUVBhZ](https://discord.gg/HHNZzUVBhZ)

> **Alpha Testing Notice:** This mod has been under development since mid-2026. Its principal features are done and ready for broader alpha testing, though due to its complexity I do expect it to bug out quite often—please report an issue on GitHub if your build gets stuck or enters a hold. A **beta release** is expected in **Q1 2027** with some survival elements implemented.

![Hydroprocessing unit](https://github.com/wormzjl/Industrial-Chemical-Engineering/blob/472168a910dee3d4c44e5d8238f19e0b2348fd6b/documentation/screenshots/2027-01-02_21.34.40.png?raw=true)

---

## Currently Implemented Features

- **Async Simulation Engine** — Updates every 5 seconds off the main thread, making mechanistic simulation possible while preventing it from lagging or hanging the game. Multi-core CPUs and servers will benefit from this significantly.
- **Realistic Fluid System** — Features a flexible, easy-to-use pipe-laying tool where flow is driven by pressure differences. Lines and equipment have realistic pressure drops, and solid particles in your fluid can clog pipes if not handled properly. Compatible with Forge/NeoForge fluids via converters.
- **Thermodynamic Engine** — Uses real physics to calculate how mixtures *(yes, everything is a mixture)* boil and condense, with support for solid and supercritical phases where data are available.
- **Simulated Equipment** — From distillation columns *(a full MESH solver)* and multi-zone trickle-bed reactors with custom catalysts *(modeled reaction kinetics)* to pumps, compressors, vacuum pumps, furnaces, boilers, heat exchangers, air coolers, PSAs, and more—each with its own mechanistic model and role within the mod's framework. Equipment is subject to fouling and corrosion, and things can go horribly wrong if your plant is not well designed and operated.
- **Flexible Equipment Construction** — Every piece of equipment comes in varying sizes and capacities. Players can use the **Equipment Constructor** to build custom-designed units suited to their process, ranging from a few meters to over **100 m tall**.
- **Process Simulator & Plant Control** — Includes an integrated **Process Simulator** to simulate and size your equipment and pipelines before construction, along with a **DCS (Distributed Control System)** and programmable control systems to help you run the entire plant.
- **Rotating Equipment & Mod Compatibility** — Includes engines, turbines, and motors compatible with **Create** *(not ready for Aeronautics, though)*. More mod integrations are planned, and suggestions are welcome.

![CDU](https://github.com/wormzjl/Industrial-Chemical-Engineering/blob/472168a910dee3d4c44e5d8238f19e0b2348fd6b/documentation/screenshots/2027-01-02_21.36.34.png?raw=true)

![PIPES](https://github.com/wormzjl/Industrial-Chemical-Engineering/blob/472168a910dee3d4c44e5d8238f19e0b2348fd6b/documentation/screenshots/2027-01-02_21.51.40.png?raw=true)

---

## Available Units & Test Worlds

At the current stage, **crude oil distillation** and **hydrotreating** are the two main refinery units you can build. To help you get started, I've included **two test worlds** in the **World Type** selector.

*Note: World generation and unit startup will take some time.*

---

## Planned Refinery Processes

- Steam-methane reforming
- Steam cracking
- Delayed coking
- Fluid catalytic cracking
- Ebullated-bed / slurry-bed hydrocracking
- Coal and biomass combustion and gasification

And once the refinery is feature-complete, I plan to move on to **bulk and fine chemicals**, with much more to come!

![CDU](https://github.com/wormzjl/Industrial-Chemical-Engineering/blob/472168a910dee3d4c44e5d8238f19e0b2348fd6b/documentation/screenshots/2027-01-02_20.45.02.png?raw=true)


---

## Technical Architecture (For Engineers & Developers)

IChemE is powered by a first-principles chemical process simulation kernel written in pure Java (strictly decoupled from Minecraft types) and backed by a datapack-driven material catalog of components, property packages, solutes, reactions, and catalysts. To keep full refinery simulation practical in real time without lagging the server, the engine separates plant dynamics by timescale: piping and vessels advance dynamically as independent hydraulic *islands* on a bounded off-tick worker pool (in simulated online time), while stiff multi-stage and catalytic units—distillation columns, trickle-bed reactors, and PSA banks—execute rigorous steady-state or cyclic solvers asynchronously behind isolated port accounts, re-solving automatically when feed or operating conditions drift. Across every subsystem, conservation of mass, components, and energy is enforced by construction, and all transcendental math routes through a custom `DeterministicMath` layer for bitwise reproducibility across JVMs.

### Fluid Network
- **Island Scheduling & Coupling** — Compiles piping into independent hydraulic *islands* split at fixed boundaries and unit cuts. Stationary islands earn `STEADY` certificates and advance by exact linear replay until perturbed or a reaction horizon triggers; cross-island heat exchangers synchronize behind a coupling barrier.
- **Simultaneous Implicit Solver** — Advances via adaptive backward Euler, solving each island simultaneously at a fixed active set (valve/mover modes, check-valve closures, phase sets, port segments) for node totals, log phase splits, `ln(T)`, `ln(P)`, solid moments, and edge flows/heads. Uses damped sparse Newton (block-tangent or coloured FD Jacobians with analytic equilibrium/mixing entries, affine-invariant line search, chord reuse) backed by a custom Gilbert–Peierls up-looking sparse LU solver (RCM ordering, equilibration, backward-error check).
- **Hydraulics & Exact Conservation** — Embeds a smooth 100 m/s velocity-saturation law, NPSH3/vapour-release suction floors, gas entrainment, and slack/taut/rigid/open wall complementarity, initialized from a quasi-steady hydraulic balance. An implicit upwind linear booking pass enforces exact component, energy, and solid conservation alongside vessel closure, crystal settling/melting, rising-gas counterflow, and step-halving detection of slurry deposition and filter clogging.

### Thermodynamic Engine
- **Cubic EOS & Water Balance** — Allocation-free Peng–Robinson 1978 (PR78) kernel with volume translation, analytic root selection/polishing, and analytic first/second `T` and `n` derivatives. Supports infinite-pressure Huron–Vidal (NRTL) alongside classical quadratic and temperature-dependent E-PPR78 `k_ij(T)` mixing rules (plus Mathias–Copeman `α`). Water participates directly in the cubic for phase equilibrium, while a smooth `C²` `WaterShare` blend aligns its enthalpy, entropy, and molar volume with IAPWS-IF97 Region 1 (liquid) and Region 2 second-virial steam without perturbing fugacities.
- **Multiphase Flashes & Crystals** — Solves TP, PH (junctions), and UV (vessels) flashes across up to three fluid phases (vapor, oil, aqueous) plus pure crystals (ice Ih, dry ice CO₂-I) via Michelsen TPD stability, Venkatarathnam–Oellrich PIP, and two-phase or simultaneous three-slot multiphase Rachford–Rice with Newton Gibbs-energy finishes. Pure coexistence plateaus and triple points resolve directly from energy/volume balance steps; out-of-range states extrapolate continuously (`EXTRAPOLATED`) within a 10–6000 K, 1 Pa–1 GPa numerical box.

### Column Solver
- **Simultaneous MESH Core** — Steady-state solver shared by the client-side Process Simulator (bounded Wegstein tear acceleration) and server-side operating columns. Every resolved problem is proved square and structurally full-rank via Kuhn's matching before solving in log-flow and Kelvin coordinates using damped Newton, Armijo backtracking, stage tri-block Jacobians, and row-equilibrated pivoted banded LU, seeded by a bundled Transformer or classical/Kremser/aqueous initializers with stage, pressure, duty, efficiency, and homotopy continuations.
- **Hydraulics, Rate Trays & Runtime** — Supports crude/vacuum columns (free water, coupled sieve-tray pressure drop/flooding) and rate-based aqueous/amine columns (Murphree efficiencies for `H₂S`/`CO₂`/`NH₃`, foaming/entrainment), passing a fresh from-scratch physical audit before publication. Built columns execute audited split tables behind port accounts and re-solve asynchronously on drift; batch stills use a separate quasi-steady Wang–Henke bubble-point model.

### Reaction & Catalyst System
- **Solute Tags & Network Chemistry** — Tracks 39 carrier-bound solute tags (sulfur classes, metals, salt, acid number, hardness, TDS) in a single post-interval transport pass with zero flash overhead. Between intervals, vessels settle aqueous electrolyte speciation (pH, amine loading), salt/coke precipitation (`NH₄Cl`), electrostatic desalting, thermal cracking (stiff plug-flow coils), and 9-step reversible gas/surface combustion and decoking kinetics.
- **Trickle-Bed Reactors & PSA** — Multi-zone hydroprocessing beds march lumped kinetics around inlet, midpoint, and outlet PH flashes—coupling Larachi hydraulics, Al-Dahhan wetting, Korsten–Hoffmann H₂/H₂S solubility, Stangeland hydrocracking yields, nitrogen/ammonia inhibition, and intake O₂ combustion—running arithmetically per cycle and re-solving on drift. Hydrogen purification uses a 20-cell dynamic cyclic PSA solver sequenced across multi-bed banks.
- **Pellet-Scale Catalyst Physics** — Shop-authored catalyst designs derive porosity, bulk density, Mo/W + Ni/Co active-site dispersion (with chelation/P promotion), and zeolite/ASA cracking activity. Models bimodal hindered pore diffusion (`tanh(φ)/φ`), reversible and irreversibly hardened coke, pore-mouth and core Ni/V plugging (`PLUGGED`/`SPENT`), thermal sintering, reversible sulfiding/reduction stoichiometry and heats (`MoO₃ ↔ MoS₂`, `NiO ↔ NiS`), and oxidative regeneration.


## Building and verification

Build the mod with Java 21 using the Gradle wrapper:

```text
./gradlew build
```

This packages the mod and its sources in `build/libs/`. The wrapper can provision the Java 21 toolchain. Tests run through the separate verification tasks below.

Run the quick test suite with:

```text
./gradlew test
```

Run the quick suite and the slow gates together with:

```text
./gradlew check
```

Runtime sources, resources, the Gradle wrapper, regression tests and their fixtures are tracked. The bundled Transformer weights and their model card under `src/main/resources/data/icheme/neural/` are required runtime/provenance assets and stay in the repository. The server defaults to learned-first initialization with classical fallback; experimental models are not required to build or run the mod.

Research datasets, retired models, training/evaluation tools, branch handoffs and standalone timing/memory diagnostics are local, ignored files. Existing local research tasks can be loaded from `tools/development.gradle` when that file is present. A fresh clone builds and tests without those files. Scientific regression fixtures under `src/test/resources/` remain tracked.
