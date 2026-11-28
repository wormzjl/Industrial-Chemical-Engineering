# 2026-11-28-old-gui-removal

Status: Planned 2026-11-28; the owner picks the Control and Recipe forms.

The device screen's old door (a `DeviceColumn` beside a glass on every page that is not an Overview) removed: every page in the new style.

## Documents

- [OLD_GUI_REMOVAL_PLAN.md](OLD_GUI_REMOVAL_PLAN.md): what the old door is, who reaches each old page, the ports, the two open choices and the build steps.

## Code areas

`client/gui/screens/inventory/FluidDeviceScreen`, `client/gui/common` (DeviceColumn, VesselOverview, ProcessOverviewData, HeatControlColumn), `tools/heat-gui-renders` (`DoorRemovalPrototypes`, `-Donly=door-removal`).

## History

- 2026-11-28: the owner: "remove the old guis", then "Everything old". Inventory read from `FluidDeviceScreen`; the Control and Recipe options rendered (`DoorRemovalPrototypes`, three each, both themes, 464 × 254) and put on a pick board. Planned on `claude/engine-equipment-tweaks-1a734d`.

## Open

- The owner's picks: Control A, B or C; Recipe A, B or C.
- Who holds `FluidDeviceScreen` while the port-lines batch is open.
