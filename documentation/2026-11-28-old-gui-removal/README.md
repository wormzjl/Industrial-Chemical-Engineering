# 2026-11-28-old-gui-removal

Status: merged into `main` 2026-11-29 as 0.37.3 (not seen in game).

The device screen's old door (a `DeviceColumn` beside a glass on every page that is not an Overview) removed: every page in the new style.

## Documents

- [OLD_GUI_REMOVAL_PLAN.md](OLD_GUI_REMOVAL_PLAN.md): what the old door is, who reaches each old page, the ports, the two open choices and the build steps.
- [OLD_GUI_REMOVAL_REVIEW.md](OLD_GUI_REMOVAL_REVIEW.md): what was built, the gates, the departures from the plan, the losses.

## Code areas

`client/gui/screens/inventory/FluidDeviceScreen`, `client/gui/common` (DeviceColumn, VesselOverview, ProcessOverviewData, HeatControlColumn), `tools/heat-gui-renders` (`DoorRemovalPrototypes`, `-Donly=door-removal`).

## History

- 2026-11-28: the owner: "remove the old guis", then "Everything old". Inventory read from `FluidDeviceScreen`; the Control and Recipe options rendered (`DoorRemovalPrototypes`, three each, both themes, 464 × 254) and put on a pick board. Planned on `claude/engine-equipment-tweaks-1a734d`.
- 2026-11-28: the owner: "A A". Control A built (af360985f): a heat side's controls on its Overview, no Control tab. Then every page but the Overview full glass, the Accessory settings on the reservoir's Overview, the Overview fallback family (`ProcessOverviewData.any`), the old door and the Control page deleted, the stale prototype pages and 10 keys without a user removed; 14 gate classes pass.
- 2026-11-29: merge preparation (the owner: "prepare for merge", the cleaning procedures held): `CHANGELOG.md` under [Unreleased]; the code guide (rotating-machinery, shaft-trains, equipment-designs, equipment-geometry, fluid-laws, runtime-units, pollution, instrument-accessories, runtime-registry, simulator-screen, simulator-sizing, wired-control-power, and the chapters the old door, the furnace wall and the Clean removal touched, at `12fcece02`); the tutorial: the flare card's needs line names the knock-out drum, nothing else a player meets changed in the guide (`GuideFileTest` 11, `GuideCoverageTest` 12, `TutorialTextTest` 6 pass); tooling: nothing in `src/main` for measurement only (`main-reach.pl`: the six unreached classes are the optional compat entry points, as on `main`), the renders in `tools/heat-gui-renders/`, scratch only in `tmp/`.

## Open

- One in-game check of the device screen (offered, not started).
- Plan step 2: the full-glass tables into Minecraft-free builders.
- Who holds `FluidDeviceScreen` while the port-lines batch is open: this branch changed it; port-lines' hunks sit outside the deleted code.
- Merge prep and the translation commit.
