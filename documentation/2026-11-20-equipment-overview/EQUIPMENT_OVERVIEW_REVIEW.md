# Equipment overview implementation review

Date: 2026-11-20. Scope: constructed horizontal and vertical drums, floating-roof tanks, and storage spheres.

## In the build

The equipment overview uses an independent left pane for readings, fitted valve settings, and corrosion. The compact layout switches that pane between Readings and Vessel while keeping composition visible. The cutaway uses the placed nozzle cells and directions, installed instrument mounts, and accepted volumes. A nozzle or phase region changes the composition locally. A fitted valve marker scrolls to its setting, using Readings at compact width. The existing Apply path queues the original draft controls for the engine to acknowledge. The drum's standalone accessory tab and the former vessel phase and level widgets are replaced on these three vessel kinds. The legacy screens still serve other device kinds.

Column streams, vessel inventories and vessel nozzles use `CompositionCard` for the header, phase tabs, and their draw, hover, click and scroll positions. `CompositionTable` formats and orders the component rows by normal boiling point. Wide vessel cards use the column's stacked phase labels and percentages. Cards below 200 GUI pixels can put the percent beside the label. Each vessel card carries its own phase selector at every size. A vessel's stock is shown as an amount, while a nozzle's accepted directional sample is shown as a rate. The scrollable list starts with stock and includes each local nozzle. A reversing nozzle has separate entering and leaving cards. Clicking a nozzle or using the navigation buttons jumps to a card. The JSON Copy action takes the card’s own complete sample, with temperature and pressure when available and fluid and solid quantities in SI.

The runtime preserves exact physical nozzle identity from topology compilation to presentation. Each direction uses the last accepted transport. End-of-interval conditions accompany a direction only where the accepted observation matches it. A connected, accepted idle nozzle shows zero flow. A connection awaiting accepted data shows it as unavailable. Protocol icheme-18 carries the expanded presentation, with a 1,000,000-byte bound on live JSON. Saved fields and solver behavior are unchanged.

## Local status and separation

The drum inherited a status suffix that aggregated vent and spill activity over the entire hydraulic island. Device views now carry the common solve state plus their own published status and releases. A held pipe can appear on the status line of the device it would physically meet. The island diagnostic retains detailed replay, release and property notices.

The Gas–liquid separation group shows outlet carry-over percentages from the accepted snapshot. A positive report adds an amber warning for its phase even when the meter rounds to zero. A measured zero is shown normally, and unavailable values are omitted.

The list uses the nozzle publications already sent to the vessel menu. Displaying all samples adds only client-side formatting and layout. A sampled idle nozzle shows zero flow. A nozzle waiting for data shows an unavailable card with Copy disabled.

## Left pane and units

The left pane is 124 GUI pixels wide in the compact layout, 152 at the standard size, and up to 168 on wide windows. Composition keeps the largest pane. All rows use a common 36-pixel suffix slot, which fits the corrosion rate, time, pressure, temperature, carry-over and relief-flow units beside their values even with the scrollbar. The used allowance reads **Corrosion**, and the shared wall-life meter reads **Time to failure**.

The layout gate checks editable and read-only accessory fields and meters, all four pressure units and three flow time bases, and the right-side unit positions with and without scroll room. The game-font sheets check the scrolled corrosion group in the light and dark themes.

## Figure and card alignment

The vessel shell, nozzle routes and hit targets use the full plotting area's vertical midpoint. The drawing still fits its aspect ratio and stops growing at the same height cap. The footer labels the fill and the interface between the liquid phases in meters. It shows the body-bottom reference inline when it fits, on a separate line in a tall pane, and in the inventory hover.

The shared composition header centers quantity, temperature and pressure as a group. The sample title and Copy button bound the available space, and the summary wraps to its own row at narrow widths. The same placement draws and hit-tests the controls.

## Dense fluid

Vessel inventory shares its classification with the cutaway. The selected nozzle direction uses its own accepted temperature, pressure and phase amounts. Single-fluid column nozzle samples use the same classifier when the complete phase split and both conditions are available. The Dense fluid selection survives a change in the solver’s storage row. Mixed transfers and incomplete samples keep the labels of their reported rows. Vessel clipboard JSON records `DENSE` with the accepted amounts or rates and conditions.

The two-theme dense composition sheet shows vessel inventory at 8 MPa and column feed at 9 MPa, both at 310 K. The regression checks the dense tab and export in both storage rows, the sampled direction’s conditions, light vapor, mixed transfers and missing conditions.

## Settling data

The cutaway accepts measured mixed bands and renders them with a hatch. The existing fluid snapshots publish bulk phases and outlet carry-over. The dynamic-settling batch has yet to connect and publish the accepted settled and unsettled volumes for these devices. The software sheet uses an illustrative band fixture to verify the render and selection. Live screens leave the mixed-band detail unavailable until its publication is available.

## Verification

- Focused regressions cover exact same-face nozzle assignment, opposite directional transfers, accepted idle and unavailable data, bounded wire round-trip, vessel layouts, composition quantities and copying, and compact accessory controls.
- The fresh headless fluid world passed all 137 required tests, including placing a drum, publishing its accepted influx on the correct nozzle, and reopening the menu against the unchanged cached view.
- A regression compares the same published feed from the column and vessel adapters at 172 and 420 GUI pixels. It checks the drawn values and their positions, phase and Copy hit boxes, and whole-stream and selected-phase views. The 350 distinct affected tests passed.
- All 12 column composition sheets were byte-identical to the pre-refactor renders. The 11 vessel sheets cover both themes, the four vessel forms at standard and minimum sizes, a wide drum inventory, compact accessory settings and an illustrative settled/unsettled case.
