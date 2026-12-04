# Steam generation

Purpose: steam from Minecraft water. The water carries hardness and salts that scale heated walls. Boilers have a built-in
level, blowdown and steam-pressure control. A kettle raises steam on a hot stream or a column pumparound. A shell boiler
is fired by solid fuel, fuel or electricity. The batch adds a Field Guide chapter.

Status: planned 2026-12-04. The plan waits for the owner's decisions D1 to D15. Nothing is built.

## Documents

- [STEAM_GENERATION_PLAN.md](STEAM_GENERATION_PLAN.md): the plan. It covers:
  - the physics of boiler scale, with sources;
  - the reference boiler's steady state in numbers;
  - what the code does today;
  - the design: water tags, scale laws, the boiler core, the kettle in steam and pumparound service, the shell boiler,
    the control system, formats, the simulator and the tutorial;
  - the effects on other water users;
  - the owner decisions, the work packages, what is ruled out, and the papers for the owner to fetch.

## History

- 2026-12-04: plan written.
  - Read the code:
    - the water conversion rule and the intake, both pure H2O;
    - the water tags;
    - the `FoulingLaw` water placeholder;
    - the salt and coke loads;
    - `Pool` and the still's fired pot;
    - the column's pumparound cooler slot and `utilitySides`;
    - the drawing-only grate and fluidised-bed boilers;
    - the control channels and handles;
    - the Field Guide format.
  - Read the open sources: a DESWARE crystallization-fouling chapter, the Berce et al. 2021 review, and the Spirax and
    Engineering ToolBox blowdown pages.
  - The kinetic papers (Hasson 1968, Helalizadeh 2000, Najibi 1997) are paywalled or refused automated fetches. D3's
    constants are candidates anchored on game targets.
  - The steady-state table was computed by a scratch script in `tmp/steam-research/`.

## Code areas (planned)

- **Data:** `data/icheme/materials/solutes`, `reactions`, `fluid_conversion/minecraft/water.json`.
- **Laws and runtime:**
  - `science/solute`, `science/reaction`, `runtime/fluid/Reactions`, `Integrity`;
  - `science/integrity/FoulingLaw`, `science/fluid/network/Pool`;
  - `KettleDesign` and a new `SHELL_BOILER` design;
  - a runtime boiler unit, and the still's heater pieces moved to a shared owner;
  - `ColumnBlueprint`, `ColumnComponents`, `ColumnStarts`, `ExchangerRelay`.
- **Control:** `BuiltInInputs`, `ControlOutput`, `EquipmentAlarm`.
- **Other:** the simulator's units and sizing, and the tutorial's `guide.json`, cards and pages.

## Open items

- The owner's decisions D1 to D15 (plan section 6).
- The papers in plan section 9, to put D3's constants on data.
- The next package after this batch: water treatment (an ion-exchange softener).
