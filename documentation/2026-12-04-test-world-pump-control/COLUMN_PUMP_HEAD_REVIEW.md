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

Forty existing GUI, shaft and cable checks passed. A separate regression passed for startup without an island sample, transition to rated flow and speed reduction at half flow. It books a held casing directly and submits no fluid solve. The motor preview was inspected in both themes. Fresh test-world startup and in-game operation remain unverified.
