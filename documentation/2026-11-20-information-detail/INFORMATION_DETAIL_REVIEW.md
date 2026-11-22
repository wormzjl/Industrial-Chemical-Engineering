# GUI information detail review

`config/icheme-client.toml` contains `information_detail = "NORMAL"` under `[gui]`. Set it to `"DETAILED"` to show scientific evidence and model details. This preference belongs to the client.

| Surface | Normal | Detailed |
|---|---|---|
| Assembly and DCS column | Operating conditions, solver activity, refusals, and actual readings. | Also show property sources, thermal fits, model assumptions, and continued-data advisories in the readout or tooltip. |
| Fluid devices | Status and device warnings. Removing an extrapolation notice also preserves any device clauses after it. | Also show the published outside-data-range detail. |
| Simulator Basis | Package selector, component readings and solver controls. | Also show the equation of state, water model and package revision. |
| Simulator warnings | Keep the data-mismatch notice and the ejector's motive-stream warning. | Also show the differing record identifiers on a wide status display and the steam fit assumption in the ejector warning. |
| Shared component names | Keep each name and its normal boiling range. | Also mark estimated petroleum fractions. |

The column's mixed advisory channel contains property-package evidence and operating observations. The GUI recognizes the audit's operating observations and warnings and keeps them visible. The package and steam property-continuation messages appear only in Detailed. The status tooltip uses the same distinction as the condition table. The underlying readings, notices and their publication schedule remain available to the simulation.

## Verification

All 85 focused tests passed across nine classes after replacing a blank advisory in the existing fixture with an operating warning. They cover the default config, both levels, status hovers and continuation notices, the simulator Basis layout, the ejector warning, component labels, and the Assembly codec. GameTest sources compiled.

The offline column Solver previews show the two levels in both panel themes at 464 × 254 and 320 × 240. The simulator Basis previews show both levels and themes side by side with their normal readings. See [the render guide](../../tools/heat-gui-renders/README.md) for the commands.
