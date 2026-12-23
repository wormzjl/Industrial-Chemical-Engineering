# Reaction test world: hydroprocessing units

Purpose: a new world type, the reaction test world, with three hydroprocessing units, each with its reactor and its separation: diesel
desulfurisation, residue demetallation and desulfurisation, and two-stage hydrocracking of vacuum gas oil. Tested as modules first,
the reactor alone, then whole units, then built into the world. The column test world stays as it is.

Status: planned 2026-12-23, waiting for the owner's approval. No code changed.

Lane: thermodynamics (`DryCore`), column solver (`V3ColumnCalculator`), flowsheet, plant and test world; the fluid step if the performance package
needs it. Class: DEFECT for the seven faults, new content for the rest.

## Documents

- [HYDROPROCESSING_PLAN.md](HYDROPROCESSING_PLAN.md): the units and their numbers, seven faults found while planning, the packages and
  their order, my choices open to veto.
- [HYDROPROCESSING_SHEETS.md](HYDROPROCESSING_SHEETS.md): the process simulator's sheets of the three units, the catalyst designs, the sizes.

## History

- 2026-12-23: planned on main 0.44.8. The laws were run on the test world's own streams (`tmp/hydroprocessing-plan/`).
- 2026-12-23: four reviews of the plan; second form with closed gas loops, purge-held pressure, larger charge heaters, a condenser on U-400 and
  smaller packages.
- 2026-12-23: a second check of the plan (exchanger bypasses, controls of the low-pressure drums, a start-up line on U-500). The owner moved the units
  into a reaction test world of their own.
