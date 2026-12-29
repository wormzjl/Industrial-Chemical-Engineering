# T1: amine treating in the reaction test world. Build plan

Read on `ef3a07299`, 2026-12-26. *Read*: in the code or a document. *Measured*: a calculation run for this plan (the column model, outside
Gradle) or a run named with it. *Computed*: by hand from read numbers. *Candidate*: to be checked before it is built on.
Brought up to date 2026-12-26 on the absorber as built (`ABSORBER_EQUIPMENT_PLAN.md` sections 12 and 13) and on the cases recorded after W1.

The owner's request (2026-12-25): an amine absorber ahead of the purifier in each of the three hydroprocessing units, and the purifier stays;
one regeneration unit for the three; a sour water stripper on their sour water. A Claus unit is left out.

## 0. What decides the package

1. **The loops hardly notice the absorber.** It sits between two points that both hold a pressure today (cold separator and purifier) and costs
   0.1 bar over its trays. The room for it is small in two units, though: 0.3 bar between the make-up's pressure and the least the purifier takes
   (section 2). The purifiers' set pressures go down by 0.5 bar.
2. **The regenerator comes up on lean solvent.** The loop is filled from a source of fresh 45 wt% MDEA, so the absorbers treat from the first
   solvent on. The regenerator then has the time the solvent takes to go round to reach its state.
3. **8 MW of reboiler duty is the design**: 300 kJ per kg of solvent for the come-up. 5.5 MW would do for the loading of 0.005. The spare gives a leaner
   solvent (0.0033) and needs no control of the duty.
4. **The solvent's water nearly balances by itself**, so its sign must be chosen: with the condenser at 60 °C the loop always loses water, and one
   make-up line is enough.
5. **The unit stands south of U-300 and U-400, west of U-500's second row**, where the ground is free. Six long lines join it to the three units:
   the first lines between units in this world.
6. **Most of it needs nothing from A2**: the regeneration unit runs alone, fed by a source of rich solvent.

## 1. Today's world

`ReactionTestWorld.UNITS` holds U-300, U-400 and U-500 in a row, 8 blocks apart, north edges in line south of the spawn, each with its Control
station (DCS) and its process simulator. Nothing passes between the units. Every feed and utility comes from a source at the box's edge and every
product goes to a void there (*read*: `HydroUnitRig.edge`, `supply`, `sink`).

**The loop gas ahead of each purifier**, at the fresh design point (`ABSORBER_EQUIPMENT_PLAN.md` section 9) and after W1, which sends
part of the hydrogen sulfide away with the sour water (`SOUR_WATER_IONISATION_REVIEW.md`; the second numbers are the stored cases' since the retune).

| Unit | From, to | Pressure | Flow | H2S before, after W1 | Ammonia before, after W1 |
|---|---|---|---|---|---|
| U-300 | D-301, X-301 | 47.0 bar, 45 °C | 265 mol/s, 0.60 kg/s | 1.53, 1.497 mol/s | 0.0097, 0.0007 mol/s |
| U-400 | D-402, X-401 | 145.0 bar, 45 °C | 986 mol/s, 2.81 kg/s | 20.2, 15.97 | 0.83, 0.065 |
| U-500 | D-501 and the cracking loop's bleed, X-501 | 131.0 bar, 45 °C | 1,021 mol/s, 2.39 kg/s | 8.5, 7.52 | 0.21, 0.020 |

**Sour water today** (`HydroUnit.SIZED` and its sisters, fresh): section 7.

**Utilities at hand** (*read*). The reaction world has no boiler, tower or flare. Steam (5 bar), cooling water (25 °C, 4 bar), fuel gas (3 bar)
and wash water are sources without a limit; power is FE. What a line and a nozzle pass is the only limit. Off gases end in voids at 3 bar that stand
for the fuel gas main, waters in voids at 1 to 2 bar that stand for tanks.

**Colours** (`testworld/Service`): a line's name must have a service. Hydrogen and the gas loop flame red (3000), water reseda green (6011), used
water moss green (6005), steam white, fuel gas and off gases yellow (1023), oil ivory (1015). Solvent has none: new `SOLVENT("5010")`,
gentian blue, for lean and rich; the palette's one free signal colour that no neighbour carries. The acid gas is yellow, as every gas that leaves a unit.

**Ground** (*read*, boxes from their bases): U-300 159 by 74 blocks, U-400 173 by 78, U-500 163 by 160. All three start at one north line, so the
ground south of U-300 and U-400 beside U-500's second row is free: 340 blocks wide, about 78 deep.

## 2. The absorbers in their loops

| | T-302 (U-300) | T-401 (U-400) | T-502 (U-500) |
|---|---|---|---|
| Gas at the sheet's fresh point, after W1 | 265.0 mol/s, 0.603 kg/s | 985.8, 2.808 | 1,021.0, 2.390 |
| Trays, diameter | 15, 1.0 m | 15, 1.5 m | 15, 1.0 m |
| **Solvent set** (`solventFlow`, *computed* at one rich loading) | **1.32 kg/s** | **14.1** | **6.64** |
| The same before W1 | 1.35 | 17.8 | 7.48 |
| Treated gas on lean 0.0045 at 50 °C (*measured*, before W1) | 2.2 ppm H2S | 0.7 | 0.9 |
| The same at 45 °C | 2.0 | 0.6 | 0.8 |
| Rich solvent | 0.304, 46 °C | 0.305, 56 °C | 0.304, 50 °C |
| Hydrogen dissolved in it, before W1 (after) | 0.02 mol/s | 0.96 (0.77) | 0.33 (0.30) |

- **Place in the loop.** On the line `purifier feed`, after the purge's branch and, in U-500, after the cracking loop's bleed has joined. The purge
  stays at the separator, whose pressure its valve holds. The purifier, the compressor and the make-up keep their places.
- **Pressure.** The absorber takes 15 trays of about 700 Pa, 0.1 bar, and two open valves. *Read*: U-300's make-up holds D-301 at 46.8 bar
  and X-301 takes gas from 46.5; U-500's holds D-501 at 130.8 and X-501 takes gas from 130.5; U-400 has 1 bar. So X-301's and X-501's product
  set goes from 46.0 to 45.5 and from 130.0 to 129.5 bar. The compressors then work 6 % (U-300) and
  4 % (U-500) harder: the rise is small, so half a bar counts (section 6.1).
- **The absorber has no gas set.** It takes what the line gives; the compressor sets the loop's flow, and the feed and off gas valves open by themselves. The
  sheet's design is the loop's own flow. The one set is the solvent's flow, kg/s. It runs from the start, gas or not, so the loop fills before the first gas.
- **What the unit does with a changed load**: gas goes by untreated only from 5 % under the solvent's equilibrium loading. A load 5 % heavier asks a new solve
  after 6 cycles, a lighter one after 60.
- **The column's pressure is the design's.** Where the gas line stands under it the column takes nothing, and a notice names both pressures. With 0.3 bar
  of room in U-300 and U-500 the design stands at the separator's pressure less the line's, and it is the first thing T1.5 checks.
- **Knock-out drum: none** (Q1). What the separators carry over is nothing at the design: their gas runs at 11, 12 and 12 % of the speed at which drops
  leave with it (*computed* from `Separation.gasLimit`, lying drums of 2.0, 3.0 and 3.0 m half full). The lines lose no heat, so nothing condenses on the way.
  Oil reaches the absorber only when a separator overfills, and the board sounds at 75 % of its height. The solvent then foams, the notice names the
  oil, and the rich flash drum skims it: that path is what D10 is for. The equipment plan's remark that half the gas's 0.25 % of water arrives as
  drops is a difference between two models' dew points, not a mist; no drum would catch it.
- **Lean solvent 5 K over the gas**: 50 °C, so no hydrocarbon condenses in the solvent.
- **Purifier.** Its hydrogen sulfide load falls from 1.5, 20 and 8.5 mol/s to under 0.001. It keeps its size: with the solvent off it takes the whole load, as
  today. So the loss of the solvent stops no oil and needs no trip.
- **Let-down.** The bottoms valve in the absorber's own assembly lets the rich solvent down from 47, 145 and 131 bar to the flash drum at 7 bar. A column's bottoms
  outlet gives only the solvent the column has made, so no gas breaks through and no level loop is needed (*read*: the bottoms account). Valves already take such
  steps: V-401 147.5 to 6 bar, V-501 131 to 2.2 bar. The rich lines stand at the loop's pressure up to that valve only.

**Lean pumps**, in the regeneration unit. A plunger pump's speed is its flow, and its pressure is what stands behind it. So each drive holds a flow, a fifth over
its absorber's solvent, and a spillback to D-602 carries the rest through a valve that holds the discharge pressure. The absorber's solvent valve is the one knob
a player turns, up to 120 %:

| Pump | Flow | From, to | Head | Shaft (*computed*) | Machine (`PumpSizing.type`: under 100 m³/h and over 2 MPa is a plunger pump) |
|---|---|---|---|---|---|
| P-602 to U-300 | 4.8 m³/h | 1.5 to 52 bar | 510 m | 8 kW | PP-10 |
| P-603 to U-400 | 63.5 m³/h | 1.5 to 150 bar | 1,500 m | 290 kW | PP-100 |
| P-604 to U-500 | 26.7 m³/h | 1.5 to 136 bar | 1,360 m | 110 kW | PP-100 (PP-30 has 12 % spare, under the 20 % rule) |

The mod's machines take these steps: a plunger pump relieves at 250 bar of rise, a centrifugal casing goes to 3,000 m in 300 m stages and exists from 0.05 m
of discharge up (21 m³/h), which is too large for P-602.

## 3. The regeneration unit, U-600

```
 rich from T-302, T-401, T-502
        |                 flash gas (7 bar) -> void, fuel gas main
        v                      |
   +---------+   skimmed oil   |
   |  D-601  |-----------------+--> void, oil tank
   +---------+
        | rich, 55 °C            E-601               acid gas, 1.8 bar -> void
        +----------------> tubes ======> LV-601 --> +-------+ --> condenser (60 °C) --> receiver --+
                           shell                    | T-601 | <---- all condensate, reflux pump ---+
   solution, water              |                   | 16    |
        |                 +-----+                   | trays |
        v                 v                         +-------+
   +---------+  50 °C   E-602 (water)                   |  ^ vapour
   |  D-602  |<-----------+                             v  |
   +---------+                                        kettle, steam 5 bar
     |  |  |                                              |  lean, 122 °C
   P-602, P-603, P-604  -> lean to the absorbers       P-601 --> E-601's shell
```

| Item | Design | Basis |
|---|---|---|
| Solvent | 45 wt% MDEA, 22.1 kg/s; designed on 26.6 | Section 2. The spare is 20 % on the flow after W1, and 26.6 is what was needed before it |
| D-601, rich flash drum | Lying, 3.0 by 8 m with a boot, 7 bar | 2 minutes of solvent; 7 bar gets the solvent through E-601 and up to tray 3 without a pump: 1.8 bar in the column, 1.2 for the height, 1 for lines and exchanger, the rest for LV-601 |
| E-601, lean and rich | Rich in the tubes 55 to 105 °C, lean in the shell 122 to about 70 °C; 5 MW, 16 K | Size all; about 400 m² at 800 W/(m² K) (*computed*). LV-601 stands after it, so the rich solvent stays liquid in the tubes |
| T-601, regenerator | Amine service, 16 trays, feed on tray 3, 1.8 bar at the top, total reflux | *Measured*, below. Trays flood at 0.70 with 1.8 m; Size all gives about 3.0 m for the sump's hold-up (C6b) |
| Reboiler | Kettle, 8 MW, steam at 5 bar (152 °C) over 122 °C | 3.8 kg/s of steam, 1.4 m³/s: 0.25 m, 29 m/s |
| Condenser | 60 °C, 6 MW | About 6.5 MW at 50 °C (*measured*); cooling water 25 to 40 °C: about 100 kg/s, 0.25 m |
| E-602, lean cooler | 70 to 50 °C, 2 MW; 3 MW while the loop warms | Water, 30 to 50 kg/s |
| D-602, surge drum | Lying, 2.5 by 7 m, 1.5 bar under a nitrogen blanket | 7 minutes of solvent at half |
| P-601, lean booster | 100 m³/h, 60 m | The kettle stands on a plinth, 5 m up, for the pump's suction: the solvent boils in it, as in D-502 of U-500 |

**The regenerator** (*measured* on the column model: 26.6 kg/s, rich loading 0.30, feed 105 °C, 1.8 bar; off gas 31 to 32 mol/s, 30 of it hydrogen sulfide):

| Duty | kJ/kg | Lean loading, 12 trays | 16 trays | 20 trays |
|---|---|---|---|---|
| 3.5 MW | 132 | 0.0110 | 0.0091 | 0.0083 |
| 5 MW | 188 | 0.0064 | 0.0055 | 0.0051 |
| 6 MW | 226 | 0.0052 | 0.0045 | 0.0042 |
| 8 MW | 301 | 0.0038 | 0.0033 | 0.0031 |

At 3.5 MW and a feed of 100 °C the loading jumps to 0.028: the duty then hardly boils the last trays. 5 MW is the least to design on.
By hand: 1.4 MW for the heat of absorption, 1.6 to warm the feed by 17 K, the rest reflux steam. Industry gives this service 200 to 300 kJ/kg.

- **Lean loading 0.0033** against the 0.005 the absorbers were solved with: they treat better than section 9's numbers.
- **Trays**: equilibrium stages (S4, S19), so a real tower has about 22 for the 16.
- **Filter: left out.** The mod's in-line filter catches solids, and nothing in this loop makes any. It would stand clean for ever.
- **Oil skimming.** A lying drum's oil outlet takes the lighter liquid first and then the solvent (*read*: `PhaseDraw.order`). It must open only on an oil
  layer. A program reads both levels: body level less solvent level (`level_boot` counts the water phase and reads on over the boot's top). Over 0.10 m the oil
  valve opens, under 0.05 m it shuts. The solvent leaves by the boot's drain, on the body's level. *Candidate*: a boot reading over 100 % works in a program; a hold
  refuses such a target, and none is asked for.
- **Acid gas** (30 mol/s, 1.0 kg/s of hydrogen sulfide): into a void, which stands for the Claus unit that is left out (Q2). A plain void books nothing in the pollution
  system, as today for the purifiers' off gas, which carries the same sulfur. A flare would make 1.9 kg/s of sulfur dioxide beside the spawn.
- **Flash gas** (1.3 mol/s of hydrogen, some methane and hydrogen sulfide): the fuel gas main's void.

### 3.1 U-600 as built (T1.1 to T1.4, 2026-12-26)

Where this differs from the table above, this holds.

| Item | As written | Why |
|---|---|---|
| P-601 | **Left out** | The assembly takes the bottoms valve directly behind the kettle. The kettle on 4 m saddles and the column on a skirt of 7 m bring the lean solvent to D-602 by pressure and height (*measured*: at rest the make-up is 0.33 kg/s of 22) |
| E-602 | An air cooler, **A-601**, to 50 °C | No water source beside the condenser's |
| D-602 | 1.1 bar of nitrogen, vent at 1.2 (1.5 above) | The lean solvent's way without a pump |
| D-601 | Nitrogen at 6.7 bar on the gas line; the gas valve holds 7 | The solvent gives up 1 mol/s of hydrogen: alone it would take two hours to fill the drum |
| Rich source, alone | 98 % of the solvent the absorbers ask, 12 bar | A level loop that only fills needs a little less coming back than it sends |
| Steam | 5 bar, a flow valve on the condensate, at most 4.2 kg/s | 8 MW take 3.8 |
| Reboiler on the sheet | 8 MW / 1.2 | A running column's duty goes with its feed: the design, 1.2 times the sheet, takes 8 MW |
| Make-ups | Both tee onto the lean line ahead of D-602; the strength is read behind them | What is read is what the pumps will send. The amine bound to sulfide is not counted: 0.15 wt% low at the lean loading |
| Solution make-up | No most in the loop; a 0.15 m line limits it (0.2 before) | A valve's own level loop has none |
| Lean pumps | Set flow and spillback (section 2); the three spillbacks tee onto the lean line ahead of D-602. One liquid outlet of D-602, the largest pump's line; the other two tee onto it. Alone, each lean line ends in a void 5 bar under its pump, behind a flow valve | The absorbers' valves take that place in T1.6 |
| Skimming | Opens only while the body stands over 0.3 m | An empty drum reads 0 on both levels |
| Place | Box 167 by 76 blocks; a second row, `Unit.behind`, 8 blocks south of U-500, its east edge in line with the row's (section 6 named the free ground south of U-300 and U-400) | One rule for any unit that serves the row; the row does not move. The joining lines (T1.7) get longer: to be weighed there |

**Sizes**: Size all's, but for D-601 (its size, with a boot for the oil that may come) and the receiver, which lies. The alarm on the treated gas comes with T1.6.

| Item | By hand | Size all |
|---|---|---|
| T-601 | 3.0 m | 2.5 m |
| D-601 | 3.0 by 8 m, boot | 2.0 by 5 m; at the hand size its level alone would have taken 5,400 ticks |
| D-602 | 2.5 by 7 m | 2.0 by 5 m |
| E-601 | 1.0 m, 7 m tubes | 0.75 m, 8 m |
| A-601 | 3.0 by 6 m, four in series | 4.5 by 9 m, one |
| Condenser; reboiler | 0.75 m, 5 m; 1.0 m, 5 m | 0.75 m, 3 m; 0.75 m, 5 m |
| P-602, P-603, P-604 | Models 2, 4, 4 | 2, 4, 3 |
| Reflux pump | 12 m³/h, 25 m | 7.1 m³/h, 24 m |

**Run** (*measured*). Alone (batch `treating`): every mark by 1,986 ticks, three reports in a row at its sets at 6,600; mass, amine and sulfide close to
rounding, in every report, with what the junctions relax counted (D46). At rest: lean loading
0.0033, strength 45.0 wt%, 121.4 °C at the kettle, column feed 111 °C, acid gas 0.89 kg/s.

**The lean pumps** (*measured*). The lean flows stand on their sets. U-400's solvent 15 % up: 16.215 kg/s, the other two unmoved, P-603's spillback 2.9 to 0.8 kg/s. At a half: 7.05 kg/s, 10.0 back.
P-603 turns at 179 of 300 rpm throughout and its rise stays at 148.7 to 148.8 bar, of a relief at 250. P-604 turns at 280 of 300. *Heat*: P-603 takes 281 kW and its spillback brings about 48 kW back (*computed*);
D-602 stands 0.8 K over the cooler's 50.0 °C. The solvent leaves for the absorbers at 51.1 to 51.7 °C, 6 to 7 K over the 45 °C gas. After a cut D-602 stays up to 7 % high
until the make-up is needed again: its valve can only fill.

**In the whole world** (`review-reaction-world`): the last mark of U-300 at 4,257 ticks, U-400 5,701, U-500 5,785, U-600 1,986, no network held. The pipes and units of U-400 and U-500
lie as before, line for line. U-500's last mark came at 5,585 in the run before with nothing of U-500 changed between the two: it moves by 200 ticks from run to run.

## 4. Controls

Everything is on from the build; nothing in the code gives an order. Rules and forms: `CONTROL_SCHEME.md`.

| Device | Control | Set |
|---|---|---|
| Each absorber's solvent valve | Its own: the solvent's flow (`solventFlow`) | 1.32, 14.1, 6.64 kg/s |
| Each absorber's gas and off gas valves | Their own; no set | |
| P-602 to P-604 | Drive holds 1.2 times the absorber's solvent. Permissive: D-602's level, on over 6 %, off under 3 % (`HydroControls.lowLevel` without its flow hold). Alarm LEAN PUMP OFF: LOW LEVEL | 1.55, 16.5, 7.8 l/s |
| Their spillback valves | Hold the pressure ahead of them, the pumps' discharge | 52, 150, 136 bar |
| LV-601 and T-601's feed | D-601's level sets the column's feed (`HydroUnitRig.feedLevel`, as D-302 does T-301's) | 40 % |
| D-601's gas valve | Holds the drum's pressure | 7 bar |
| D-601's oil valve | The skimming program above | 0.10, 0.05 m |
| Reboiler | Constant duty, taken by the column from the kettle (`HeatUnit.Mode.COLUMN`) | 8 MW |
| Condenser, off gas valve | The column's own sets | 60 °C, 1.8 bar |
| E-602's water | Holds the lean solvent's temperature | 50 °C |
| P-601 | Passes what the kettle gives; form of the vacuum unit's bottoms pump | |
| D-602: solution make-up | Level hold on the valve of the 45 wt% source | 40 %, at most 90 kg/s |
| D-602: water make-up | A composition sensor's MDEA share, held by the water valve: more water, less share | 45 wt%, at most 1 kg/s |

- **Interlocks: one kind**, the pumps' low level. Solvent without gas and gas without solvent both pass through an absorber, with a notice (`ABSORBER_EQUIPMENT_PLAN.md` section 4).
- **No loop writes the running column's sets** but its feed: the owner's low priority of 2026-12-03, and a constant duty needs none.
- **Alarms** on U-600's board: drums over 75 %; lean pump off; treated gas over 50 ppm (a composition sensor on each treated gas line, armed once it has been under);
  the columns' own notices (flooding, foaming, untreated gas).
- **Coming up** (*computed*; 6,000 ticks are 1,200 s of process time and 300 s of play):

| Process time | What happens |
|---|---|
| 0 to 30 s | Solution fills D-602 to 6 %; the pumps start |
| to 300 s | 26 t of solution in all: D-602 to 40 %, the lines, the absorbers, D-601 to its level |
| from 100 s | Solvent runs through the absorbers, before the oil comes (240 to 300 s) |
| from 300 s | T-601 has feed, 40 to 50 °C. The passing column heats it; the exchanger returns the heat. C6a's table at 300 kJ/kg: first solve at once, end state in 165 to 245 s of play. That table is MEA with carbon dioxide, which takes 85 kJ/mol; hydrogen sulfide on MDEA takes 44 and half the gas, so this is on the safe side (*candidate*, the first run's question) |
| about 1,200 s | The first rich solvent has gone round once |

## 5. Water, amine and ammonia

Mol/s, *measured* on the absorbers at a lean temperature of 50 °C and the regenerator's off gas:

| | In | Out | Balance |
|---|---|---|---|
| U-300's absorber | 0.66 with the gas | 0.86 | -0.19 |
| U-400's | 2.48 | 1.26 | +1.22 |
| U-500's | 2.55 | 1.56 | +0.99 |
| Acid gas, condenser at 50 °C | | 2.1 | -2.1 |
| Sum | | | **-0.1**: no sign to rely on |
| Acid gas, condenser at 60 °C | | 4.2 | sum **-2.2 mol/s, 40 g/s** |

- **Pick: 60 °C.** The loop then loses water while the acid gas is over half of its design at full loops (*computed*), the make-up is one valve and there is no bleed. A bleed would lose amine, and
  a column at total reflux has no water outlet to take one from. After W1 (25 mol/s of acid gas) the sum is about -1.5.
- **If water ever gains** (acid gas low, units running): D-602 rises and the solution thins; the drum alarm sounds at 75 %. The player's answer is a hotter condenser.
- **Amine**: the vapour takes traces and degradation runs on the corrosion year (S9), under 0.1 % a week of play. The solution's level loop replaces it.
- **Ammonia**: under 0.1 mol/s after W1. It dissolves in the solvent, boils out in T-601 and leaves with the acid gas, 0.3 % of it. No salt settles: its product with the
  hydrogen sulfide is about 0.5 by 170 kPa at 60 °C, a tenth of what ammonium bisulfide needs at 25 °C (*computed*; no crystal of it is in the catalog, *candidate*). Its share in the reflux grows until the off gas carries it.
- **Chloride**: the three units' feeds state none, so none is in any gas or water here (*read*, section 7.3).

## 6. The lines between the units

- **Ends.** `HydroUnitRig` gets two edge streams per absorber, `LEAN SOLVENT` and `RICH SOLVENT`. A unit built alone (its tests, the review worlds) has a source and a void there;
  in the whole world the ends stay open and the joining step takes them. So every unit still runs by itself, and U-600 runs alone on a rich source.
- **Joining.** A new class `testworld/TreatingLines` with a `PlantBuilder` of its own for the ground between the boxes, run by `ReactionTestWorld.build` after the units. Six lines on
  pipe racks: 0.05, 0.15 and 0.10 m lean, the same rich (0.10, 0.20, 0.15 after the let-down: gas comes out). Lengths about 60 to 250 blocks. The three loops stay apart in the engine: an absorber's
  ports end an island, as a reactor's do.
- **Place of the let-down.** The absorber's own valve, so the long rich lines stand at 7 bar and hold two phases, 1 to 5 % gas by moles. (Q3)
- **Absorber places** (*candidates*; the layout test decides): U-300 at (-75, 20) from its base, U-400 at (60, 20), both on the free ground west of the compressor; U-500 at (-20, -62), east of D-501.
- **Forced chunks, flag, station**: as for a fourth unit. The joining lines' chunks are held by U-600's entry.
- **Base positions**: `ReactionTestWorld.bases` lays a row. U-600 needs a place of its own: a field of `Unit` (south of the row, its east edge against U-500's box). The row's own positions do not move.

### 6.1 The absorbers and the lines (T1.5 to T1.7, 2026-12-26; two units come up late)

Where this differs from sections 2 and 6, this holds. Every number here is *computed* until the runs.

| Item | As written | Why |
|---|---|---|
| Sheets | `LoopAbsorber`: one absorber per unit, 15 trays, tops at 46.4, 144.6 and 130.4 bar; X-301, X-401, X-501 give 45.5, 144 and 129.5 bar. In U-500 the cracking loop's bleed joins ahead of it | |
| U-400 in the plant | T-401's top at 138 bar, not the sheet's 144.6 | X-401 may let the drums fall to 137.5 bar in an outage, and a column takes no gas from a line under its own pressure |
| Motors | K-301 200 kW, K-501 450 kW; the recycle sets for the absorber's pressure | The compressors' work goes up |
| Solvent off | X-301, X-401 and X-501 and their off gas lines keep their sizes: they carry the whole hydrogen sulfide then | |
| Start | The assembly is checked and started with the unit's settings, once (`HydroUnitRig.set`) | An absorber takes its line's gas and asks its solvent from the start |
| Alarm | A composition sensor on the treated gas; TREATED GAS OVER 50 ppm on the station's board once it has been under | |
| Rich lines | 0.075, 0.15 and 0.10 m, one size over the sheets' | Gas comes out behind the let-down |
| Places, from the units' bases | T-302 (-34, 20), T-401 (117, 20), T-502 (-28, -62) | Beside the purifiers |
| Solvent's ends | U-300 and U-400 on the south edge; U-500 on the **east** edge of its treating row; U-600's **all on its north edge** (the lean ones stood on the south edge) | The south edge of U-500's treating row faces its cracking row |
| Lines | In the gap north of U-600: lean on racks 4 blocks up, a lane each; rich 6 blocks up, U-400's through to U-600 and the other two ending on it. Raised together, up to 8 more, where something stands in the way | Lean and rich never meet; a player walks under |
| Lengths | Lean 489, 308 and 145 pipes for U-300, U-400 and U-500; rich 286, 245 and 205 | From the units' places; no cell shared, no other unit's box crossed |
| Alone | A supply of lean solvent as its pump sends it, a void at 7 bar for the rich | |
| Joined | Only `ReactionTestWorld.UNITS` whole: U-600 then has no rich supply and no lean valves, and a flowmeter on each lean line | The absorbers' valves set the solvent |

**Proved (2026-12-26, *measured*).** The three sheets settle with their absorbers: hydrogen sulfide to the purifier 2.2, 0.4 and 0.5 ppm by moles in U-300, U-400 and U-500, rich loading 0.303.
Unit tests, the `treating`, `hydro-purifier` and four `hydro-reactor` game tests, the three rig builds and `review-reaction-build` pass. The treating books close to 1e-14 over vessels, boundaries and the
junction term, with no report left out. U-300 comes up in 4,829 ticks and its oil runs on through 600 ticks without solvent.

**Open: U-400 and U-500 come up late (*measured*, each alone).** Ticks after the settings, limit 6,000; before is the joined world without absorbers.

| Mark | Before | With the absorber |
|---|---|---|
| U-400 fuel oil | 3,201 | 3,202 |
| U-400 distillate, levels | 5,601, 5,701 | not by 6,000 (D-406 at 5.0 % and D-402 at 2.2 % of 2.5 then) |
| U-500 hydrogen to R-501 | 1,501 | 2,103 |
| U-500 oil on R-501, on R-502 | 2,201, 3,301 | 2,901, 5,008 |
| U-500 unconverted oil | 3,703 | 5,503 |
| U-500 naphtha, jet, diesel, column water, off gas | 4,958 to 5,785 | not by 6,000 |

- *Read*: an absorber's off gas leaves as a column's product does, its account over 24 cycles (`ColumnOperation.giveRate`, `BUFFER_CYCLES`): a lag of 1,200 ticks. The recycle compressor gets its gas that much later.
  *Measured*: X-401's feed rises from 0.1 to 2.2 kg/s over some 1,000 ticks; after the solvent's outage T-302's treated gas falls by 0.63 per 600 ticks, a lag of 1,300.
- *Measured*: the treated gas stops for 100 to 200 ticks at the cycle the first solved table applies (T-401 at 3,000, T-502 at 2,500), and T-502's again at 3,700. There R-501 lost its hydrogen and P-501 stopped for 1,000 ticks.
  *Read*: an outlet gives nothing while its line's list lacks one compound of its account (`ColumnOperation.outletPlan`). A new table is not looked at in its own cycle, so the outlet asked for the longer list
  when its next slice was planned, a cycle later, and stood for that cycle. Every cut unit's outlet runs on meanwhile (fault 51 of the hydroprocessing batch); a column's did not, and an absorber is the first
  column whose product flows before its first table.
  *Decided (2026-12-26)*: until a list has grown, every outlet of every column gives what the list carries of its account, at that share of its rate, and the rest waits at its own enthalpy. The first form
  (`4e5775eaf`) did so for an absorber's gas alone and also put all of the unit's compounds on its outlets' lists; the column thread makes it general and drops the lists, which would have put the amine on the
  whole recycle loop's. Test: `AbsorberRunTest.aNewCompoundDoesNotStopTheTreatedGas`. The treated gas's buffer becomes 4 cycles of its make (S37).
- **P-501's 1,000 ticks** are its own permissive (`HydroControls.permissive`) at work. *Measured*: R-501 got 9.5 kg of hydrogen in the cycle to 3,600 where it got 47, and the pump stood by 3,701; its bed was at 209 °C and
  D-502 empty, so of the program's three reasons only the hydrogen's (under 0.443 kg/s for 20 s of process time) is left; the meter itself is not in the log. The reactor's hydrogen was 0 at 3,801 and 3,901,
  0.34 at 4,001 and 0.68 at 4,101, over the 0.664 that lets the oil back; the program wants it to stand for 60 s of process time, 300 ticks; the pump started at 4,401, was at speed at 4,601, and the oil was on R-501 at 4,701. So 400 ticks are
  the missing gas, 300 the timer, 300 the pump and the empty line.
- *Measured*: D-402 stands at 138.1 bar where it stood at 141 to 143: T-401 takes all gas over its own 138 bar.
- First solvent to first gas, and to the first solved table, ticks: T-302 600 and 1,300; T-401 1,400 and 2,100; T-502 1,000 and 1,700. The solvent is the supply's at 50 °C. The joined world has not run.
- The treated gas is under 10 ppm late, for its account keeps the untreated gas: T-302 10,200 ticks after its first solvent; T-401 46 ppm and T-502 10.1 ppm at 6,000.

**On the merged engine (`542b2daac`, 2026-12-26, *measured*).** The outlet rule for every column and the 4-cycle buffer are in. Last mark, ticks after the settings, limit 6,000, and the treated gas then:

| Unit | Alone, before | Alone, now | Joined, now | Hydrogen sulfide in the treated gas |
|---|---|---|---|---|
| U-300 | 4,529 | **3,901**; then fails in its last phase (1) | 4,001 | 1,128 ppm at the mark, under 10 from 5,400; before, from some 11,000 |
| U-400 | distillate not by 6,000 | **distillate 6,001**; then never at its sets (2, 3) | levels 8,301 | 1.6 ppm alone, 0.3 joined |
| U-500 | five products not by 6,000 | **off gas alone not by 6,000**; the other products 5,801 (4) | six products and the levels not by 12,000 (5) | 0.55 ppm |
| U-600 | passes | 1,901, passes | 3,729 | |

1. **T-302 keeps a refusal for good** after the oil's outage (*measured*): one solve, asked at tick 20,700 of the leaner gas after the outage, was refused at 20,900: "a point that sank below its support floor left the Newton system
   singular". None was asked again to the end 24,000 ticks later (corrected: not a failure at every attempt). *Read*: the notice goes only with an accepted solve, and once the gas is back in the bands of the table in force no solve is asked.
   The gas is right again (5,744 ppm in, 1.5 to 3 ppm out). Facts for the column thread: `tmp/merged-engine-faults/README.md`.
2. **U-400's oil overheats and its pump trips** (*measured*): 498 °C in R-401 at 5,401, limit 500; P-401's box stops the oil, alone at 5,700 and joined at 9,500. The feed exchanger's bypass should hold the oil at its set;
   it stood at 10.85 kg/s from 2,901 to 4,401 while the oil out of E-401 went from 302 to 331 °C and the heater, at no duty, let it through. Before the merge it went to 26 kg/s by 4,801 and the bed stayed at 410 °C.
   *Traced* on both engines (`tmp/merged-engine-faults/TRACE.md`): the law, the limits and the set are the same; what differs is the gas. T-401's treated gas now leaves its account 1.6 to 6 times faster from 1,700 to 2,000, so K-401 is at full flow by 2,000
   (2,560 before), the make-up falls to 0.83 kg/s at once and R-401 gets 0.95 kg/s of hydrogen instead of 3.4 to 1.5: its hottest well is at 325 °C at 2,100 against 255. The oil passes its set at 2,800 (2,900 before).
   The first step (+0.85 kg/s) is then answered by a reading that rises. The law waits for it to rest: looks at 40, 80 and 160 s, the last at 159.8 s, 0.2 s short of the wait's end, so the next is at 320 s. It drops the answer as one against the action,
   steps 0.85 again without a gain, and makes its first full move (+4.25) at 5,199. Before the merge the reading happened to fall by 0.9 K at the first look, the law took that for its gain and was at 19.35 kg/s by 3,184.
   **Written, not run in a plant:** the law's look nearest the end of the wait ends it, and a reading that a look after the first finds further from its set and still going away is answered at once by another step, twice the last while there is no gain,
   else the error less the answers still on their way (`SearchLaw`; AUTO keeps waiting). *Modelled* (`tmp/search-law/`): U-400's loop fitted to the traces trips after 635 s with the law before and is within 2 K after 520 s now; of 4,000 such plants 11 % trip, 41 % before.
   Of 24,000 stable plants as many settle as before (90 %), of those with a dead time to 10 scans 80 %, 71 % before; the mean overshoot rises by up to 0.05 of a full step.
   The distillate itself waits for D-406's oil to reach the 6 % at which P-402 starts: 1.7 % at 5,400, 6.6 % at 6,000.
3. **T-401 stays LIMITED** (*measured*): PRODUCT_FULL from 3,801 and FLOODING from 6,900. The full outlet is the treated gas. It gives what K-401 draws, some 19,000 mol a cycle, and the column is offered 20,000 to 30,000; what it cannot take stays in the inlet's account, and
   `ColumnCycle.contact` reads the flood on that account. The surplus is older than the merge: the make-up's program wants D-402 at 144.5 bar, while T-401's open inlet holds it at 138.1, so it adds 0.21 kg/s for good (*computed*, 0.835 against 0.837 logged).
   Forty cycles of buffer hid it (full near tick 17,000), four show it by 2,600.
   **Written, not run:** the 6.4 bar are no loss. The sheet has T-401's top at 144.6 bar under D-402's 145; the plant has it at 138 (T1.6), and no valve ahead of it throttles, so D-402 stands at 138 and the trays' 0.1 bar. The make-up's set is now what the absorber takes its gas at
   (`LoopAbsorber.takesFrom`): 138.1 bar for 144.5 in U-400, 46.5 for 46.8 in U-300, 130.5 for 130.8 in U-500, where the drums stood at 46.47 and 130.50 (*measured*). It takes 0.21, 0.004 and 0.005 kg/s off the make-up at rest, 33, 7 and 0.7 % of what the units use.
4. **U-500's off gas** waits for T-501's table: the fractionator passes its first feed to the bottoms while its solves are refused (5,301 to 5,901, feed moving with R-502's warming). It gave 0.0006 kg/s at 5,901; the mark is 0.0026.
5. **Joined, twelve networks were held twice** (ticks 4,200 and 4,600, *measured*): "no result within the solve limit", 45 s of real time for one job. The holds came with new network numbers, so after a rebuild (*candidate*: a list that grew). P-501 and P-502 stopped; P-501 came back,
   P-502 turns at full speed without flow to the end, D-502 fills to 100 %, and R-502 gets no oil. After it the log has 36 purifier OVERDRAWN and 19 reactor AHEAD errors; U-300 alone logs 4 AHEAD, the other single units none.

**After the fixes** (*measured*, merge `df06dcd65`: the law, the make-up's sets, the absorbers' cold seed and S45). The ticks count from the settings.

| Unit | Last mark, before the merge | on the merged engine | now | Hydrogen sulfide in the treated gas at 6,000, ppm: before, merged, now | Report |
|---|---|---|---|---|---|
| U-300 alone | 4,529 | 3,901 | 3,901 | 315, 2.7, 2.7 | clean, all six phases |
| U-400 alone | distillate missing | 6,001 | 5,601 | 46, 1.6, 0.5 | not clean: D-402 at 138.1 bar, the check asks for the sheet's 145 |
| U-500 alone | six marks missing | off gas missing | off gas missing | 10, 0.6, 291 | not reached |
| Joined | not run | 8,301 (U-400), U-500 seven marks missing, 12 networks held | 7,502 (U-400), 6,201 (U-500) | U-300 0.8, U-400 0.1, U-500 0.6 | clean, nothing held, no OVERDRAWN or AHEAD line |

- Items 1 to 3 are gone, item 5 too. Item 4 stands: T-501's solves are refused from 4,800 to the end and it passes its feed to 5,600; its off gas is 0.0012 kg/s at 6,000, the mark 0.0026. In the joined world the off gas comes at 5,257.
- **New, U-500 alone:** T-502 passes hydrogen sulfide from 4,400 to 5,000, to 1,900 ppm. The oil's first gas brings some three times the gas for a cycle or two, with a quarter of the sulfide, and T-502's solve was asked in it. Its table is of that gas and stands until the next solve, 600 ticks later at the least.
  Reproduced in kind with the ask moved onto the surge: 217 and 343 ppm in single cycles, 0.6 with the ask beside it. It does not happen with the settings 100 ticks later.
- **New, joined:** U-400's oil is off from 2,100 to 3,100. K-401's swing at its start leaves 0.447 kg/s of hydrogen for one cycle, under the interlock's 0.451, and it then stands at 0.75 to 0.81, under the 0.811 the oil waits for, to 2,600. The make-up gives 0.63 where it gave 0.84.
- T-401 calls PRODUCT_FULL for single cycles, and D-402 then goes to 144 or 145 bar for one or two. Open, not built.
- U-300 alone: R-301's effluent network is held once, for 200 ticks at 10,600 ("Fluid TP equilibrium did not converge: evaluation refused: Invalid composition"), and clears itself; such a hold was in both runs before, too. Saves: `tmp/merged-engine-faults/saves/U-300-11001`, `-11103`. Open, not built.
- **T-501's refused solves:** the asks in full, for a direct call, are in `tmp/merged-engine-faults/T-501-refused.md` (one traced run of U-500 alone). In the joined world the refusal is another one: "V3 total steam rate must not exceed the feed rate".
- **D-504 at 27 % on a set of 10 % (joined):** its pressure holds the liquid (*candidate*, from the stored readings; to be measured in U-500's next run). The first oil finds it at 2.4 bar, 0.6 over T-501, where alone it finds 4.3 to 5.6. Only the oil's own flash gas raises it to its set of 8, its gas valve is shut all the while.
  T-501's feed is limited to 45 % at 5.4 bar and to 96 % at 7.8; at 8 bar the level falls, 15.5 % and then 10.3 %. No control of the plant is at fault.

**U-400 at one pressure, built** (2026-12-27, ruled). The sheet has what the world has: D-402 138.105, T-401 138.0, X-401 137, D-401 140.6, K-401's discharge 152 bar (the world's K-401 takes 355 kW from 137 bar, which is some 152; at 160 it needs 557 kW, and its motor gives 450). R-401 stays at 150; the world's make-up supply (160 bar) and its purge set (145) are the rig's own constants now.
K-401 and five lines stay as built, fixed on the sheet (`HydroResidueUnit.kept`); Size all would give K-401 0.15 x 4 for 0.2 x 2, hot gas 2, separator gas and sour gas 0.2 for 0.15 m, hot oil 2 0.2 for 0.25, distillate 1 0.1 for 0.15.
Open: three lines are yellow at their built sizes: separator gas (3 %), sour gas (1 %), hot gas 2 (4 %, aged).

| Reference | Old | New |
|---|---|---|
| U-400 purge, fresh and aged, kg/s; its hydrogen, mol/s (test's bound 10 %) | 0.0253, 0.0221; 8.6 | 0.0299, 0.0269; 10.1 |
| Fuel oil, fresh and aged, kg/s | 26.21, 25.82 | 26.28, 25.89 |
| Distillate, fresh and aged, kg/s | 5.041, 5.396 | 4.977, 5.325 |
| Off gas; flash gas, fresh, kg/s | 0.264; 0.0252 | 0.252; 0.0240 |
| Sulfur in the fuel oil, fresh and aged, kg/s | 1.478e-4, 4.687e-4 | 1.505e-4, 4.729e-4 |
| Purifier off gas, fresh, K | 323.7 | 324.0 |
| K-401's torque, N m; P-402's flow, m3/h | 5,615; 24.99 | 5,496; 24.66 |
| U-400's sour water to U-700, ammonia, sulfide, salt, mol/s | 0.3827, 0.2017, 4.515 | 0.3977, 0.1962, 4.505 |
| Its overhead water, the same | 0.0829, 0.00425, 0.1411 | 0.0789, 0.00432, 0.1385 |
| U-700's hydrogen sulfide in, mol/s; drum gas, kg/s | 6.293; 0.00278 | 6.276; 0.00264 |

**The hydrogen trip waits two cycles** (ruled). It had a timer already, `HydroControls.GONE`, of one cycle (100 ticks, 20 process seconds). A program can scan one low reading at both ends of its cycle, and that counts 20 s: so the start swing's one cycle at 0.447 stopped P-401. It is 40 s now, for P-301, P-401, P-501 and P-502 alike. The marks and the restart stay. The make-up stays as it was: its line, valve and program are right.

| Ticks from the settings | Before | Now |
|---|---|---|
| U-400 alone: levels, distillate | 5,301, 5,601 | 5,301, 5,701 |
| U-400 joined: distillate, levels | 7,102, 7,502 | 5,901, 6,201 |
| U-500 joined: levels | 6,201 | 6,101 |

- U-300's review and the joined world pass, nothing held. A first run of the joined world stopped at U-500 with five networks held at once by the solve limit, a wall-clock budget; replayed alone it passes.
- **Open, U-400 alone:** its report is clean, so the review goes on to its outages for the first time on this engine. The solvent's passes. In the hydrogen's, D-401 reaches 341.7 °C on its design's 340 and the run ends there. The hydrogen falls to 0.390 and stays, so the trip is right; the oil runs one cycle longer than before. D-401 stands at 329 °C at rest, 318 to 320 in the batch before. What the old time would have given was never run.
- **U-400 joined is late by itself, not by a supply** (*measured*): hydrogen, wash water, oil and steam come at the ticks they come alone. Lean amine comes 332 ticks after the settings, at 17.0 kg/s, where alone it falls from 25 to 14. D-402 fills later: at 4,150 it lacks 17 points of its set, alone 9, with D-401 at 300 and 320 °C and the bypass at 16.0 and 20.2 kg/s (*candidate*: a cooler D-401 sends less oil over). D-404 waits for D-402.
- **D-504 joined**, again as before: 20 % at 2.4 bar, 29 % at 5.4 with T-501's feed limited to 46 %, 26 % at 7.7 with 93 %, 14 % at 8.0, its set of 10 at 6,101.

**The column thread's fixes on these loops** (f41369b8a merged at 7035e8f2b; the last runs before the loops change). The selected tests pass (3,408), `treating` and the joined world pass, nothing held.

| Ticks from the settings | Alone | Joined |
|---|---|---|
| U-300: last levels | | 3,801 |
| U-400: distillate, levels | 5,701, 5,301 | 5,901, 6,201 |
| U-500: unconverted oil, products, off gas, levels | 4,503, 5,701, not by 6,000, 5,301 | 4,003, 4,557, 5,257, 6,101 |
| U-600: acid gas | | 3,729 |

- **T-502's surge is gone.** Its treated gas holds 1.3 ppm hydrogen sulfide at 4,201 and 0.55 to 0.78 from 4,401 to 6,001, alone; it reached 1,900 before. Joined: 77 ppm at 4,157, 2.6 at 5,357, 0.5 at 5,957.
- **T-501 still refuses alone.** Asks after its start: 5,000 (feed 35 mol/s, on its way to 157), 5,600 (60 mol/s) and 6,200 (86 mol/s), none solved: two without convergence at a side draw with no liquid under it, one out of time. Off gas 0.0006 kg/s at 6,001 for a mark of 0.0026. Joined it stands on its table with no refusal, off gas 0.0037 at 5,957.
- **New, U-500 alone: P-502 may never lift** (*measured*, two runs of one build). Its suction line is empty of oil when D-502 first fills. In one run the pump turns at 2,950 rpm on 0.8 kW and gives nothing to the end, D-502 rising to 62 %, so R-502 gets no oil. In the other it stands the same way ("cannot drive forward flow", its most rise 539 Pa, then 2.1 bar) for 600 ticks and lifts at 4,101. A pump that passes nothing does not renew the gas at its suction, and nothing lets that gas rise to the drum (*candidate*). An engine fault, not worked round.
- U-400's hydrogen outage as before: D-401 at 341.4 °C.

**On the shared hydrogen** (2026-12-27, package T, in work: [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). The loops have no purifier and purge 1 %, so their gas is heavier. The units alone, no joined run yet:

| Unit | Result, ticks from the settings |
|---|---|
| U-300 | passes, outages included; hydrogen at R-301 at 102, its last products at 4,159 |
| U-400 | every product; the last, the distillate, at 5,805; levels at 7,301. The hottest bed reaches 437 °C at 3,701, stands over 420 °C until about 9,900 and is at 403 °C at 34,200: the heater keeps its set while the loop's gas grows heavier. The review stopped behind the first outage on its limit for the loop's hydrogen, 95 %, which a purified loop has: 92.2 %, on the sheet 91.2 %. The limit is 90 % now |
| U-500 | not up: oil on R-502 at 5,401, unconverted oil at 5,803, the five other products not by 6,000 |

- **U-500's cause** (*measured*, saves every 25 ticks). As the first oil's effluent comes, at 2,100, the treating loop is short of gas for a moment and K-501's suction falls from 130.4 to 118.5 bar. T-502's gas outlet then stands full, 155,000 mol, some 8 cycles of the design's flow, and gives 2 to 5 % of what K-501 takes, while D-501 vents. K-501 comes back by about 1.5 times a cycle, from 0.0005 to 0.222 m³/s in 1,300 ticks; the hydrogen's permissive has stopped the oil meanwhile. In the code: `ColumnOperation.giveRate` gives at most twice what the last cycle made, and a full outlet lets the column make only what has left it. The column thread's.
- **P-502 gives now**: a pump behind a drum that fills finds its suction filled.
- **Open, D-401 in U-400's hydrogen outage** (341.4 °C on 340 on the old loops): to be judged again on these.
- **U-800 alone** passes: first product at 1,601, full product at 2,701, the import shut at 2,801 ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). The faults of the network behind its hold and U-400's: [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md).

| Reference that moved | Old | New |
|---|---|---|
| U-400 hydrogen reacted, make-up, mol/s | 289, 335 | 277, 312 |
| U-400 sulfur, vanadium, nickel removed, fresh, % | 99, 89, 81.5 | 98.8, 85.9, 75.9 |
| U-400 light gas made, % of the feed | 0.71 | 0.51 |
| U-400 distillate, fuel oil, kg/s | 5.04, 26.2 | 4.36, 27.1 |
| U-400 aged: oil's inlet, °C | 328 | 331 |
| U-400 vanadium, nickel removed on coked catalyst, % (sulfur 96.7, unmoved); the test's values followed on 28 December (6870116ca) | 78.6, 62 | 80.9, 66.0 |
| U-500 hydrogen sulfide in the cracking loop | 2.5e-4 | 2.1e-4 |
| K-401's and K-501's torque, N m | 5,496, 7,900 | 5,290 (bound 60), 7,350 |
| U-700's ammonia and sulfide in, mol/s | 6.567, 6.276 | 6.321, 6.056 |

The metals fall because the hydrogen's pressure in the beds falls with the light gas, and because the quench holds the last two beds some 5 K cooler.

**Moved references of the earlier steps.** Products hold to 1 %, 0.5 K and 2 % of sulfur; sizes are exact; duties and pumps hold to 1 %.

| Reference | Old | New |
|---|---|---|
| Purifier off gas, fresh, kg/s: U-300, U-400, U-500 | 0.0789, 0.892, 0.373 | 0.0318, 0.359, 0.125 |
| The same, aged | 0.0792, 0.900, 0.399 | 0.0318, 0.367, 0.152 |
| The same, fresh, K | 321.2, 317.5, 318.9 | 329.5, 323.7, 327.2 |
| Purge, fresh, kg/s | 0.00173, 0.0296, 0.0253 | 0.00167, 0.0253, 0.0228 |
| U-400 distillate, fresh and aged, kg/s | 4.876, 5.216 | 5.041, 5.396 |
| U-400 fuel oil, fresh and aged, kg/s | 26.40, 26.02 | 26.21, 25.82 |
| U-400 hydrogen purged (test's bound 10 %), mol/s | 10 | 8.6 |
| U-400 recycle and purifier flow, mol/s; overhead, K | 950, 985.8; 326.15 | 938, 973.4; 328.15 |
| U-500 sour flash gas, fresh and aged, kg/s | 0.576, 0.711 | 0.582, 0.721 |
| U-500 column feed, methane to pentane | | 0.8 to 1.4 % more |
| Purifier pressure, bar: U-300, U-500 | 46, 130 | 45.5, 129.5 |
| A-301 | 3.0 by 6 m, 4 in series | 3.5 by 7 m, 3 in series |
| A-501 | 3.0 by 6 m, 5 paths of 2 | 4.5 by 9 m, 4 in series |
| P-402's duty, m³/h; its suction; the loop gas line of U-400 | 24.12; 0.10; 0.20 m | 24.99; 0.15; 0.15 m |
| Absorbers T-401, T-502, m; rich lines, m (as first written) | 1.5, 1.0; 0.05, 0.10, 0.075 | 2.0, 1.5; 0.075, 0.15, 0.125 |
| Bypass shares, E-401, E-501, E-503, E-505 | | up by at most 0.011 |

The compressors take 165, 376 and 427 kW on the sheets (K-301, K-401, K-501). U-400's recycle is a little smaller so that K-401's frame keeps its fifth to spare on a warmer suction; its overhead is 2 K warmer so that A-402 keeps two paths.

## 7. The sour water stripper (T1.8; decided 2026-12-26)

**Expected.** The wash water leaves the three cold separators with the feeds' nitrogen as ammonium bisulfide, about 1 mol/kg. Heated to 114 °C the salt comes apart, and steam carries both gases out at the top.
Five waters, 6.4 kg/s, hold 6.6 mol/s of ammonia and 6.3 of hydrogen sulfide; the water leaves with 37 mg/kg of ammonia and 2 of sulfide. It takes 2.4 MW, 1.1 kg/s of steam.

| Water (*measured*: the three sheets run again) | kg/s without the ions | Ammonia; hydrogen sulfide, mol/s, with their ions | Its pressure, bar |
|---|---|---|---|
| U-300 sour water | 0.71 | 0.055; 0.064 | 47 |
| U-400 sour water | 1.80 | 4.90; 4.72 | 145 |
| U-400 overhead water | 1.01 | 0.22; 0.15 | 1.4 |
| U-500 sour water 1 | 1.79 | 1.39; 1.37 | 131 |
| U-500 sour water 2 | 1.07 | 0.0006; 0.002 | 142 |
| *Left out (S2)*: U-300 stripper water, U-500 column water | 0.36, 0.90 | none in either sheet | 2.0, 1.6 |

```
 five waters, one line, 1.2 bar        off gas, 85 °C, 1.6 bar -> void
      |        gas -> void                  |
      v         |                     condenser --> receiver --+
  +-------+-----+    P-701   E-701    +-------+                |
  | D-701 |---------> (4 bar) tubes ->| T-701 |<-- all of it --+
  +-------+                95 °C      | 12    |
                             ^ shell  | trays |<-> kettle, 2.4 MW, steam 5 bar
     stripped water, 63 °C <-+--------+-------+ 114 °C
```

**Numbers** (*computed* with `SourWaterUnitSheets` in the game's own sheet, plain java; 95 °C feed on tray 2, 1.6 bar at the top, condenser 85 °C):

| Duty, MW | kJ per kg of water | Ammonia, mg/kg | Hydrogen sulfide, mg/kg |
|---|---|---|---|
| 1.8 | 283 | 1,233 | 165 |
| 2.0 | 314 | 323 | 36 |
| 2.2 | 346 | 99 | 8 |
| **2.4** | **377** | **37** | **2.0** |
| 2.7 | 424 | 11 | 0.2 |
| 2.4, 10 trays | 377 | 102 | 9 |

- `SOUR_WATER_SERVICE_PLAN.md` section 8 has 155 and 15 mg/kg from 10 trays at 300 kJ/kg, on a third of the ammonia; no point here has its duty per kg.
- A 20 % larger feed on 2.4 MW instead of 2.9 leaves 324 mg/kg. The design is 1.2 times the sheet, and a running column's duty goes with its feed, so at 11, 55 and 120 % of the feed the water is the same.
- Off gas 0.444 kg/s: 6.6 mol/s of ammonia, 6.2 of sulfide, 6.7 of water. Its salt falls out near 40 °C (that plan's section 3); it leaves at 85.
- The drum lets go all of the 0.025 mol/s of hydrogen and 0.07 of sulfide: too little to fill it, so a nitrogen pad does.

| Item | Size all | In the plant |
|---|---|---|
| D-701, degassing drum | lying, 1.5 by 4 m | The same; 40 % is 2.6 t, 410 s of all five waters |
| P-701 | 0.065 m, 26 m³/h, 29 m | |
| E-701 | 0.75 m, 3 m tubes; 1.3 MW | |
| T-701 | 1.5 m, 12 trays | Kettle on high saddles as T-601's |
| Condenser, kettle, receiver, reflux pump | 0.75 by 3 m; 0.5 by 4 m; 1.5 by 4 m; 3.0 m³/h, 22 m | The receiver lies, at the size of T-601's; a lying one of 1.0 m is not built |
| Lines, m | waters 0.075; feed 0.075; bottoms 0.15; off gas 0.15; steam 0.15 | The joining line 0.1: 6.4 kg/s at 0.8 m/s |

**Pressure decides the drum.** U-400's overhead water stands at 1.4 bar and has no pump. The drum at 1.2 bar takes it: 0.2 bar for a valve and some 300 m of 0.1 m pipe at 0.13 m/s, under 1 kPa (*computed*). The line
goes up on a rack and down again; its receiver stands on saddles, so the top of the line stays over 1 bar only if the rack is no more than 3 m over that receiver's liquid (*candidate*, the layout test's question).

**Controls.** Everything on from the build.

| Device | Control | Set |
|---|---|---|
| The units' five water valves | As today, each on its drum's boot level | |
| D-701's storage valve | D-701's level, fills only | 35 % |
| D-701's gas valve; nitrogen on the same line | Pressure; the pad fills the drum before the gas can | 1.2 bar; 1.1 bar |
| P-701 | Runs at its duty while D-701 holds liquid (`lowLevel`) | on over 6 %, off under 3 % |
| T-701's feed | D-701's level (`feedLevel`), at most 1.2 times the sheet. With the level on the pump's flow the column read FEED_SHORT for good (*measured*) | 40 % |
| Kettle | Constant duty per feed | 2.4 MW at 6.4 kg/s |
| Condensate valve | At most | 1.6 kg/s |
| Alarm | AMMONIA IN STRIPPED WATER over 100 mg/kg, from a composition sensor on the line, armed once it has been under | |

**The start (S5, ruled 2026-12-26).** The 6,000 ticks count from the settings, alone and in the joined world. Sour water from storage (`STORED SOUR WATER`, the five waters' mix at 3 bar) fills D-701 to 35 %, 2.2 t, through a level
valve that is on from the build, as D-602's solution make-up; the column's feed holds 40 %, 2.6 t, over it, so the valve shuts once the units' waters hold that level.

- Ruled out: a drum placed with its charge (owner decision D54: a placed vessel holds nothing), and none at all: U-300's and U-400's 2.5 kg/s fill 2.6 t in 5,200 ticks.
- A charge at the set would not feed T-701 anyway: with no water coming in the level control shuts the feed. T-701 comes up on the waters that have arrived.
- *Measured*, joined, before U-700 is there: U-300's and U-400's sour waters run from some 550 ticks, U-400's overhead from 2,601, U-500's first from some 4,100 in bursts; its second never came (alone, 5,801).
- T1.8e reports when each water arrives, when T-701 first holds its marks on what it has (U-300's and U-400's waters are 55 % of its feed, a valid load), and the margin to 6,000. No mark or layout is changed to meet it; a miss goes to
  the owner with those numbers.

**Alone it comes up (*measured*, game test `sour-water`)**: last mark 1,901 ticks (off gas), without the storage 3,201; the drum at its level at 756. The storage gives 21 kg/s, then nothing from 900 on. The water is under 100 mg/kg of
ammonia from some 4,300 and goes to 37, the sheet's 37.1; three reports in a row stand at 6,600 to 7,800. Water closes to round-off, ammonia and sulfide to 0.05 %; while the lines fill, up to 16 %, as the ions in them are not counted.

### 7.1 Decisions

Ruled 2026-12-26: S1 A, S2 B, S3 A, S4 A as picked. S5: from the settings in every world, the drum filled from storage as above.

| # | Question | Options | My pick |
|---|---|---|---|
| S1 | Its place | A: a unit of its own, **U-700**, west of U-600 behind the row, with its sheet at spawn, its station and its own chunks. B: in U-600's box, as section 7 said before. A rig of this world lays one column (`CrudeUnitPlant.Rig`, `PlantBuilder.column`), so B needs a second one in it first | **A** |
| S2 | Which waters | A: all seven. B: the five above. The other two hold next to nothing on their sheets (U-300's 0.0007 mol/s of each gas, all as ions: 32 mg/kg of ammonia, less than U-700's own stripped water; U-500's under 0.00002) and end in the columns' own rigs, at 2.0 and 1.6 bar | **B** |
| S3 | Heat | A: a kettle, as T-601. B: live steam into the sump, 1.1 kg/s, which leaves with the water; no kettle, no condensate | **A**. B would show the live steam sump in a world, and can come as an option of the same rig |
| S4 | The stripped water | A: a void. B: back to the units as wash water: four pressures from 49 to 145 bar, five pumps, and the salt that stays in a closed loop | **A** |
| S5 | The time limit | A: 6,000 ticks alone; in the whole world its marks count from the first water of the last unit. B: from the settings, as every other unit. U-500's two waters come with its oil, 2,900 and 5,000 ticks in (*measured*, before the gas stop's fix) | **A** |

### 7.2 Steps

| Step | What | Hangs on | Proof |
|---|---|---|---|
| T1.8a | `TreatingLines`: the lines that run into one get a method of their own, so the waters use it as the rich solvent does; `HydroUnitRig.solventEdge` becomes `openEdge` | nothing | `TreatingLinesTest` as it stands |
| T1.8b | `SourWaterUnit`, `SourWaterUnitSheets`, `u700.case`, `SourWaterUnitTest` (sizes again, the stored case, both gases close, 37 mg/kg). **Passes** | S1 to S3 | that test |
| T1.8c | `SourWaterRig`; game test `sour-water`: comes up alone in 6,000 ticks, three reports in a row, the stripped water under 100 mg/kg, ammonia, sulfide and water close to 1 % (the ions in the lines' buffers and the column's accounts are not counted). **Passes.** The ammonia alarm is not in it | S1, S3, S4 | the batch |
| T1.8d | The five waters' ends open where the world is joined. U-500's first one stands between its two rows and moves to the east edge of its treating row, as the solvent's did | S1, S2 | `review-cracker-rig`, the units' boxes unchanged |
| T1.8e | After T1.5 to T1.7 are proved, so that the whole world's marks are not mixed. The water line on a rack of its own, 8 blocks up; U-700 from the behind row's west, so U-600 does not move; the ammonia alarm; `UNITS`, station, title, alarm; `review-reaction-build`, `review-reaction-world` | S1, S2, S5 | those |

### 7.3 What the waters hold: the test world's cases for the one water chemistry

The owner decided one chemistry for every column on 2026-12-26 (`AMINE_ABSORPTION_PLAN.md`). *Read* from the five stored cases run again; mol/s, an ion counted as the gas it came from.

| Water stream | Water | Amine, free and bound | Ammonia (of it as ammonium) | Hydrogen sulfide (of it bound or as bisulfide) | Hydrogen | Light hydrocarbons and oil cuts |
|---|---|---|---|---|---|---|
| U-300 rich solvent | 40.1 | 4.99 | 0.0007 (none stated) | 1.51 (1.50) | 0.020 | 0.0003 |
| U-400 rich solvent | 430 | 53.3 | **0.064** (none stated) | 16.1 (16.0) | 0.75 | 0.086 |
| U-500 rich solvent | 202 | 25.1 | 0.020 (none stated) | 7.60 (7.55) | 0.28 | 0.009 |
| **T-601's feed, the three together** | **673** | **83.3** | **0.085** | **25.2 (25.0)** | **1.05** | **0.095, 3 g/s of it light** |
| U-300 sour water | 39.1 | 4e-7 | 0.055 (0.052) | 0.064 (0.052) | 0.0013 | 0.00001 |
| U-400 sour water | 99.3 | 9e-7 | **4.90 (4.51)** | **4.72 (4.52)** | 0.0097 | 0.0021 |
| U-400 overhead water | 56.0 | 6e-7 | 0.224 (0.141) | 0.145 (0.141) | 0.0001 | 0.0001 |
| U-500 sour water 1 | 99.2 | 1.4e-6 | 1.39 (1.28) | 1.37 (1.28) | 0.0087 | 0.0004 |
| U-500 sour water 2 | 59.4 | 1e-9 | 0.0006 (0.0006) | 0.0023 (0.0006) | 0.0055 | 0.0007 |
| **T-701's sour water, the five together** | **353** | **3e-6** | **6.57 (5.99)** | **6.29 (5.99)** | **0.025** | **0.003** |

**What must stand together in one column**

1. **T-601: amine, hydrogen sulfide and ammonia**, 1 mol of ammonia to 980 of amine and 300 of sulfide. Ammonia can leave with the acid gas alone, so it gathers in the reflux until that gas carries it: its share there is the
   case, not its share in the feed. The amount in the reflux is **not computed**: U-600's own sheet has no ammonia, and amine service has it as a dissolved gas and no ion.
2. **The absorbers: the same three on the trays, in gas that brings the ammonia**. U-400's takes 0.064 mol/s, all of it: its treated gas has none. The stored rich solvents hold it as the molecule beside bisulfide, where one
   chemistry would have some of it as ammonium and free as much amine.
3. **T-701: ammonia and sulfide with a trace of amine**, 1 mol to 2 million of ammonia. It must not make the column an amine column. As amine does not boil out, it leaves with the stripped water, 0.06 mg/kg.
4. **Columns that have no service today**: U-300's stripper takes 0.87 mol/s of sulfide and 0.0007 of ammonia with its oil and steam, U-500's fractionator 0.066 and 4e-7. Both have a water in the receiver, U-300's with 0.0007 of
   each as ions. One chemistry reaches these too; their marks and the stored cases are what would move.

**What the test world does not hold, so other cases must prove it**

- **Carbon dioxide: none** in any stream of the five sheets. The make-up hydrogen brings none.
- **Chloride, caustic and any other strong ion: none.** The three feeds state no salt; their naphthenic acids (1.6, 14.7 and 14.0 g/s of the acid tag in the feeds) are gone behind the first bed.
- **A second liquid of oil in a column's feed: none on a sheet.** What oil the waters hold is dissolved. A drum in the world can carry more over; nothing here measures it. D-601 and D-701 let most of the hydrogen go before their columns
  (1.03 of 1.09 mol/s, and nearly all of 0.025).

**In the joined world and on no unit's own sheet:** the 0.085 mol/s of ammonia and the 0.095 of hydrocarbons reach T-601 only when U-600 is joined to the three units; its sheet, its case and its game test have neither. T-701's
sheet leaves out the hydrocarbons and the amine.

**Where a service is named** (*read*): once a column kind, in `LoopAbsorber.settings` (all three absorbers), `TreatingUnitSheets.column` and `SourWaterUnitSheets.column`. The rigs, `HydroUnit.options` and the tests take it from the
design. `TreatingRig`, `TreatingUnitSheets` and `TreatingUnitTest` also use `SolventService` itself, for the loading and the bound compounds; those follow the class, not the name.

## 8. The build

| Step | Files and change | Needs A2 | Proof |
|---|---|---|---|
| T1.1 | The sheet: `TreatingUnitSheets` (rich source, D-601, E-601, column, E-602, D-602 as a drum), `TreatingUnit` (tags, sets, `SIZED`), `test_world/u600.case` | no | New `TreatingUnitTest` (`holdGates`, pattern `HydroDieselUnitTest`): sizes made again, the stored case is the settled sheet, lean loading 0.0033, sulfur closes |
| T1.2 | `TreatingRig extends HydroUnitRig`: `CrudeUnitPlant.Rig` for T-601 with its kettle and a steam supply on `heating` (the rig lays it, no unit of this world uses it), pumps, drums, make-ups; fed by a rich source | no | GameTest batch `treating` in a new `TreatingGameTests`: comes up by itself in 6,000 ticks, lean under 0.006, levels at their sets, amine and sulfur balance |
| T1.3 | `HydroControls`: pressure drive's permissive, skimming, composition hold; board alarms; `Service.SOLVENT`, `Service.treating` | no | `HydroControlsTest`, `ServiceTest` cases |
| T1.4 | `ReactionTestWorld`: `Unit` with a place, U-600's entry, its station and trends; title in `en_us.json` | no | `ReactionTestWorldTest`; review batch `review-reaction-world` once |
| T1.5 | The absorbers on the three sheets: a column tile ahead of the purifier with a lean source; `PURIFIER_PRESSURE` of U-300 and U-500; sizes and cases again | A2.6 | `HydroDieselUnitTest`, `HydroResidueUnitTest`, `HydroCrackerUnitTest` |
| T1.6 | `absorber(tag, x, z)` in `HydroUnitRig`; the three rigs; edge ends, source and void when alone | A2.5 | Batches `review-hydro-diesel`, `-residue`, `-cracker` (the `hydro-reactor` ones test a reactor alone): up within 6,000 ticks; with the solvent shut for 600 ticks the oil never stops |
| T1.7 | `TreatingLines`; all four units joined | A2 | `TreatingLinesTest` (routes); `review-reaction-build` (every joint); `review-reaction-world`: the whole world comes up, then three reports in a row with the gas treated and U-600 at its sets |
| T1.8 | The sour water stripper | sour water service | Section 7.2 |
| T1.9 | Code guide `test-worlds.md`, README, FORMATS untouched | | |

**What moves an existing reference.** T1.5 moves all three cases and what the unit tests record from them: purifier off gas (hydrogen sulfide 1.5, 16 and 7 mol/s to under 0.001), recycle gas
(6, 21 and 8 ppm to the purifier's share of 2), compressor duties, and every number behind them by little. Each is stated with old value, new value and bound. T1.1 to T1.4 move nothing.
W1 and the retune moved the same cases first (2026-12-26).

**Pitfalls.**
- The absorber's design pressure against its separator's (section 2): U-300 alone with its absorber is the first thing to run.
- An open gas valve follows the separator's swings (*candidate*). The bands' standings (6 and 60 cycles) are there for it; count the solves in the first run.
- **U-500 has 215 ticks to spare.** Its last product, the column's off gas, comes 5,785 ticks after the settings on fresh catalyst and 5,685 on aged; the limit is
  6,000 (`SOUR_WATER_IONISATION_REVIEW.md`, D-501's level). T1.5 and T1.6 must not use that up. If U-500 with its absorber needs more, it goes to the main
  thread before anything is changed.
- D-501 holds 35 % (10 % before R-502's oil came to it, 2026-12-30) for its water to settle. Lower, a sixth of the wash water goes on with the oil, and its ammonia reaches R-502.
- A regenerator's steady lean line rests in 104 of 200 cycles only (open item of the batch): the world's cost at rest is read by counters at T1.4.
- Every line that carries solvent lists the solvent's compounds from the start; a gas line built without them asks a rebuild when the first drop comes.
- A gas outlet that has been full of liquid hardly drains (open item, `AmineColumnRunTest`): T-601's off gas line is built with nitrogen.
- D-602's blanket must not be the off gas: hydrogen sulfide over lean solvent goes back into it (vessel exchange).
- The composition hold acts on 26 t: slow. Its valve is small, so a wrong reading adds at most 1 kg/s.
- `CableTree` allows four joints per cable cell; U-600 has more devices per block than the others.
- The unit is tested on the solvent flow before W1 and runs on the one after it, 18 % less: the reboiler's duty per kg rises, nothing else.

## 9. Questions for you

| # | Question | Options | My pick |
|---|---|---|---|
| Q1 | A knock-out drum ahead of each absorber | A: none; the cold separators run at 12 % of their carry-over limit. B: a small standing drum with a level valve in each loop, as a real plant has; it stands dry | A |
| Q2 | Where the acid gas ends | A: a void, as the purifiers' off gas today. B: a flare, 1.9 kg/s of sulfur dioxide into the world's air | A |
| Q3 | Let-down at the absorber or at the flash drum | A: at the absorber: long lines at 7 bar. B: at the drum: long lines at 145 bar, no gas in them, one more valve | A |
| Q4 | Condenser at 60 °C so that the loop always loses water | A: 60 °C and one water make-up. B: 50 °C with make-up and a bleed | A |
| Q5 | Reboiler duty | A: 8 MW, constant. B: 6 MW, lean 0.0045, less steam, a slower start | A |
| Q6 | Order | A: T1.1 to T1.4 right after step 2, while A2 is built. B: all after A2 | A |

## 10. U-700 joined to the reaction test world (N5)

2026-12-29. Ruled the same day as proposed (the additions stand in 10.1), written, not compiled and not run. Read in the code and the sheets, computed by hand: water at 40 C, 992 kg/m3, 0.65 mPa s, Swamee-Jain, 45 um. Lengths
from the units' boxes, within some 10 %. Pump tags are the next free numbers.

**Streams** (from the sheets; pressures at the ground; 1.2 = a fifth to spare)

| Line | Flow, kg/s | From, to (bar) | Way, blocks | Bore, m | Loss at 1.2, bar |
|---|---|---|---|---|---|
| Sour, D-301 | 0.72 | 46.5, 1.85 | 430 | 0.05 | 0.21 |
| Sour, D-402 | 1.82 | 138, 1.8 | 160 | 0.075 | 0.06 |
| Sour, D-406, by the new P-403 | 1.01 | 1.4, 1.75 | 110 | 0.05 | 0.10 |
| Sour, D-501 / D-503 | 1.82 / 1.07 | 131 / 142, 1.8 | 400 / 210 | 0.075 / 0.05 | 0.15 / 0.22 |
| Sour trunk to D-701 (its inlet 5 m up, 1.2 bar) | 6.43 | 1.75, 1.2 | up to 100 | 0.1 | 0.09 |
| Stripped water, E-701 to A-701 to D-702 | 6.31 | 1.655, 1.1 to 1.2 | 40 | 0.075 | 0.23 with the cooler |
| Soft water make-up / excess at D-702 | 0 / 0.91 at rest | 4, 1.2 / 1.2, 1.0 | short | 0.075 | |
| Wash header, P-702 out | 5.40 | 5 | up to 100 | 0.1 | 0.07 |
| Wash to U-300 / U-400 | 0.721 / 1.802 | 5 | 430 / 160 | 0.05 / 0.075 | 0.21 / 0.06 |
| Wash to U-500, first / second | 1.802 / 1.081 | 5 | 400 / 210 | 0.075 / 0.05 | 0.15 / 0.22 |

**Equipment**
- **D-702**, wash water drum: lying, 1.5 by 4 m as D-701, on 2 m supports. Make-up holds 30 %, the excess valve 45 % (3.1 m3): 1.3 m3 between them, 4 min of the 5.40 kg/s. The 0.91 kg/s of excess fills it in 7,200 ticks, so the excess is a mark at rest, not of the come-up (ruled 2026-12-29; written, not run). Nitrogen in at 1.1 bar, vent at 1.2, as D-602.
- **The stripped water needs no pump**: 1.655 bar less D-702's 1.2 and 2 m of lift leaves 0.25; the way takes 0.23 at a fifth over the flow. On 4 m supports it would not.
- **A-701**, an air cooler: 65 to 40 C, 662 kW; its size from Size all.
- **P-702, new: a transfer pump behind D-702**, centrifugal, 19.6 m3/h, 40 m, with a spillback to D-702 at 5 bar. Straight from D-702 the header on its rack (12 blocks) stands at 0.1 to 0.2 bar and the nitrogen in it comes out.
- **P-403, new: D-406's water pump**, centrifugal, 3.7 m3/h, 15 m; its drive holds the boot's level in place of the valve. D-406 stands at 1.4 bar: 0.08 bar is left for line and valve, no fifth to spare.
- **Wash pumps**: plunger pumps, PP-10, all four; the drive holds the flow, so the wash water's flow valves go. A check valve behind each.

| Pump | Flow, m3/h | To, bar | Speed, rpm of 300 | Shaft, kW | Beside |
|---|---|---|---|---|---|
| P-302 | 2.61 | 49 | 78 | 3.6 | A-301 |
| P-404 | 6.54 | 141 | 196 | 28 | A-401 |
| P-503 | 6.54 | 133 | 196 | 26 | A-501's inlet |
| P-504 | 3.92 | 143.5 | 118 | 17 | A-502's inlet |

PP-3 would leave U-300 15 %, not 20. U-500's two flows stay in their ratio to the oil, now written to the drives.

**Routes.** U-700 stands first behind the row, west of U-800; U-800, U-600 and the row do not move. The sour water runs lowest, 2 blocks over the ground, so its line stays full and over 1.2 bar
all the way; the wash water runs at 12, over the hydrogen. Both lanes lie 6 blocks north of U-600's box, where no lane lies today. The largest unit's line goes through and the others end on it, as the
solvent's do. U-500's first pair opens to the east beside its solvent.

**The permissive.** P-702 runs on D-702's level (on over 6 %, off under 3 %: `HydroControls.lowLevel`), by a cable inside U-700. Each wash pump runs on its own suction pressure (on over 2.5 bar, off under 1.5),
read at its own casing, with an alarm. An empty drum stops P-702, the header falls and the four pumps stop. A cable from the drum to three units would be some 1,000 blocks long and
is missing where a unit stands alone.

**What moves.** Sheets and cases: `u300`, `u400`, `u500` (a pump tile a wash water, its feed at 5 bar; P-403 in `u400`), `u700` (A-701, D-702, P-702, the two new edges). The loops' results should move only by
the pump's heat, under 0.2 K on the wash water. `ReactionTestWorldTest` names the units and their order. `message.icheme.reaction_test.u700` is missing in `en_us.json`.
Services: the wash water `WATER`, the sour water `WASTE_WATER`, D-702's nitrogen `NITROGEN`; no new colour.

**The network.** The water joins U-300's effluent side, U-400's 48 nodes, U-500's treating effluent and the 136 nodes with U-700's drum into one of some 270 (summed from the stored logs' counts, no more exact than that).

### 10.1 Ruled, and what was written (2026-12-29)

**Ruled**: P-702 with its spillback, P-403, the permissive in two steps and the excess to the edge, as above. In addition:
- After Size all, the stripped water's line takes the 0.1 m bore where less than a fifth of its 0.25 bar is spare at 1.2 times the flow; a bottoms pump only if that still falls short.
- The review gives what leaves by D-701's gas outlet and that its pressure holds: it takes the flash gas of four let-downs from 46 to 142 bar.
- The placement is provisional: the layout package places every unit again.
- The joined run prints the counters of the large network's jobs once.

**Written, unbuilt**: `SourWaterUnit`, `SourWaterUnitSheets` and `SourWaterRig` (A-701, D-702, P-702, their lines and controls), the wash pumps P-302, P-404, P-503, P-504 and the water pump P-403 on sheets and rigs, `SourWaterLines`,
`HydroControls.lowSuction`, `HydroUnitRig.lowBoot`, U-700 in `ReactionTestWorld.UNITS`; tests in `SourWaterLinesTest` (new), `HydroControlsTest`, `SourWaterUnitTest`, `ServiceTest`, `ReactionTestWorldTest`; the reviews' marks.

**Chosen while writing** (each open to a ruling):
- The wash pump's transmitter stands on its suction line near the pump, as ruled, not on its casing as proposed. A flowmeter on the same line replaces the valve's as the station's reading.
- P-403 has a check valve: with the pump at rest the header, at 1.8 bar, would fill D-406, at 1.4.
- U-700's gases and D-702's vent end at the edge as before. A lone unit's wash water is a supply at 5 bar and its sour water ends at 1.8 bar, the header's own numbers.
- The four sour waters behind level valves keep 0.05 m inside their units; only the lines between units are wider.

**Sizes by Size all** (2026-12-29, on the catalog with sulfur dioxide and the mercaptans): A-701 two bays in series, 2.5 by 5 m; P-702 0.05 m, 21.6 m3/h at 39 m; P-403 0.05 m, 4.07 m3/h at 14.5 m (at 19 % of its rated
flow, the smallest pump there is); P-302 the smallest plunger model, P-404, P-503 and P-504 the second (P-504 at 52 %). The stripped water's line takes 0.1 m by the ruling: the sized 0.075 m
leaves 8 % of its 0.25 bar at a fifth over the flow. The wash water's lines inside U-400 and to R-501's effluent are 0.075 m. The four cases are made again; no other size moved.

**What waits for a run, in order**
1. `testClasses`; `SourWaterUnitTest`, `HydroDieselUnitTest`, `HydroResidueUnitTest`, `HydroCrackerUnitTest` give the sizes. Until the cases `u300`, `u400`, `u500` and `u700` are made again, their `theStoredCaseIsTheSettledSheet` fails.
2. `ReactionTestWorldTest.everyTextIsInEnglish` fails until `message.icheme.reaction_test.u700` is in `en_us.json`.
3. `review-reaction-build`: every new unit has room, every line a route, every end a joint. The positions come from the stored boxes by hand; P-404 and P-503 stand three blocks from their boxes' north edge.
4. U-300, U-400, U-500 and U-700 alone, once each; then the joined world, once.

**A lost signal: my report was wrong, and the ruling on it rests on that (2026-12-29).** I reported that an interlock whose signal is lost does not trip. *Read in the code*, it does: a meter without a reading gives a bad signal, and the permissives' run handles fail to 0, stop (`HydroControls.Sheet.handle`, `ProgramRun` 392). *Measured* was only this: with U-300's supply device switched off, P-302 still read 261 rpm RUNNING. Its line then had no source and fell out of the compiled network with the pump. **Why the pump ran on, found by reading** (`NETWORK_FAULTS_REVIEW.md` section 27): the box was never scanned again. So in that case nothing tripped, for a fault of the engine and not by the logic.

## 11. Sizing on package R's chemistry (2026-12-29, simulator sheets)

Ruling of 08:24: T-601's lean loading at 0.0033 or under by steam (over 145 kg/m³: trays), T-302 under 5 ppm by solvent or trays, T-701's ammonia at 55 mg/kg or under by steam (at most 0.20 kg/kg).
All figures are computed by the sheets on this code (`tmp/r-sizing/`), at the units' built sizes.

**T-601.** Steam is per m³ of lean solvent. Today's kettle already stands at the ruling's limit, so steam alone is out.

| Trays | Duty, MW | Steam, kg/m³ | Lean loading |
|---|---|---|---|
| 16 (today) | 6.67 | 145.2 | 0.00373 |
| 16 | 7.00 | 152.4 | 0.00354 |
| 16 | 7.40 | 161.1 | 0.00334 |
| 20 | 6.67 | 145.2 | 0.00333 |
| 22 | 6.67 | 145.2 | 0.00321 |
| 24 | 6.40 | 139.4 | 0.00326 |
| **24** | **6.60** | **143.7** | **0.00315** |
| 26 | 6.40 | 139.4 | 0.00318 |
| 28 | 6.00 | 130.7 | 0.00334 |
| 28 | 6.20 | 135.0 | 0.00323 |

The feed on tray 4 for 3 is worse (0.00330 for 0.00326 at 24 trays and 6.4 MW). The world read 0.0001 over the sheet, so the sheet needs 0.0032 or less.

**T-302**, lean solvent at 0.0033 (at the world's 0.0038 in brackets):

| Trays | Solvent, kg/s | Treated gas, ppm | Rich loading |
|---|---|---|---|
| 15 (today) | 1.32 | 6.85 | 0.303 |
| 15 | 1.45 | 3.43 | 0.276 |
| 15 | 1.50 | 2.91 (3.38) | 0.267 |
| 15 | 1.60 | 2.30 | 0.251 |
| 18 | 1.32 | 1.99 (2.42) | 0.303 |
| **20** | **1.32** | **1.45 (1.84)** | **0.303** |
| 25 | 1.32 | 1.28 | 0.303 |
| 40 | 1.32 | 1.28 | 0.303 |

The trays limit it: with 25 or more the gas stands at the lean solvent's own equilibrium, 1.28 ppm. A lean solvent of 0.0001 on today's 15 trays still leaves 3.78 ppm.

**T-701**, 12 trays: ammonia 69.2 mg/kg at 2.40 MW, 56.5 at 2.45, 52.2 at 2.47, **46.4 at 2.50**, 32.0 at 2.60. Steam per kg of feed 0.175 today, **0.182 at 2.50 MW**. At 2.60 MW the kettle's flux passes its 38 kW/m².

**Built on these (ruled 08:29): T-601 24 trays at 6.60 MW, T-302 20 trays at 1.32 kg/s, T-701 2.50 MW.** The sheets' lean solvent stands at 0.00315. T-401 and T-502 keep 15 trays: the count is a field of each absorber.
Each heat surface a new size loads more has a fifth to spare, and the tests hold it (`HydroChecks.spare`):

| | Old to new | Share of its limit or need |
|---|---|---|
| T-601's kettle | 211 to 253 m² | flux 91 % at the old size, 75 % now |
| T-701's kettle | 75 to 94 m² | flux 96 %, 77 % now |
| A-601 | one bay of 4.5 by 9 m to one of 5 by 10 m | 85 %, under 83 % now |
| E-601, both condensers, E-701, A-701 | as they were | 79, 50 and 18, 24, 76 % |

T-601 at 24 trays stands at 38 % of flood on its 2.5 m, its downcomers at a third of their limit; T-701 at 57 % of flood.
