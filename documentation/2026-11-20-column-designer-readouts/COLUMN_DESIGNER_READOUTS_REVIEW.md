# Column designer readouts review

## Player-facing behavior

- Operation's Basic info adds the booked air condenser heat duty alongside electric fan power. A column equipped with a steam ejector also shows its suction, discharge and motive pressures and motive flow.
- Compositions shows feed under Input, named products under Output, solved draw-tray liquid under PA, and stripping steam, installed condenser cooling water and ejector motive steam under Utilities. The footer basis determines mole or mass percent. Missing readings show as unavailable.
- Structure keeps the schematic, parts list and selection. The selected equipment shows its Process Designer dimensions and ratings by assembly slot, including pump shaft duty and motor rating when available. The Open unit shortcut is removed. Older exports and unsized members show an unavailable notice.
- A fresh IChemE column test world places the Process Simulator in front of the plant, facing spawn. Its stored case and steady-state results come from the same sizing run as the plant. The rig's cold-start heater capacity is sized separately.

## Petroleum cut names

The column screen used only the translated base name. All twelve Tia Juana cuts share the base label Crude oil, while their component descriptors carry distinct normal boiling ranges. Compositions now uses the same formatter as the Process Simulator. Both detail modes show the range and Detailed marks estimated cuts. The focused regression checks the displayed labels and associated percentages for a lower, bounded and upper cut alongside methane.

## Data and replay

Operation uses existing accepted network and column readings on the scheduled publication path. Opening the GUI replays the last publication. An indirect condenser carries the same bulk composition at both water ends. Pumparounds expose solved liquid from the draw tray; the column model has no separately tracked return stream. Replay after reload can populate the draw after the next accepted inspection. No solver or engine checkpoint format changes.

Saved column layouts append optional `DesignerSpecs` keyed by assembly slot. Equipment shape corpus 16 covers the new facts. Assembly and DCS share wire version `icheme-14`.

## Verification

- Focused GUI, codec, runtime, sizing, tutorial and format tests passed. The isolated equipment gate passed with the new shape corpus.
- Software renders covered both themes, all five Operation readouts, all four composition groups and the selected pump and condenser. The smallest Operation preview was 304 × 224 and the smallest Structure preview was 320 × 240.
- The headless `review-column-test-world` pass checked the simulator's placement and stored case, validated the exported sizing, and completed plant startup. No client was launched.

The first headless run exposed a fuel-buffer presentation defect. The burner receiver has an internal metering edge to the firebox, which has no block face. The tank outlet view now omits that internal edge and still requires faces for physical connections.
