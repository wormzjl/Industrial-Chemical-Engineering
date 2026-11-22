# Exchanger Overview and thermal trim

## Proposed names

- Equipment title — **Shell-and-tube exchanger**.
- Constructor group — **Bypass piping**. The mutually exclusive choices are **None**, **Tube side** and **Shell side**. Default to None for new designs.
- Operator group — **Thermal trim**, with the installed side identified in the setpoint label and on the schematic. **Outlet T** and **Duty** are the automatic targets. Use the shared panel-mounted **Manual / Auto** selector for bypass control. Separate the selector, mode buttons and setpoint with 4 px and 2 px gaps respectively. The exchanger remains a passive heat-transfer device in either position.
- Hardware readings — **Bypass flow** and **Bypass share**. Show valve position separately if the published data provides it.

## Flow path

On the fitted side, a tee divides feed between the exchanger passage and a parallel line with a flow-controlled valve. A second tee mixes the two streams. The product enthalpy is the mass-weighted sum of the two outlet enthalpies. For a water example, 10 kg/s enters at 20 °C, 5 kg/s exits the passage at 60 °C and 5 kg/s goes around it at roughly 20 °C. The mixed outlet is about 40 °C and the passage transfers about 0.84 MW at a heat capacity of 4.18 kJ/(kg·K). With both branches open, the flow split is governed by their hydraulic resistance. Fully opening the valve may still leave flow through the exchanger.

Today the heat controller requests an external assembly after the player chooses a runtime mode. Until that assembly has a regulating valve, the exchanger uses its internal bypass. This proposal assigns the metered branch when the equipment is built and uses that branch for all trim on newly built exchangers. The existing real valve controller already targets the mixed outlet. Reuse it and the existing through-passage heat balances, with the internal bypass closed for new designs.

## Operator Overview

| Pane | Layout |
| --- | --- |
| Left | **Thermal trim** first when a branch is fitted. The rotary selector chooses manual bypass flow-share setpoint or automatic control. In Auto, show the chosen outlet temperature or duty setpoint once. The next group shows outlet T, inlet T, actual duty and pressure drop for the inspected side. Include accepted bypass flow and share under **Bypass**. Show **Fouling** and **Corrosion** separately. |
| Middle | Center a narrow exchanger figure vertically. Show both circuits and all four plant tie-ins, with accepted directions and the installed branch, valve, and meter. Highlight the stream selected on the right. Nozzle and tee hovers can expose the measurements at those distinct points. The shell and tube paths retain their distinct identities regardless of which is hotter. |
| Right | Use the shared CompositionCard and CompositionTable. Leave three pixels between the stream header divider and the first phase button, including in the compact layout. List the four plant-facing streams with their flow, temperature and pressure, selectable phases, boiling-point order and component rates. Keep the existing whole-sample JSON copy, including total and component molar flow. A nozzle press or the card navigation selects its sample locally. |

Overview and Datasheet are the primary tabs. The Datasheet retains the exchanger type, geometry and design ratings, and records the installed branch. A narrow window uses Readings and Diagram tabs on the left with Composition still visible. Both use the normal client unit selectors and information-detail setting. The scope of status is the viewed exchanger, its trim package and relevant connected pipes. A manual or automatic setpoint changes a queued engine command. Drafts and the shared amber pending pilot respond immediately.

On the fitted side, **Outlet T** and the outlet card refer to the mixed product. The figure may show a separately labeled exchanger outlet at the physical nozzle upstream of mixing. The inlet card refers to the feed at the splitter. The unfitted side uses its existing nozzle samples. Pressure drop on the fitted side uses the plant tie-ins, with any body-only measurement separately named. Use accepted samples and actual flow signs from the same publication. A missing sample has no invented temperature or composition. The measured bypass share is branch mass flow divided by forward total side flow where that share is defined. A dry or reversed branch remains visible with the applicable state. Existing accepted samples supply temperatures, pressures, compositions and phases. The GUI never asks for a new flash.

The preview numbers illustrate a 6.0 kg/s tube feed, an 18% tube bypass, and roughly 630 kW transferred from shell to tube. They are illustrative readouts rather than solver results.

## Construction footprint

Install either branch by reusing the four existing exchanger nozzle positions as anchors. The chosen side gains two tee connections, supported metallic straight runs and elbows, a physical control valve with a selected local flowmeter, and exposed feed and product tie-ins. The other side keeps its direct connections. Tag the installed valve and meter to the selected side and orient the valve toward the mixing tee. The two branches illustrated in the previews are separate build choices.

- **Tube side.** The bottom inlet and top outlet are at the same axial station on the front channel. Turn the lower pipe laterally as soon as it is clear of the nozzle. Route it up the tube flank, jog axially behind the front head for a straight valve span, and turn back to join the upper outlet tee. Keep the front channel cover and its axial pull space accessible.
- **Shell side.** The top inlet feeds the bypass on the opposite flank. Run forward along the shell at valve height and return to the lower outlet tee. With a Standard exchanger, size the axial run from the actual nozzle separation. With the Crossflow shell the nozzles share an axial row, so use an outboard jog to provide a straight valve run and meter access. A minimum-size Standard exchanger may also need that jog.
- At minimum support, the lower nozzle pipe cell is already at grade. Keep the route at or above grade, clear of the saddles and the service space beyond both heads. Size using the nozzle bore, the pipe grid, and accessible fitting spans appropriate to the chosen side. Compute the preview and placement from the same route and rotate it with the existing equipment heading.
- Check all equipment, pipe, fitting and support positions before placement. A collision refuses the build as a unit and highlights the blocked cells. Budget the real parts with the build. Deconstruction identifies the owned branch pieces without claiming player-added pipes. Store the selected side and owned identities as construction facts. Rebind the real actuator after load without respawning missing parts or forcing an engine update.

## Compatibility and checks for implementation

1. Existing builds preserve their nozzle positions, saved control settings and legacy behavior. An absent field identifies a legacy build. New **None** has a separate meaning and exposes no bypass trim controls. Keep the existing ratio and column feed stations independent of the chosen bypass. The physical-only policy covers lost or unbound hardware, startup and flow reversal. Surface an unavailable or limited control state and leave flow to the actual network.
2. Extend the supplied real-valve and heat-ledger checks to cover both single-side choices, mixed outlet temperature, valve saturation, branch obstruction, reverse flow, replay and unload/reload. Validate structure placement for Standard and Crossflow at minimum and maximum sizes, all headings and minimum support, including collisions and deconstruction. Exercise the legacy corpus. Any changed saved layout needs the appropriate golden and compatibility coverage.
3. Reuse the built Overview and composition components. Render both themes at standard, minimum and tall sizes, including scroll ends, fitted and unfitted sides, unavailable and zero-flow samples, and reader and editor states. Qualify model joints and valve access at both equipment detail levels with the drawing tools. The current sheets are layout concepts. They establish the panel and routing intent. Collision and model validation belongs to implementation.

## Existing implementation references

- [Exchanger geometry and nozzle positions](../../src/main/java/com/wormzjl/icheme/science/equipment/ExchangerDesign.java)
- [Heat unit controls and checked lines](../reference/code-guide/heat-units.md)
- [Published nozzle, tee and valve measurements](../../src/main/java/com/wormzjl/icheme/runtime/fluid/HeatPresentation.java)
- [Coupling and real bypass regression](../../src/test/java/com/wormzjl/icheme/runtime/fluid/ExchangerCouplingTest.java)
