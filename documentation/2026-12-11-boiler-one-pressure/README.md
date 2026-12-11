# 2026-12-11 boiler one pressure

A boiler has one pressure, its drum set: the steam and the blowdown leave at the set less the outlet's loss, 0.2 bar, and
the delivery pressure setting is gone. The owner's ask of 2026-12-11 ("the boiler pressure is only controlled by the steam
valve").

Status: merged into main as 0.43.2 on 2026-12-12 with three other batches (final lane passed at `3d3c23022`), branch `claude/boiler-one-pressure` from `main` at `58c15db6c` (0.43.1), through `claude/four-batch-merge`.

## Documents

- [BOILER_ONE_PRESSURE_PLAN.md](BOILER_ONE_PRESSURE_PLAN.md): the physics, the form (S1), the numbers, what is ruled out,
  the packages.

## History

- 2026-12-11: S1 built (packages W and S): `BoilerLaws.OUTLET_LOSS` and `outlet(set)`; the world's ports and a fired drum's
  floor at the outlet; the page, the edit form, the built-in input `delivery_pressure` and the doors lose the delivery; facts
  schema 37 keeps its layout (the old slot written as the outlet, read and not used); the test world's drums at 5.2 bar, so
  the header stays at 5 bar (`crude_unit.json` re-recorded: only the boilers' set moved).
- 2026-12-11: S1 verified (session on `claude/agitated-gagarin-d90357`, pin `8d31a46e7`): selected tests green but the two
  translation tests, one pin moved (the boilers' blowdown lines yellow, they hardly flash at 5.2 bar); GameTests 9 of 9 and
  the control yard 15 of 15; the hold 27 of 30, then 30 of 30 on its one replay; drums 516 to 520 kPa, no alarm; the column
  unchanged. S2 not needed now (plan, "Verification (S1)").
- Code guide: `steam-generation.md`, `process-control.md`, `client-screens.md`, `heat-units.md`, `runtime-saves.md`, `simulator-units.md`, `simulator-sizing.md`, `simulator-screen.md`, `equipment-structure.md`, `wired-control-power.md`, `verification.md`.
- Tutorial: boiler tour line 5 rewritten (`tutorial.icheme.tour.fluid_device.boiler.5`).
- 2026-12-11: final lane passed at `3d3c23022` in the four-batch merge (tests 2998 passed, GameTests 190 of 190, campaign
  cold 16 of 18, bundled 14 of 14, coking 30 of 36 clean, the same held seeds and counters as the last stored lane).
- 2026-12-12: merged into main as 0.43.2 (owner's choice) with the heater ring header, boiler one pressure, nozzle neck gates and minor tasks batches.

## Open items

- The hold's first run once caught both boilers idle at its start: the column refused a re-solve for three reports. The
  replay held. Watch it in the final lane's hold.
- S2, the moving port: not needed now; it would matter for a drum on overload or a controller-lowered drum.
- Merge preparation, on the owner's word: translation commit (removed keys), code guide `steam-generation.md`, tutorial,
  CHANGELOG, version.
