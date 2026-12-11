# 2026-12-11 boiler one pressure

A boiler has one pressure, its drum set: the steam and the blowdown leave at the set less the outlet's loss, 0.2 bar, and
the delivery pressure setting is gone. The owner's ask of 2026-12-11 ("the boiler pressure is only controlled by the steam
valve").

Status: in progress since 2026-12-11, branch `claude/boiler-one-pressure` from `main` at `58c15db6c` (0.43.1).

## Documents

- [BOILER_ONE_PRESSURE_PLAN.md](BOILER_ONE_PRESSURE_PLAN.md): the physics, the form (S1), the numbers, what is ruled out,
  the packages.

## History

- 2026-12-11: S1 built (packages W and S): `BoilerLaws.OUTLET_LOSS` and `outlet(set)`; the world's ports and a fired drum's
  floor at the outlet; the page, the edit form, the built-in input `delivery_pressure` and the doors lose the delivery; facts
  schema 37 keeps its layout (the old slot written as the outlet, read and not used); the test world's drums at 5.2 bar, so
  the header stays at 5 bar (`crude_unit.json` re-recorded: only the boilers' set moved).

## Open items

- The selected tests, the GameTests and the 15-minute hold.
- S2, the moving port: decided on S1's numbers.
