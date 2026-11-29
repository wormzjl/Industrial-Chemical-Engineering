# Control valve trims worn by cavitation and flashing (package 1)

The owner, 2026-11-28: "Build it", package 1 of [CONTROL_VALVE_DAMAGE_PLAN.md](CONTROL_VALVE_DAMAGE_PLAN.md) on the plan's defaults:

- cavitation and flashing wear a control valve's trim;
- on the corrosion year (`corrosion.yearProcessHours`, 500 process hours by default), as the particle law;
- trim kinds (hardened, multistage) later, as their own package;
- a failed trim stays open (D5).

## Expected

- A liquid throttled below its vapour pressure at the vena contracta forms cavities that collapse after it. Damage starts at σ_id and is highest near choking, σ_ch. Below σ_ch the collapse moves out of the valve, and it is gone at σ = 1 (Tullis, NUREG/CR-6031).
- A liquid let down below its vapour pressure flashes. Its droplets, driven by the vapour, wear the trim and the outlet. A dry gas does not.
- The lives on the game's services are in the plan's tables: utility and reflux valves do not wear. Letdowns of about 15 bar or more in cavitation, and flashing outlets above about 30 m/s, wear in hundreds of process hours.

## What the code did

- Only particles wore a trim (`ErosionLaw.trim` in `MachineHealth.booked`), and only on an island whose last slice carried solids.
- `StepObservations.cavitation` read a regime (PLAIN, CAVITATING, FLASHING) for the valve's sound only. It read no σ and nothing of the outlet stream.

## The change

- `ErosionLaw`, pure laws in health per corrosion year:
  - `cavitation(σ, Δp)`, law A: `((V − V_id)/V_c)^5` from σ_ch = 1.3 to σ_id, 0 above. V is the water speed of the drop, `sqrt(2 Δp/1000)`, and V_id the same at `Δp_id = (P1 − Pv)/σ_id`. Between σ = 1 and σ_ch it is the value at σ_ch, at the same P1 and Pv, times `(σ − 1)/0.3`. It is 0 below σ = 1.
  - `incipient(P1 − Pv)` = `1 + 0.8 (min(P1 − Pv, 20.7 bar)/5.97 bar)^0.11`. `INCIPIENT_LIMIT` = 1.917 is the highest value.
  - `CAVITATION_SPEED` V_c = 6.302 m/s, from the anchor: water from 10 bar at σ_ch lasts one corrosion year.
  - `flashing(α, w_l, v_m)`, law B: `α w_l (v_m/30 m/s)^2.6`.
  - `trimSolids(φ, v)`, the particle term that `trim` had inside it.
  - `perYear(intensity, year)`, health per process second. `trim(φ, v, year)` is now `perYear(trimSolids(φ, v), year)`, with the same values.
- `FlowControl.ControlValve.trimWears()`: the trim rule (throttling, not a sink's, not blanketing, not on/off), moved from `MachineHealth.trims`, which now calls it. The solver and the ledger read one rule.
- `PassiveStepSolver.PipeObservation` gains a trailing field `ValveWear(sigma, vapourShare, liquidShare, mixtureSpeed)`, `NONE` by default. The 21-argument constructor stays and gives `NONE`. Observational only: nothing in the solve reads it.
- `StepObservations.valveWear`, on every flowing throttling control valve of a converged step:
  - CAVITATING:
    - A pre-test first: the liquid, throttled at its own enthalpy, must hold vapour at `P1 − 1.917 (P1 − P2)`, so that σ can lie under the highest σ_id. Otherwise nothing is read.
    - Then Pv is the bubble pressure of the donor's liquids, read as a pump's suction reads it (`MoverSuction.release`, cached per state). A donor beside vapour reads its own pressure. σ = (P1 − Pv)/(P1 − P2).
  - FLASHING: one PH equilibrium of the stream the pipe draws, at its own enthalpy, at P2. It gives the vapour volume share, the liquid (droplet) mass share, and the mixture's speed at the mass flow in the first section's bore, at most 100 m/s. A valve on a drum's gas port passes dry gas.
- `MachineHealth.booked`: a trim's rate is `perYear(particles + cavitation + flashing, year)`, all three gated by `machines.wear.enabled` and `erosion.enabled`.
  - The record is made at the first wear above 0, as before.
  - Its fault is the largest term: `SOLIDS`, `CAVITATION` or the new `Wear.Fault.FLASHING`, which is a trim's alone (no machine lists it; intensity 1 for a read above 0).
  - The row is now read on every island, not only one carrying solids.
- The valve page: `FluidView.Trim` carries the fault's name (`wear`, empty while it does not wear). The Trim group shows "Trim wear: Particles / Cavitation / Flashing" under its two meters (`DeviceMeters.trim(names)`, `trimWearKey`, `DeviceColumn.Trim.wear`).
- A control valve opens on the process-equipment Overview. Its Trim group now closes that pane, after Readings and the fitted instruments, as a vessel Overview's Corrosion does (`DeviceColumn.closing`; the owner: "valve should use the new gui"). It left `DeviceColumn.rows`, where it stood above the Valve and Readings groups. The old door's prototype page `integrity-valve-trim` is gone.
- Texts, `en_us.json` only:
  - new: `trim_wear`, its hint, and `trim_wear.solids`, `.cavitation`, `.flashing`;
  - changed: the Trim group's hint names cavitation and flashing.
- The `erosion.enabled` comment says it also switches cavitation and flashing.

## What moved

- The solve: nothing. The new reads are observations, after the step converged.
- Saved formats: none. `PipeObservation` is not saved (FORMATS.md has no row for it). `Wear.Fault` on a health record is state, never saved. `FluidView.Trim` crosses in the view's JSON (Gson), a display packet: no protocol number (owner rule).
- A trim on an island without solids now wears where it cavitates or flashes. A trim with particles only books exactly what it did (`trim` = `perYear(trimSolids)`).
- `WearTest` no longer pins the fault count at 7; it pins `SOLIDS` at index 6 and `FLASHING` last.
- `fluidSolverRegression` compares reference states, not observation rows, and `chain-100.json` holds no control valve (read and searched, not run).

## Tests

- New:
  - `ErosionLawTest`:
    - the anchor (V_c 6.302 m/s; one year at σ_ch from 10 bar);
    - σ_id at 1, 6, 10 and 20.7 bar (1.657, 1.800, 1.847, 1.917), capped above 20.7 bar;
    - the plan's services tables. Cavitation: 4 → 2.5 bar none; 10 → 2 bar 610 h; 8 → 3 bar 1940 h; 20 → 5 bar 210 h; 40 → 10 bar 14 h; 150 → 50 bar 4.26 h; boiler feedwater 4.97 h; 6 → 1.6 bar more than 100 y. Flashing: hot water DN100 125 h, DN80 1240 h, LNG 41 h, a drum level valve more than 100 y;
    - the shape: rising to σ_ch, half at σ 1.15, 0 at and below σ = 1, and (P1 − Pv)^2.5 at a fixed σ;
    - zeros and finiteness on any input.
  - `ValveCavitationTest`, on the solver's row:
    - cold water 10 → 2 bar reads σ = (P1 − 3.17 kPa)/Δp;
    - 10 → 5 bar cavitates but reads no σ (above 1.917);
    - water at 150 °C let down to 3 bar reads 3.27 % vapour by mass (steam tables) in the 50 mm first section, not the 100 mm line after it;
    - a drum's gas port reads no liquid.
  - `MachineHealthTest.aValveTrimWearsByCavitationAndFlashingAndNamesTheLargest`: each term's booking, the sum with particles, the fault named, no record above σ_id, nothing with erosion off.
  - `WearTest.theFlashingFaultIsATrimsErosion`.
- Updated: `DeviceMetersTest` (the fault's name, its JSON and every name's line), `DeviceColumnTest` (the width sweep with "Cavitation" against "—": the Trim last, no widget moves), `ProcessEquipmentOverviewRender`'s valve (its Trim, ERODED TRIM on its status line).
- Run: see the history line in [README.md](README.md).
- Render: `GuiPrototypes -Donly=process-equipment-overview-remaining-valve`, at 464 × 254 and at the 320 × 240 window, both themes and scrolled to the end. The Trim group closes the pane under Readings.

## Not covered

- Not verified: no built island's valves were read. The lives in "Expected" rest on the plan's assumed bores and flows. The case most likely to surprise is a liquid line sized near 2 m/s whose stream flashes to a vapour share of 0.96 to 0.99. In its own bore the mixture then runs at about 50 to 100 m/s, and law B gives about 170 to 25 process hours. Real valves in that service are made with a wider outlet, and so must the player's.
- The plan read Pv by a bisection on `liquidPH`. The build reads it by `MoverSuction.release`, as a pump's suction does, which leaves out gases above their critical temperature. So for a liquid with dissolved gas, the sound's regime (which counts that gas) and σ (which does not) read two different vapour pressures. This is a choice for the owner.
- The process simulator's Materials tab (`SheetMetallurgy`) still rates a valve's trim on particles only. A letdown that fails in hours in the game shows no wear there.
- σ is not read where the liquid has no bubble pressure above the numerical box's floor (`release` gives +∞), though the regime says CAVITATING (its test pressure is below the floor). That valve wears nothing. The choice is the owner's: today a liquid with no vapour pressure in range does not cavitate.
- A drum's liquid port that cavitates reads Pv as the drum's pressure. A mixed (BULK) port draws vapour with the liquid, which is law B's case, but where P2 stands above the drum's pressure it reads law A. Its head is a static head of about a bar or less: at most about 0.02 health per corrosion year.
- A reversed valve reads the first section's bore as its outlet too (the valve stands at the line's first end). Reverse flow has no test.
- Cost was not measured. Per converged step it adds:
  - one PH equilibrium per flashing control valve;
  - for a cavitating one, one PH (the pre-test) and, under σ 1.917, one bubble-pressure search, about 24 PH, cached per state.
  - A pump's suction already pays the same search.
- Not built: trim kinds (package 2), the σ reading on the page, gas noise fatigue.
- The constants that are mine and not Tullis's: n = 5, the one-year anchor, the linear fall from σ_ch to 1, the water speed of the drop, and all of law B.
- Not seen in game.
