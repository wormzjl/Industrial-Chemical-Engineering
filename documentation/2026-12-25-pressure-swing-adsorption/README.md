# 2026-12-25 pressure swing adsorption

Lanes: runtime, equipment, flowsheet and control, client; one thermo hot file (`MaterialCatalog`). Class: PHYSICS. Branch: `claude/frosty-villani-2d3466` (plan only). Lands after `2026-12-25-amine-absorption`.

## Purpose

The adsorber set (`ADSORBER`) runs a placeholder split today. This batch makes it a mechanistic pressure swing adsorption unit: a bed model on adsorbent records, a cycle for any bed count, a sequencer with the player's parameters, and steady flows at its three ports. First services: hydrogen purification (reformer gas, hydroprocessing purge after the amine absorber) and air separation (oxygen on zeolite, nitrogen on carbon molecular sieve).

## Status

Planned. The plan and the law check are written; no mod code. The owner's decisions of the plan's section 16 are open.

## Documents

- [PRESSURE_SWING_ADSORPTION_PLAN.md](PRESSURE_SWING_ADSORPTION_PLAN.md): the physics, the model, the cycle, the law check's results, the unit as continuous equipment, the sequencer and its parameters, records and loading, applications, the test world options, formats, simplifications, work packages, decisions.

## Tools

- [`tools/psa-law/`](../../tools/psa-law/README.md): the law check (`law.mjs`, `adsorbents.json`).

## Code areas (to be changed by the build)

`science/purifier/` (removed), new `science/adsorption/`, `runtime/fluid/Purifier*`, `science/equipment/AdsorberDesign`, `science/flowsheet/unit/PurifierUnit`, `science/flowsheet/sizing/AdsorberSizing`, `client/gui/common/PurifierColumn`, `runtime/control/` (handles, readings), `data/icheme/materials/adsorbents/` and `adsorption_processes/`, the catalyst shop (`network/CatalystShopNetwork`, `client/gui/common/CatalystShopColumn`, `CatalystShopScreen`), `testworld/`.

## Open items

- Owner, decided 2026-12-25: a different adsorbent for each process, made in the catalyst shop (plan 8); pellet size fixed at the record's (plan 16.6).
- Owner, decided 2026-12-25: one shared hydrogen unit in the test world (plan 11); a set is charged with one adsorbent before use (plan 8).
- Owner: simplifications S1 to S9 (plan 14), my own additions (plan 16.3), bed counts above four, the four paywalled papers (plan 13).
- Before the build: hydrogen's `k1` on activated carbon is recalled, not read; argon on zeolite 5A and on carbon molecular sieve is derived; no records for C2+ hydrocarbons and water (they leave with the tail until records exist).
- The model reads 3 to 8 points high in recovery against the measured laboratory unit (complete equalization) and a third high in nitrogen product at 1000 ppm oxygen.
- Format numbers (state 59, the next protocol) are not reserved; the amine batch runs beside this one.

## History

- 2026-12-25: design. Code read (placeholder purifier, cut-unit frame, control handles, simulator tile, test world rigs); literature read (Yang et al. 2008 and Ko and Lee 2023 on the page; four more through an agent); the law check written and run on 13 cases and 2 unit scenarios; the plan written. Finding: a unit on the whole recycle gas at loop pressure does not work, so the test world's purifier position is an owner's choice. No Gradle run, no mod code.
- 2026-12-25: owner: a different adsorbent for each process, made in the catalyst shop. Plan section 8 rewritten: process records (hydrogen purification, oxygen from air, nitrogen from air) with their layers and a pilot trial; the shop's Design, Test and Make pages for an adsorbent; new package C. An adsorbent has no free design variable; pellet size is offered as decision 6.
- 2026-12-25: owner: pellet size fixed; the shop offers none (plan 16.6 closed).
- 2026-12-25: owner: one shared hydrogen unit for the three hydroprocessing units. Plan section 11 rewritten with its design; sized on two new law check cases: four beds of 3.4 m give 680 mol/s at 99.7 % with full product 2 minutes of play after the feed (4.6 m beds: 99.94 %, 5 minutes).
- 2026-12-25: owner: the set is charged with a single adsorbent before use. Layers leave the unit; each process has one adsorbent (hydrogen: activated carbon, 99.92 % at 74.4 % against the layered bed's 76.2 %); an uncharged set is shut. The shared unit re-sized on carbon alone: 693 mol/s at 99.6 % from 1240 mol/s, 1190 items.
