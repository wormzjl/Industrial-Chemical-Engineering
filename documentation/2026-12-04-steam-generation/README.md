# Steam generation

Purpose: steam from Minecraft water. The water carries hardness and salts that scale heated walls. A boiler is a unit cut
off the islands, as the desalter is, with a built-in level, blowdown and steam-pressure control. A kettle raises steam on
a hot stream or a column pumparound. A shell boiler is fired by solid fuel, fuel or electricity. Both cooling towers get
a makeup float valve and a blowdown valve. The batch adds a Field Guide chapter.

Status: planned 2026-12-04, third revision. The plan waits for the owner's word on the simplifications S1 to S4 and the
tower layout T1; the rest is taken, open to veto. Nothing is built.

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
- 2026-12-04: plan revised after review.
  - The sensible wall's scale is bounded by today's Kern–Seaton step (D3); its rows from 40 to 120 °C, bounded and
    unbounded. K_R(353 K) recalibrated to 4.9e-6 m/s.
  - The steam valve per heat source (D5): back-pressure on a kettle; on a fired boiler the firing holds the drum and the
    valve keeps a floor. A delivery (reducing) valve needs a new solver law: the solver only sustains upstream.
  - The built-in valves follow the blanketing and converter valve precedents, not `sink()`.
  - Premises marked: the tower basin's tags (D11), the tag pass with no outlet liquid (D12).
  - Added: the balance equations, the sulfate salt factor and its effect, fuel and power per heater, the certificate
    deadbands, the set-flow pump bound, the old deposits. DOIs resolved on Crossref.
  - Decisions split: five for the owner, ten taken and open to veto.
  - Today's water fouling keys on the stream's temperature, not the wall's; the wall table compares against that.
    `BOILER_STEAM` is the first planned pressure valve.
- 2026-12-04: third revision, on the owner's six questions (duty control, superheat, scale on all equipment, tower
  control, instant deposition, a desalter-style cut).
  - The boiler is a cut unit: ports at fixed boundary nodes with accounts, a cycle every 100 ticks, the steam port by
    enthalpy at the delivery pressure. The on-island drum, its three built-in valves and the scale kinetics are gone.
  - One hardness tag and one dissolved-salts tag; instant precipitation; κ recalibrated to 0.015.
  - Other walls: the existing fouling resistance scaled by the stream's hardness. Towers: makeup and blowdown valves.
  - Read for it: `DesalterCut` (port pressure a fact, outlets by enthalpy, `room`), `TagTransport` (an `ATMOSPHERE`
    loss leaves dissolved tags in the basin), `ExhaustCoil`, `cooling-towers.md`, `rules/equipment.md`.

## Code areas (planned)

- **Data:** `data/icheme/materials/solutes`, `reactions`, `fluid_conversion/minecraft/water.json`.
- **Laws and runtime:**
  - `science/solute`, `science/integrity/FoulingLaw`;
  - `KettleDesign` and a new `SHELL_BOILER` design;
  - a boiler unit (`BoilerCut`, `BoilerOperation`, on the desalter unit's pattern), and the still's heater pieces moved
    to a shared owner;
  - the kettle tube side's bath law; the cooling towers' planned valves;
  - `ColumnBlueprint`, `ColumnComponents`, the column runtime's pumparound path.
- **Control:** `BuiltInInputs`, `ControlOutput`, `EquipmentAlarm`.
- **Other:** the simulator's units and sizing, and the tutorial's `guide.json`, cards and pages.

## Open items

- The owner's word on S1 to S4 and T1, and any veto of section 7.3.
- Two papers (plan section 10) to put κ on data.
- The next package after this batch: water treatment (an ion-exchange softener).
