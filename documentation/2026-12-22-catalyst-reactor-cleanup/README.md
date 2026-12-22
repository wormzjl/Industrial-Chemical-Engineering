# Review and cleanup of the catalyst and trickle-bed reactor merge

Purpose: the merge `0e44254e8` (0.44.0, designed catalysts and the trickle-bed reactor) reviewed for unreasonable designs and
interactions, its duplicate and unused code removed.

Status: in progress since 2026-12-22, on `claude/funny-kapitsa-11e901` from `main` at `0e44254e8`. Not merged, not pushed.

Class (`COLLABORATION.md` section 4): PHYSICS. The reactor's cycle and its readings move; no saved format changes.

The owner's words (2026-12-22): "review the recent merge, cleanup and consolidate. Look for unreasonable designs and user
interactions".

## Documents

| Document | Holds |
|---|---|
| [CATALYST_REACTOR_CLEANUP_REVIEW.md](CATALYST_REACTOR_CLEANUP_REVIEW.md) | The result, the owner's questions, the choices open to a veto, the findings |

## Code areas

- The shop: `CatalystShopScreen`, `CatalystShopColumn`, `CatalystShopNetwork`.
- The loading menu: `ReactorCatalystMenu`, `ReactorCatalystLayout`, `ReactorCatalystScreen`; `OwnSlotsMenu`, shared with the feeder.
- The reactor's pages: `ReactorColumn`, `FluidDeviceScreen` (page Controls), `FluidNetwork.reactorSets`.
- The designer: `TrickleBedDoor`, `ReactorGlass`, `ReactorElevation`, `ReactorFigure`.
- The engine: `ReactorOperation`, `ReactorCatalyst`, `ViewBuilder.reactorView`, `BedCycle`, `BedBands`, `BedTable`, `ReactorDesign.standardValveCapacity`.
- Pages follow an engine edit: `FluidPresentation.consumers`, `FluidWorldAuthority.engineEdit`.

## Open

- The owner's questions Q1 to Q7 in the review.
- The port-account machinery is written three times (`ReactorCut`, `DesalterCut`, `BoilerCut`) and in part a fourth (`TowerCut`): about 500 lines. Its own batch.
- Not seen in a client: judged by tests and software renders.

## History

- 2026-12-22: review, fixes, cleanup, translations, guide chapters.
