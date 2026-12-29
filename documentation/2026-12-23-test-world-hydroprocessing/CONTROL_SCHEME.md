# Control scheme of the reaction test world

Date 2026-12-24. The owner: "hardcoded startup sequence should not exist at all"; "implement appropriate automation control"; a unit runs within 5 minutes of play.
Read as: each unit has the loops, permissives and trips a real one has. They are on from the build, bring it up and protect it. Nothing else does.

Sources: four readers and a critic on `21b58edf3` (the rigs, the column world, the mod's controllers, real practice). Labels: *computed* from the stored sheets; *measured* in this batch's runs; *choice* is mine and open to veto.

## Rules for every control

1. **One box per device.** Two boxes on one pump or valve refuse each other (`OUTPUT CONFLICT`). All conditions of a pump are `And` blocks in its one program. A program may write both `DRIVE_RUN` and `DRIVE_FLOW` of one drive.
2. **Self-resetting.** No latch that waits for a hand. A permissive lets go when its cause has gone and stood for its time.
3. **Safe on no reading.** `DRIVE_RUN` and the fuel valve fail to 0, not to their last value.
4. **No live reading at the build.** A flow limit compares the magnitude, `Max(x, −x)`, so the meter's direction does not matter.
5. **The device's own page holds its running set** (flow, temperature, level), also where a program takes it over later. A valve in a cascade stands wide until its temperature reads.
6. **No controller writes a fired heater's set** (owner, 2026-12-02). Each heater has one set: H-301 335 °C, H-401 306, H-501 310, H-502 405 (460 before hydrogen sulfide ionised in the wash water, 2026-12-26), H-503 350.
7. **A program that starts or stops something carries an alarm** with a text that says what it did. One that only sets a flow (a cascade, a ratio, a make-up) has none: the station's board says when a drum or a bed is off.
8. Everything is cabled. Supplies stand open from the build.

## Permissives and trips

| Pump or valve | Runs while | Set |
|---|---|---|
| P-301, P-401, P-501 (charge) | hydrogen to the first reactor stands ("hydrogen 2") | on 60 s over the high mark; off 60 s under 5/6 of it (0.75 of the sheet's flow), or 20 s under the low one. With one mark for on and off U-300 cycled after an outage: hot recycle gas weighs less, 0.44 to 0.46 kg/s at the same volume (*measured*). |
| | and no drum after it is nearly full: D-302 for P-301, D-403 for P-401, D-502 for P-501 | off over 85 %, on again under 65 % (*choice*) |
| | and no bed is near its limit: R-301 for P-301, R-401 for P-401, R-501 for P-501 | off over 490 °C, on after 120 s (*choice*; the catalyst sinters over 500 °C) |
| P-502 (clean oil to R-502) | "hydrogen 5" stands, D-504 is not nearly full, R-502 is under 490 °C; its flow holds D-502's level | as above |
| P-402 (distillate) | D-406 holds oil (the form of the tower's P-103) | on over 6 %, off under 3 %, its flow holds 5 % (*choice*; at 12 % the distillate came at 7,801 ticks, *measured*) |
| Fuel valve XV-502 of H-502 | clean oil flows ("clean oil 2") | on over 13.05 kg/s, off under 10.45. No latch. Without oil the gas alone goes through that coil. |

Hydrogen marks, high and low, kg/s (*computed*): U-300 0.453 and 0.252; U-400 0.805 and 0.447; U-500 "hydrogen 2" 0.664 and 0.443, "hydrogen 5" 3.006 and 1.670. U-500's are of pure hydrogen, since the gas of a start is lighter than the running gas; R-501's are 0.6 and 0.4 of the sheet's flow (*choice*), since D-501's gas is still hot from its filling: a drum has no wall that takes up heat.
A reactor's thermowells read nothing while nothing flows: a `Select` passes "cool" until the hydrogen permit is on. From the first oil until the bed's first table they read what passes through it (fault 99); before that fix each oil pump stopped once at its first oil, 300 ticks on U-300 and 600 on U-400 (*measured*).

H-301, H-401, H-501 and H-503 need no fuel trip: their fire follows the coil's flow and goes out on a still one.

## Loops

| Loop | Change |
|---|---|
| Make-up hydrogen (3) | on from the build; the most it gives is what the scripts filled with: 0.6 and 4 kg/s; U-500's gives 4.5 (52 m/s in its line) and stands wide until D-501 reads. U-500's counts K-502's lack of flow as it counts K-501's; more than K-502's set is no surplus, because its meter also reads what leaves the same line for the treating loop. |
| Levels of the let-down valves | on; D-301, D-302 25 %; D-401, D-403, D-405 25 %; D-402 2.5 % (at 10 % its 1.66 l/s of oil took 9,500 ticks to fill it, *measured*), D-404 10 %; D-501 to D-504 10 %, half a minute to a minute and a half of oil each. D-501 stood at 5 % until 2026-12-26, to pass the first oil's nitrogen on sooner; there a sixth of the wash water left with its oil and took ammonia to R-502 (*measured*). The loop shuts under its set, so it is also the seal against gas. |
| Column feed on D-302, D-504 | on; the column started at the build; its set feed is the design's and the loop only lowers it |
| E-401's bypass (cascade) | on; the valve's own set 24.6 kg/s; the outer loop gives at least 10 kg/s. Shut to 0.77 it once sent the feed in 60 °C too hot (*measured*, fault 45). |
| E-501, E-503, E-505's legs (cascades) | on; the valves' own sets 6, 16 and 18 kg/s, wide. E-503's outer loop gives at least 8 kg/s: R-502 heats its own oil there, and without the floor its bed stood at 340 °C for 3,000 ticks (*measured*). A leg that never shuts collects no water. |
| Stripping steam to D-405 | in ratio to the oil into it, 0.0369 kg/kg, at most 1.081 kg/s |
| Wash water 1 and 2 of U-500 | in ratio to the oil of P-501 and P-502, their sheet's flow at most; the valves start shut. On from the build it filled the cold lines before the hydrogen came (*measured*, fault 96). |
| Purge and flash gas pressures, coolers, wash water of U-300 and U-400, compressors on their flows | on from the build, as they are |

## Alarms at each unit's station

OIL OFF: NO HYDROGEN; OIL OFF: DRUM HIGH; OIL OFF: BED HOT; FUEL OFF: NO OIL; a bed over 420 °C; a drum over 75 %. The low flow and low level ones only after the permit has been on once in the run, or the board is red through every start. The vacuum unit of the column world gets a station too.

That gate is for the alarms these programs raise. The equipment's own low alarms stand while a plant comes up, as on a real board (*measured* in the column world): the crude column's LOW_FEED for 4 minutes of play while the desalter fills, the boilers' BOIL_DRY and LEVEL_LOW for 30 s. The engine does not gate them; a boiler's level alarm is the owner's decision of 2026-12-10.

## Left out, and why

- **Quench on the bed's temperature.** Real units have it. Here the quench comes from the same gas: 0.09 kg/s more on U-400 cools a bed by some 4 K and then trips the oil on its hydrogen mark (*computed*). It needs a larger recycle, not a loop.
- **Spillback and suction pressure trips of the compressors.** A piston compressor does not surge, and it now lifts only what its motor can turn (fault 64).
- **Relief to a flare, emergency depressuring.** Their own package (owner, 2026-11-24).
- **Loops on a running column's sets.** Low priority (owner, 2026-12-03).
- **Things only a start needs:** oil in shares, hand rates, waits for a clean or cooled drum, late arming. They go.

## What the start takes, computed

Process seconds from the build to the last product; 1,200 s are 6,000 ticks. Hydrogen in, 110 to 300; the permissive, 60; the drums, 220 (U-300), 402 (U-400), 291 (U-500); each reactor's first table, 40; a column's start, 40 to 60. In all about 720, 920 and 890.

**Measured** on U-300 and U-400 alone, one run each on `c7c32b81e`, ticks from the build with the engine's binding (300 and 600 ticks):

| | U-300 | U-400 |
|---|---:|---:|
| Oil at full rate | 1,208 | 1,501 |
| Last product | 4,557 | 5,801 |
| Every level at its set | 2,601 | 7,601 |
| Hydrogen shut for 600 ticks | the oil never stops | the oil stops and comes back by itself; at rest again 6,000 ticks after |
| Feed shut for 600 ticks | no hydrogen trip; at rest again 7,800 ticks after | at rest again 5,400 ticks after |

U-400's levels come last because its cold oil passes two drums in series: D-402's boot fills first, until about tick 6,150, and D-404 gets oil only then. No loop is set wrong, and no product waits for them.
