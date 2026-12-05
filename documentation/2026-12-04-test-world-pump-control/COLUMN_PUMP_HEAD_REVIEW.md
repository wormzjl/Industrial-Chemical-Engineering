# Test-world column pump head control

The generated reflux and three pumparound pumps already had mechanical shafts and FE supplies. Startup now lays a data cable to each motor's own casing and waits for the network to recognize the pairs. The motors start in Head mode. The charge and wash drives use their existing discharge-pressure control.

## Head targets

The motor uses the connected centrifugal pump's rated head. The test world's existing sizing log recorded these ratings.

| Pump | Rated head | Rated flow | Rated speed |
| --- | ---: | ---: | ---: |
| Reflux | 34.02 m | 339.3 m³/h | 1,500 rpm |
| Pumparound 1 | 14.10 m | 763.4 m³/h | 1,000 rpm |
| Pumparound 2 | 16.22 m | 1,039.1 m³/h | 900 rpm |
| Pumparound 3 | 13.79 m | 530.1 m³/h | 1,200 rpm |

The column still chooses its circulation and books the same rated shaft load by cycle share. Head control sets motor speed from the existing pump curve at the modeled flow. Reflux uses the preceding cycle's return plus product withdrawal. Each pumparound uses the circulation estimate shared with its cooler. Accepted organic liquid density converts the mass rates to suction volume rates. If an estimate is unavailable, the drive uses rated flow scaled by the column's load. At zero flow the curve reaches rated head at about 91% of rated speed. At rated flow it reaches that head at rated speed, subject to power limits. The column model supplies no independent internal suction and discharge readings. The fluid and column solver code is unchanged.

## Verification

Forty existing GUI, shaft and cable checks passed. A separate regression passed for startup without an island sample, transition to rated flow and speed reduction at half flow. It books a held casing directly and submits no fluid solve. The motor preview was inspected in both themes.

## Fresh test-world check, 2026-12-05

A fresh `IChemE column test` world was generated on `b3fbdf389` through the dev client. Startup reached its feed condition and completed at online tick 5,896. The shaft-list command recorded each drive's speed before feed and after the column loaded the pumps. The later sample showed every drive running with positive shaft power. The world was saved and the client closed.

The saved checkpoint at tick 6,881 showed a running column and a separate driver on the same shaft train and DATA circuit as each casing. All four drives were enabled in `REGULATE_HEAD`. The checkpoint stores the input head and previous RPM at the last speed correction. Inverting the existing pump curve recovers the flow at that correction. Evaluating the pump curve at the saved RPM and that same flow gives the head after correction.

| Pump | Pump / motor ID | Startup RPM | Loaded RPM | Shaft load | Modeled flow at last correction | Head before → after correction | Rated head |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Reflux | 5 / 1736 | 1,364 | 1,479 | 39.4 kW | 306.5 m³/h | 34.248 → 34.023 m | 34.023 m |
| Pumparound 1 | 6 / 1738 | 909 | 957 | 34.8 kW | 520.0 m³/h | 12.584 → 14.097 m | 14.097 m |
| Pumparound 2 | 9 / 1740 | 818 | 865 | 53.6 kW | 741.8 m³/h | 14.342 → 16.225 m | 16.225 m |
| Pumparound 3 | 12 / 1742 | 1,091 | 1,171 | 24.1 kW | 439.7 m³/h | 11.731 → 13.787 m | 13.787 m |

This verifies the generated links and the speed response to the column's modeled circulation. The after-correction head is reconstructed from game state and the pump curve. The model supplies no independent suction or discharge pressure reading for these internal loops.
