# Column designer readouts review

## Player-facing behavior

- Operation's Basic info adds the booked air condenser heat duty alongside electric fan power. A column equipped with a steam ejector also shows its suction, discharge and motive pressures and motive flow.
- Compositions shows feed under Input, named products under Output, paired process draw and return cards under PA, and stripping steam, installed condenser cooling water and ejector motive steam under Utilities. The footer basis determines mole or mass percent. Missing readings show as unavailable.
- Structure keeps the schematic, parts list and selection. The selected equipment shows its Process Designer dimensions and ratings by assembly slot, including pump shaft duty and motor rating when available. The Open unit shortcut is removed. Older exports and unsized members show an unavailable notice.
- A fresh IChemE column test world places the Process Simulator in front of the plant, facing spawn. Its stored case and steady-state results come from the same sizing run as the plant. The rig's cold-start heater capacity is sized separately.

## Stream state and visual separation

Each stream has a framed section with an aligned flow, temperature and absolute-pressure header. A marker uses its schematic nozzle color where mapped. The Whole stream tab shows the bulk table. Vapor, Organic phase and Aqueous phase each open an inset table where that phase has component fractions. Both tables sort by normal boiling point and show the component's share and rate in the selected basis. Copy puts whole-stream JSON on the system clipboard with available total and component rates in SI units. It also fills the shared process clipboard.

Port readings describe the most recent accepted directional transport and the corresponding end-of-interval conditions. Rates divide the accepted amounts by the interval in process seconds. An absent or reversed end observation leaves its intensives unavailable. The Column cycle fallback keeps booked amounts, rates and available references, marked Ref. The pumparound draw uses the solved tray sample and the circulation of a matching cooler model when available. Condenser water inlet and outlet each read their own transfers. Parallel branches pool component and phase flows and report each intensive where the contributing readings agree. The shared Assembly and DCS snapshot uses wire version `icheme-17`.

## Petroleum cut names

The column screen used only the translated base name. All twelve Tia Juana cuts share the base label Crude oil, while their component descriptors carry distinct normal boiling ranges. Compositions now uses the same formatter as the Process Simulator. Both detail modes show the range without an estimated suffix. The focused regression checks the displayed labels and associated percentages for a lower, bounded and upper cut alongside methane.

## Data and replay

Operation uses existing accepted network and column readings on the scheduled publication path. Opening the GUI replays the last publication. An indirect condenser exchanges heat with the process. Its published utility readings use the accepted inlet and outlet samples. A matched single PA cooler supplies a modeled return temperature from its accepted utility heat and the process heat curve at dispatch. The return uses the matched draw's bulk composition. Its outlet pressure and phase split are unavailable. The last matched reference survives replay on the same draw curve. The runtime rebuilds these presentation references after reload.

Saved column layouts append optional `DesignerSpecs` keyed by assembly slot. Equipment shape corpus 16 covers the new facts. Assembly and DCS first shared composition data in wire version `icheme-14`.

## Verification

- Focused GUI, codec, runtime, sizing, tutorial and format tests passed. The isolated equipment gate passed with the new shape corpus.
- Software renders covered both themes, all five Operation readouts, all four composition groups and the selected pump and condenser. The smallest Operation preview was 304 × 224 and the smallest Structure preview was 320 × 240.
- The headless `review-column-test-world` pass checked the simulator's placement and stored case, validated the exported sizing, and completed plant startup. No client was launched.
- The phase-inspection pass added regressions for phase-local fractions, controls and scrolling, exact clipboard values, the shared codec, and the cooler projection. Twelve software sheets show both themes, including minimum width and scrolled states.
- A fresh headless `review-column-test-world` passed with accepted feed phase composition, a solved PA draw, and a modeled PA outlet. The earlier run exposed a missing readout for a zero-transfer interval. The accepted curve and proxy circulation were present, so zero accepted heat now projects to the inlet temperature.

- The stream-rate and JSON pass covered boiling-point order in both flow bases, phase-specific rate calculations, full-composition JSON, and the shared snapshot codec. Twelve sheets checked the updated GUI at standard and minimum sizes in both themes. A fresh headless column preset verified accepted feed and utility flow and modeled PA circulation.

The first headless run exposed a fuel-buffer presentation defect. The burner receiver has an internal metering edge to the firebox, which has no block face. The tank outlet view now omits that internal edge and still requires faces for physical connections.
