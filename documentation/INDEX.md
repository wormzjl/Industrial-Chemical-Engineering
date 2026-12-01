# Documentation index

One row per batch of work, newest first. A row holds only the purpose and the current status; the batch folder's `README.md` holds its history, documents, code areas and open items. Layout and update rule: [README.md](README.md). Research: [../research/INDEX.md](../research/INDEX.md). Tools: [../tools/INDEX.md](../tools/INDEX.md). Release history: `CHANGELOG.md` in the repository root. A document cited by its old flat path `documentation/<FILE>`: [repository/FILE_LOOKUP.md](repository/FILE_LOOKUP.md).

Status words:

- **Implemented YYYY-MM-DD (version)**: the code is on `main`; the date is the day it reached `main`.
- **In progress since YYYY-MM-DD**: work has started on a branch and has not merged.
- **Planned**: a plan exists and no implementation has started.
- **Concluded YYYY-MM-DD**: research or measurement that was finished and was never meant to change code.
- **Abandoned YYYY-MM-DD** / **Superseded YYYY-MM-DD by ...**: stopped, with the reason in the batch `README.md`.

## Batches

| Batch | Purpose | Status |
|---|---|---|
| [2026-12-01-control-system/](2026-12-01-control-system/README.md) | One control system: tags, handles and block programs; a composition sensor, a substation, a Program page | In progress since 2026-12-01 (design written; the core model's briefs 1 to 4, the sample tap, brief 6, the composition sensor's readings, and brief 5, the Program page, built and merged into the batch branch 2026-12-01; brief 7, a valve's own controller, built and merged into the batch branch 2026-12-01; not on `main`; nothing run in a world) |
| [2026-12-01-hold-report/](2026-12-01-hold-report/README.md) | A held network points the player to GitHub and `/icheme report` writes the file to attach | Merged into `main` 2026-12-01 as 0.38.3, `0c35441bc`, not pushed (`1767f0297`; final lane on `0442a3fff` with the fouling batch; not seen in a game) |
| [2026-12-01-fouling-step-cold-restart/](2026-12-01-fouling-step-cold-restart/README.md) | The test world's column starves: a heater coil's deposit step restarts the crude feed line empty | Merged into `main` 2026-12-01 as 0.38.3, `0c35441bc`, not pushed (`c23ede15a`, `b21c35337`; final lane on `0442a3fff`: 3750 tests, chain-100 exact, 141 GameTests, no new campaign hold; not seen in the owner's test world) |
| [2026-11-30-flow-difference-side/](2026-11-30-flow-difference-side/README.md) | A flow column of the step Jacobian differenced on the flow's own side, never across zero flow (cold 101, 803; bundled 241) | Merged into `main` 2026-11-30 as 0.38.2, `ff34cb81a`, not pushed (`b1de3cc1c`; cold 101, 803 and bundled 241 clean alone; merged on its selected run, no lane) |
| [2026-11-30-trace-floor/](2026-11-30-trace-floor/README.md) | Three gaps between the solver's trace rules: a trace's balance row, a rounding negative, solids never flushed | Merged into `main` 2026-11-30 as 0.38.2, `ff34cb81a`, not pushed (final lane on `9876fb827`: 2,892 tests, chain-100 exact, GameTests 141 of 141, bundled 241 and coking 441 past their holds); bundled 241's later hold traced 2026-11-30; balance-row floor at 1e-5 (`4b8d543ff`, after the lane): bundled 241 clean alone |
| [2026-11-30-hold-trace-0380/](2026-11-30-hold-trace-0380/README.md) | The owner's full lane on main 0.38.0, then the trace of the campaign holds it leaves | Merged into `main` 2026-11-30 as 0.38.1, `3c1c22c98`, not pushed (junction crystal deposition where the refinement is exhausted; third lane on `c7a522fea`: 2,604 tests, one wall-deadline failure clean alone, chain-100 exact, GameTests 141 of 141, cold 6 clean); trace of the remaining holds, 2026-11-30, documents not merged |
| [2026-11-27-desalter-systems-review/](2026-11-27-desalter-systems-review/README.md) | Review of the three desalter attempts (in-island vessel, island cut, unit); cause by class; proposal for port lines, segregation and later units | Concluded 2026-11-30; its batch `2026-11-27-port-lines-and-desalter-unit` merged as 0.38.0 |
| [2026-11-27-port-lines-and-desalter-unit/](2026-11-27-port-lines-and-desalter-unit/README.md) | The desalter work restarted from `main`: standalone defect fixes, port-line start modes, burners, the desalter unit, the test world | Merged 2026-11-30 as 0.38.0 (final lane at `408f9152b`: 4,554 tests, 0 failed; cold seeds 6 and 431 open holds) |
| [2026-11-28-engine-equipment-tweaks/](2026-11-28-engine-equipment-tweaks/README.md) | Prime mover efficiency rising with size (sourced law), the creative motor's shaft size, install on a vessel by click, valve item models, no data socket on a built column's parts, a flare's soot and rain from liquid by viscosity, pipes to 0.95 m, pasting copied JSON into a feed, no deposition from a solid too dilute for how fast it settles; control valve trims worn by cavitation and flashing | Merged 2026-11-29 as 0.37.3 |
| [2026-11-29-process-cleaning/](2026-11-29-process-cleaning/README.md) | Clean keys removed; deposits leave by real procedures (washes, acid, decoke) | Keys removed, merged 2026-11-29 as 0.37.3; procedures on hold, owner choices open |
| [2026-11-28-old-gui-removal/](2026-11-28-old-gui-removal/README.md) | The device screen's old door removed: every page in the new style | Merged 2026-11-29 as 0.37.3 |
| [2026-11-24-junction-trace-slope/](2026-11-24-junction-trace-slope/README.md) | A singular step where a junction holds a component as a trace and a stream brings it back: exact slopes of the mixing rows | Merged into main as 0.37.2, 2026-11-24 |
| [2026-11-24-obsolete-compat-review/](2026-11-24-obsolete-compat-review/README.md) | Obsolete compatibility, dead feature branches, orphan assets and translation keys, the tests that keep them | Merged into main as 0.37.2, 2026-11-24 |
| [2026-11-23-column-fence-lag/](2026-11-23-column-fence-lag/README.md) | A shorter lag between a running column and its port islands: no fence (L = 0) | Built 2026-11-23 (W0 to W4); merged in 0.37.1, 2026-11-24; D3 open |
| [2026-11-23-cracking-still-pipe/](2026-11-23-cracking-still-pipe/README.md) | No cracking pass on a still pipe (a round-deadline hold at the test world's start) | Built 2026-11-23; merged in 0.37.1, 2026-11-24 |
| [2026-11-23-drum-island-hold/](2026-11-23-drum-island-hold/README.md) | Holds of an air cooler and drum island on the test plant's gas outlet: trace cracking progress and accounts, an empty tank's pressure, the rest test; the furnace's outlet temperature (fuel, the coil's local solve); a set point held in the step by an air cooler and by an exchanger's fitted bypass; a capped line's start | Built 2026-11-23 to 24; merged in 0.37.1, 2026-11-24; open items in its README |
| [2026-11-23-overview-gui-performance/](2026-11-23-overview-gui-performance/README.md) | Device screen draw calls, per-frame row building, level loops, slice-plan heat curves, mill finish copies | Fixes 1 to 8 built 2026-11-23; merged in 0.37.1, 2026-11-24 |
| [2026-11-22-release-0360/](2026-11-22-release-0360/README.md) | Equipment, operations GUI, Field Guide and release gate fixes | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-gas-turbine-model/](2026-11-21-gas-turbine-model/README.md) | Turbine geometry, shared stacks and matched exhaust cladding | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-combustion-engine-model/](2026-11-21-combustion-engine-model/README.md) | V-bank engine skids, jacketed exhaust and textured radiators with animated fans | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-equipment-sizing-overviews/](2026-11-21-equipment-sizing-overviews/README.md) | Single-dimension sizing, equipment Overviews, compressor startup and cooler fan motion | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-equipment-default-gui/](2026-11-21-equipment-default-gui/README.md) | Immediate equipment screens before the first process reading | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-tower-inlet-model/](2026-11-21-tower-inlet-model/README.md) | Factory instrument and wiring removal on both cooling tower models | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-exchanger-overview/](2026-11-21-exchanger-overview/README.md) | Exchanger Overview, bypass stations, nozzle joints and instrument wiring | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-scrollbar-style/](2026-11-21-scrollbar-style/README.md) | Shared scrollbars in both panel themes | Implemented 2026-11-22 (0.36.0) |
| [2026-11-21-furnace-gui-review/](2026-11-21-furnace-gui-review/README.md) | Furnace Overview, receiver charge, firing load and coil duty | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-cooling-overview/](2026-11-20-cooling-overview/README.md) | Cooler Overviews, tower controls and basin readings, electrical displays | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-boundary-overview/](2026-11-20-boundary-overview/README.md) | Boundary equipment Overview, accepted streams and flare readouts | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-pollution-and-command-order/](2026-11-20-pollution-and-command-order/README.md) | Pollution visibility, toxic references and same-interval command precedence | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-equipment-overview/](2026-11-20-equipment-overview/README.md) | Vessel and remaining process Overviews, shared composition cards | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-column-designer-readouts/](2026-11-20-column-designer-readouts/README.md) | Column compositions, flow rates and JSON copy, member specs and the test-world simulator | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-furnace-fuel-buffer/](2026-11-20-furnace-fuel-buffer/README.md) | One minute of rated furnace firing on methane | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-information-detail/](2026-11-20-information-detail/README.md) | Client-wide information levels for process GUIs | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-equipment-gui-controls/](2026-11-20-equipment-gui-controls/README.md) | Equipment rotary selectors and aqueous phase labels | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-interaction-queue-audit/](2026-11-20-interaction-queue-audit/README.md) | Immediate input and queued engine actions | Implemented 2026-11-22 (0.36.0) |
| [2026-11-20-column-operation-gui/](2026-11-20-column-operation-gui/README.md) | Column readouts, outlet names, setpoints and run switch | Implemented 2026-11-22 (0.36.0) |
| [2026-11-19-column-boundaries/](2026-11-19-column-boundaries/README.md) | Column assembly invalidation at boundary valves | Implemented 2026-11-22 (0.36.0) |
| [2026-11-19-air-cooler-inlet/](2026-11-19-air-cooler-inlet/README.md) | Air cooler connectors and pipe reflection fixes for 20 equipment kinds | Implemented 2026-11-22 (0.36.0) |
| [2026-11-19-release-0353/](2026-11-19-release-0353/README.md) | Equipment and unloaded-plant release preparation | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-furnace-model/](2026-11-18-furnace-model/README.md) | Furnace leg faces and burner fuel pipe joints | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-junction-lag/](2026-11-18-junction-lag/README.md) | Junction thermal fronts, rollback and watch-world hold causes | Abandoned 2026-11-19, implementation reverted |
| [2026-11-18-unloaded-chunks/](2026-11-18-unloaded-chunks/README.md) | Unloaded plant operation, remote controls and blast reconciliation | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-device-gui-labels/](2026-11-18-device-gui-labels/README.md) | Device tabs, combined furnace coils and engineering labels | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-constructor-ghost-rendering/](2026-11-18-constructor-ghost-rendering/README.md) | Constructor ghost rendering and equipment chooser | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-default-equipment-names/](2026-11-18-default-equipment-names/README.md) | Constructor-built equipment takes a default plant tag (P-101) as its name | In progress since 2026-11-18 (built and tested; GameTest not run, not seen in a client) |
| [2026-11-18-co2-column-input/](2026-11-18-co2-column-input/README.md) | CO2 in the gas intake's air; a column with CO2 in its feed solves, dry ice decided by the crystal equilibrium of its products and coldest tray | In progress since 2026-11-18 (built and tested; owner items O1, O2) |
| [2026-11-18-respirator/](2026-11-18-respirator/README.md) | A respirator worn on the head or a Curios slot, with a consumable filter, against polluted air | In progress since 2026-11-18 (built and tested; not seen in a client) |
| [2026-11-18-equipment-reflections/](2026-11-18-equipment-reflections/README.md) | Shared vessel satin finish, pipe rendering and column lower access | Implemented 2026-11-22 (0.36.0) |
| [2026-11-18-tutorial-photos/](2026-11-18-tutorial-photos/README.md) | Redistributable photographs in the Field Guide: a thumbnail row per chapter and a viewer | In progress since 2026-11-18 |
| [2026-11-18-pollution-propagation/](2026-11-18-pollution-propagation/README.md) | Air pollution drifts upward (horizontal spread unchanged); bench and a faster, bit-identical step | In progress since 2026-11-18; P1 and P2 built, not merged |
| [2026-11-18-column-test-world-speed/](2026-11-18-column-test-world-speed/README.md) | The column test world's build: the line search on a flat grid, same lines, 72 s to 3.4 s; the sizing kept and started from the Create World screen | Implemented 2026-11-19 (0.35.3) |
| [2026-11-18-prune-tests/](2026-11-18-prune-tests/README.md) | Tests that guard no behaviour pruned (source-text checks, removed-code checks) | Merged 2026-11-18 (0.35.2 kept) |
| [2026-11-18-ground-pollution/](2026-11-18-ground-pollution/README.md) | Ground pollution by chunk column: compound inventory, spread, slow decay, map and meter, growth, water and block effects | In progress since 2026-11-18; G1 to G4, G4b (polluted soil), the G3 layer key and G5's status line built; G5 delivery open until the solute batch's WP2 |
| [2026-11-18-water-intake-outfall/](2026-11-18-water-intake-outfall/README.md) | A water intake that draws from a real water body; a waste outfall that pollutes the air at its cube | In progress since 2026-11-18 |
| [2026-11-17-rust-solver-archive/](2026-11-17-rust-solver-archive/README.md) | The Rust column library leaves the build for `tools/rust-column-archive/` | In progress since 2026-11-17 |
| [2026-11-17-three-phase-separator/](2026-11-17-three-phase-separator/README.md) | Drums and the desalter separate gas, oil and water by their size | In progress 2026-11-17 (packages 1 and 2 of 4; package 4's sizer and drum page; the gas space law and the demister) |
| [2026-11-17-dynamic-settling/](2026-11-17-dynamic-settling/README.md) | A vessel's liquids settle over time; a level of separation on the drum page | In build 2026-11-17 (1a, G built) |
| [2026-11-17-column-cold-feed/](2026-11-17-column-cold-feed/README.md) | A running column on a cold feed: pass to the bottoms, pumparound duty from its cooler | Implemented 2026-11-19 (0.35.3) for the pumparound and heater follow-ups |
| [2026-11-17-column-internal-hydraulics/](2026-11-17-column-internal-hydraulics/README.md) | A running column limited by its internal lines, pumps and port heads | Planned 2026-11-17 |
| [2026-11-16-agents-md-token-usage/](2026-11-16-agents-md-token-usage/README.md) | AGENTS.md cut to the core of each subject; the full rules in `reference/rules/` | Implemented 2026-11-16 |
| [2026-11-16-final-lane-cost/](2026-11-16-final-lane-cost/README.md) | The final lane within 8 minutes: watch seeds, left-out tests, shared JVMs, steps by their last run; whole-suite runs blocked | Implemented 2026-11-16 |
| [2026-11-16-review-plant-sizing/](2026-11-16-review-plant-sizing/README.md) | Crude column review world, simulator sizing, and creative motor shaft animation (2026-11-22) | In progress; charge flow valve regulates (build 7, 2026-11-17); the valve hold reviewed (`VALVE_HOLD_REVIEW.md`), M2 traced, options C3 and B built and C1 withdrawn (`VALVE_HOLD_TRACE.md`, 2026-11-17); builds 8 and 9 run on a solved table, build 9 on a fresh world (2026-11-17); one rule for a pipe meeting a nozzle built and tested (`NOZZLE_JOIN_REVIEW.md`, 2026-11-17); the pump's built-in valve withdrawn for the drive's flow regulation (`PUMP_DRIVE_FLOW_PLAN.md`, plan, 2026-11-17); a control valve regulates on the linked sensor the player selects, built and tested (`VALVE_SENSOR_REVIEW.md`, 2026-11-17); the crude island's hold at the column's start diagnosed: the pump's suction-limit row and the retry start (`START_HOLD_REVIEW.md`, review, 2026-11-17), D, E1, S2 and F2 built and tested (2026-11-17); the crude island's round-deadline hold after a load diagnosed: a regulating drive's speed change drops the committed start (`LOAD_HOLD_REVIEW.md`, review, 2026-11-17), option A, the drive's trim law and the outlet text built and tested (2026-11-17); the world type "IChemE column test" builds and starts the crude unit (`COLUMN_TEST_WORLD.md`, in the mod, 2026-11-18); a sized pump built at its design speed and a drive idling on a shut series valve, then the creative motor as a data host and the owner items, built and tested (`PUMP_SPEED_SHUT_VALVE_REVIEW.md`, 2026-11-18) |
| [2026-11-16-fouling-corrosion/](2026-11-16-fouling-corrosion/README.md) | Corrosion of equipment walls by material and fluid, materials of construction, erosion by particles, final blast damage, repair when idle and empty, fouling of heat sides, particles through columns | Implemented 2026-11-16 (0.34.3) |
| [2026-11-16-cdu17-fixture-removal/](2026-11-16-cdu17-fixture-removal/README.md) | The test-only cdu17 package goes; its tests move to the medium crude preset | Implemented 2026-11-16 (0.34.2) |
| [2026-11-16-supercritical-followups/](2026-11-16-supercritical-followups/README.md) | The supercritical batch's open items: plunger clearance, dense readings, the column feed flash, the plunger sound | Implemented 2026-11-16 (0.34.1) |
| [2026-11-16-solute-reaction-system/](2026-11-16-solute-reaction-system/README.md) | Solutes as tags on pseudocomponents and water, transformations in equipment (desalting, chloride hydrolysis, acid water corrosion, coking), an electric desalter, corrosion per part, model requirements of the catalytic units | Merged as 0.37.0 on 2026-11-23; cracking on a sheet and T5 not started |
| [2026-11-15-supercritical-fluids/](2026-11-15-supercritical-fluids/README.md) | Dense and supercritical fluids in the network, machines, heat units, simulator and the column's feed; the plunger pump | Implemented 2026-11-16 (0.34.0) |
| [2026-11-15-fluid-interfaces/](2026-11-15-fluid-interfaces/README.md) | Orifice plate, automated shutoff valve, liquid hopper, gas intake with the rare gases, placeholder crude oil, JEI for the fluid converter, alarm beacon | Implemented 2026-11-16 (0.33.0) |
| [2026-11-15-equipment-visual-design/](2026-11-15-equipment-visual-design/README.md) | Better-looking, less bare equipment: review of every kind, then trim, finishes and shading | Implemented 2026-11-16 (0.33.0) |
| [2026-11-15-pollution-system/](2026-11-15-pollution-system/README.md) | Air pollution in 16 m cubes: toxic, combustible, corrosive, particulate; spread, effects, explosions, meter, monitor, map overlay | Implemented 2026-11-16 |
| [2026-11-15-fluid-step-cost/](2026-11-15-fluid-step-cost/README.md) | Fluid step cost: kept workspaces and the vessel closure's Jacobian from tangents; pattern and pivot forms measured and not kept | Implemented 2026-11-15 (0.31.1) |
| [2026-11-15-tools-large-files/](2026-11-15-tools-large-files/README.md) | Large files out of `tools/`: images, worlds, Gradle results and files over 1 MB to `research/tools/`, `/tools/**` ignore lines | Implemented 2026-11-16 |
| [2026-11-13-codebase-review/](2026-11-13-codebase-review/README.md) | Whole code base review and revamp: defect fixes, free performance, the water module, machine shaft power and wear modes, the Rust column library (stage a), the largest classes split into files, timing-independent stills, columns and exchangers, the code guide per module, documentation and collaboration | Implemented 2026-11-15 (0.31.0) |
| [2026-11-12-tutorial-system/](2026-11-12-tutorial-system/README.md) | Field Guide, GUI help tours, films and equipment references | Implemented 2026-11-13 (0.30.0) |
| [2026-11-12-fluid-conversion/](2026-11-12-fluid-conversion/README.md) | Converter between Forge fluids and IChemE fluids | Implemented 2026-11-12 (0.28.0) |
| [2026-11-12-still-heat-per-distillate/](2026-11-12-still-heat-per-distillate/README.md) | Batch still refused part way through a wide-boiling (crude) charge: split per mole of distillate, bracket on the balance's slope | Implemented 2026-11-13 (0.30.0) |
| [2026-11-11-aqueous-solvents](2026-11-11-aqueous-solvents/README.md) | Water-miscible solvents: a Huron-Vidal mixing rule in the PR78 kernel, pairs derived from group counts, one water in the equation of state, three fluid phases, gas solubility; ethanol first | Implemented 2026-11-13 (0.29.0) |
| [2026-11-11-drum-operation-holds/](2026-11-11-drum-operation-holds/README.md) | Drum operation defects at factor 1: column re-entry crash, worker-failure status, drop-leg cold start, gas-vent hold, liquid-full drum | Implemented 2026-11-11 |
| [2026-11-11-gas-blanketing/](2026-11-11-gas-blanketing/README.md) | Gas blanketing valve on drums (pad from a gas line, vent to atmosphere); pressure safety valve on drums and pipes; flare flow by back pressure | Implemented 2026-11-11 |
| [2026-11-11-valve-followups/](2026-11-11-valve-followups/README.md) | Open items of 0.27.0: blanketed direct start, vent lag, relief into a second regulator, flare solids block, campaign at the game's time factor | Implemented 2026-11-12 |
| [2026-11-11-minecraft-time-delta/](2026-11-11-minecraft-time-delta/README.md) | Simulated time at a configurable factor (default 4, up to 72): evaluation, plan and build | Implemented 2026-11-11 |
| [2026-11-10-column-failure-modes/](2026-11-10-column-failure-modes/README.md) | Running column: one failure-mode scheme, control system and DCS integration, adjustable parameters, a full-size test world | Implemented 2026-11-10 (0.26.0) |
| [2026-11-10-prime-movers](2026-11-10-prime-movers/README.md) | Liquid-fuel combustion engines and gas turbines as shaft-train drivers, steam coil, generators to 400 MW, steam turbines to 300 MW | Merged into the custom-shader-system batch 2026-11-10 (6c597e7b3), sound and animation follow-up 3e123f51c |
| [2026-11-10-chimney](2026-11-10-chimney/README.md) | Steel and brick chimneys releasing gas and particulates to the atmosphere | Merged into the custom-shader-system batch 2026-11-10 (44886656a); with it to main |
| [2026-11-10-vacuum-pump](2026-11-10-vacuum-pump/README.md) | Liquid ring and dry screw vacuum pump casings on the shaft trains; the pump on a vacuum column's receiver | Merged into the custom-shader-system batch 2026-11-10 (682d7b56e), liquid ring redraw b62cfa3bd |
| [2026-11-10-steam-ejector-flow](2026-11-10-steam-ejector-flow/README.md) | Steam ejector as a flow element (motive steam through its throat) and its jet sound | Implemented 2026-11-10 (0.25.0) |
| [2026-11-10-rigid-reservoir](2026-11-10-rigid-reservoir/README.md) | Closed vessels rigid once filled (D54 bag only until then) | Implemented 2026-11-10 (0.25.0) |
| [2026-11-10-custom-shader-system](2026-11-10-custom-shader-system/README.md) | Shader-pack-safe effects (flare, plumes, still), normal-mapped instrument wiring first, config switch | Implemented 2026-11-10 (0.25.0) |
| [2026-11-10-agent-instructions-review/](2026-11-10-agent-instructions-review/README.md) | AGENTS.md checked against official guidance; skills, Codex skill links and a command guard | Implemented 2026-11-10 |
| [2026-11-09-batch-distiller/](2026-11-09-batch-distiller/README.md) | Fired or electric batch still with optional condenser and small column; batch run in the simulator | Implemented 2026-11-10 |
| [2026-11-09-flare-stack/](2026-11-09-flare-stack/README.md) | Scalable flare stack: heating-value floor, capacity by tip and height, status on the data network | Implemented 2026-11-10 |
| [2026-11-09-furnace-fuel-power/](2026-11-09-furnace-fuel-power/README.md) | Fired heaters burn fuel and draw power for their air fans; equipment alarms on the control system | Implemented 2026-11-10 |
| [2026-11-09-final-lane-selection/](2026-11-09-final-lane-selection/README.md) | The final lane runs only the tests a batch's changes can reach, by recorded load sets | Implemented 2026-11-09 |
| [2026-11-09-drawn-connections/](2026-11-09-drawn-connections/README.md) | Drawn pipe joints are the network's joins; in-line machines drawn as movers | Implemented 2026-11-09 (0.23.4) |
| [2026-11-09-lod-rendering/](2026-11-09-lod-rendering/README.md) | Distance-based level of detail for instruments, cables and equipment bodies | Implemented 2026-11-09 |
| [2026-11-09-main-gate-fixes/](2026-11-09-main-gate-fixes/README.md) | Five gate failures main 0.22.0 has: service-case paint, LV motor/generator case envelope, pad cases clear of necks, column GameTest rig on clear ground | Implemented 2026-11-09 |
| [2026-11-06-simulator-sizing/](2026-11-06-simulator-sizing/README.md) | Sizing, shared lines, control/FE, native interfaces and protected removal | Implemented 2026-11-08 |
| [2026-11-05-neural-retrain/](2026-11-05-neural-retrain/README.md) | Retrain the column's learned start on the open crude grades and today's column; remove the old model | Implemented 2026-11-09 |
| [2026-11-04-open-thermo-data/](2026-11-04-open-thermo-data/README.md) | Generated crude grades, open viscosity source, NIST values re-derived from open sources, unused data removed | Implemented 2026-11-09 |
| [2026-11-04-refinery-compounds/](2026-11-04-refinery-compounds/README.md) | Major refinery compounds for the thermo package, data and sources; freezing points for all compounds | Implemented 2026-11-09 |
| [2026-11-03-rotating-machinery/](2026-11-03-rotating-machinery/README.md) | Realistic pumps and compressors, separate motors and turbines on shafts, FE power, optional Create | Implemented 2026-11-05 (0.21.0) |
| [2026-11-03-save-corruption/](2026-11-03-save-corruption/README.md) | Save corruption without total loss: recovery ladder below the facts route, retained generations, write checks; registry-first re-alignment of the world | Implemented 2026-11-09 (0.23.5, registry first; 0.23.6, a GameTest fix); W1-W4 and W6 open |
| [2026-11-03-localization/](2026-11-03-localization/README.md) | Missing lang keys; fr_fr, es_es and ja_jp added; zh_cn completed and reviewed | Implemented 2026-11-03 (0.19.3) |
| [2026-11-02-dry-ice-cost/](2026-11-02-dry-ice-cost/README.md) | Why cold CO2 crystal worlds reach the island wall budget; fix proposal | Implemented 2026-11-03 |
| [2026-11-02-process-simulator/](2026-11-02-process-simulator/README.md) | In-game process simulator: design sheets, client-side runs, flowsheet files and compatibility | Implemented (2026-11-04) |
| [2026-10-30-water-cooling-tower/](2026-10-30-water-cooling-tower/README.md) | Bounded parallel water-cooling cells and hollow natural-draft towers, coupled heat/mass transfer and real basins | Implemented 2026-11-02 |
| [2026-11-02-test-suite-optimization/](2026-11-02-test-suite-optimization/README.md) | Skip gates a change cannot affect, GameTest lockstep, one tracked lane | Implemented 2026-11-03 |
| [2026-11-02-tp-steam-refusal/](2026-11-02-tp-steam-refusal/README.md) | TP flash of one hydrocarbon beside steam, and PH and UV at its true step | Implemented 2026-11-02 (0.18.1) |
| [2026-11-02-ph-false-root/](2026-11-02-ph-false-root/README.md) | PH and UV false root on wet oil: free water boils alone only where the hydrocarbons hold next to none of the gas | Implemented 2026-11-02 (0.18.1) |
| [2026-10-28-vacuum-column/](2026-10-28-vacuum-column/README.md) | Column convergence and dry-stage support | Implemented 2026-11-02 |
| [2026-11-02-docs-large-files/](2026-11-02-docs-large-files/README.md) | Keep large files out of documentation/: rule, ignore patterns, move to research/ | Implemented 2026-11-02 |
| [2026-10-28-drum-outlet-placement/](2026-10-28-drum-outlet-placement/README.md) | A lying boot drum's oil outlet at the bottom of its front end, not mid-height on the head | Implemented 2026-10-28 (0.17.1) |
| [2026-10-28-constructor-templates/](2026-10-28-constructor-templates/README.md) | Constructor: current kind opens its design, column templates, calculator Save kept on close | Implemented 2026-10-28 (0.17.1) |
| [2026-10-28-native-column-default/](2026-10-28-native-column-default/README.md) | The C++ column library by default, the Java path where it is missing | Implemented 2026-11-02 |
| [2026-10-28-column-operation/](2026-10-28-column-operation/README.md) | Built column operation and shared GUI/tool port colours | Implemented 2026-11-02 |
| [2026-10-28-gui-toolkit/](2026-10-28-gui-toolkit/README.md) | An own small GUI toolkit, first on the heat Control tab | Implemented 2026-10-28 (0.17.0, 0.17.1) |
| [2026-10-28-gui-toolkit-evaluation/](2026-10-28-gui-toolkit-evaluation/README.md) | LDLib2 or an own toolkit for the GUI: evaluation and options | Concluded 2026-10-28 |
| [2026-10-27-heat-exchanger-design/](2026-10-27-heat-exchanger-design/README.md) | Heat exchanger system: UA from size, coupling of the two sides, built-in control | Implemented 2026-10-28 (0.17.0) |
| [2026-10-28-main-test-repair](2026-10-28-main-test-repair/README.md) | Fix main's 16 failing quick-suite tests | Implemented 2026-10-28 (0.16.2) |
| [2026-10-28-old-mover-removal](2026-10-28-old-mover-removal/README.md) | Remove the old one-block pump and compressor and their engine form; in-line movers replace them | Implemented 2026-10-28 (0.16.2) |
| [2026-11-02-valve-hold](2026-11-02-valve-hold/README.md) | A regulating flow valve held its island: start stage and outlet hold fixes | Implemented 2026-11-02 |
| [2026-10-27-column-pressure-drop/](2026-10-27-column-pressure-drop/README.md) | Keep published tray pressure profiles consistent on the aggressive solve path | Implemented 2026-10-27 (0.16.0) |
| [2026-10-27-hold-class-wall-deadline/](2026-10-27-hold-class-wall-deadline/README.md) | Audit an intermittent HoldClassWorldsTest wall deadline | Implemented 2026-10-27 |
| [2026-10-27-column-bench-audit/](2026-10-27-column-bench-audit/README.md) | Audit main-versus-fork column benchmark data | Implemented 2026-10-27 |
| [2026-10-27-creative-tab/](2026-10-27-creative-tab/README.md) | Keep IChemE items in the mod creative tab | Implemented 2026-10-27 |
| [2026-10-26-v3-solver-performance/](2026-10-26-v3-solver-performance/README.md) | V3 distillation solver performance and aggressive warm-start path | Implemented 2026-10-27 |
| [2026-10-27-constructor-import/](2026-10-27-constructor-import/README.md) | Equipment Constructor import always answers and preserves the draft | Implemented 2026-10-27 (0.15.3) |
| [2026-10-27-column-sump/](2026-10-27-column-sump/README.md) | Distillation column sump sized from engineering references | Implemented 2026-10-27 (0.15.1) |
| [2026-10-27-skirt-shadow/](2026-10-27-skirt-shadow/README.md) | Skylight on the floor inside vessel skirts | Implemented 2026-10-27 (0.15.1; GameTest fix 0.15.2) |
| [2026-10-26-multi-machine-framework/](2026-10-26-multi-machine-framework/README.md) | Multi-machine assemblies, first stage: the distillation column structure | Implemented 2026-10-27 |
| [2026-10-26-process-control/](2026-10-26-process-control/README.md) | Process sensors and local regulation | Implemented 2026-10-27 |
| [2026-10-26-liquid-level-gauge-accessory](2026-10-26-liquid-level-gauge-accessory/README.md) | Attachable full-height floating-roof tank level indicator | In progress since 2026-10-26; delivered b1477c09; rebase on current main600549d9 confirmed2026-10-26, main merge pending |
| [2026-10-26-pipe-laying-system](2026-10-26-pipe-laying-system/README.md) | Pipeline laying tool, layered pipe racks, port highlight, off-centre equipment connections | Implemented 2026-10-27 |
| [2026-10-26-accessory-store-compat](2026-10-26-accessory-store-compat/README.md) | Accessory store under the saves rule: facts kept, unreadable stores refuse | Implemented 2026-10-26 (0.13.1) |
| [2026-10-26-chunk-loading-review](2026-10-26-chunk-loading-review/README.md) | Chunk load and unload behaviour of the fluid network and equipment: review and fixes | Implemented 2026-10-26 (0.13.2) |
| [2026-10-26-backward-compat](2026-10-26-backward-compat/README.md) | Backward compatibility for the fluid network and equipment models: facts kept, state rebuilt | Implemented 2026-10-26 |
| [2026-10-26-air-cooler-chunk-rendering](2026-10-26-air-cooler-chunk-rendering/README.md) | Air cooler "Moving parts" switch reloads every chunk section: investigation and fix | Implemented 2026-10-26 (0.12.3) |
| [2026-10-26-index-consolidation](2026-10-26-index-consolidation/README.md) | Documentation and tools indexes cut to one short row each; detail moved into folder `README.md` files | Implemented 2026-10-26 (0.12.1, 0.12.2) |
| [2026-10-25-accessory-refinements](2026-10-25-accessory-refinements/README.md) | Gauge geometry, immediate accessories, tapping mounts, compact GUI, filter accessory | Implemented 2026-10-26 (0.12.0) |
| [2026-10-25-inline-pump-accessory](2026-10-25-inline-pump-accessory/README.md) | Pipe-applied horizontal pump/compressor accessory | Implemented 2026-10-26 (0.12.0) |
| [2026-10-25-sight-glass-bubbles](2026-10-25-sight-glass-bubbles/README.md) | Multiphase sight-glass animation and NBP-derived crude colour palette | Implemented 2026-10-26 (0.12.0) |
| [2026-10-25-sight-glass-flow-direction](2026-10-25-sight-glass-flow-direction/README.md) | Sight-glass bubbles travel in the accepted flow direction; paired windows agree | Implemented 2026-10-26 (0.12.0) |
| [2026-10-25-sight-glass-ratio-seams-sound](2026-10-25-sight-glass-ratio-seams-sound/README.md) | Gas/liquid bubble count, enclosed large fitting necks, size-scaled sound | Implemented 2026-10-26 (0.12.0) |
| [2026-10-25-tank-gauge-enclosure](2026-10-25-tank-gauge-enclosure/README.md) | Clear level-indicator sleeve and round tank/endcap connections | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-cutoff-handle-flicker](2026-10-24-cutoff-handle-flicker/README.md) | Coincident cutoff-valve handle faces that flickered removed | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-floating-roof-indicator-ports](2026-10-24-floating-roof-indicator-ports/README.md) | Front tank instrument, centred front/back ports and side access | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-fluid-gui-consistency](2026-10-24-fluid-gui-consistency/README.md) | Uniform fluid readings, pressure units and phase bases | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-gauge-accessories](2026-10-24-gauge-accessories/README.md) | Pressure and temperature gauges; shared accessory lifecycle | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-mover-equipment-arrows](2026-10-24-mover-equipment-arrows/README.md) | Equipment-side pump/compressor arrows; one connection flange on pumps | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-pipe-end-hitboxes](2026-10-24-pipe-end-hitboxes/README.md) | Dead-end pipe hitboxes match their drawn sections | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-pipe-flange-spacing](2026-10-24-pipe-flange-spacing/README.md) | Flanged spool spacing on straight pipes doubled (6 to 12 blocks) | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-pipeline-check-valve](2026-10-24-pipeline-check-valve/README.md) | One-way check valve accessory for straight pipes | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-pressure-valve-accessory](2026-10-24-pressure-valve-accessory/README.md) | Pipe-applied pressure control valve, tall actuator, heavier cutoff lever | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-pump-inlet-adapter](2026-10-24-pump-inlet-adapter/README.md) | OH2 pump inlet and outlet castings fitted to the connected pipes | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-tank-gauge-cap-flicker](2026-10-24-tank-gauge-cap-flicker/README.md) | Full-level gauge cap flicker removed (hollow collar) | Implemented 2026-10-26 (0.12.0) |
| [2026-10-24-wti-pumping-rate-hold](2026-10-24-wti-pumping-rate-hold/README.md) | Mover-limit rate basis, pump errors, remaining-hold inventories, cold 430/431 traces | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-deferred-fluid-hold](2026-10-23-deferred-fluid-hold/README.md) | Running-world refinement holds captured for later debugging | Concluded 2026-10-23 |
| [2026-10-23-fluid-device-controls-display](2026-10-23-fluid-device-controls-display/README.md) | Void composition, generator On/Off and phase ratios, /s and /h rates, reservoir capacity | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-fluid-display-followups](2026-10-23-fluid-display-followups/README.md) | Larger accessory inventory icons; generator Volume/Mass phase selector | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-fluid-format-reset](2026-10-23-fluid-format-reset/README.md) | Incompatible fluid formats reset and devices rebound instead of a startup crash | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-functional-pumps-compressors](2026-10-23-functional-pumps-compressors/README.md) | Constructed pumps and compressors work through their process nozzles | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-mover-port-markings](2026-10-23-mover-port-markings/README.md) | Word-free suction/discharge arrows on the pipes of constructed movers | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-pipeline-shutoff-valve](2026-10-23-pipeline-shutoff-valve/README.md) | Manual ball-valve shutoff accessory with axis-locked network isolation | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-pipeline-sight-glass](2026-10-23-pipeline-sight-glass/README.md) | Sight glass accessory showing liquid colour and turbidity | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-pipeline-tool](2026-10-23-pipeline-tool/README.md) | Creative pipeline diameter tool; new pipes inherit the adjacent diameter | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-pump-compressor-switch-sound](2026-10-23-pump-compressor-switch-sound/README.md) | On/Off, running sound and animation for constructed pumps and compressors | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-square-flanges](2026-10-23-square-flanges/README.md) | Square flange shoulders, visible joint seams, debugger-only pipe inspection | Implemented 2026-10-26 (0.12.0) |
| [2026-10-23-valve-regime-convergence](2026-10-23-valve-regime-convergence/README.md) | Equal-setpoint drum outlet convergence: accepted-only valve-mode continuation | Implemented 2026-10-26 (0.12.0) |
| [2026-10-21-agents-md-consolidation](2026-10-21-agents-md-consolidation/README.md) | AGENTS.md restated as plain instructions; obsolete pointers fixed | Implemented 2026-10-21 (0.11.2) |
| [2026-10-21-floating-roof-tanks](2026-10-21-floating-roof-tanks/README.md) | Floating-roof tanks and a storage sphere as open-vessel fluid reservoirs | Implemented 2026-10-26 (0.12.0) |
| [2026-10-21-rename-icheme](2026-10-21-rename-icheme/README.md) | Mod renamed to Industrial Chemical Engineering (`icheme`) | Implemented 2026-10-21 (0.11.0) |
| [2026-10-21-test-review](2026-10-21-test-review/README.md) | Every test reviewed against one bar; slow gates split from `test` | Implemented 2026-10-21 (0.11.1) |
| [2026-10-20-crystal-junction-holds](2026-10-20-crystal-junction-holds/README.md) | Cold holds exposed by 0.9.1: crystals melt on arrival, closure carry (D61, D62) | Implemented 2026-10-20 (0.9.2) |
| [2026-10-19-junction-seeding](2026-10-19-junction-seeding/README.md) | One quasi-steady junction seed replaces the incremental start machinery | Implemented 2026-10-19 (0.9.0) |
| [2026-10-19-post-release-followups](2026-10-19-post-release-followups/README.md) | Post-0.9.0 follow-ups: junction buffer sizing, still-pipe rule, ice refusal | Implemented 2026-10-19 (0.9.1) |
| [2026-10-18-fluid-solver-simplification](2026-10-18-fluid-solver-simplification/README.md) | Fluid solver simplifications from the m11 hold mechanisms (forms A, C, B) | Implemented 2026-10-19 (0.9.0) |
| [2026-10-18-unified-thermo-consolidation](2026-10-18-unified-thermo-consolidation/README.md) | Behaviour-free consolidation of the unified thermo port | Implemented 2026-10-19 (0.9.0) |
| [2026-10-16-minecraft-mcp-mouse-input](2026-10-16-minecraft-mcp-mouse-input/README.md) | MCP bridge moved the desktop mouse while the client was in the background | Implemented 2026-10-26 (0.12.4, main c038ceaa, not pushed) |
| [2026-10-15-code-consolidation](2026-10-15-code-consolidation/README.md) | Dead code, checks and tests removed (245 to 192 main files) | Implemented 2026-10-15 (0.7.2) |
| [2026-10-15-code-guide-findings](2026-10-15-code-guide-findings/README.md) | Code-guide rewrite findings: cached reads, queued recovery, compatibility paths removed | Implemented 2026-10-15 (0.7.2) |
| [2026-10-15-custom-equipment-rendering](2026-10-15-custom-equipment-rendering/README.md) | Parametric in-world equipment: constructor, drums, columns, units, machines, heaters | Implemented 2026-10-20 (0.10.0); follow-up 2026-10-21 (0.10.1) |
| [2026-10-15-fluid-tank-column-gui-fixes](2026-10-15-fluid-tank-column-gui-fixes/README.md) | Owner list of tank and column GUI fixes; held islands accept queued topology events | Implemented 2026-10-15 (0.8.0) |
| [2026-10-14-empty-start-progressive-volume](2026-10-14-empty-start-progressive-volume/README.md) | Empty start: a vessel's volume grows with its contents (D52 to D57) | Implemented 2026-10-14 (0.7.0, inside the phase-ports merge) |
| [2026-09-27-jdk-determinism](2026-09-27-jdk-determinism/README.md) | Bitwise-identical fluid results on every JDK (`DeterministicMath`) | Implemented 2026-10-14 (0.7.0, inside the phase-ports merge) |
| [2026-09-26-phase-ports-and-compressor](2026-09-26-phase-ports-and-compressor/README.md) | Phase ports on tanks, liquid-only pump, gas compressor | Implemented 2026-10-14 (0.7.0) |
| [2026-09-25-non-full-block-occlusion](2026-09-25-non-full-block-occlusion/README.md) | Face culling around partial fluid-device models | In progress since 2026-09-25 (not committed) |
| [2026-09-24-column-gui](2026-09-24-column-gui/README.md) | Editable column GUI, JSON presets, shared process GUI parts | Implemented 2026-09-24 (0.5.0) |
| [2026-09-24-coolprop-low-temperature](2026-09-24-coolprop-low-temperature/README.md) | Unified multiphase thermo engine: cubic extension, crystals, ice, range extrapolation | Implemented 2026-10-19 (0.9.0) |
| [2026-09-24-minecraft-mcp-skill](2026-09-24-minecraft-mcp-skill/README.md) | Agent skill for the dev-client MCP bridge; transcript mining; bridge v0.4.28 | Implemented 2026-11-17 (0.34.4) |
| [2026-09-24-mixed-gas-junction](2026-09-24-mixed-gas-junction/README.md) | Mixed-gas junction start-up: backward-Euler basis, owned junction holdup | Implemented 2026-09-26 (0.6.0) |
| [2026-09-24-pipe-thermal-loss](2026-09-24-pipe-thermal-loss/README.md) | Zero-inventory pipe heat-loss assessment and 561-case experiment | Concluded 2026-09-24 |
| [2026-09-23-fluid-followups](2026-09-23-fluid-followups/README.md) | Pumped fills, start-up determinism, placement cost, checkpoint storage | Implemented 2026-09-24 (0.4.0) |
| [2026-09-23-fluid-scheduling-rest](2026-09-23-fluid-scheduling-rest/README.md) | Island scheduling, REST/STEADY certificates, engine-owned presentation | Implemented 2026-09-23 (0.3.0) |
| [2026-09-18-solid-phase-fluid-system](2026-09-18-solid-phase-fluid-system/README.md) | Solid phases, slurry transport and inline filtration | Implemented 2026-09-23 (0.2.0) |
| [2026-09-18-tray-pressure-drop](2026-09-18-tray-pressure-drop/README.md) | Flow-dependent sieve-tray pressure drop with a player column diameter | Implemented 2026-09-22 |
| [2026-09-17-crude-regrouping](2026-09-17-crude-regrouping/README.md) | Heavy-cut regrouping to `crude_pc01..12`; regrouped initializer | Implemented 2026-09-18 |
| [2026-09-15-fluid-network](2026-09-15-fluid-network/README.md) | Simulation engine and fluid network | Implemented 2026-09-17 |
| [2026-09-10-v4-neural-initializer](2026-09-10-v4-neural-initializer/README.md) | Transformer initializer for the V3 column | Implemented 2026-09-14 |
| [2026-09-09-dwsim-chemsep-trials](2026-09-09-dwsim-chemsep-trials/README.md) | DWSIM and ChemSep as external references for V3 | Concluded 2026-09-10 |
| [2026-09-09-solver-feasibility-studies](2026-09-09-solver-feasibility-studies/README.md) | Feasibility of a DSTWU shortcut and of the Bend language | Concluded 2026-09-18 |
| [2026-09-09-v1-calculator-removal](2026-09-09-v1-calculator-removal/README.md) | V1 column calculator removed; solver names cleaned up | Implemented 2026-09-09 |
| [2026-09-09-v3-convergence-time](2026-09-09-v3-convergence-time/README.md) | Measured V3 cost structure and its optimizations | Implemented 2026-09-09 |
| [2026-09-08-v3-free-water-trays](2026-09-08-v3-free-water-trays/README.md) | Free water on cold trays instead of a dew-point rejection | Implemented 2026-09-08 |
| [2026-09-08-v3-newton-alternatives](2026-09-08-v3-newton-alternatives/README.md) | Alternatives to Newton (DF-SANE) and timing weak spots | Abandoned 2026-09-09 (DF-SANE found no root) |
| [2026-09-07-v3-trace-scaling-and-truncation](2026-09-07-v3-trace-scaling-and-truncation/README.md) | Trace-spike singularity, row scaling, per-phase truncation, closure knob | Implemented 2026-09-08 |
| [2026-09-06-v3-literature-cdu-pumparounds](2026-09-06-v3-literature-cdu-pumparounds/README.md) | Literature CDU (Ledezma 2019): pumparounds as stage heat, wet condenser fix | Implemented 2026-09-08 |
| [2026-09-05-v3-solver-core-review](2026-09-05-v3-solver-core-review/README.md) | V3 numerical core review, cold-core benchmark, first core fixes | Implemented 2026-09-05 |
| [2026-09-01-reaction-thermochemistry-tool](2026-09-01-reaction-thermochemistry-tool/README.md) | Standalone reaction enthalpy and kinetics estimator (`rxnthermo`) | Planned |
| [2026-09-01-v3-full-cdu-draw-wall](2026-09-01-v3-full-cdu-draw-wall/README.md) | Full CDU plan and draw-rate wall experiments | Superseded 2026-09-06 by 2026-09-06-v3-literature-cdu-pumparounds |
| [2026-09-01-v3-holland-benchmark](2026-09-01-v3-holland-benchmark/README.md) | Holland Example 3-2 benchmark and in-game preset | Implemented 2026-09-01; benchmark and the book’s tables removed 2026-11-17 |
| [2026-09-01-v3-steam-stripping](2026-09-01-v3-steam-stripping/README.md) | Steam stripping with a known-profile free-water contract | Implemented 2026-09-01 |
| [2026-08-31-v3-side-draws](2026-08-31-v3-side-draws/README.md) | Rate-specified liquid side draws on the V3 column | Implemented 2026-09-01 |
| [2026-08-31-v3-stage-trace-truncation](2026-08-31-v3-stage-trace-truncation/README.md) | Stage-trace truncation for the V3 column; the 50-55 kPa wall | Implemented 2026-09-01 |
| [2026-08-31-v3-vdu](2026-08-31-v3-vdu/README.md) | Vacuum distillation unit: literature case, thermo limits, case A plan | Planned |

## Other folders

| Folder | Holds |
|---|---|
| [reference](reference/README.md) | Living guides across batches, the code guide first |
| [repository](repository/README.md) | Documentation organization, branch records, old-name lookup, archived one-file index |
