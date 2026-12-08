# Air cooler power cable (2026-12-07)

**Status:** merged into `main` 2026-12-07 as 0.40.1. Branch `fix/ac-power-cable` from main 0.40.0 (`63b5400e9`).

The owner could not lay a power cable from a creative power block to an air cooler's FE gland on its leg's service case: the preview line stayed red.

## Cause

Measured with a GameTest: the preview refused with "occupied" at the cooler's terminal cell. The gland's lead runs 6.5 cm straight out, then slants 1.25 cm sideways to its entry, because the entry snaps to the 1/32 cable grid and the gland's datum is off it. `LinePlacement.checkLeads` covers each lead segment with a box swollen by the envelope radius (3/32 m); the slanted segment's box carried the far end's offset back beside the gland, 3.75 mm past the gland's room (`LinePlacement.gland`), into the case's collision voxel behind the gland. The cable itself touches nothing.

## Fix

`LinePlacement.gland` widens the gland's room sideways by the slant's side offset, never further out along the axis. Only the slant form gains (every lead point less than 2.5 cm off the first leg's axis); a bend is checked in full.

## Tests

- `PowerSocketLayingGameTests`, batches `power-socket-laying` (power and data cables laid to the cooler at four headings, bound to the glands), `power-socket-sizes` (previews at every bay width and banks of 3 by 1 and 2 by 2) and `socket-every-equipment` (previews to every gland of every equipment kind at four headings, about 18 s).
- Selected unit tests (`affected.mjs select --since 63b5400e9`): `LineContractTest`, `DesalterMixedInletTest`, pass.
- GameTest batches `line-clearance`, `power-direct`, `power-stub`, `data-direct`, `conduit-collision`, `conduit-hand-placement`, `conduit-rack-anchor`, `inline-pump-break`, `line-model-packets`, `service-port-families`, `socket-lead-cleanup` and the three above, pass.

## Finding, not changed

In the sweep, a flare stack's data socket once seemed to take a new identity after it registered. Probed (a temporary GameTest, not kept): a flare stack alone keeps one node and one socket from its first tick. The socket first found was a leftover of the structure placed and removed a tick or two earlier at the same origin (its registration already gone, its owner cell now the flare's), cleared a few ticks later. Which path bound it is not identified; only a structure replaced within ticks at one spot reaches it.

## Merge review

- Code guide: `pipe-laying.md` (the gland's room, the new GameTests) and `verification-tests.md` (the new GameTest row).
- Tutorial: no change (nothing a player meets changed but the refusal going away).
- Translations: no change (`en_us.json` unchanged).
- Tools: none created; the probe GameTest was removed before commit.
- Final lane: not run (owner: "no test"); a lane sub-thread was started and stopped before it ran a step.
