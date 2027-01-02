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

## For those who are interested about how this mod functions:

- **Fluid Network** — Compiles piping into independent hydraulic islands solved off-tick on a bounded worker pool (with linear-replay steady-state certificates and barrier-coupled heat exchangers). Advances via adaptive backward Euler using a simultaneous active-set damped sparse Newton solver (Gilbert–Peierls up-looking LU, block-tangent/coloured Jacobians, smooth 100 m/s velocity saturation, NPSH3 suction floors), followed by an implicit upwind linear booking step for exact mass, component, energy, and solid conservation.
- **Thermodynamic Engine** — Allocation-free Peng–Robinson 1978 cubic EOS with volume translation, analytic derivatives, Huron–Vidal (NRTL) and classical/E-PPR78 k_ij(T) mixing rules, plus IAPWS-IF97 Region 1 liquid water and Region 2 second-virial steam corrections on the enthalpy/entropy/volume balance. Solves TP, PH, and UV flashes across up to three fluid phases plus pure crystals (ice Ih, CO₂-I) via Michelsen TPD stability, Venkatarathnam–Oellrich PIP, and Newton-finished multiphase Rachford–Rice, smoothly extrapolating outside fitted ranges.
- **Column Solver**— Simultaneous steady-state MESH solver (square and structurally full-rank proven via Kuhn's matching) in log-flow and Kelvin coordinates using damped Newton, tri-block Jacobians, and pivoted banded LU, seeded by a bundled Transformer or classical/Kremser initializers with stage, pressure, duty, and homotopy continuations. Supports crude/vacuum columns (free water, sieve-tray hydraulics) and rate-based aqueous/amine columns (Murphree efficiencies, foaming); built columns execute audited split tables behind port accounts and re-solve asynchronously on drift.
- **Reaction & Catalyst System**— Tracks 39 carrier-bound solute tags in a post-interval pass, settling aqueous electrolyte speciation (pH, amine loading), salt/coke precipitation, electrostatic desalting, thermal cracking (stiff plug-flow coils), and 9-step combustion/decoking kinetics. Trickle-bed reactors march lumped kinetics across multi-zone beds around PH flashes (Larachi hydraulics, Al-Dahhan wetting, Korsten–Hoffmann solubility, Stangeland hydrocracking) coupled to a pellet-scale catalyst model with bimodal hindered pore diffusion (tanh(φ)/φ), reversible/hardening coking, pore-mouth Ni/V plugging, sintering, sulfiding, and oxidative regeneration (plus a 20-cell cyclic PSA solver for H₂ purification).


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
