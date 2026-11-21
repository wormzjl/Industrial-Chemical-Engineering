# Cooling equipment Overview

Status — In progress since 2026-11-20. The air cooler and both cooling towers share the equipment Overview on the batch branch.

Fan controls lead the air cooler and induced-draft tower. Key data shows accepted inlet and outlet temperatures and inlet pressure. The natural-draft tower starts with Key data. Both towers show fill outlet and basin temperatures separately. Compact layouts open on Readings. Cooling duty and hydraulic or water-loss readings sit together, with accepted fan readings, fouling and corrosion in their own groups where applicable.

The air cooler offers its rotary run selector, outlet-temperature control and fixed fan speed. Old duty settings continue to operate until changed or switched off. Thermal conductance and the clean-conductance comparison are absent from the air cooler screen. Actual cooling duty remains visible. Fouling shows the resistance as a read-only reading. The induced-draft tower offers manual speed and fill outlet temperature control. The natural-draft tower has no fan settings.

The middle pane selects the process inlets and outlets, and the basin on the towers. The right pane uses the established component and phase cards and JSON export. Apply queues the existing controls. All schematic, reading and card data come from the last published view and installed equipment metadata. There are no saved-format or wire changes.

History

- 2026-11-21. Ported all three coolers to Overview with temperature-first groups and removed the duplicate pages and air-cooler Duty mode (`733c35e1c`). The ten selected test classes passed. Checked 12 software preview sheets in both themes with the shared builders (`90cc9a077`). At minimum width, the shared composition table can wrap Component within the heading.
- 2026-11-21. Moved controls above Key data, restored inlet pressure from the published physical inlet, and removed the air cooler's Clean button (`f30c81012`). All 41 checks in seven focused classes passed. Regenerated 12 software previews in both themes.
