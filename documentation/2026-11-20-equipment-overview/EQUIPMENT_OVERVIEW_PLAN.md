# Equipment overview design

Date: 2026-11-20. Status: design for owner review. The drum is the first equipment kind. The previews use illustrative data and the game's bitmap font and panel kit.

## Proposed overview

| Area | Content |
| --- | --- |
| Left | Readings and Corrosion. Show equipment-specific values in LED meters, with the unit after the value where it fits. The drum starts with temperature, top and bottom pressure, corrosion rate and allowance used. Material, governing mechanism and estimated life can follow or appear in the existing detail treatment. Fouling gets its own group for equipment that has it. |
| Middle | A live cutaway of the placed equipment. The drum shows the horizontal or vertical shell, the boot if fitted, the occupied phase regions, physical level and interface elevations, actual nozzles, sensor mounts and installed accessories. |
| Right | The same composition card pattern as Column → Operation → Compositions, with a selected inventory or nozzle stream. Keep the framed header, whole sample and phase views, boiling-point order, basis switch, component quantities and clipboard Copy. |

The overview retires the standalone phase-ratio bar, Level group and old phase table for the equipment being migrated. The status stays in the top display. Existing editing pages remain accessible, and the shared theme, units, detail level and rotary selector carry over where applicable. The drum itself is passive. A control remains actionable while its command is queued. Figure selection, phase selection, Copy and unit changes respond locally and immediately.

## Drum figure

- Project the shell and nozzle positions in equipment-local coordinates. Identify a connection by the physical nozzle's cell and face or equivalent stable slot. Distinguish installed and unattached ports, connected idle lines and accepted flow. A directional arrow follows accepted transport, including reverse flow. A configured side nozzle gets its own identifier even when several nozzles share a face. Keep its design role and current direction separate.
- Color the vapor space, organic phase and aqueous phase consistently, and calculate liquid and interface elevations from the accepted inventory volumes and the installed vessel's volume-to-height geometry. The boot uses the body-bottom datum, so an interface below it stays inside the boot. Show height in metres next to a datum or a level sensor. Phase percentages in the composition selector use the chosen mass or mole basis.
- Project the installed pressure, temperature and level probes at their mounts, with the accepted value, unit and availability on hover or selection. Give body and boot level instruments separate markers. Use the same attachment metadata for the gas-blanketing valve and pressure safety valve. A marker can reveal its pressure setting or latest open/flow state when published, or take the player to its existing controls. An installed demister or baffle can appear where its design defines one.
- A click on the shell selects Inventory, a phase band selects that phase of the inventory, and a click on a nozzle selects that nozzle's sample. A keyboard-accessible source selector mirrors these targets. Keep hit areas usable when text callouts have to collapse. A selected object gets one local highlight and its own readout.
- A known empty vessel shows an empty cutaway. A missing publication leaves state and readings unavailable. A dense single phase uses the existing dense-fluid presentation and has no liquid–vapor boundary. Draw a mixed or entrained region only when the engine has published what it represents. The diagram reports accepted data and the placed shape.

## Composition and copy

**Inventory** is the initial source for the drum. The card shows the total held amount and a selected whole-inventory or phase breakdown. Component rows show percent and kg or kmol in the selected basis. The sample header can show the snapshot's temperature and pressure where available, with the left readings assigned to their actual vessel datums. Copy exports the selected vessel's whole inventory in JSON with temperature, pressure, composition and mass/molar amounts in SI. A solids view can use accepted solids separately from fluid fractions. A mixed sample must keep any species without a molar inventory on a correctly labelled mass basis.

**Nozzle streams** use the column card with total flow, temperature and absolute pressure at that nozzle where available. Its component rows show percent and rate. A phase selection makes the component rates specific to that phase. Copy exports the full selected stream even when viewing a single phase, with temperature, pressure, total and component molar and mass flow in SI. A port with an accepted zero rate shows zero. An absent sample leaves composition and intensives unavailable. Inventory must never stand in for a nozzle sample. Use a labelled direction selector if material moved both ways in one interval and both accepted directional samples are available.

Extract the column's phase selection, normal-boiling-point order, quantities, row layout and JSON handling into shared composition presentation when building the approved design. Use a common sample model with explicit inventory or transport units. The stream preview already draws with the shipped column renderer. The inventory preview illustrates its amount-based variant.

## Data available today

| Item | Existing basis | Design work to implement |
| --- | --- | --- |
| Shell and internals | Placed EquipmentShape nozzles, orientations and mounts plus FluidView.Tank.geometry | Project the same placed design and accepted geometry into a Minecraft-free figure layout. |
| Vessel levels and composition | FluidView.State phase moles, phase volumes, solids, T and p, and FluidView.Tank pressures | Convert published volumes through VesselGeometry. Update figure and inventory from the same accepted view. Keep a distinction between the main shell bottom and a boot's own sensor datum. |
| Nozzle samples | FluidView.Outlet carries pipe ID, face, phase class, net flow and dominant drawn phase. Completed interval PipeTransfer contains directional phase quantities. | Pair the accepted transport and published end observation with the exact compiled physical nozzle. Extend the scheduled view with a bounded list keyed by physical slot as needed. Both sides of a reversing stream retain their own amounts and rates. Missing nozzle intensives stay unavailable. |
| Sensors and accessories | Synced installed instrument metadata, FluidNetwork.LiveData sensor readings, blanket and relief controls, and FluidView.Relief | Associate readings with mounts and reuse the installed state. Make the difference between installed, unavailable and operating apparent. |
| Corrosion | FluidView.Integrity reports allowance used, modeled rate, mechanism, material and operating lifetime | Reuse those values in the left group with the existing corrosion-year meaning. |

The figure and panels read existing cached presentation on open and update from scheduled publications. Figure controls do not trigger a solve. Any needed wire extension belongs to the implementation, together with the protocol record and replay checks.

## Minimum window options

The standard sheet is 464 × 254 GUI px. The cutaway uses a 120 px middle pane and gives the composition panel 194 px. The wide sheet gives composition 284 px. The 320 × 240 minimum window gives a 304 × 224 panel. Both use the player's GUI scale and the same bitmap font.

- **A, figure and composition side by side.** The left pane toggles between Vessel and Readings. The 172 px right pane remains on the selected inventory or nozzle, with an expandable phase selector and a table scroll. This is the recommended minimum layout because nozzle selection and its composition stay visible together.
- **B, three full-width views.** Readings, Vessel and Composition each use the whole overview area. The wider figure makes clustered instruments easier to read. The selected nozzle and phase carry across views.

The software sheets cover the horizontal inventory view in both themes, a selected feed with the Organic phase table, the vertical figure and both minimum layouts. Scroll sheets show the bottom of the readings and composition where applicable.

## Reuse across equipment

Build the drum first after the layout is approved. Use a shared three-area overview and composition panel, with a figure provider per equipment family. Other inventory-bearing equipment uses physical level and phase content. Through-flow equipment uses its actual passages and nozzle streams, and can show hydraulic or thermal data where the hardware reads them. Dry mechanical or electrical devices use the same layout where it provides information and do not invent streams or inventory. The column supplies the common composition conventions and remains the reference for later family designs.

Before migrating a family, inventory its operating pages, source groups, existing controls, corrosion/fouling and figure data. Verify the standard and minimum layouts in both themes, both display bases, full and empty or absent data, installed/uninstalled accessories, and queued input with cached replay. For the drum, also cover horizontal, vertical, optional boot, shared-face nozzles and reverse/zero flow.
