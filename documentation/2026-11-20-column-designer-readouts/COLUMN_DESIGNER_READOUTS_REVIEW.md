# Column designer readouts review

## Player-facing behavior

- Operation's Basic info adds the booked air condenser heat duty alongside electric fan power. A column equipped with a steam ejector also shows its suction, discharge and motive pressures and motive flow.
- Compositions shows feed under Input, named products under Output, solved draw-tray liquid under PA, and stripping steam, installed condenser cooling water and ejector motive steam under Utilities. The footer basis determines mole or mass percent. Missing readings show as unavailable.
- Structure keeps the schematic, parts list and selection. The selected equipment shows its Process Designer dimensions and ratings by assembly slot, including pump shaft duty and motor rating when available. The Open unit shortcut is removed. Older exports and unsized members show an unavailable notice.
- A fresh IChemE column test world places the Process Simulator in front of the plant, facing spawn. Its stored case and steady-state results come from the same sizing run as the plant. The rig's cold-start heater capacity is sized separately.

## Stream state and visual separation

Each stream has a framed section with an aligned temperature and absolute-pressure header. A marker uses its schematic nozzle color where mapped. The phase summary lists Vapor, Organic phase and Aqueous phase as present. The mass or mole selector applies to phase shares and component rows.

Port readings describe the most recent accepted directional transport and the corresponding end-of-interval conditions. An absent or reversed end observation leaves its intensives unavailable. The Column cycle fallback keeps booked amounts and available references, marked Ref. The pumparound draw uses the solved tray sample. Condenser water inlet and outlet each read their own transfers. Parallel branches pool component and phase flows and report each intensive where the contributing readings agree. The shared Assembly and DCS snapshot carries these fields as wire version `icheme-15`.

## Petroleum cut names

The column screen used only the translated base name. All twelve Tia Juana cuts share the base label Crude oil, while their component descriptors carry distinct normal boiling ranges. Compositions now uses the same formatter as the Process Simulator. Both detail modes show the range without an estimated suffix. The focused regression checks the displayed labels and associated percentages for a lower, bounded and upper cut alongside methane.

## Data and replay

Operation uses existing accepted network and column readings on the scheduled publication path. Opening the GUI replays the last publication. An indirect condenser exchanges heat with the process. Its published utility readings use the accepted inlet and outlet samples. Pumparounds expose solved liquid from the draw tray; the column model has no separately tracked return stream. Replay after reload can populate the draw after the next accepted inspection. No solver or engine checkpoint format changes.

Saved column layouts append optional `DesignerSpecs` keyed by assembly slot. Equipment shape corpus 16 covers the new facts. Assembly and DCS first shared composition data in wire version `icheme-14`.

## Verification

- Focused GUI, codec, runtime, sizing, tutorial and format tests passed. The isolated equipment gate passed with the new shape corpus.
- Software renders covered both themes, all five Operation readouts, all four composition groups and the selected pump and condenser. The smallest Operation preview was 304 × 224 and the smallest Structure preview was 320 × 240.
- The headless `review-column-test-world` pass checked the simulator's placement and stored case, validated the exported sizing, and completed plant startup. No client was launched.

The first headless run exposed a fuel-buffer presentation defect. The burner receiver has an internal metering edge to the firebox, which has no block face. The tank outlet view now omits that internal edge and still requires faces for physical connections.
